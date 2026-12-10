package com.emptysol.aeroplayer.discover

import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.core.LayerDispatchers
import kotlinx.coroutines.*
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Isolated Open-Source Media Discovery Repository.
 * Executes strictly on [LayerDispatchers.discoverNetworkDispatcher] so network calls,
 * metadata verification, and prefetching never contend with Torrent P2P workers,
 * local Library scanning, Settings saves, or video playback.
 */
class DiscoverRepository {

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(14, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private data class CachedFeed(val timestampMs: Long, val result: DiscoverFeedResult)

    private val feedCache = ConcurrentHashMap<String, CachedFeed>()
    private val detailCache = ConcurrentHashMap<String, DiscoverItem>()
    private val prefetchScope = CoroutineScope(SupervisorJob() + LayerDispatchers.discoverNetworkDispatcher)

    private val cacheTtlMs = 5L * 60L * 1000L // 5 minutes

    fun getConfiguredTmdbApiKey(): String? {
        val raw = try {
            BuildConfig.TMDB_API_KEY.trim()
        } catch (_: Throwable) {
            ""
        }
        return raw.takeIf { it.isNotBlank() && it != "YOUR_TMDB_API_KEY" && it != "null" }
    }

    fun isTmdbConfigured(): Boolean = getConfiguredTmdbApiKey() != null

    suspend fun loadFeed(
        category: DiscoverCategory,
        provider: DiscoverProviderId = DiscoverProviderId.ALL_SOURCES,
        searchQuery: String = "",
        page: Int = 1,
        customPlugins: List<CustomDiscoverSourcePlugin> = emptyList(),
        forceRefresh: Boolean = false
    ): DiscoverFeedResult = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val safePage = page.coerceAtLeast(1)
        val normQuery = searchQuery.trim()
        val pluginsKey = customPlugins.filter { it.enabled }.joinToString(",") { it.id }
        val cacheKey = "${category.name}|${provider.name}|${normQuery.lowercase(Locale.ROOT)}|p$safePage|$pluginsKey"
        if (!forceRefresh) {
            feedCache[cacheKey]?.let { cached ->
                if (System.currentTimeMillis() - cached.timestampMs < cacheTtlMs) {
                    return@withContext cached.result.copy(fromCache = true)
                }
            }
        }

        val activeProviders = if (provider == DiscoverProviderId.ALL_SOURCES) {
            listOf(
                DiscoverProviderId.BLENDER_STUDIO,
                DiscoverProviderId.INTERNET_ARCHIVE,
                DiscoverProviderId.CUSTOM_TORZNAB_RSS
            )
        } else {
            listOf(provider)
        }

        val healthList = mutableListOf<DiscoverServerHealth>()
        val rawItems = mutableListOf<DiscoverItem>()

        supervisorScope {
            val jobs = activeProviders.map { prov ->
                async(LayerDispatchers.discoverNetworkDispatcher) {
                    val startMs = System.currentTimeMillis()
                    try {
                        val fetched = when (prov) {
                            DiscoverProviderId.BLENDER_STUDIO -> if (safePage == 1) fetchBlenderItems(category, normQuery) else emptyList()
                            DiscoverProviderId.INTERNET_ARCHIVE -> {
                                val curated = if (safePage == 1) fetchCuratedArchiveCinemaItems(category, normQuery) else emptyList()
                                curated + fetchInternetArchiveItems(category, normQuery, safePage)
                            }
                            DiscoverProviderId.CUSTOM_TORZNAB_RSS -> {
                                fetchCustomPluginItems(customPlugins.filter { it.enabled }, category, normQuery, safePage)
                            }
                            DiscoverProviderId.ALL_SOURCES -> emptyList()
                        }
                        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        Pair(
                            fetched,
                            DiscoverServerHealth(
                                provider = prov,
                                isOnline = true,
                                itemCount = fetched.size,
                                latencyMs = elapsed
                            )
                        )
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (t: Throwable) {
                        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                        Pair(
                            emptyList(),
                            DiscoverServerHealth(
                                provider = prov,
                                isOnline = false,
                                itemCount = 0,
                                latencyMs = elapsed,
                                errorMessage = t.message?.take(80) ?: "Server unreachable"
                            )
                        )
                    }
                }
            }

            jobs.awaitAll().forEach { (items, health) ->
                rawItems.addAll(items)
                healthList.add(health)
            }
        }

        val deduplicated = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(rawItems)
        val filtered = if (category == DiscoverCategory.ALL && normQuery.isBlank()) {
            deduplicated
        } else {
            deduplicated.filter { item ->
                val matchesCat = when (category) {
                    DiscoverCategory.ALL -> true
                    DiscoverCategory.MOVIES -> !item.isSeries && !item.isAnime && item.category in setOf(
                        DiscoverCategory.MOVIES,
                        DiscoverCategory.SCIFI_NOIR,
                        DiscoverCategory.BLENDER_4K
                    )
                    DiscoverCategory.WEB_SERIES -> item.isSeries || item.category == DiscoverCategory.WEB_SERIES
                    DiscoverCategory.ANIME -> item.isAnime || item.category == DiscoverCategory.ANIME
                    DiscoverCategory.BLENDER_4K -> item.category == DiscoverCategory.BLENDER_4K ||
                        item.sources.any { it.provider == DiscoverProviderId.BLENDER_STUDIO }
                    DiscoverCategory.SCIFI_NOIR -> item.category == DiscoverCategory.SCIFI_NOIR ||
                        item.genres.any { it.contains("sci-fi", true) || it.contains("noir", true) || it.contains("horror", true) }
                    DiscoverCategory.INDIE_ANIMATION -> item.category in setOf(
                        DiscoverCategory.INDIE_ANIMATION,
                        DiscoverCategory.BLENDER_4K
                    ) || item.genres.any { it.contains("animation", true) }
                }
                val matchesQuery = normQuery.isBlank() ||
                    item.title.contains(normQuery, ignoreCase = true) ||
                    item.genres.any { it.contains(normQuery, ignoreCase = true) } ||
                    (item.synopsis?.contains(normQuery, ignoreCase = true) == true)
                matchesCat && matchesQuery
            }
        }

        val anyFailed = healthList.any { !it.isOnline }
        val allFailed = healthList.isNotEmpty() && healthList.all { !it.isOnline }
        val errorBanner = when {
            allFailed -> "All selected servers are offline. Check your connection or switch servers."
            anyFailed && filtered.isEmpty() -> "No matching titles found; some servers did not respond."
            else -> null
        }

        val result = DiscoverFeedResult(
            items = filtered,
            serverHealth = healthList,
            tmdbConfigured = isTmdbConfigured(),
            fromCache = false,
            errorMessage = errorBanner
        )

        if (!allFailed) {
            feedCache[cacheKey] = CachedFeed(System.currentTimeMillis(), result)
        }
        result
    }

    /**
     * Proactively prefetches adjacent categories in background so tab switching is instantaneous.
     */
    fun prefetchCategories(categories: List<DiscoverCategory>, provider: DiscoverProviderId) {
        prefetchScope.launch {
            categories.take(3).forEach { cat ->
                val cacheKey = "${cat.name}|${provider.name}|"
                if (!feedCache.containsKey(cacheKey)) {
                    try {
                        loadFeed(category = cat, provider = provider, searchQuery = "", forceRefresh = false)
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    /**
     * Proactively prefetches detail metadata, streams, subtitles & episode lists for a spotlight item.
     */
    fun prefetchItemDetails(item: DiscoverItem) {
        if (detailCache.containsKey(item.id)) return
        prefetchScope.launch {
            try {
                enrichItemDetails(item)
            } catch (_: Throwable) {
            }
        }
    }

    /**
     * Resolves full direct stream URLs, official torrents, subtitles, screenshots, Season/Episode
     * hierarchies, and strict confidence-gated external metadata (Jikan, TVMaze, optional TMDB).
     */
    suspend fun enrichItemDetails(item: DiscoverItem): DiscoverItem =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            detailCache[item.id]?.let { return@withContext it }

            var current = item

            // 1. Resolve native playable files, subtitles, screenshots & multi-episode packs from Internet Archive
            if (!current.archiveIdentifier.isNullOrBlank()) {
                current = enrichFromInternetArchiveMetadata(current, current.archiveIdentifier!!)
            }

            // 2. Confidence-gated external metadata enrichment (Jikan -> TVMaze -> Optional TMDB)
            val needsMetadata = current.synopsis.isNullOrBlank() ||
                current.posterUrl.isNullOrBlank() ||
                current.screenshots.size < 2 ||
                (current.isSeries && current.seasons.isEmpty()) ||
                current.metadataSource == MetadataSourceType.NONE

            if (needsMetadata) {
                current = when {
                    current.isAnime || current.category == DiscoverCategory.ANIME -> {
                        enrichFromJikan(current).let { afterJikan ->
                            if (afterJikan.metadataSource == MetadataSourceType.NONE) {
                                enrichFromTmdb(afterJikan)
                            } else afterJikan
                        }
                    }
                    current.isSeries || current.category == DiscoverCategory.WEB_SERIES -> {
                        enrichFromTvMaze(current).let { afterTv ->
                            if (afterTv.metadataSource == MetadataSourceType.NONE) {
                                enrichFromTmdb(afterTv)
                            } else afterTv
                        }
                    }
                    else -> {
                        enrichFromTmdb(current)
                    }
                }
            }

            // Re-rank merged sources so best playable quality is always first
            val finalized = current.copy(
                sources = current.sources
                    .distinctBy { "${it.provider.name}:${it.qualityLabel}:${it.streamUrl ?: it.torrentOrMagnetUrl}" }
                    .sortedByDescending { DiscoverDeduplicatorAndMatcher.scoreSource(it) },
                isDetailEnriched = true
            )
            detailCache[item.id] = finalized
            finalized
        }

    // -------------------------------------------------------------------------
    // Source Fetchers (100% Open-Source / Public-Domain / Creative Commons)
    // -------------------------------------------------------------------------

    private fun fetchBlenderItems(category: DiscoverCategory, query: String): List<DiscoverItem> {
        return DiscoverCatalogSeeds.blenderStudioCatalog().filter { item ->
            (query.isBlank() || item.title.contains(query, true) || item.genres.any { it.contains(query, true) }) &&
                (category == DiscoverCategory.ALL ||
                    category == DiscoverCategory.BLENDER_4K ||
                    category == DiscoverCategory.INDIE_ANIMATION ||
                    category == item.category ||
                    (category == DiscoverCategory.MOVIES && !item.isSeries))
        }
    }

    private fun fetchCuratedArchiveCinemaItems(category: DiscoverCategory, query: String): List<DiscoverItem> {
        return DiscoverCatalogSeeds.openCommonsCinemaSeeds().filter { item ->
            (query.isBlank() || item.title.contains(query, true) || item.genres.any { it.contains(query, true) }) &&
                (category == DiscoverCategory.ALL || category == item.category ||
                    (category == DiscoverCategory.MOVIES && !item.isSeries && !item.isAnime))
        }
    }

    private fun fetchInternetArchiveItems(category: DiscoverCategory, query: String, page: Int = 1): List<DiscoverItem> {
        val luceneQuery = if (query.isNotBlank()) {
            val safe = query.replace("\"", "").trim()
            "mediatype:(movies) AND (title:(\"$safe\") OR subject:(\"$safe\")) AND format:(MPEG4 OR h.264)"
        } else {
            when (category) {
                DiscoverCategory.ANIME -> "mediatype:(movies) AND (subject:(anime) OR collection:(classic_cartoons)) AND format:(MPEG4)"
                DiscoverCategory.WEB_SERIES -> "mediatype:(movies) AND (collection:(classic_tv) OR subject:(television series)) AND format:(MPEG4)"
                DiscoverCategory.SCIFI_NOIR -> "mediatype:(movies) AND (collection:(sci_fi_horror) OR collection:(Film_Noir)) AND format:(MPEG4)"
                DiscoverCategory.INDIE_ANIMATION -> "mediatype:(movies) AND (collection:(animationandcartoons) OR subject:(blender)) AND format:(MPEG4)"
                DiscoverCategory.BLENDER_4K -> "mediatype:(movies) AND subject:(blender) AND format:(MPEG4)"
                DiscoverCategory.MOVIES, DiscoverCategory.ALL -> "mediatype:(movies) AND (collection:(feature_films) OR collection:(sci_fi_horror) OR collection:(Film_Noir)) AND format:(MPEG4)"
            }
        }

        val encodedQ = URLEncoder.encode(luceneQuery, "UTF-8")
        val url = "https://archive.org/advancedsearch.php?q=$encodedQ" +
            "&fl[]=identifier&fl[]=title&fl[]=description&fl[]=year&fl[]=downloads&fl[]=subject" +
            "&sort[]=downloads+desc&rows=18&page=${page.coerceAtLeast(1)}&output=json"

        val body = httpGetString(url) ?: return emptyList()
        val root = JSONObject(body)
        val docs = root.optJSONObject("response")?.optJSONArray("docs") ?: return emptyList()

        val results = mutableListOf<DiscoverItem>()
        for (i in 0 until docs.length()) {
            val doc = docs.optJSONObject(i) ?: continue
            val identifier = doc.optString("identifier").trim()
            val rawTitle = doc.optString("title").trim()
            if (identifier.isBlank() || rawTitle.isBlank()) continue

            val year = doc.optString("year").toIntOrNull()
                ?: DiscoverDeduplicatorAndMatcher.extractYear(rawTitle)
            val rawDesc = extractArchiveDescription(doc.opt("description"))
            val subjects = extractStringList(doc.opt("subject"))
            val isAnimeItem = category == DiscoverCategory.ANIME ||
                subjects.any { it.contains("anime", true) || it.contains("manga", true) }
            val isSeriesItem = category == DiscoverCategory.WEB_SERIES ||
                subjects.any { it.contains("television", true) || it.contains("tv series", true) || it.contains("episodes", true) } ||
                rawTitle.contains("episode", true) || rawTitle.contains("season", true)

            val assignedCategory = when {
                isAnimeItem -> DiscoverCategory.ANIME
                isSeriesItem -> DiscoverCategory.WEB_SERIES
                subjects.any { it.contains("sci-fi", true) || it.contains("noir", true) || it.contains("horror", true) } -> DiscoverCategory.SCIFI_NOIR
                subjects.any { it.contains("animation", true) || it.contains("cartoon", true) } -> DiscoverCategory.INDIE_ANIMATION
                else -> DiscoverCategory.MOVIES
            }

            val thumbUrl = "https://archive.org/services/img/$identifier"
            val torrentUrl = "https://archive.org/download/$identifier/${identifier}_archive.torrent"

            val hasUsableNativeMeta = !rawDesc.isNullOrBlank() && rawDesc.length >= 24
            results.add(
                DiscoverItem(
                    id = "ia_$identifier",
                    canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle(rawTitle),
                    title = rawTitle,
                    year = year,
                    category = assignedCategory,
                    isSeries = isSeriesItem,
                    isAnime = isAnimeItem,
                    licenseLabel = "Internet Archive • Open Access",
                    genres = subjects.take(3).ifEmpty { listOf(assignedCategory.label) },
                    synopsis = if (hasUsableNativeMeta) rawDesc else null,
                    posterUrl = thumbUrl,
                    backdropUrl = thumbUrl,
                    screenshots = listOf(thumbUrl),
                    metadataSource = if (hasUsableNativeMeta) MetadataSourceType.NATIVE else MetadataSourceType.NONE,
                    metadataConfidence = if (hasUsableNativeMeta) 0.80f else 0f,
                    archiveIdentifier = identifier,
                    sources = listOf(
                        DiscoverStreamSource(
                            id = "ia_src_$identifier",
                            provider = DiscoverProviderId.INTERNET_ARCHIVE,
                            serverLabel = "Internet Archive • Auto Stream + Torrent",
                            qualityLabel = "HD / MP4",
                            resolutionRank = 720,
                            transport = StreamTransportType.DIRECT_MP4,
                            streamUrl = null, // Resolved cleanly to exact .mp4 file on detail open
                            directDownloadUrl = null,
                            torrentOrMagnetUrl = torrentUrl,
                            healthScore = 88
                        )
                    )
                )
            )
        }
        return results
    }

    private fun fetchCustomPluginItems(
        plugins: List<CustomDiscoverSourcePlugin>,
        category: DiscoverCategory,
        query: String,
        page: Int
    ): List<DiscoverItem> {
        val out = mutableListOf<DiscoverItem>()
        val startOffset = ((page - 1) * 14).coerceAtLeast(0)

        for (plugin in plugins) {
            try {
                val resolvedUrl = buildPluginRequestUrl(plugin.endpointUrl, query)
                val raw = httpGetString(resolvedUrl) ?: continue
                if (raw.trimStart().startsWith("<")) {
                    out.addAll(
                        parseTorznabRssXml(
                            xml = raw,
                            pluginId = plugin.id,
                            pluginName = plugin.name,
                            query = query,
                            startOffset = startOffset,
                            limit = 16
                        )
                    )
                }
            } catch (_: Throwable) {
            }
        }
        return out
    }

    private fun buildPluginRequestUrl(endpointUrl: String, query: String): String {
        val clean = endpointUrl.trim()
        if (query.isBlank()) return clean.replace("{query}", "")
        val encoded = URLEncoder.encode(query, "UTF-8")
        return when {
            clean.contains("{query}") -> clean.replace("{query}", encoded)
            clean.contains("t=search", ignoreCase = true) || clean.contains("api?", ignoreCase = true) -> {
                if (clean.contains("q=", ignoreCase = true)) clean else "$clean&q=$encoded"
            }
            else -> clean
        }
    }

    companion object {
        /**
         * Standards-compliant RSS 2.0 & Torznab XML Torrent Feed Parser.
         * Extracts title, magnet/torrent URLs, file size, seeder/peer counts, resolution tags,
         * and batch/series markers for auto-combining and intelligent quality/health ranking.
         */
        fun parseTorznabRssXml(
            xml: String,
            pluginId: String,
            pluginName: String,
            query: String = "",
            startOffset: Int = 0,
            limit: Int = 20
        ): List<DiscoverItem> {
            val out = mutableListOf<DiscoverItem>()
            val itemRegex = Regex("""<item\b[^>]*>(.*?)</item>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val titleRegex = Regex("""<title[^>]*><!\[CDATA\[(.*?)]]></title>|<title[^>]*>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val linkRegex = Regex("""<link[^>]*>(.*?)</link>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val enclosureRegex = Regex("""<enclosure[^>]*url=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            val enclosureLenRegex = Regex("""<enclosure[^>]*length=["'](\d+)["']""", RegexOption.IGNORE_CASE)
            val magnetRegex = Regex("""(magnet:\?xt=urn:btih:[^\s"'<>]+)""", RegexOption.IGNORE_CASE)
            val infoHashRegex = Regex("""<[a-z0-9_-]*:?infoHash[^>]*>([a-fA-F0-9]{40})</""", RegexOption.IGNORE_CASE)
            val torznabSeedersRegex = Regex("""<torznab:attr[^>]*name=["']seeders["'][^>]*value=["'](\d+)["']""", RegexOption.IGNORE_CASE)
            val genericSeedersRegex = Regex("""<[a-z0-9_-]*:?seeders[^>]*>(\d+)</""", RegexOption.IGNORE_CASE)
            val torznabSizeRegex = Regex("""<torznab:attr[^>]*name=["']size["'][^>]*value=["'](\d+)["']""", RegexOption.IGNORE_CASE)
            val genericSizeRegex = Regex("""<size[^>]*>(\d+)</size>""", RegexOption.IGNORE_CASE)

            val items = itemRegex.findAll(xml).drop(startOffset).take(limit)
            for ((idx, m) in items.withIndex()) {
                val block = m.groupValues[1]
                val tMatch = titleRegex.find(block)
                val rawTitle = (tMatch?.groupValues?.getOrNull(1)?.ifBlank { tMatch.groupValues.getOrNull(2).orEmpty() } ?: "")
                    .replace("&amp;", "&")
                    .trim()
                if (rawTitle.isBlank()) continue
                if (query.isNotBlank() && !rawTitle.contains(query, ignoreCase = true)) continue

                val magnetUrl = magnetRegex.find(block)?.groupValues?.getOrNull(1)?.replace("&amp;", "&")
                    ?: infoHashRegex.find(block)?.groupValues?.getOrNull(1)?.let { hash ->
                        "magnet:?xt=urn:btih:$hash&dn=${URLEncoder.encode(rawTitle, "UTF-8")}"
                    }
                val encUrl = enclosureRegex.find(block)?.groupValues?.getOrNull(1)?.replace("&amp;", "&")
                val linkUrl = linkRegex.find(block)?.groupValues?.getOrNull(1)?.trim()?.replace("&amp;", "&")
                val torrentOrDirect = magnetUrl ?: encUrl ?: linkUrl ?: continue

                val isTorrent = torrentOrDirect.startsWith("magnet:", true) ||
                    torrentOrDirect.endsWith(".torrent", true) ||
                    torrentOrDirect.contains("torrent", true)
                val seeders = torznabSeedersRegex.find(block)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: genericSeedersRegex.find(block)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: 0
                val sizeBytes = torznabSizeRegex.find(block)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    ?: enclosureLenRegex.find(block)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    ?: genericSizeRegex.find(block)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    ?: 0L

                val lower = rawTitle.lowercase(Locale.ROOT)
                val rank = when {
                    lower.contains("2160") || lower.contains("4k") -> 2160
                    lower.contains("1080") -> 1080
                    lower.contains("720") -> 720
                    lower.contains("480") -> 480
                    else -> 720
                }
                val qLabel = when {
                    rank >= 2160 -> "4K"
                    rank >= 1080 -> "1080p"
                    rank >= 720 -> "720p"
                    else -> "SD"
                }
                val seederSuffix = if (seeders > 0) " • ${seeders}S" else ""
                val health = (72 + (seeders.coerceAtMost(280) / 10)).coerceIn(60, 100)
                val isAnime = lower.contains("anime") || lower.contains("sub") || lower.contains("dual audio") || lower.contains("10bit")
                val isSeries = lower.contains("s0") || lower.contains("season") || lower.contains("episode") || lower.contains("batch") || lower.contains("complete")

                out.add(
                    DiscoverItem(
                        id = "torznab_${pluginId}_${startOffset + idx}",
                        canonicalKey = DiscoverDeduplicatorAndMatcher.normalizeTitle(rawTitle),
                        title = rawTitle,
                        year = DiscoverDeduplicatorAndMatcher.extractYear(rawTitle),
                        category = when {
                            isAnime -> DiscoverCategory.ANIME
                            isSeries -> DiscoverCategory.WEB_SERIES
                            else -> DiscoverCategory.MOVIES
                        },
                        isSeries = isSeries,
                        isAnime = isAnime,
                        licenseLabel = "$pluginName • Torznab / RSS",
                        metadataSource = MetadataSourceType.NONE,
                        sources = listOf(
                            DiscoverStreamSource(
                                id = "torznab_src_${pluginId}_${startOffset + idx}",
                                provider = DiscoverProviderId.CUSTOM_TORZNAB_RSS,
                                serverLabel = "$pluginName • $qLabel$seederSuffix",
                                qualityLabel = "$qLabel$seederSuffix",
                                resolutionRank = rank,
                                transport = if (isTorrent) StreamTransportType.MAGNET_PACK else StreamTransportType.DIRECT_MP4,
                                streamUrl = if (!isTorrent) torrentOrDirect else null,
                                directDownloadUrl = if (!isTorrent) torrentOrDirect else null,
                                torrentOrMagnetUrl = if (isTorrent) torrentOrDirect else null,
                                fileSizeBytes = sizeBytes,
                                isBatchPack = lower.contains("batch") || lower.contains("pack") || lower.contains("complete"),
                                healthScore = health
                            )
                        )
                    )
                )
            }
            return out
        }
    }

    // -------------------------------------------------------------------------
    // Native Detail & Multi-Episode / Subtitle / Torrent Resolvers
    // -------------------------------------------------------------------------

    private fun enrichFromInternetArchiveMetadata(item: DiscoverItem, identifier: String): DiscoverItem {
        val body = httpGetString("https://archive.org/metadata/$identifier") ?: return item
        val root = JSONObject(body)
        val files = root.optJSONArray("files") ?: return item

        val videoFiles = mutableListOf<Triple<String, Long, Int>>() // (name, size, resRank)
        val subtitleTracks = mutableListOf<DiscoverSubtitleTrack>()
        val screenshots = item.screenshots.toMutableList()
        var torrentFileName: String? = null

        for (i in 0 until files.length()) {
            val f = files.optJSONObject(i) ?: continue
            val name = f.optString("name").trim()
            if (name.isBlank()) continue
            val lower = name.lowercase(Locale.ROOT)
            val size = f.optString("size").toLongOrNull() ?: f.optLong("size", 0L)

            when {
                lower.endsWith(".torrent") -> {
                    if (torrentFileName == null || lower.endsWith("_archive.torrent")) {
                        torrentFileName = name
                    }
                }
                lower.endsWith(".srt") || lower.endsWith(".vtt") -> {
                    val encodedName = encodeArchivePath(name)
                    val label = name.substringAfterLast('/').substringBeforeLast('.')
                    subtitleTracks.add(
                        DiscoverSubtitleTrack(
                            language = label.takeLast(3),
                            label = label,
                            url = "https://archive.org/download/$identifier/$encodedName"
                        )
                    )
                }
                (lower.endsWith(".jpg") || lower.endsWith(".png")) && !lower.contains("thumb") && screenshots.size < 8 -> {
                    val encodedName = encodeArchivePath(name)
                    screenshots.add("https://archive.org/download/$identifier/$encodedName")
                }
                lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") -> {
                    // Skip tiny preview thumbnails (< 1MB) if larger videos exist
                    val rank = inferResolutionRank(name, f.optString("height").toIntOrNull())
                    videoFiles.add(Triple(name, size, rank))
                }
            }
        }

        val torrentUrl = torrentFileName?.let {
            "https://archive.org/download/$identifier/${encodeArchivePath(it)}"
        } ?: "https://archive.org/download/$identifier/${identifier}_archive.torrent"

        // Filter out tiny preview clips if real feature files exist
        val substantiveVideos = videoFiles.filter { it.second == 0L || it.second > 2_000_000L }
            .ifEmpty { videoFiles }
            .sortedWith(compareByDescending<Triple<String, Long, Int>> { it.third }.thenByDescending { it.second })

        val newSources = item.sources.filterNot { it.provider == DiscoverProviderId.INTERNET_ARCHIVE && it.streamUrl == null }
            .toMutableList()

        substantiveVideos.take(4).forEachIndexed { idx, (fileName, fileSize, rank) ->
            val streamUrl = "https://archive.org/download/$identifier/${encodeArchivePath(fileName)}"
            val qualityTag = when {
                rank >= 2160 -> "4K Master"
                rank >= 1080 -> "1080p HD"
                rank >= 720 -> "720p HD"
                rank >= 480 -> "480p SD"
                else -> "MP4 Stream"
            }
            newSources.add(
                DiscoverStreamSource(
                    id = "ia_file_${identifier}_$idx",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Internet Archive • ${fileName.substringAfterLast('/').take(28)}",
                    qualityLabel = qualityTag,
                    resolutionRank = rank,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = streamUrl,
                    directDownloadUrl = streamUrl,
                    torrentOrMagnetUrl = torrentUrl,
                    fileSizeBytes = fileSize,
                    healthScore = 92 - idx * 4,
                    isBatchPack = substantiveVideos.size > 1,
                    subtitles = subtitleTracks
                )
            )
        }

        // If archive item contains multiple distinct video files (series/episodes/pack), build Season 1 episodes
        val updatedSeasons = if (item.seasons.isEmpty() && substantiveVideos.size >= 2) {
            val distinctMp4s = substantiveVideos
                .filter { it.first.endsWith(".mp4", true) || it.first.endsWith(".mkv", true) }
                .distinctBy { it.first.substringBeforeLast('.').lowercase(Locale.ROOT) }
                .sortedBy { it.first.lowercase(Locale.ROOT) }
                .take(24)

            if (distinctMp4s.size >= 2) {
                val episodes = distinctMp4s.mapIndexed { idx, (fname, _, _) ->
                    val epUrl = "https://archive.org/download/$identifier/${encodeArchivePath(fname)}"
                    DiscoverEpisode(
                        episodeNumber = idx + 1,
                        seasonNumber = 1,
                        title = fname.substringAfterLast('/').substringBeforeLast('.').replace('_', ' '),
                        thumbnailUrl = item.posterUrl,
                        streamUrl = epUrl,
                        directDownloadUrl = epUrl,
                        torrentOrMagnetUrl = torrentUrl,
                        subtitles = subtitleTracks
                    )
                }
                listOf(
                    DiscoverSeason(
                        seasonNumber = 1,
                        title = "Collection / Episodes (${episodes.size} files)",
                        episodes = episodes,
                        seasonPackTorrentUrl = torrentUrl
                    )
                )
            } else {
                item.seasons
            }
        } else {
            item.seasons
        }

        val metaObj = root.optJSONObject("metadata")
        val fullDesc = item.synopsis ?: extractArchiveDescription(metaObj?.opt("description"))

        return item.copy(
            isSeries = item.isSeries || updatedSeasons.isNotEmpty(),
            synopsis = fullDesc,
            screenshots = screenshots.distinct().take(10),
            sources = newSources,
            seasons = updatedSeasons
        )
    }

    // -------------------------------------------------------------------------
    // Confidence-Gated External Metadata Providers (Jikan v4, TVMaze, TMDB)
    // -------------------------------------------------------------------------

    private fun enrichFromJikan(item: DiscoverItem): DiscoverItem {
        val cleanQuery = DiscoverDeduplicatorAndMatcher.normalizeTitle(item.title)
        if (cleanQuery.length < 2) return item
        val url = "https://api.jikan.moe/v4/anime?q=${URLEncoder.encode(cleanQuery, "UTF-8")}&limit=4&sfw=true"
        val body = httpGetString(url) ?: return item
        val arr = JSONObject(body).optJSONArray("data") ?: return item

        var bestMatch: JSONObject? = null
        var bestConfidence = 0f

        for (i in 0 until arr.length()) {
            val cand = arr.optJSONObject(i) ?: continue
            val titles = listOfNotNull(
                cand.optString("title").takeIf { it.isNotBlank() },
                cand.optString("title_english").takeIf { it.isNotBlank() }
            )
            val candYear = cand.optInt("year", 0).takeIf { it > 1900 }
                ?: cand.optJSONObject("aired")?.optString("from")?.take(4)?.toIntOrNull()

            val conf = titles.maxOfOrNull { t ->
                DiscoverDeduplicatorAndMatcher.computeMatchConfidence(item.title, item.year, t, candYear)
            } ?: 0f

            if (conf > bestConfidence) {
                bestConfidence = conf
                bestMatch = cand
            }
        }

        if (bestMatch == null || bestConfidence < DiscoverDeduplicatorAndMatcher.MIN_METADATA_CONFIDENCE) {
            return if (item.metadataSource == MetadataSourceType.NONE) {
                item.copy(posterUrl = null, backdropUrl = null, synopsis = null, metadataSource = MetadataSourceType.NONE, metadataConfidence = bestConfidence)
            } else item
        }

        val poster = bestMatch.optJSONObject("images")?.optJSONObject("jpg")?.optString("large_image_url")
            ?.takeIf { it.startsWith("http") }
        val synopsis = bestMatch.optString("synopsis").trim().takeIf { it.isNotBlank() }
        val score = bestMatch.optDouble("score", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }?.toFloat()
        val genres = mutableListOf<String>()
        val gArr = bestMatch.optJSONArray("genres")
        if (gArr != null) {
            for (i in 0 until gArr.length()) {
                gArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let { genres.add(it) }
            }
        }

        val screenshots = item.screenshots.toMutableList()
        val malId = bestMatch.optInt("mal_id", 0)
        if (malId > 0) {
            // Optional secondary pictures fetch
            httpGetString("https://api.jikan.moe/v4/anime/$malId/pictures")?.let { picBody ->
                val pArr = JSONObject(picBody).optJSONArray("data")
                if (pArr != null) {
                    for (i in 0 until minOf(pArr.length(), 6)) {
                        pArr.optJSONObject(i)?.optJSONObject("jpg")?.optString("large_image_url")
                            ?.takeIf { it.startsWith("http") }
                            ?.let { screenshots.add(it) }
                    }
                }
            }
        }

        return item.copy(
            synopsis = synopsis ?: item.synopsis,
            posterUrl = poster ?: item.posterUrl,
            backdropUrl = poster ?: item.backdropUrl,
            rating = score ?: item.rating,
            genres = genres.ifEmpty { item.genres },
            screenshots = screenshots.distinct().take(10),
            metadataSource = MetadataSourceType.JIKAN_MAL,
            metadataConfidence = bestConfidence
        )
    }

    private fun enrichFromTvMaze(item: DiscoverItem): DiscoverItem {
        val cleanQuery = DiscoverDeduplicatorAndMatcher.normalizeTitle(item.title)
        if (cleanQuery.length < 2) return item
        val url = "https://api.tvmaze.com/search/shows?q=${URLEncoder.encode(cleanQuery, "UTF-8")}"
        val body = httpGetString(url) ?: return item
        val arr = JSONArray(body)

        var bestShow: JSONObject? = null
        var bestConfidence = 0f

        for (i in 0 until minOf(arr.length(), 5)) {
            val show = arr.optJSONObject(i)?.optJSONObject("show") ?: continue
            val name = show.optString("name").trim()
            val premieredYear = show.optString("premiered").take(4).toIntOrNull()
            val conf = DiscoverDeduplicatorAndMatcher.computeMatchConfidence(item.title, item.year, name, premieredYear)
            if (conf > bestConfidence) {
                bestConfidence = conf
                bestShow = show
            }
        }

        if (bestShow == null || bestConfidence < DiscoverDeduplicatorAndMatcher.MIN_METADATA_CONFIDENCE) {
            return if (item.metadataSource == MetadataSourceType.NONE) {
                item.copy(posterUrl = null, backdropUrl = null, synopsis = null, metadataSource = MetadataSourceType.NONE, metadataConfidence = bestConfidence)
            } else item
        }

        val poster = bestShow.optJSONObject("image")?.optString("original")
            ?.ifBlank { bestShow.optJSONObject("image")?.optString("medium").orEmpty() }
            ?.takeIf { it.startsWith("http") }
        val summary = stripHtml(bestShow.optString("summary")).takeIf { it.isNotBlank() }
        val rating = bestShow.optJSONObject("rating")?.optDouble("average", Double.NaN)
            ?.takeIf { !it.isNaN() && it > 0.0 }?.toFloat()
        val genres = extractStringList(bestShow.opt("genres"))
        val showId = bestShow.optInt("id", 0)

        var enrichedSeasons = item.seasons
        val screenshots = item.screenshots.toMutableList()
        if (showId > 0) {
            httpGetString("https://api.tvmaze.com/shows/$showId/episodes")?.let { epBody ->
                val epArr = JSONArray(epBody)
                val bySeason = linkedMapOf<Int, MutableList<DiscoverEpisode>>()
                for (i in 0 until minOf(epArr.length(), 40)) {
                    val ep = epArr.optJSONObject(i) ?: continue
                    val sNum = ep.optInt("season", 1)
                    val eNum = ep.optInt("number", i + 1)
                    val epThumb = ep.optJSONObject("image")?.optString("original")
                        ?.ifBlank { ep.optJSONObject("image")?.optString("medium").orEmpty() }
                        ?.takeIf { it.startsWith("http") }
                    if (epThumb != null && screenshots.size < 8) screenshots.add(epThumb)

                    // Match existing stream URL if available from native source
                    val existingEp = item.seasons
                        .firstOrNull { it.seasonNumber == sNum }
                        ?.episodes
                        ?.firstOrNull { it.episodeNumber == eNum }

                    bySeason.getOrPut(sNum) { mutableListOf() }.add(
                        DiscoverEpisode(
                            episodeNumber = eNum,
                            seasonNumber = sNum,
                            title = ep.optString("name", "Episode $eNum"),
                            synopsis = stripHtml(ep.optString("summary")).takeIf { it.isNotBlank() },
                            durationLabel = ep.optInt("runtime", 0).takeIf { it > 0 }?.let { "${it}m" } ?: "",
                            thumbnailUrl = epThumb ?: existingEp?.thumbnailUrl,
                            streamUrl = existingEp?.streamUrl,
                            directDownloadUrl = existingEp?.directDownloadUrl,
                            torrentOrMagnetUrl = existingEp?.torrentOrMagnetUrl ?: item.bestSource?.torrentOrMagnetUrl,
                            subtitles = existingEp?.subtitles ?: emptyList()
                        )
                    )
                }
                if (bySeason.isNotEmpty() && item.seasons.isEmpty()) {
                    enrichedSeasons = bySeason.map { (sNum, eps) ->
                        DiscoverSeason(
                            seasonNumber = sNum,
                            title = "Season $sNum",
                            episodes = eps,
                            seasonPackTorrentUrl = item.bestSource?.torrentOrMagnetUrl
                        )
                    }
                }
            }
        }

        return item.copy(
            synopsis = summary ?: item.synopsis,
            posterUrl = poster ?: item.posterUrl,
            backdropUrl = poster ?: item.backdropUrl,
            rating = rating ?: item.rating,
            genres = genres.ifEmpty { item.genres },
            screenshots = screenshots.distinct().take(10),
            seasons = enrichedSeasons,
            metadataSource = MetadataSourceType.TVMAZE,
            metadataConfidence = bestConfidence
        )
    }

    private fun enrichFromTmdb(item: DiscoverItem): DiscoverItem {
        val apiKey = getConfiguredTmdbApiKey() ?: return item
        val cleanQuery = DiscoverDeduplicatorAndMatcher.normalizeTitle(item.title)
        if (cleanQuery.length < 2) return item

        val isBearerToken = apiKey.length > 50 || apiKey.contains(".")
        val searchUrl = if (isBearerToken) {
            "https://api.themoviedb.org/3/search/multi?query=${URLEncoder.encode(cleanQuery, "UTF-8")}&include_adult=false"
        } else {
            "https://api.themoviedb.org/3/search/multi?api_key=${URLEncoder.encode(apiKey, "UTF-8")}" +
                "&query=${URLEncoder.encode(cleanQuery, "UTF-8")}&include_adult=false"
        }
        val body = httpGetTmdb(searchUrl, apiKey, isBearerToken) ?: return item
        val results = JSONObject(body).optJSONArray("results") ?: return item

        var bestCandidate: JSONObject? = null
        var bestConfidence = 0f

        for (i in 0 until minOf(results.length(), 6)) {
            val cand = results.optJSONObject(i) ?: continue
            val mediaType = cand.optString("media_type")
            if (mediaType != "movie" && mediaType != "tv") continue
            val candTitle = cand.optString("title").ifBlank { cand.optString("name") }.trim()
            val candYear = cand.optString("release_date").ifBlank { cand.optString("first_air_date") }
                .take(4).toIntOrNull()
            val conf = DiscoverDeduplicatorAndMatcher.computeMatchConfidence(item.title, item.year, candTitle, candYear)
            if (conf > bestConfidence) {
                bestConfidence = conf
                bestCandidate = cand
            }
        }

        if (bestCandidate == null || bestConfidence < DiscoverDeduplicatorAndMatcher.MIN_METADATA_CONFIDENCE) {
            return if (item.metadataSource == MetadataSourceType.NONE) {
                item.copy(posterUrl = null, backdropUrl = null, synopsis = null, metadataSource = MetadataSourceType.NONE, metadataConfidence = bestConfidence)
            } else item
        }

        val mediaType = bestCandidate.optString("media_type", "movie")
        val tmdbId = bestCandidate.optInt("id", 0)
        val posterPath = bestCandidate.optString("poster_path").takeIf { it.startsWith("/") }
        val backdropPath = bestCandidate.optString("backdrop_path").takeIf { it.startsWith("/") }
        val overview = bestCandidate.optString("overview").trim().takeIf { it.isNotBlank() }
        val rating = bestCandidate.optDouble("vote_average", Double.NaN)
            .takeIf { !it.isNaN() && it > 0.0 }?.toFloat()

        val tmdbPoster = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" }
        val tmdbBackdrop = backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" }
        val extraShots = mutableListOf<String>()
        val extraGenres = mutableListOf<String>()
        val relatedTitles = item.relatedFranchiseTitles.toMutableList()

        // Fetch TMDB detail + backdrops/stills + recommendations/collection when ID is present
        if (tmdbId > 0) {
            val detailPath = if (mediaType == "tv") "tv/$tmdbId" else "movie/$tmdbId"
            val detailUrl = if (isBearerToken) {
                "https://api.themoviedb.org/3/$detailPath?append_to_response=images,recommendations"
            } else {
                "https://api.themoviedb.org/3/$detailPath?api_key=${URLEncoder.encode(apiKey, "UTF-8")}&append_to_response=images,recommendations"
            }
            httpGetTmdb(detailUrl, apiKey, isBearerToken)?.let { detailBody ->
                try {
                    val dJson = JSONObject(detailBody)
                    dJson.optJSONArray("genres")?.let { gArr ->
                        for (i in 0 until gArr.length()) {
                            gArr.optJSONObject(i)?.optString("name")?.takeIf { it.isNotBlank() }?.let { extraGenres.add(it) }
                        }
                    }
                    dJson.optJSONObject("images")?.optJSONArray("backdrops")?.let { bArr ->
                        for (i in 0 until minOf(bArr.length(), 6)) {
                            bArr.optJSONObject(i)?.optString("file_path")?.takeIf { it.startsWith("/") }?.let { path ->
                                extraShots.add("https://image.tmdb.org/t/p/w780$path")
                            }
                        }
                    }
                    dJson.optJSONObject("belongs_to_collection")?.optString("name")?.takeIf { it.isNotBlank() }?.let { colName ->
                        if (!relatedTitles.contains(colName)) relatedTitles.add(0, colName)
                    }
                    dJson.optJSONObject("recommendations")?.optJSONArray("results")?.let { rArr ->
                        for (i in 0 until minOf(rArr.length(), 6)) {
                            val rObj = rArr.optJSONObject(i) ?: continue
                            val rTitle = rObj.optString("title").ifBlank { rObj.optString("name") }.trim()
                            if (rTitle.isNotBlank() && !relatedTitles.contains(rTitle)) {
                                relatedTitles.add(rTitle)
                            }
                        }
                    }
                } catch (_: Throwable) {
                }
            }
        }

        val updatedShots = (listOfNotNull(tmdbBackdrop) + extraShots + listOfNotNull(tmdbPoster) + item.screenshots).distinct().take(10)

        return item.copy(
            synopsis = overview ?: item.synopsis,
            posterUrl = tmdbPoster ?: item.posterUrl,
            backdropUrl = tmdbBackdrop ?: tmdbPoster ?: item.backdropUrl,
            rating = rating ?: item.rating,
            genres = extraGenres.ifEmpty { item.genres },
            screenshots = updatedShots,
            relatedFranchiseTitles = relatedTitles.distinct().take(8),
            metadataSource = MetadataSourceType.TMDB,
            metadataConfidence = bestConfidence
        )
    }

    private fun httpGetTmdb(url: String, apiKey: String, isBearerToken: Boolean): String? {
        return try {
            val reqBuilder = Request.Builder()
                .url(url)
                .header("User-Agent", "AeroPlayer/1.4.8 (OpenMediaDiscover)")
                .header("Accept", "application/json")
            if (isBearerToken) {
                reqBuilder.header("Authorization", "Bearer $apiKey")
            }
            client.newCall(reqBuilder.get().build()).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        } catch (_: Throwable) {
            null
        }
    }

    // -------------------------------------------------------------------------
    // HTTP & Parsing Helpers
    // -------------------------------------------------------------------------

    private fun httpGetString(url: String): String? {
        return try {
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "AeroPlayer/1.4.8 (OpenMediaDiscover)")
                .header("Accept", "application/json")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return null
                resp.body?.string()
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun extractArchiveDescription(raw: Any?): String? {
        val text = when (raw) {
            is String -> raw
            is JSONArray -> (0 until raw.length()).joinToString("\n") { raw.optString(it) }
            else -> ""
        }
        return stripHtml(text).trim().takeIf { it.isNotBlank() }
    }

    private fun extractStringList(raw: Any?): List<String> {
        return when (raw) {
            is String -> raw.split(',', ';').map { it.trim() }.filter { it.isNotBlank() }
            is JSONArray -> (0 until raw.length()).mapNotNull { raw.optString(it).trim().takeIf { s -> s.isNotBlank() } }
            else -> emptyList()
        }
    }

    private fun stripHtml(html: String): String {
        return html.replace(Regex("<[^>]*>"), " ")
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&nbsp;", " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun encodeArchivePath(fileName: String): String {
        return fileName.split('/').joinToString("/") { segment ->
            URLEncoder.encode(segment, "UTF-8").replace("+", "%20")
        }
    }

    private fun inferResolutionRank(fileName: String, height: Int?): Int {
        if (height != null && height > 0) {
            return when {
                height >= 2000 -> 2160
                height >= 1000 -> 1080
                height >= 700 -> 720
                height >= 450 -> 480
                else -> 360
            }
        }
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.contains("2160") || lower.contains("4k") || lower.contains("2048") -> 2160
            lower.contains("1080") -> 1080
            lower.contains("720") -> 720
            lower.contains("480") || lower.contains("512kb") -> 480
            else -> 720
        }
    }

    private fun formatDurationSec(seconds: Int): String {
        if (seconds <= 0) return ""
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        val s = seconds % 60
        return if (h > 0) "${h}h ${m}m" else if (m > 0) "${m}m ${s}s" else "${s}s"
    }
}
