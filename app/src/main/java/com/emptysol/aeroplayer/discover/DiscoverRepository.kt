package com.emptysol.aeroplayer.discover

import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.openscreen.*
import kotlinx.coroutines.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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

    private val openScreenClient = OpenScreenCatalogClient()

    private val client = OkHttpClient.Builder()
        .dispatcher(okhttp3.Dispatcher().apply {
            maxRequests = 12
            maxRequestsPerHost = 4
        })
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .callTimeout(9, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private data class CachedFeed(val timestampMs: Long, val result: DiscoverFeedResult)

    private val feedCache = ConcurrentHashMap<String, CachedFeed>()
    private val inFlightFeeds = ConcurrentHashMap<String, Deferred<DiscoverFeedResult>>()
    private val detailCache = ConcurrentHashMap<String, DiscoverItem>()
    private val prefetchScope = CoroutineScope(SupervisorJob() + LayerDispatchers.discoverNetworkDispatcher)

    private val cacheTtlMs = 5L * 60L * 1000L // 5 minutes

    internal fun buildFeedCacheKey(
        category: DiscoverCategory,
        provider: DiscoverProviderId,
        searchQuery: String,
        page: Int,
        customPlugins: List<CustomDiscoverSourcePlugin> = emptyList()
    ): String {
        val safePage = page.coerceAtLeast(1)
        val normQuery = searchQuery.trim().lowercase(Locale.ROOT)
        val pluginsKey = customPlugins.filter { it.enabled }.joinToString(",") { it.id }
        return "${category.name}|${provider.name}|$normQuery|p$safePage|$pluginsKey"
    }

    /**
     * Synchronous zero-latency initial feed lookup: returns a fresh in-memory cache hit if present,
     * or instant local curated seeds so Discover renders posters on frame 0 without blocking on slow mirrors.
     */
    fun getInstantInitialItems(
        category: DiscoverCategory,
        provider: DiscoverProviderId = DiscoverProviderId.ALL_SOURCES,
        searchQuery: String = "",
        customPlugins: List<CustomDiscoverSourcePlugin> = emptyList()
    ): List<DiscoverItem> {
        val cacheKey = buildFeedCacheKey(category, provider, searchQuery, page = 1, customPlugins = customPlugins)
        feedCache[cacheKey]?.let { cached ->
            if (cached.result.items.isNotEmpty()) return cached.result.items
        }
        if (category == DiscoverCategory.NEWS_EVENTS) return emptyList()
        if (provider == DiscoverProviderId.CUSTOM_TORZNAB_RSS) return emptyList()

        val normQuery = searchQuery.trim()
        if (normQuery.isNotBlank()) {
            val cachedPool = feedCache.values.flatMap { it.result.items }
            val localSeeds = buildList {
                if (provider == DiscoverProviderId.ALL_SOURCES || provider == DiscoverProviderId.BLENDER_STUDIO) {
                    addAll(fetchBlenderItems(category, normQuery))
                }
                if (provider == DiscoverProviderId.ALL_SOURCES || provider == DiscoverProviderId.INTERNET_ARCHIVE) {
                    addAll(fetchCuratedArchiveCinemaItems(category, normQuery))
                }
            }
            val matches = (cachedPool + localSeeds).filter { item ->
                val matchesQuery = item.title.contains(normQuery, ignoreCase = true) ||
                    item.genres.any { it.contains(normQuery, ignoreCase = true) } ||
                    (item.synopsis?.contains(normQuery, ignoreCase = true) == true)
                val matchesCat = when (category) {
                    DiscoverCategory.ALL, DiscoverCategory.NEWS_EVENTS -> true
                    DiscoverCategory.MOVIES -> !item.isSeries && !item.isAnime
                    DiscoverCategory.WEB_SERIES -> item.isSeries || item.category == DiscoverCategory.WEB_SERIES
                    DiscoverCategory.ANIME -> item.isAnime || item.category == DiscoverCategory.ANIME
                    else -> item.category == category
                }
                matchesQuery && matchesCat
            }
            return DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(matches)
        }

        val seeds = buildList {
            if (provider == DiscoverProviderId.ALL_SOURCES || provider == DiscoverProviderId.BLENDER_STUDIO) {
                addAll(fetchBlenderItems(category, ""))
            }
            if (provider == DiscoverProviderId.ALL_SOURCES || provider == DiscoverProviderId.INTERNET_ARCHIVE) {
                addAll(fetchCuratedArchiveCinemaItems(category, ""))
            }
        }
        return DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(seeds)
    }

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
        val cacheKey = buildFeedCacheKey(category, provider, normQuery, safePage, customPlugins)
        if (!forceRefresh) {
            feedCache[cacheKey]?.let { cached ->
                if (System.currentTimeMillis() - cached.timestampMs < cacheTtlMs) {
                    return@withContext cached.result.copy(fromCache = true)
                }
            }
            inFlightFeeds[cacheKey]?.let { active ->
                if (active.isActive) {
                    val shared = runCatching { active.await() }.getOrNull()
                    if (shared != null) return@withContext shared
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

        val openScreenTimeoutMs = when {
            normQuery.isNotBlank() -> 4_500L
            safePage >= 2 -> 10_000L
            else -> 7_000L
        }
        val archiveTimeoutMs = when {
            normQuery.isNotBlank() -> 3_500L
            safePage >= 2 -> 8_000L
            else -> 5_500L
        }

        val loadDeferred = async {
            val healthList = mutableListOf<DiscoverServerHealth>()
            val rawItems = mutableListOf<DiscoverItem>()

            supervisorScope {
                val openScreenJob = if (provider == DiscoverProviderId.ALL_SOURCES &&
                    category != DiscoverCategory.BLENDER_4K &&
                    category != DiscoverCategory.NEWS_EVENTS
                ) {
                    async<List<DiscoverItem>>(LayerDispatchers.discoverNetworkDispatcher) {
                        withTimeoutOrNull(openScreenTimeoutMs) {
                            runCatching { fetchOpenScreenUnifiedCatalog(category, normQuery, safePage) }
                                .getOrDefault(emptyList())
                        }.orEmpty()
                    }
                } else null

                val jobs = activeProviders.map { prov ->
                    async(LayerDispatchers.discoverNetworkDispatcher) {
                        val startMs = System.currentTimeMillis()
                        try {
                            val fetched = when (prov) {
                                DiscoverProviderId.BLENDER_STUDIO -> if (safePage == 1) fetchBlenderItems(category, normQuery) else emptyList()
                                DiscoverProviderId.INTERNET_ARCHIVE -> {
                                    val curated = if (safePage == 1) fetchCuratedArchiveCinemaItems(category, normQuery) else emptyList()
                                    val remote = withTimeoutOrNull(archiveTimeoutMs) {
                                        fetchInternetArchiveItems(category, normQuery, safePage)
                                    }.orEmpty()
                                    curated + remote
                                }
                                DiscoverProviderId.CUSTOM_TORZNAB_RSS -> {
                                    withTimeoutOrNull(archiveTimeoutMs) {
                                        fetchCustomPluginItems(customPlugins.filter { it.enabled }, category, normQuery, safePage)
                                    }.orEmpty()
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

            openScreenJob?.await()?.let { osItems ->
                rawItems.addAll(osItems)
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
                    DiscoverCategory.ALL, DiscoverCategory.NEWS_EVENTS -> true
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
                val isApiSearchMatch = item.id.startsWith("jikan_") ||
                    item.id.startsWith("tmdb_") ||
                    item.id.startsWith("tvmaze_")
                val matchesQuery = normQuery.isBlank() ||
                    isApiSearchMatch ||
                    item.title.contains(normQuery, ignoreCase = true) ||
                    item.genres.any { it.contains(normQuery, ignoreCase = true) } ||
                    (item.synopsis?.contains(normQuery, ignoreCase = true) == true)
                matchesCat && matchesQuery
            }
        }

        val anyFailed = healthList.any { !it.isOnline }
        val allFailed = healthList.isNotEmpty() && healthList.all { !it.isOnline } && filtered.isEmpty()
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

            if (!allFailed && filtered.isNotEmpty()) {
                feedCache[cacheKey] = CachedFeed(System.currentTimeMillis(), result)
            }
            result
        }

        inFlightFeeds[cacheKey] = loadDeferred
        try {
            loadDeferred.await()
        } finally {
            inFlightFeeds.remove(cacheKey, loadDeferred)
        }
    }

    /**
     * Proactively prefetches adjacent categories in background using the exact canonical cache key
     * so tab switching is instantaneous without triggering duplicate network bursts.
     */
    fun prefetchCategories(categories: List<DiscoverCategory>, provider: DiscoverProviderId) {
        prefetchScope.launch {
            categories.take(2).forEach { cat ->
                val cacheKey = buildFeedCacheKey(cat, provider, searchQuery = "", page = 1)
                if (!feedCache.containsKey(cacheKey)) {
                    try {
                        loadFeed(category = cat, provider = provider, searchQuery = "", page = 1, forceRefresh = false)
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Throwable) {
                    }
                }
            }
        }
    }

    /**
     * Gently pre-warms the next page of the active category so scrolling to Page 2 feels instant.
     */
    fun prefetchNextPage(
        category: DiscoverCategory,
        provider: DiscoverProviderId,
        nextPage: Int,
        customPlugins: List<CustomDiscoverSourcePlugin> = emptyList()
    ) {
        if (category == DiscoverCategory.NEWS_EVENTS || nextPage < 2) return
        val cacheKey = buildFeedCacheKey(category, provider, searchQuery = "", page = nextPage, customPlugins = customPlugins)
        if (feedCache.containsKey(cacheKey)) return
        prefetchScope.launch {
            try {
                loadFeed(
                    category = category,
                    provider = provider,
                    searchQuery = "",
                    page = nextPage,
                    customPlugins = customPlugins,
                    forceRefresh = false
                )
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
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
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (_: Throwable) {
            }
        }
    }

    suspend fun loadGenresForCategory(category: DiscoverCategory): List<OpenScreenGenre> =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            when (category) {
                DiscoverCategory.ANIME -> openScreenClient.fetchGenres(OpenScreenMediaType.ANIME)
                DiscoverCategory.WEB_SERIES -> openScreenClient.fetchGenres(OpenScreenMediaType.TV)
                DiscoverCategory.MOVIES, DiscoverCategory.SCIFI_NOIR -> openScreenClient.fetchGenres(OpenScreenMediaType.MOVIE)
                DiscoverCategory.ALL -> OpenScreenCatalogClient.ANIME_GENRES.take(6) + OpenScreenCatalogClient.DEFAULT_MOVIE_GENRES.take(6)
                else -> emptyList()
            }
        }

    suspend fun loadItemsByGenre(
        category: DiscoverCategory,
        genre: OpenScreenGenre,
        page: Int = 1
    ): List<DiscoverItem> = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val mediaType = when (category) {
            DiscoverCategory.ANIME -> OpenScreenMediaType.ANIME
            DiscoverCategory.WEB_SERIES -> OpenScreenMediaType.TV
            DiscoverCategory.MOVIES, DiscoverCategory.SCIFI_NOIR -> OpenScreenMediaType.MOVIE
            else -> if (OpenScreenCatalogClient.ANIME_GENRES.any { it.id == genre.id && it.name == genre.name }) {
                OpenScreenMediaType.ANIME
            } else {
                OpenScreenMediaType.MOVIE
            }
        }
        openScreenClient.fetchByGenre(mediaType, genre, page.coerceAtLeast(1)).map { it.toDiscoverItem() }
    }

    suspend fun fetchTvSeasonEpisodes(item: DiscoverItem, seasonNumber: Int): List<DiscoverEpisode> =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            val osItem = item.toOpenScreenMediaItem()
            openScreenClient.fetchTvSeasonEpisodes(osItem, seasonNumber).map { ep ->
                DiscoverEpisode(
                    episodeNumber = ep.episodeNumber,
                    seasonNumber = ep.seasonNumber,
                    title = ep.title,
                    synopsis = ep.overview.takeIf { it.isNotBlank() },
                    durationLabel = ep.runtimeMinutes?.let { "${it}m" }.orEmpty(),
                    thumbnailUrl = ep.stillUrl.takeIf { it.isNotBlank() } ?: item.posterUrl
                )
            }
        }

    suspend fun fetchAnimeSubDubAvailability(item: DiscoverItem): SubDubAvailability? =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            if (!item.isAnime && item.category != DiscoverCategory.ANIME) return@withContext null
            val numericId = item.id.removePrefix("jikan_").filter { it.isDigit() }
            if (numericId.isBlank()) return@withContext null
            runCatching { openScreenClient.fetchAnimeSubDubAvailability(numericId) }.getOrNull()
        }

    private suspend fun fetchOpenScreenUnifiedCatalog(
        category: DiscoverCategory,
        query: String,
        page: Int
    ): List<DiscoverItem> = coroutineScope {
        if (query.isNotBlank()) {
            val jobs = when (category) {
                DiscoverCategory.ANIME -> listOf(
                    async { openScreenClient.searchMedia(OpenScreenMediaType.ANIME, query) }
                )
                DiscoverCategory.MOVIES, DiscoverCategory.SCIFI_NOIR -> listOf(
                    async { openScreenClient.searchMedia(OpenScreenMediaType.MOVIE, query) }
                )
                DiscoverCategory.WEB_SERIES -> listOf(
                    async { openScreenClient.searchMedia(OpenScreenMediaType.TV, query) }
                )
                DiscoverCategory.ALL -> listOf(
                    async { openScreenClient.searchMedia(OpenScreenMediaType.ANIME, query).take(12) },
                    async { openScreenClient.searchMedia(OpenScreenMediaType.MOVIE, query).take(12) },
                    async { openScreenClient.searchMedia(OpenScreenMediaType.TV, query).take(12) }
                )
                else -> emptyList()
            }
            return@coroutineScope jobs.awaitAll().flatten().map { it.toDiscoverItem() }
        }

        val collected = mutableListOf<OpenScreenMediaItem>()
        when (category) {
            DiscoverCategory.ALL -> {
                val animeDeferred = async {
                    if (page == 1) {
                        val airing = openScreenClient.fetchAnimeRanking("airing", 12, page = 1)
                        val popular = openScreenClient.fetchAnimeRanking("bypopularity", 12, page = 1)
                        (airing + popular).distinctBy { it.id }
                    } else {
                        // Sequential Jikan Top Anime pagination guarantees fresh, high-rated anime on page 2, 3, 4...
                        openScreenClient.fetchAnimeRanking("bypopularity", limit = 18, page = page)
                    }
                }
                val movieDeferred = async {
                    openScreenClient.fetchMovieSection(if (page == 1) "trending" else "popular", page)
                }
                val tvDeferred = async {
                    openScreenClient.fetchTvSection(if (page == 1) "popular" else "top_rated", page)
                }
                collected += animeDeferred.await()
                collected += movieDeferred.await()
                collected += tvDeferred.await()
            }
            DiscoverCategory.ANIME -> {
                if (page == 1) {
                    collected += openScreenClient.fetchAnimeRanking("airing", 15, page = 1)
                    collected += openScreenClient.fetchAnimeRanking("bypopularity", 15, page = 1)
                } else {
                    collected += openScreenClient.fetchAnimeRanking("bypopularity", limit = 20, page = page)
                }
            }
            DiscoverCategory.MOVIES, DiscoverCategory.SCIFI_NOIR -> {
                collected += openScreenClient.fetchMovieSection(if (page == 1) "trending" else "popular", page)
                if (page == 1 && openScreenClient.isTmdbConfigured()) {
                    collected += openScreenClient.fetchMovieSection("top_rated", 1)
                }
            }
            DiscoverCategory.WEB_SERIES -> {
                collected += openScreenClient.fetchTvSection("popular", page)
                if (page == 1) {
                    collected += openScreenClient.fetchTvSection("on_the_air", 1)
                }
            }
            else -> Unit
        }
        collected.distinctBy { "${it.mediaType.key}:${it.id}" }.map { it.toDiscoverItem() }
    }

    /**
     * Resolves full direct stream URLs, official torrents, subtitles, screenshots, Season/Episode
     * hierarchies, and strict confidence-gated external metadata (Jikan, TVMaze, optional TMDB).
     */
    suspend fun enrichItemDetails(item: DiscoverItem): DiscoverItem =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            detailCache[item.id]?.let { return@withContext it }

            var current = item

            // 0. Direct OpenScreen catalog enrichment for Jikan / TMDB / TVMaze items
            val isDirectCatalogItem = current.id.startsWith("jikan_") ||
                current.id.startsWith("tmdb_movie_") ||
                current.id.startsWith("tmdb_tv_") ||
                current.id.startsWith("tvmaze_")

            if (isDirectCatalogItem) {
                current = enrichFromOpenScreenCatalog(current)
            }

            // 1. Resolve native playable files, subtitles, screenshots & multi-episode packs from Internet Archive
            val archiveId = current.archiveIdentifier
            if (!archiveId.isNullOrBlank()) {
                current = enrichFromInternetArchiveMetadata(current, archiveId)
            }

            // 2. Confidence-gated external metadata enrichment (Jikan -> TVMaze -> Optional TMDB)
            val needsMetadata = !isDirectCatalogItem && (
                current.synopsis.isNullOrBlank() ||
                    current.posterUrl.isNullOrBlank() ||
                    current.screenshots.size < 2 ||
                    (current.isSeries && current.seasons.isEmpty()) ||
                    current.metadataSource == MetadataSourceType.NONE
                )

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

    private suspend fun enrichFromOpenScreenCatalog(item: DiscoverItem): DiscoverItem {
        val osItem = item.toOpenScreenMediaItem()
        val detail = runCatching { openScreenClient.fetchItemDetail(osItem) }.getOrNull()
        val updatedItem = detail?.item ?: osItem

        val builtSeasons: List<DiscoverSeason> = when (osItem.mediaType) {
            OpenScreenMediaType.ANIME -> {
                val rawEps = runCatching { openScreenClient.fetchAnimeEpisodes(osItem.id, 1) }.getOrDefault(emptyList())
                val epCount = maxOf(rawEps.size, detail?.totalEpisodes ?: 0)
                val eps = if (rawEps.isNotEmpty()) {
                    rawEps.map { ep ->
                        DiscoverEpisode(
                            episodeNumber = ep.episodeNumber,
                            seasonNumber = 1,
                            title = ep.title,
                            synopsis = ep.airDate.takeIf { it.isNotBlank() }?.let { "Aired $it" },
                            durationLabel = detail?.runtimeMinutes?.let { "${it}m" }.orEmpty(),
                            thumbnailUrl = updatedItem.imageUrl.ifBlank { item.posterUrl }
                        )
                    }
                } else if (epCount > 0) {
                    (1..minOf(epCount, 24)).map { num ->
                        DiscoverEpisode(
                            episodeNumber = num,
                            seasonNumber = 1,
                            title = "Episode $num",
                            durationLabel = detail?.runtimeMinutes?.let { "${it}m" }.orEmpty(),
                            thumbnailUrl = updatedItem.imageUrl.ifBlank { item.posterUrl }
                        )
                    }
                } else emptyList()

                if (eps.isNotEmpty()) {
                    listOf(DiscoverSeason(seasonNumber = 1, title = "Season 1", episodes = eps))
                } else item.seasons
            }
            OpenScreenMediaType.TV -> {
                val seasonsSummary = detail?.seasons.orEmpty()
                if (seasonsSummary.isNotEmpty()) {
                    val firstNum = seasonsSummary.first().seasonNumber
                    val firstEps = runCatching { openScreenClient.fetchTvSeasonEpisodes(osItem, firstNum) }.getOrDefault(emptyList())
                    seasonsSummary.map { sum ->
                        val eps = if (sum.seasonNumber == firstNum) {
                            firstEps.map { ep ->
                                DiscoverEpisode(
                                    episodeNumber = ep.episodeNumber,
                                    seasonNumber = ep.seasonNumber,
                                    title = ep.title,
                                    synopsis = ep.overview.takeIf { it.isNotBlank() },
                                    durationLabel = ep.runtimeMinutes?.let { "${it}m" }.orEmpty(),
                                    thumbnailUrl = ep.stillUrl.takeIf { it.isNotBlank() }
                                        ?: sum.posterUrl.takeIf { it.isNotBlank() }
                                        ?: item.posterUrl
                                )
                            }
                        } else {
                            (1..sum.episodeCount.coerceIn(0, 24)).map { n ->
                                DiscoverEpisode(
                                    episodeNumber = n,
                                    seasonNumber = sum.seasonNumber,
                                    title = "Episode $n",
                                    thumbnailUrl = sum.posterUrl.takeIf { it.isNotBlank() } ?: item.posterUrl
                                )
                            }
                        }
                        DiscoverSeason(
                            seasonNumber = sum.seasonNumber,
                            title = sum.name,
                            episodes = eps
                        )
                    }
                } else item.seasons
            }
            OpenScreenMediaType.MOVIE -> item.seasons
        }

        val related = buildList {
            detail?.relations?.forEach { add(it.title) }
            detail?.recommendations?.forEach { add(it.title) }
        }.ifEmpty { item.relatedFranchiseTitles }.distinct().take(10)

        val runtimeText = detail?.runtimeMinutes?.let { "${it}m" }
            ?: detail?.totalEpisodes?.let { "$it Eps" }
            ?: item.durationLabel

        return item.copy(
            title = updatedItem.title.ifBlank { item.title },
            year = updatedItem.year ?: item.year,
            rating = updatedItem.score?.toFloat() ?: item.rating,
            durationLabel = runtimeText,
            genres = updatedItem.genres.ifEmpty { item.genres },
            synopsis = detail?.synopsis?.takeIf { it.isNotBlank() } ?: item.synopsis,
            posterUrl = updatedItem.imageUrl.takeIf { it.isNotBlank() } ?: item.posterUrl,
            backdropUrl = updatedItem.backdropUrl.takeIf { it.isNotBlank() } ?: item.backdropUrl,
            screenshots = listOfNotNull(
                updatedItem.backdropUrl.takeIf { it.isNotBlank() },
                updatedItem.imageUrl.takeIf { it.isNotBlank() }
            ).plus(item.screenshots).distinct().take(8),
            seasons = builtSeasons,
            relatedFranchiseTitles = related,
            metadataConfidence = 0.98f
        )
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
                DiscoverCategory.MOVIES, DiscoverCategory.ALL, DiscoverCategory.NEWS_EVENTS -> "mediatype:(movies) AND (collection:(feature_films) OR collection:(sci_fi_horror) OR collection:(Film_Noir)) AND format:(MPEG4)"
            }
        }

        val encodedQ = URLEncoder.encode(luceneQuery, "UTF-8")
        val url = "https://archive.org/advancedsearch.php?q=$encodedQ" +
            "&fl[]=identifier&fl[]=title&fl[]=description&fl[]=year&fl[]=downloads&fl[]=subject" +
            "&sort[]=downloads+desc&rows=18&page=${page.coerceAtLeast(1)}&output=json"

        val body = httpGetString(url) ?: return emptyList()
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return emptyList()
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
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return item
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
        val arr = runCatching { JSONObject(body).optJSONArray("data") }.getOrNull() ?: return item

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
                val pArr = runCatching { JSONObject(picBody).optJSONArray("data") }.getOrNull()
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
        val arr = runCatching { JSONArray(body) }.getOrNull() ?: return item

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
                val epArr = runCatching { JSONArray(epBody) }.getOrNull() ?: return@let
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
        val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull() ?: return item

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
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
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
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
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

    // -------------------------------------------------------------------------
    // Open-Source News & Events Engine (AniList GraphQL, Jikan v4, TVMaze, Open RSS)
    // -------------------------------------------------------------------------

    @Volatile
    private var cachedNewsArticles: List<DiscoverNewsArticle>? = null
    @Volatile
    private var cachedNewsTimestampMs: Long = 0L

    fun defaultOpenSourceNewsSeeds(): List<DiscoverNewsArticle> = listOf(
        DiscoverNewsArticle(
            id = "seed_anilist_seasonal",
            title = "AniList Seasonal Spotlight: Top Airing & Simulcast Anime Lineup",
            summary = "AniList's public GraphQL index tracks live episode countdowns, studio production notes, and community score rankings across current seasonal anime releases.",
            category = DiscoverNewsCategory.ANIME_ANILIST,
            sourceName = "AniList GraphQL",
            publishedLabel = "Live Airing Event",
            imageUrl = "https://archive.org/services/img/Sintel",
            eventBadge = "SIMULCAST EVENT",
            relatedMediaTitle = "Sintel",
            externalUrl = "https://anilist.co",
            studioOrAuthor = "AniList Open API",
            scoreOrRating = "9.1"
        ),
        DiscoverNewsArticle(
            id = "seed_blender_open_movie",
            title = "Blender Studio 4K Open Movie Project: Wing It! & Charge Remastered",
            summary = "Blender Studio has published open-licensed 4K production masters, multi-track subtitles, and official BitTorrent distribution swarms for its non-commercial short films.",
            category = DiscoverNewsCategory.MOVIES_STUDIO,
            sourceName = "Blender Studio RSS",
            publishedLabel = "4K Master Release",
            imageUrl = "https://archive.org/services/img/wing-it_202309",
            eventBadge = "4K OPEN RELEASE",
            relatedMediaTitle = "Wing It!",
            externalUrl = "https://studio.blender.org",
            studioOrAuthor = "Blender Institute",
            scoreOrRating = "8.8"
        ),
        DiscoverNewsArticle(
            id = "seed_tvmaze_webseries",
            title = "TVMaze Web & Streaming Schedule: New Sci-Fi & Indie Web-Series Premieres",
            summary = "Public web-channel schedules highlight upcoming multi-episode sci-fi anthology packs, restored classic television serials, and indie animation premieres.",
            category = DiscoverNewsCategory.WEBSERIES_TV,
            sourceName = "TVMaze Schedule",
            publishedLabel = "Premiere Schedule",
            imageUrl = "https://archive.org/services/img/Tears-of-Steel",
            eventBadge = "SERIES PREMIERE",
            relatedMediaTitle = "Tears of Steel",
            externalUrl = "https://www.tvmaze.com",
            studioOrAuthor = "TVMaze Open Data",
            scoreOrRating = "8.5"
        ),
        DiscoverNewsArticle(
            id = "seed_jikan_anime_news",
            title = "MyAnimeList / Jikan Open Index: Classic & Indie Animation Preservation Update",
            summary = "Community archivists and open-source animation studios continue adding high-bitrate 1080p/4K encodes with verified Jikan metadata and soft VTT subtitles.",
            category = DiscoverNewsCategory.ANIME_ANILIST,
            sourceName = "Jikan v4 News",
            publishedLabel = "Community Digest",
            imageUrl = "https://archive.org/services/img/CosmosLaundromatFirstCycle",
            eventBadge = "ANIME DIGEST",
            relatedMediaTitle = "Cosmos Laundromat",
            externalUrl = "https://jikan.moe",
            studioOrAuthor = "Jikan Open API",
            scoreOrRating = "8.7"
        )
    )

    suspend fun loadNewsAndEvents(
        category: DiscoverNewsCategory = DiscoverNewsCategory.ALL,
        forceRefresh: Boolean = false
    ): List<DiscoverNewsArticle> = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val existing = cachedNewsArticles
        if (!forceRefresh && !existing.isNullOrEmpty() && System.currentTimeMillis() - cachedNewsTimestampMs < cacheTtlMs) {
            return@withContext filterNewsByCategory(existing, category)
        }

        val aggregated = mutableListOf<DiscoverNewsArticle>()
        supervisorScope {
            val anilistJob = async { fetchAniListTrendingAndAiringEvents() }
            val jikanJob = async { fetchJikanSeasonalNewsAndEvents() }
            val tvmazeJob = async { fetchTvMazeWebSeriesEvents() }
            val blenderRssJob = async { fetchBlenderStudioRssNews() }

            aggregated.addAll(anilistJob.await())
            aggregated.addAll(jikanJob.await())
            aggregated.addAll(tvmazeJob.await())
            aggregated.addAll(blenderRssJob.await())
        }

        val combined = (aggregated + defaultOpenSourceNewsSeeds())
            .distinctBy { it.title.lowercase(Locale.ROOT).trim() }

        cachedNewsArticles = combined
        cachedNewsTimestampMs = System.currentTimeMillis()
        filterNewsByCategory(combined, category)
    }

    private fun filterNewsByCategory(
        list: List<DiscoverNewsArticle>,
        category: DiscoverNewsCategory
    ): List<DiscoverNewsArticle> {
        if (category == DiscoverNewsCategory.ALL) return list
        return list.filter { it.category == category }
    }

    private fun fetchAniListTrendingAndAiringEvents(): List<DiscoverNewsArticle> {
        return try {
            val query = """
                query {
                  Page(page: 1, perPage: 6) {
                    media(type: ANIME, sort: [TRENDING_DESC, POPULARITY_DESC], isAdult: false) {
                      id
                      title { english romaji }
                      status
                      season
                      seasonYear
                      averageScore
                      description(asHtml: false)
                      bannerImage
                      coverImage { extraLarge large }
                      siteUrl
                      nextAiringEpisode { episode timeUntilAiring }
                      studios(isMain: true) { nodes { name } }
                    }
                  }
                }
            """.trimIndent()

            val payload = JSONObject().put("query", query).toString()
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
                .header("Accept", "application/json")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()

            val body = client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                resp.body?.string()
            } ?: return emptyList()

            val mediaArr = JSONObject(body)
                .optJSONObject("data")
                ?.optJSONObject("Page")
                ?.optJSONArray("media") ?: return emptyList()

            val out = mutableListOf<DiscoverNewsArticle>()
            for (i in 0 until mediaArr.length()) {
                val m = mediaArr.optJSONObject(i) ?: continue
                val titleObj = m.optJSONObject("title")
                val cleanTitle = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                    ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() }
                    ?: continue
                val nextEpObj = m.optJSONObject("nextAiringEpisode")
                val nextEpNum = nextEpObj?.optInt("episode", 0) ?: 0
                val timeUntilSec = nextEpObj?.optLong("timeUntilAiring", 0L) ?: 0L
                val daysLeft = (timeUntilSec / 86400L).coerceAtLeast(0L)
                val hoursLeft = ((timeUntilSec % 86400L) / 3600L).coerceAtLeast(0L)

                val eventBadge = if (nextEpNum > 0) {
                    "EP $nextEpNum IN ${daysLeft}d ${hoursLeft}h"
                } else {
                    m.optString("status", "TRENDING").replace('_', ' ')
                }
                val studioName = m.optJSONObject("studios")
                    ?.optJSONArray("nodes")
                    ?.optJSONObject(0)
                    ?.optString("name")
                    ?.takeIf { it.isNotBlank() } ?: "AniList Studio"
                val score = m.optInt("averageScore", 0).takeIf { it > 0 }?.let {
                    String.format(Locale.US, "%.1f", it / 10f)
                }
                val cover = m.optString("bannerImage").takeIf { it.startsWith("http") }
                    ?: m.optJSONObject("coverImage")?.optString("extraLarge")?.takeIf { it.startsWith("http") }
                    ?: m.optJSONObject("coverImage")?.optString("large")?.takeIf { it.startsWith("http") }
                val desc = stripHtml(m.optString("description", ""))
                    .ifBlank { "Trending anime event & simulcast schedule tracked via AniList public GraphQL." }
                val seasonLabel = listOfNotNull(
                    m.optString("season").takeIf { it.isNotBlank() && it != "null" },
                    m.optInt("seasonYear", 0).takeIf { it > 1900 }?.toString()
                ).joinToString(" ").ifBlank { "Live Update" }

                out.add(
                    DiscoverNewsArticle(
                        id = "anilist_event_${m.optInt("id", i)}",
                        title = "$cleanTitle — ${ if (nextEpNum > 0) "Episode $nextEpNum Airing Event" else "Trending Anime Update" }",
                        summary = desc.take(280),
                        category = DiscoverNewsCategory.ANIME_ANILIST,
                        sourceName = "AniList GraphQL",
                        publishedLabel = seasonLabel,
                        imageUrl = cover,
                        eventBadge = eventBadge,
                        relatedMediaTitle = cleanTitle,
                        externalUrl = m.optString("siteUrl").takeIf { it.startsWith("http") },
                        studioOrAuthor = studioName,
                        scoreOrRating = score
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun fetchJikanSeasonalNewsAndEvents(): List<DiscoverNewsArticle> {
        return try {
            val body = httpGetString("https://api.jikan.moe/v4/seasons/now?limit=5&sfw=true") ?: return emptyList()
            val arr = JSONObject(body).optJSONArray("data") ?: return emptyList()
            val out = mutableListOf<DiscoverNewsArticle>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title_english").takeIf { it.isNotBlank() && it != "null" }
                    ?: obj.optString("title").takeIf { it.isNotBlank() } ?: continue
                val img = obj.optJSONObject("images")?.optJSONObject("jpg")?.optString("large_image_url")
                    ?.takeIf { it.startsWith("http") }
                val synopsis = obj.optString("synopsis").trim()
                    .ifBlank { "New seasonal anime broadcast & community discussion via Jikan/MyAnimeList." }
                val broadcast = obj.optJSONObject("broadcast")?.optString("string")
                    ?.takeIf { it.isNotBlank() && it != "null" } ?: "Seasonal Broadcast"
                val score = obj.optDouble("score", 0.0).takeIf { it > 0.0 }?.let {
                    String.format(Locale.US, "%.1f", it)
                }
                val studio = obj.optJSONArray("studios")?.optJSONObject(0)?.optString("name") ?: "Jikan / MAL"

                out.add(
                    DiscoverNewsArticle(
                        id = "jikan_season_${obj.optInt("mal_id", i)}",
                        title = "$title: Seasonal Broadcast & Release Update",
                        summary = synopsis.take(280),
                        category = DiscoverNewsCategory.ANIME_ANILIST,
                        sourceName = "Jikan v4 / MAL",
                        publishedLabel = broadcast,
                        imageUrl = img,
                        eventBadge = "SEASONAL ANIME",
                        relatedMediaTitle = title,
                        externalUrl = obj.optString("url").takeIf { it.startsWith("http") },
                        studioOrAuthor = studio,
                        scoreOrRating = score
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun fetchTvMazeWebSeriesEvents(): List<DiscoverNewsArticle> {
        return try {
            val body = httpGetString("https://api.tvmaze.com/schedule/web") ?: return emptyList()
            val arr = JSONArray(body)
            val out = mutableListOf<DiscoverNewsArticle>()
            for (i in 0 until minOf(arr.length(), 5)) {
                val ep = arr.optJSONObject(i) ?: continue
                val embeddedShow = ep.optJSONObject("_embedded")?.optJSONObject("show")
                val showTitle = embeddedShow?.optString("name")?.takeIf { it.isNotBlank() }
                    ?: ep.optString("name").takeIf { it.isNotBlank() } ?: continue
                val epName = ep.optString("name", "New Episode")
                val sNum = ep.optInt("season", 1)
                val eNum = ep.optInt("number", 1)
                val airdate = ep.optString("airdate", "Upcoming")
                val img = embeddedShow?.optJSONObject("image")?.optString("original")
                    ?.ifBlank { embeddedShow.optJSONObject("image")?.optString("medium").orEmpty() }
                    ?.takeIf { it.startsWith("http") }
                val summary = stripHtml(ep.optString("summary").ifBlank { embeddedShow?.optString("summary").orEmpty() })
                    .ifBlank { "Web-series streaming episode release tracked via TVMaze public schedule." }
                val webChannel = embeddedShow?.optJSONObject("webChannel")?.optString("name")
                    ?: "Streaming Premiere"

                out.add(
                    DiscoverNewsArticle(
                        id = "tvmaze_web_${ep.optInt("id", i)}",
                        title = "$showTitle — S${sNum}E${eNum} \"$epName\" Streaming Event",
                        summary = summary.take(280),
                        category = DiscoverNewsCategory.WEBSERIES_TV,
                        sourceName = "TVMaze Web Schedule",
                        publishedLabel = airdate,
                        imageUrl = img,
                        eventBadge = "S${sNum}E${eNum} EVENT",
                        relatedMediaTitle = showTitle,
                        externalUrl = ep.optString("url").takeIf { it.startsWith("http") },
                        studioOrAuthor = webChannel
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun fetchBlenderStudioRssNews(): List<DiscoverNewsArticle> {
        return try {
            val xml = httpGetString("https://studio.blender.org/blog/feed/") ?: return emptyList()
            val itemRegex = Regex("""<item\b[^>]*>(.*?)</item>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val titleRegex = Regex("""<title[^>]*><!\[CDATA\[(.*?)]]></title>|<title[^>]*>(.*?)</title>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val descRegex = Regex("""<description[^>]*><!\[CDATA\[(.*?)]]></description>|<description[^>]*>(.*?)</description>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val linkRegex = Regex("""<link[^>]*>(.*?)</link>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))
            val pubDateRegex = Regex("""<pubDate[^>]*>(.*?)</pubDate>""", setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE))

            val out = mutableListOf<DiscoverNewsArticle>()
            for ((idx, m) in itemRegex.findAll(xml).take(4).withIndex()) {
                val block = m.groupValues[1]
                val tMatch = titleRegex.find(block)
                val title = (tMatch?.groupValues?.getOrNull(1)?.ifBlank { tMatch.groupValues.getOrNull(2).orEmpty() } ?: "")
                    .let { stripHtml(it) }
                if (title.isBlank()) continue
                val dMatch = descRegex.find(block)
                val desc = (dMatch?.groupValues?.getOrNull(1)?.ifBlank { dMatch.groupValues.getOrNull(2).orEmpty() } ?: "")
                    .let { stripHtml(it) }
                    .ifBlank { "Open-source film & animation production update from Blender Studio." }
                val link = linkRegex.find(block)?.groupValues?.getOrNull(1)?.trim()
                val pubDate = pubDateRegex.find(block)?.groupValues?.getOrNull(1)?.trim()?.take(16) ?: "Open Studio"

                out.add(
                    DiscoverNewsArticle(
                        id = "blender_rss_$idx",
                        title = title,
                        summary = desc.take(280),
                        category = DiscoverNewsCategory.MOVIES_STUDIO,
                        sourceName = "Blender Studio RSS",
                        publishedLabel = pubDate,
                        imageUrl = "https://archive.org/services/img/Sintel",
                        eventBadge = "OPEN FILM BLOG",
                        relatedMediaTitle = "Sintel",
                        externalUrl = link,
                        studioOrAuthor = "Blender Studio"
                    )
                )
            }
            out
        } catch (_: Throwable) {
            emptyList()
        }
    }
}
