package com.emptysol.aeroplayer.data.sources

import android.content.Context
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverProviderId
import com.emptysol.aeroplayer.discover.DiscoverStreamSource
import com.emptysol.aeroplayer.discover.MetadataSourceType
import com.emptysol.aeroplayer.discover.StreamTransportType
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.resolver.SeanimeAnimeFilenameParser
import com.emptysol.aeroplayer.resolver.seanime.SeanimeAutoSelectEngine
import okhttp3.OkHttpClient
import okhttp3.Request
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class IndexerTorrentRelease(
    val sourceId: String,
    val sourceName: String,
    val title: String,
    val infoHash: String = "",
    val torrentUrl: String = "",
    val magnetUrl: String = "",
    val viewUrl: String = "",
    val categoryLabel: String = "",
    val sizeBytes: Long = 0L,
    val formattedSize: String = "",
    val seeders: Int = 0,
    val leechers: Int = 0,
    val downloads: Int = 0,
    val pubDate: String = "",
    val trusted: Boolean = false,
    val isRemake: Boolean = false
)

data class IndexerQueryResult(
    val releases: List<IndexerTorrentRelease>,
    val isBlockedOrChallenge: Boolean = false,
    val diagnosticMessage: String? = null
)

/**
 * Structured RSS 2.0 XML parser & [DiscoverySource] adapter for `https://nyaa.si`.
 * Uses Nyaa's public XML feed (`?page=rss`) returning `<nyaa:infoHash>`, seeders, leechers, and `.torrent`.
 */
class NyaaRssDiscoverySource(
    private val httpClient: OkHttpClient = defaultIndexerClient()
) : DiscoverySource {

    override val sourceId: String = "nyaa_si"
    override val displayName: String = "Nyaa.si RSS"
    override val category: SourceCategory = SourceCategory.OPEN_LICENSED_TORRENT_FEED

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val startMs = System.currentTimeMillis()
        val catCode = when (filters.mediaType) {
            MediaType.ANIME -> "1_2"
            MediaType.MOVIE, MediaType.TV_SERIES -> "4_1"
            else -> "0_0"
        }
        val res = fetchReleases(query = query, categoryId = catCode, page = filters.page)
        val items = res.releases.map { rel -> rel.toSourceItem(sourceId, displayName, filters.mediaType ?: MediaType.ANIME) }
        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = items,
            totalFound = items.size,
            page = filters.page,
            hasMore = items.size >= 30,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            errorMessage = res.diagnosticMessage
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? = null

    override suspend fun healthCheck(): SourceHealth {
        val t0 = System.currentTimeMillis()
        val res = fetchReleases(query = "", categoryId = "1_2")
        return SourceHealth(
            sourceId = sourceId,
            displayName = displayName,
            isHealthy = res.releases.isNotEmpty() && !res.isBlockedOrChallenge,
            latencyMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L),
            statusMessage = res.diagnosticMessage ?: "Online (${res.releases.size} RSS entries)"
        )
    }

    fun fetchReleases(
        query: String,
        categoryId: String = "1_2",
        filterMode: String = "0",
        page: Int = 1
    ): IndexerQueryResult {
        val encodedQ = URLEncoder.encode(query.trim(), "UTF-8")
        val url = "https://nyaa.si/?page=rss&q=$encodedQ&c=$categoryId&f=$filterMode&p=${page.coerceAtLeast(1)}"
        val valid = SourceUrlValidator.validateRemoteSourceUrl(url, setOf("nyaa.si", "www.nyaa.si"))
        if (!valid.isValid || valid.normalizedUrl == null) {
            return IndexerQueryResult(emptyList(), diagnosticMessage = valid.reason)
        }
        return runCatching {
            val req = Request.Builder()
                .url(valid.normalizedUrl)
                .header("User-Agent", "AeroPlayer-Android/1.5")
                .header("Accept", "application/rss+xml, application/xml, text/xml")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (resp.code == 403 || resp.code == 429 || resp.code == 503) {
                    return IndexerQueryResult(emptyList(), isBlockedOrChallenge = true, diagnosticMessage = "Nyaa HTTP ${resp.code}")
                }
                if (!resp.isSuccessful) {
                    return IndexerQueryResult(emptyList(), diagnosticMessage = "Nyaa HTTP ${resp.code}")
                }
                val xml = resp.body?.string().orEmpty()
                IndexerQueryResult(parseNyaaRssXml(xml))
            }
        }.getOrElse { err ->
            IndexerQueryResult(emptyList(), diagnosticMessage = err.message ?: "Nyaa request failed")
        }
    }

    companion object {
        private val DEFAULT_TRACKERS = listOf(
            "http://nyaa.tracker.wf:7777/announce",
            "udp://open.stealth.si:80/announce",
            "udp://tracker.opentrackr.org:1337/announce"
        )

        fun buildMagnetFromHash(infoHash: String, title: String): String {
            val clean = CatalogueDeduplicator.normalizeInfoHash(infoHash) ?: return ""
            val dn = URLEncoder.encode(title.trim(), "UTF-8")
            val trs = DEFAULT_TRACKERS.joinToString("") { "&tr=${URLEncoder.encode(it, "UTF-8")}" }
            return "magnet:?xt=urn:btih:$clean&dn=$dn$trs"
        }

        fun parseNyaaRssXml(xml: String): List<IndexerTorrentRelease> {
            if (xml.isBlank()) return emptyList()
            val factory = XmlPullParserFactory.newInstance().apply { isNamespaceAware = false }
            val parser = factory.newPullParser()
            parser.setInput(StringReader(xml))

            val out = mutableListOf<IndexerTorrentRelease>()
            var inItem = false
            var currentTag = ""
            var title = ""
            var link = ""
            var guid = ""
            var pubDate = ""
            var infoHash = ""
            var sizeStr = ""
            var seeders = 0
            var leechers = 0
            var downloads = 0
            var category = ""
            var trusted = false
            var remake = false

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        currentTag = parser.name.orEmpty().lowercase(Locale.ROOT)
                        if (currentTag == "item") {
                            inItem = true
                            title = ""; link = ""; guid = ""; pubDate = ""; infoHash = ""
                            sizeStr = ""; seeders = 0; leechers = 0; downloads = 0; category = ""
                            trusted = false; remake = false
                        }
                    }
                    XmlPullParser.TEXT -> if (inItem) {
                        val txt = parser.text.orEmpty().trim()
                        if (txt.isNotEmpty()) {
                            when (currentTag) {
                                "title" -> title += txt
                                "link" -> if (link.isBlank()) link = txt
                                "guid" -> guid = txt
                                "pubdate" -> pubDate = txt
                                "nyaa:infohash", "infohash" -> infoHash = txt
                                "nyaa:size", "size" -> sizeStr = txt
                                "nyaa:seeders", "seeders" -> seeders = txt.toIntOrNull() ?: 0
                                "nyaa:leechers", "leechers" -> leechers = txt.toIntOrNull() ?: 0
                                "nyaa:downloads", "downloads" -> downloads = txt.toIntOrNull() ?: 0
                                "nyaa:category", "category" -> category = txt
                                "nyaa:trusted", "trusted" -> trusted = txt.equals("yes", true) || txt.equals("true", true)
                                "nyaa:remake", "remake" -> remake = txt.equals("yes", true) || txt.equals("true", true)
                            }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        val endName = parser.name.orEmpty().lowercase(Locale.ROOT)
                        if (inItem && endName == "item") {
                            inItem = false
                            val normHash = CatalogueDeduplicator.normalizeInfoHash(infoHash) ?: ""
                            if (title.isNotBlank() && (normHash.isNotBlank() || link.isNotBlank())) {
                                val magnet = if (normHash.isNotBlank()) buildMagnetFromHash(normHash, title) else ""
                                out += IndexerTorrentRelease(
                                    sourceId = "nyaa_si",
                                    sourceName = "Nyaa.si",
                                    title = title.trim(),
                                    infoHash = normHash,
                                    torrentUrl = link.trim(),
                                    magnetUrl = magnet,
                                    viewUrl = guid.trim(),
                                    categoryLabel = category.trim(),
                                    sizeBytes = SeanimeAutoSelectEngine.parseHumanByteSize(sizeStr) ?: 0L,
                                    formattedSize = sizeStr.trim(),
                                    seeders = seeders,
                                    leechers = leechers,
                                    downloads = downloads,
                                    pubDate = pubDate,
                                    trusted = trusted,
                                    isRemake = remake
                                )
                            }
                        }
                        currentTag = ""
                    }
                }
                eventType = parser.next()
            }
            return out
        }
    }
}

/**
 * Policy-compliant Ext.to HTML/Torznab search & parser with configurable mirror URL.
 * Never bypasses anti-bot/Cloudflare/ISP gates; surfaces challenge diagnostics cleanly.
 */
class ExtToDiscoverySource(
    private val context: Context? = null,
    private val httpClient: OkHttpClient = defaultIndexerClient()
) : DiscoverySource {

    override val sourceId: String = "ext_to"
    override val displayName: String = "Ext.to Index"
    override val category: SourceCategory = SourceCategory.OPEN_LICENSED_TORRENT_FEED

    override suspend fun search(query: String, filters: SearchFilters): SourceResult {
        val startMs = System.currentTimeMillis()
        val res = fetchReleases(query = query)
        val items = res.releases.map { rel -> rel.toSourceItem(sourceId, displayName, filters.mediaType ?: MediaType.MOVIE) }
        return SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = items,
            totalFound = items.size,
            page = filters.page,
            hasMore = false,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
            errorMessage = res.diagnosticMessage
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? = null

    override suspend fun healthCheck(): SourceHealth {
        val t0 = System.currentTimeMillis()
        val res = fetchReleases(query = "blender")
        return SourceHealth(
            sourceId = sourceId,
            displayName = displayName,
            isHealthy = !res.isBlockedOrChallenge && res.diagnosticMessage == null,
            latencyMs = (System.currentTimeMillis() - t0).coerceAtLeast(1L),
            statusMessage = res.diagnosticMessage ?: "Reachable (${res.releases.size} results)"
        )
    }

    fun fetchReleases(query: String, mirrorBaseOverride: String? = null): IndexerQueryResult {
        val rawBase = (mirrorBaseOverride ?: context?.let { loadCustomBaseUrl(it) }).orEmpty().ifBlank { "https://ext.to" }
        val validatedBase = SourceUrlValidator.validateSelfHostedServerUrl(rawBase)
        val base = validatedBase.normalizedUrl ?: return IndexerQueryResult(emptyList(), diagnosticMessage = validatedBase.reason)

        val encQ = URLEncoder.encode(query.trim(), "UTF-8")
        val targetUrl = if (base.contains("api") || base.contains("torznab", true)) {
            val sep = if ('?' in base) '&' else '?'
            "$base${sep}t=search&q=$encQ"
        } else {
            "$base/browse/?q=$encQ"
        }

        return runCatching {
            val req = Request.Builder()
                .url(targetUrl)
                .header("User-Agent", "AeroPlayer-Android/1.5")
                .header("Accept", "text/html,application/rss+xml,application/xml;q=0.9,*/*;q=0.8")
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (resp.code == 403 || resp.code == 503 || looksLikeAntiBotChallenge(body)) {
                    return IndexerQueryResult(
                        releases = emptyList(),
                        isBlockedOrChallenge = true,
                        diagnosticMessage = "Blocked by anti-bot challenge or firewall (HTTP ${resp.code}). Configure a Prowlarr/Torznab mirror."
                    )
                }
                if (!resp.isSuccessful) {
                    return IndexerQueryResult(emptyList(), diagnosticMessage = "Ext.to HTTP ${resp.code}")
                }
                val parsed = if (body.contains("<rss", true) || body.contains("<feed", true)) {
                    NyaaRssDiscoverySource.parseNyaaRssXml(body).map { it.copy(sourceId = "ext_to", sourceName = "Ext.to") }
                } else {
                    parseExtToHtmlTable(body, base)
                }
                IndexerQueryResult(parsed)
            }
        }.getOrElse { err ->
            IndexerQueryResult(
                releases = emptyList(),
                isBlockedOrChallenge = true,
                diagnosticMessage = "Ext.to unreachable (${err.message ?: "timeout"}). Set a mirror or Torznab URL in Sources."
            )
        }
    }

    companion object {
        private const val PREFS_NAME = "aero_indexer_prefs"
        private const val KEY_EXT_MIRROR = "ext_to_mirror_url"

        private val ROW_REGEX = Regex("""<tr[^>]*>(.*?)</tr>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val MAGNET_REGEX = Regex("""href=["'](magnet:\?xt=urn:btih:[^"']+)["']""", RegexOption.IGNORE_CASE)
        private val TORRENT_HREF_REGEX = Regex("""href=["']([^"']+\.torrent[^"']*)["']""", RegexOption.IGNORE_CASE)
        private val TITLE_ANCHOR_REGEX = Regex("""<a[^>]+href=["']/(?:torrent|view|detail)[^"']*["'][^>]*>(.*?)</a>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
        private val SIZE_TEXT_REGEX = Regex("""(\d+(?:\.\d+)?\s*(?:GiB|MiB|KiB|GB|MB|TB))""", RegexOption.IGNORE_CASE)
        private val SEED_CELL_REGEX = Regex("""class=["'][^"']*(?:seed|sy)[^"']*["'][^>]*>\s*(\d+)""", RegexOption.IGNORE_CASE)
        private val LEECH_CELL_REGEX = Regex("""class=["'][^"']*(?:leech|ly)[^"']*["'][^>]*>\s*(\d+)""", RegexOption.IGNORE_CASE)

        fun saveCustomBaseUrl(context: Context, url: String) {
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit().putString(KEY_EXT_MIRROR, url.trim()).apply()
        }

        fun loadCustomBaseUrl(context: Context): String =
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(KEY_EXT_MIRROR, "").orEmpty()

        fun looksLikeAntiBotChallenge(body: String): Boolean {
            val lower = body.lowercase(Locale.ROOT)
            return lower.contains("cf-browser-verification") ||
                lower.contains("challenge-platform") ||
                lower.contains("just a moment...") ||
                lower.contains("hcaptcha") ||
                lower.contains("turnstile")
        }

        fun parseExtToHtmlTable(html: String, baseUrl: String = "https://ext.to"): List<IndexerTorrentRelease> {
            val out = mutableListOf<IndexerTorrentRelease>()
            val cleanBase = baseUrl.trimEnd('/')
            for (rowMatch in ROW_REGEX.findAll(html)) {
                val rowHtml = rowMatch.groupValues[1]
                val magnet = MAGNET_REGEX.find(rowHtml)?.groupValues?.getOrNull(1)?.replace("&amp;", "&").orEmpty()
                val torrentRel = TORRENT_HREF_REGEX.find(rowHtml)?.groupValues?.getOrNull(1).orEmpty()
                val torrentUrl = when {
                    torrentRel.startsWith("http", true) -> torrentRel
                    torrentRel.startsWith("/") -> "$cleanBase$torrentRel"
                    else -> torrentRel
                }
                val hash = CatalogueDeduplicator.normalizeInfoHash(magnet)
                    ?: CatalogueDeduplicator.normalizeInfoHash(torrentUrl)
                    ?: ""
                if (magnet.isBlank() && torrentUrl.isBlank()) continue

                val rawTitle = TITLE_ANCHOR_REGEX.find(rowHtml)?.groupValues?.getOrNull(1)
                    ?.replace(Regex("<[^>]+>"), " ")
                    ?.replace(Regex("\\s+"), " ")
                    ?.trim()
                    .orEmpty()
                if (rawTitle.isBlank()) continue

                val sizeText = SIZE_TEXT_REGEX.find(rowHtml)?.groupValues?.getOrNull(1).orEmpty()
                val seeders = SEED_CELL_REGEX.find(rowHtml)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
                val leechers = LEECH_CELL_REGEX.find(rowHtml)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0

                out += IndexerTorrentRelease(
                    sourceId = "ext_to",
                    sourceName = "Ext.to",
                    title = rawTitle,
                    infoHash = hash,
                    torrentUrl = torrentUrl,
                    magnetUrl = magnet,
                    sizeBytes = SeanimeAutoSelectEngine.parseHumanByteSize(sizeText) ?: 0L,
                    formattedSize = sizeText,
                    seeders = seeders,
                    leechers = leechers
                )
            }
            return out
        }
    }
}

private fun defaultIndexerClient(): OkHttpClient = OkHttpClient.Builder()
    .connectTimeout(8, TimeUnit.SECONDS)
    .readTimeout(10, TimeUnit.SECONDS)
    .followRedirects(true)
    .build()

fun IndexerTorrentRelease.toSourceItem(
    sourceId: String,
    sourceName: String,
    fallbackMediaType: MediaType
): SourceItem {
    val parsed = SeanimeAnimeFilenameParser.parse(title)
    val guessedType = when {
        categoryLabel.contains("anime", true) || sourceId == "nyaa_si" -> MediaType.ANIME
        parsed.episodeNumber > 0 && title.contains(Regex("""S\d{1,2}E\d{1,2}""", RegexOption.IGNORE_CASE)) -> MediaType.TV_SERIES
        else -> fallbackMediaType
    }
    val preferredUrl = magnetUrl.ifBlank { torrentUrl }
    return SourceItem(
        itemId = infoHash.ifBlank { title.hashCode().toString() },
        sourceId = sourceId,
        sourceDisplayName = sourceName,
        title = parsed.animeTitle.ifBlank { title },
        rawReleaseFilename = title,
        mediaType = guessedType,
        overview = "${formattedSize.ifBlank { "Unknown size" }} • ${seeders}S / ${leechers}L" +
            if (releaseMetaLabel().isNotBlank()) " • ${releaseMetaLabel()}" else "",
        quality = parsed.resolution,
        infoHash = infoHash.takeIf { it.isNotBlank() },
        magnetOrTorrentUrl = preferredUrl,
        fileSizeBytes = sizeBytes,
        seeders = seeders
    )
}

private fun IndexerTorrentRelease.releaseMetaLabel(): String {
    val parsed = SeanimeAnimeFilenameParser.parse(title)
    return listOfNotNull(parsed.releaseGroup, parsed.resolution, parsed.videoCodec).joinToString(" • ")
}

fun IndexerTorrentRelease.toDiscoverItem(providerId: DiscoverProviderId): DiscoverItem {
    val parsed = SeanimeAnimeFilenameParser.parse(title)
    val isManga = categoryLabel.contains("literature", true) || categoryLabel.contains("manga", true)
    val isTv = !isManga && (title.contains(Regex("""S\d{1,2}E\d{1,2}""", RegexOption.IGNORE_CASE)))
    val isAnime = !isManga && !isTv && (sourceId == "nyaa_si" || categoryLabel.contains("anime", true))
    val cleanCategory = when {
        isManga -> DiscoverCategory.MANGA
        isTv -> DiscoverCategory.WEB_SERIES
        isAnime -> DiscoverCategory.ANIME
        else -> DiscoverCategory.MOVIES
    }
    val metaChip = listOfNotNull(
        parsed.episodeNumber.takeIf { it > 0 && !isManga }?.let { "Ep $it" },
        parsed.resolution,
        parsed.releaseGroup
    ).joinToString(" • ")
    return DiscoverItem(
        id = "${sourceId}_${infoHash.ifBlank { title.hashCode().toString() }}",
        canonicalKey = parsed.animeTitle.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_"),
        title = parsed.animeTitle.ifBlank { title },
        category = cleanCategory,
        isSeries = isAnime || isTv,
        isAnime = isAnime,
        licenseLabel = "$sourceName • ${formattedSize.ifBlank { "Torrent" }} • ${seeders} seeds",
        durationLabel = metaChip.ifBlank { formattedSize },
        synopsis = "Release: $title",
        metadataSource = MetadataSourceType.NATIVE,
        sources = listOf(
            DiscoverStreamSource(
                id = "${sourceId}_src_${infoHash.ifBlank { title.hashCode().toString() }}",
                provider = providerId,
                serverLabel = sourceName,
                qualityLabel = parsed.resolution ?: "Auto",
                resolutionRank = when (parsed.resolution) {
                    "2160p" -> 2160
                    "1080p" -> 1080
                    "720p" -> 720
                    "480p" -> 480
                    else -> 720
                },
                transport = if (magnetUrl.startsWith("magnet:", true)) StreamTransportType.MAGNET_PACK else StreamTransportType.TORRENT_FILE,
                torrentOrMagnetUrl = magnetUrl.ifBlank { torrentUrl },
                directDownloadUrl = torrentUrl.takeIf { it.isNotBlank() },
                fileSizeBytes = sizeBytes,
                healthScore = (seeders.coerceIn(0, 100))
            )
        )
    )
}
