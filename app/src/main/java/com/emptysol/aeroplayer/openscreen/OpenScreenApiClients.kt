package com.emptysol.aeroplayer.openscreen

import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.discover.DiscoverCatalogSeeds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Native Kotlin translation of openScreen's:
 * - `src/api/mal.ts` & `src/api/jikan.ts` (Jikan v4 public Anime catalog, rankings, genres, details, episodes)
 * - `src/api/subdub.ts` (AniList GraphQL Sub/Dub availability via Japanese & English voice actors)
 * - `src/api/tmdb.ts` (TMDB v3 Movies & TV catalog, genres, search, cast, seasons — reading BuildConfig.TMDB_API_KEY,
 *   with automatic legal fallback to TVMaze / Open Catalog seeds when TMDB_API_KEY is not configured yet)
 */
class OpenScreenCatalogClient(
    private val apiKeyOverride: String? = null,
    private val httpClient: OkHttpClient = defaultHttpClient()
) {

    fun isTmdbConfigured(): Boolean = resolveTmdbKey().isNotEmpty()

    private fun resolveTmdbKey(): String {
        val raw = (apiKeyOverride ?: runCatching { BuildConfig.TMDB_API_KEY }.getOrDefault("")).trim()
        return if (raw.isBlank() || raw == "YOUR_TMDB_API_KEY" || raw == "null") "" else raw
    }

    // =========================================================================
    // ANIME (Jikan v4 + AniList GraphQL Sub/Dub)
    // =========================================================================

    suspend fun fetchAnimeRanking(filter: String, limit: Int = 15): List<OpenScreenMediaItem> =
        OpenScreenApiCache.cachedFetch("os_anime_rank_${filter}_$limit", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                val filterParam = when (filter.lowercase()) {
                    "airing" -> "&filter=airing"
                    "upcoming" -> "&filter=upcoming"
                    "bypopularity" -> "&filter=bypopularity"
                    "movie" -> "&type=movie"
                    "tv" -> "&type=tv"
                    else -> ""
                }
                val url = "https://api.jikan.moe/v4/top/anime?limit=${limit.coerceIn(1, 25)}&sfw=true$filterParam"
                val raw = executeValidatedGet(url, ALLOWED_JIKAN_HOSTS)
                val parsed = raw?.let { parseJikanAnimeList(it) }.orEmpty()
                parsed.ifEmpty { fallbackOpenCatalogAnime().take(limit) }
            }
        }

    suspend fun fetchAnimeByGenre(genreId: Int, page: Int = 1, limit: Int = 24): List<OpenScreenMediaItem> =
        OpenScreenApiCache.cachedFetch("os_anime_genre_${genreId}_${page}_$limit", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                val url = "https://api.jikan.moe/v4/anime?genres=$genreId&order_by=popularity&sort=asc&sfw=true&page=$page&limit=${limit.coerceIn(1, 25)}"
                val raw = executeValidatedGet(url, ALLOWED_JIKAN_HOSTS) ?: return@withContext emptyList()
                parseJikanAnimeList(raw)
            }
        }

    suspend fun searchAnime(query: String, limit: Int = 24): List<OpenScreenMediaItem> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        return OpenScreenApiCache.cachedFetch("os_anime_search_${trimmed.lowercase()}_$limit", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                val encoded = URLEncoder.encode(trimmed, "UTF-8")
                val url = "https://api.jikan.moe/v4/anime?q=$encoded&sfw=true&limit=${limit.coerceIn(1, 25)}"
                val raw = executeValidatedGet(url, ALLOWED_JIKAN_HOSTS) ?: return@withContext emptyList()
                parseJikanAnimeList(raw)
            }
        }
    }

    suspend fun fetchTopManga(page: Int = 1, limit: Int = 20): List<com.emptysol.aeroplayer.discover.DiscoverItem> =
        OpenScreenApiCache.cachedFetch("os_top_manga_${page}_$limit", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                val url = "https://api.jikan.moe/v4/top/manga?sfw=true&page=${page.coerceAtLeast(1)}&limit=${limit.coerceIn(1, 25)}"
                val raw = executeValidatedGet(url, ALLOWED_JIKAN_HOSTS) ?: return@withContext emptyList()
                parseJikanMangaDiscoverItems(raw)
            }
        }

    suspend fun searchManga(query: String, limit: Int = 20): List<com.emptysol.aeroplayer.discover.DiscoverItem> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        return OpenScreenApiCache.cachedFetch("os_manga_search_${trimmed.lowercase()}_$limit", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                val encoded = URLEncoder.encode(trimmed, "UTF-8")
                val url = "https://api.jikan.moe/v4/manga?q=$encoded&sfw=true&limit=${limit.coerceIn(1, 25)}"
                val raw = executeValidatedGet(url, ALLOWED_JIKAN_HOSTS) ?: return@withContext emptyList()
                parseJikanMangaDiscoverItems(raw)
            }
        }
    }

    private fun parseJikanMangaDiscoverItems(rawJson: String): List<com.emptysol.aeroplayer.discover.DiscoverItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val seen = hashSetOf<String>()
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optInt("mal_id", 0).takeIf { it > 0 }?.toString() ?: continue
                if (!seen.add(id)) continue
                val title = obj.optString("title_english").takeIf { it.isNotBlank() && it != "null" }
                    ?: obj.optString("title").trim()
                if (title.isBlank()) continue
                val jpg = obj.optJSONObject("images")?.optJSONObject("jpg")
                val img = jpg?.optString("large_image_url").takeUnless { it.isNullOrBlank() }
                    ?: jpg?.optString("image_url").orEmpty()
                val score = obj.optDouble("score", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }?.toFloat()
                val chapters = obj.optInt("chapters", 0).takeIf { it > 0 }
                val genres = extractNameArray(obj.optJSONArray("genres"))
                add(
                    com.emptysol.aeroplayer.discover.DiscoverItem(
                        id = "jikan_manga_$id",
                        canonicalKey = com.emptysol.aeroplayer.discover.DiscoverDeduplicatorAndMatcher.normalizeTitle(title),
                        title = title,
                        category = com.emptysol.aeroplayer.discover.DiscoverCategory.MANGA,
                        isSeries = false,
                        isAnime = false,
                        licenseLabel = "Jikan v4 • Manga Catalog",
                        durationLabel = chapters?.let { "$it Ch" } ?: obj.optString("type", "Manga"),
                        rating = score,
                        genres = genres,
                        synopsis = obj.optString("synopsis", "").takeIf { it.isNotBlank() && it != "null" },
                        posterUrl = img.takeIf { it.isNotBlank() },
                        backdropUrl = img.takeIf { it.isNotBlank() },
                        metadataSource = com.emptysol.aeroplayer.discover.MetadataSourceType.JIKAN_MAL,
                        metadataConfidence = 0.95f
                    )
                )
            }
        }
    }

    suspend fun fetchAnimeDetails(malId: String): OpenScreenDetail? {
        val safeId = malId.filter { it.isDigit() }
        if (safeId.isBlank()) return null
        val wrapped = OpenScreenApiCache.cachedFetch("os_anime_detail_$safeId", OpenScreenApiCache.LONG_TTL_MS) {
            withContext(Dispatchers.IO) {
                val url = "https://api.jikan.moe/v4/anime/$safeId/full"
                val raw = executeValidatedGet(url, ALLOWED_JIKAN_HOSTS)
                val parsed = raw?.let { parseJikanAnimeDetail(it) }
                listOfNotNull(parsed)
            }
        }
        return wrapped.firstOrNull()
    }

    suspend fun fetchAnimeEpisodes(malId: String, page: Int = 1): List<OpenScreenEpisode> =
        OpenScreenApiCache.cachedFetch("os_anime_eps_${malId}_$page", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                val safeId = malId.filter { it.isDigit() }
                if (safeId.isBlank()) return@withContext emptyList()
                val url = "https://api.jikan.moe/v4/anime/$safeId/episodes?page=${page.coerceAtLeast(1)}"
                val raw = executeValidatedGet(url, ALLOWED_JIKAN_HOSTS) ?: return@withContext emptyList()
                parseJikanEpisodes(raw)
            }
        }

    /**
     * Native Kotlin port of `src/api/subdub.ts`:
     * Queries AniList GraphQL voice actors (Japanese / English) for a MAL anime ID.
     */
    suspend fun fetchAnimeSubDubAvailability(malId: String): SubDubAvailability {
        val numericId = malId.filter { it.isDigit() }.toIntOrNull() ?: return SubDubAvailability()
        return OpenScreenApiCache.cachedFetch("os_subdub_$numericId", OpenScreenApiCache.LONG_TTL_MS) {
            withContext(Dispatchers.IO) {
                val endpoint = "https://graphql.anilist.co"
                val validation = SourceUrlValidator.validateRemoteSourceUrl(endpoint, allowedHosts = ALLOWED_ANILIST_HOSTS)
                if (!validation.isValid) return@withContext SubDubAvailability()

                val gql = """
                    query (${'$'}idMal: Int) {
                      Media(idMal: ${'$'}idMal, type: ANIME) {
                        id
                        episodes
                        countryOfOrigin
                        characters(sort: [ROLE, RELEVANCE], perPage: 25) {
                          edges {
                            voiceActors {
                              languageV2
                            }
                          }
                        }
                      }
                    }
                """.trimIndent()
                val payload = JSONObject()
                    .put("query", gql)
                    .put("variables", JSONObject().put("idMal", numericId))
                    .toString()

                val req = Request.Builder()
                    .url(endpoint)
                    .header("Accept", "application/json")
                    .header("User-Agent", "AeroPlayer/${BuildConfig.VERSION_NAME}")
                    .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()

                val raw = runCatching {
                    httpClient.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) resp.body?.string() else null
                    }
                }.getOrNull() ?: return@withContext SubDubAvailability()

                parseAniListSubDubJson(raw)
            }
        }
    }

    // =========================================================================
    // MOVIES & TV SERIES (TMDB v3 with automatic TVMaze / Open-Catalog Fallback)
    // =========================================================================

    suspend fun fetchMovieSection(section: String, page: Int = 1): List<OpenScreenMediaItem> =
        OpenScreenApiCache.cachedFetch("os_movie_${section}_$page", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                if (isTmdbConfigured()) {
                    val path = when (section) {
                        "trending" -> "trending/movie/day?page=$page"
                        "top_rated" -> "movie/top_rated?page=$page"
                        "now_playing" -> "movie/now_playing?page=$page"
                        else -> "movie/popular?page=$page"
                    }
                    val raw = executeTmdbGet(path)
                    if (!raw.isNullOrBlank()) {
                        return@withContext parseTmdbMovieList(raw)
                    }
                }
                // Legal public-domain / Blender 4K fallback when TMDB key isn't configured
                fallbackOpenCatalogMovies(section)
            }
        }

    suspend fun fetchTvSection(section: String, page: Int = 1): List<OpenScreenMediaItem> =
        OpenScreenApiCache.cachedFetch("os_tv_${section}_$page", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                if (isTmdbConfigured()) {
                    val path = when (section) {
                        "trending" -> "trending/tv/day?page=$page"
                        "top_rated" -> "tv/top_rated?page=$page"
                        "on_the_air" -> "tv/on_the_air?page=$page"
                        else -> "tv/popular?page=$page"
                    }
                    val raw = executeTmdbGet(path)
                    if (!raw.isNullOrBlank()) {
                        return@withContext parseTmdbTvList(raw)
                    }
                }
                // Legal public zero-key TVMaze fallback
                fetchTvMazeShows(section = section, page = (page - 1).coerceAtLeast(0))
            }
        }

    suspend fun fetchGenres(mediaType: OpenScreenMediaType): List<OpenScreenGenre> = when (mediaType) {
        OpenScreenMediaType.ANIME -> ANIME_GENRES
        OpenScreenMediaType.MOVIE -> OpenScreenApiCache.cachedFetch("os_genres_movie", OpenScreenApiCache.LONG_TTL_MS) {
            withContext(Dispatchers.IO) {
                val raw = if (isTmdbConfigured()) executeTmdbGet("genre/movie/list") else null
                parseTmdbGenres(raw).ifEmpty { DEFAULT_MOVIE_GENRES }
            }
        }
        OpenScreenMediaType.TV -> OpenScreenApiCache.cachedFetch("os_genres_tv", OpenScreenApiCache.LONG_TTL_MS) {
            withContext(Dispatchers.IO) {
                val raw = if (isTmdbConfigured()) executeTmdbGet("genre/tv/list") else null
                parseTmdbGenres(raw).ifEmpty { DEFAULT_TV_GENRES }
            }
        }
    }

    suspend fun fetchByGenre(mediaType: OpenScreenMediaType, genre: OpenScreenGenre, page: Int = 1): List<OpenScreenMediaItem> {
        return when (mediaType) {
            OpenScreenMediaType.ANIME -> fetchAnimeByGenre(genre.id, page)
            OpenScreenMediaType.MOVIE -> OpenScreenApiCache.cachedFetch("os_movie_genre_${genre.id}_$page", OpenScreenApiCache.DEFAULT_TTL_MS) {
                withContext(Dispatchers.IO) {
                    if (isTmdbConfigured()) {
                        val raw = executeTmdbGet("discover/movie?with_genres=${genre.id}&sort_by=popularity.desc&include_adult=false&page=$page")
                        if (!raw.isNullOrBlank()) return@withContext parseTmdbMovieList(raw)
                    }
                    fallbackOpenCatalogMovies("popular").filter { item ->
                        item.genres.any { it.contains(genre.name, ignoreCase = true) }
                    }.ifEmpty { fallbackOpenCatalogMovies("popular") }
                }
            }
            OpenScreenMediaType.TV -> OpenScreenApiCache.cachedFetch("os_tv_genre_${genre.id}_$page", OpenScreenApiCache.DEFAULT_TTL_MS) {
                withContext(Dispatchers.IO) {
                    if (isTmdbConfigured()) {
                        val raw = executeTmdbGet("discover/tv?with_genres=${genre.id}&sort_by=popularity.desc&include_adult=false&page=$page")
                        if (!raw.isNullOrBlank()) return@withContext parseTmdbTvList(raw)
                    }
                    val shows = fetchTvMazeShows("popular", (page - 1).coerceAtLeast(0))
                    shows.filter { s -> s.genres.any { it.contains(genre.name, ignoreCase = true) } }
                        .ifEmpty { shows }
                }
            }
        }
    }

    suspend fun searchMedia(mediaType: OpenScreenMediaType, query: String): List<OpenScreenMediaItem> {
        val trimmed = query.trim()
        if (trimmed.isBlank()) return emptyList()
        return when (mediaType) {
            OpenScreenMediaType.ANIME -> searchAnime(trimmed)
            OpenScreenMediaType.MOVIE -> OpenScreenApiCache.cachedFetch("os_movie_search_${trimmed.lowercase()}", OpenScreenApiCache.DEFAULT_TTL_MS) {
                withContext(Dispatchers.IO) {
                    if (isTmdbConfigured()) {
                        val encoded = URLEncoder.encode(trimmed, "UTF-8")
                        val raw = executeTmdbGet("search/movie?query=$encoded&include_adult=false&page=1")
                        if (!raw.isNullOrBlank()) return@withContext parseTmdbMovieList(raw)
                    }
                    fallbackOpenCatalogMovies("popular").filter {
                        it.title.contains(trimmed, ignoreCase = true) ||
                            it.overview.contains(trimmed, ignoreCase = true)
                    }
                }
            }
            OpenScreenMediaType.TV -> OpenScreenApiCache.cachedFetch("os_tv_search_${trimmed.lowercase()}", OpenScreenApiCache.DEFAULT_TTL_MS) {
                withContext(Dispatchers.IO) {
                    if (isTmdbConfigured()) {
                        val encoded = URLEncoder.encode(trimmed, "UTF-8")
                        val raw = executeTmdbGet("search/tv?query=$encoded&include_adult=false&page=1")
                        if (!raw.isNullOrBlank()) return@withContext parseTmdbTvList(raw)
                    }
                    val encoded = URLEncoder.encode(trimmed, "UTF-8")
                    val raw = executeValidatedGet("https://api.tvmaze.com/search/shows?q=$encoded", ALLOWED_TVMAZE_HOSTS)
                    parseTvMazeSearch(raw.orEmpty())
                }
            }
        }
    }

    suspend fun fetchItemDetail(item: OpenScreenMediaItem): OpenScreenDetail = withContext(Dispatchers.IO) {
        when (item.mediaType) {
            OpenScreenMediaType.ANIME -> {
                fetchAnimeDetails(item.id) ?: OpenScreenDetail(item = item, synopsis = item.overview)
            }
            OpenScreenMediaType.MOVIE -> {
                if (isTmdbConfigured() && item.id.all { it.isDigit() }) {
                    val detailRaw = executeTmdbGet("movie/${item.id}?append_to_response=credits,recommendations,external_ids")
                    if (!detailRaw.isNullOrBlank()) {
                        return@withContext parseTmdbMovieDetail(detailRaw, fallback = item)
                    }
                }
                OpenScreenDetail(
                    item = item,
                    synopsis = item.overview,
                    recommendations = fallbackOpenCatalogMovies("popular").filterNot { it.id == item.id }.take(10)
                )
            }
            OpenScreenMediaType.TV -> {
                if (isTmdbConfigured() && item.id.all { it.isDigit() }) {
                    val detailRaw = executeTmdbGet("tv/${item.id}?append_to_response=credits,recommendations,external_ids")
                    if (!detailRaw.isNullOrBlank()) {
                        return@withContext parseTmdbTvDetail(detailRaw, fallback = item)
                    }
                }
                if (item.id.startsWith("tvmaze_")) {
                    val numericId = item.id.removePrefix("tvmaze_").filter { it.isDigit() }
                    val seasonsRaw = executeValidatedGet("https://api.tvmaze.com/shows/$numericId/seasons", ALLOWED_TVMAZE_HOSTS)
                    val seasons = parseTvMazeSeasons(seasonsRaw.orEmpty())
                    return@withContext OpenScreenDetail(
                        item = item,
                        synopsis = item.overview,
                        totalSeasons = seasons.size.takeIf { it > 0 },
                        seasons = seasons
                    )
                }
                OpenScreenDetail(item = item, synopsis = item.overview)
            }
        }
    }

    suspend fun fetchTvSeasonEpisodes(item: OpenScreenMediaItem, seasonNumber: Int): List<OpenScreenEpisode> =
        OpenScreenApiCache.cachedFetch("os_tv_ep_${item.id}_s$seasonNumber", OpenScreenApiCache.DEFAULT_TTL_MS) {
            withContext(Dispatchers.IO) {
                if (isTmdbConfigured() && item.id.all { it.isDigit() }) {
                    val raw = executeTmdbGet("tv/${item.id}/season/$seasonNumber")
                    if (!raw.isNullOrBlank()) return@withContext parseTmdbSeasonEpisodes(raw, seasonNumber)
                }
                if (item.id.startsWith("tvmaze_")) {
                    val numericId = item.id.removePrefix("tvmaze_").filter { it.isDigit() }
                    val raw = executeValidatedGet("https://api.tvmaze.com/shows/$numericId/episodes", ALLOWED_TVMAZE_HOSTS)
                    return@withContext parseTvMazeEpisodes(raw.orEmpty(), seasonNumber)
                }
                emptyList()
            }
        }

    // ---- Network Helpers ----

    private suspend fun executeTmdbGet(relativePathAndQuery: String): String? {
        val key = resolveTmdbKey()
        if (key.isEmpty()) return null
        val isBearer = key.length > 45 || key.startsWith("eyJ")
        val sep = if (relativePathAndQuery.contains("?")) "&" else "?"
        val fullUrl = if (isBearer) {
            "https://api.themoviedb.org/3/$relativePathAndQuery"
        } else {
            "https://api.themoviedb.org/3/$relativePathAndQuery${sep}api_key=${URLEncoder.encode(key, "UTF-8")}"
        }
        return executeValidatedGet(
            url = fullUrl,
            allowedHosts = ALLOWED_TMDB_HOSTS,
            bearerToken = if (isBearer) key else null
        )
    }

    private suspend fun executeValidatedGet(
        url: String,
        allowedHosts: Set<String>,
        bearerToken: String? = null
    ): String? {
        val check = SourceUrlValidator.validateRemoteSourceUrl(url, allowedHosts = allowedHosts)
        if (!check.isValid || check.normalizedUrl.isNullOrBlank()) return null

        val isJikan = check.normalizedUrl.contains("api.jikan.moe", ignoreCase = true)

        suspend fun runCall(): Pair<Int, String?> {
            if (isJikan) {
                jikanMutex.withLock {
                    val elapsed = System.currentTimeMillis() - lastJikanRequestAtMs
                    val waitMs = JIKAN_MIN_INTERVAL_MS - elapsed
                    if (waitMs > 0L) delay(waitMs)
                    lastJikanRequestAtMs = System.currentTimeMillis()
                }
            }
            val reqBuilder = Request.Builder()
                .url(check.normalizedUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "AeroPlayer/${BuildConfig.VERSION_NAME}")
            if (!bearerToken.isNullOrBlank()) {
                reqBuilder.header("Authorization", "Bearer $bearerToken")
            }
            return runCatching {
                httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                    val body = if (resp.isSuccessful) resp.body?.string() else null
                    resp.code to body
                }
            }.getOrElse { -1 to null }
        }

        val (firstCode, firstBody) = runCall()
        if (firstBody != null) return firstBody
        if (firstCode == 429 && isJikan) {
            delay(1_100L)
            return runCall().second
        }
        return null
    }

    private suspend fun fetchTvMazeShows(section: String, page: Int): List<OpenScreenMediaItem> {
        val raw = executeValidatedGet("https://api.tvmaze.com/shows?page=$page", ALLOWED_TVMAZE_HOSTS) ?: return emptyList()
        val parsed = parseTvMazeShowsList(raw)
        return when (section) {
            "top_rated" -> parsed.sortedByDescending { it.score ?: 0.0 }.take(20)
            "on_the_air" -> parsed.filter { it.subtitle.equals("Running", ignoreCase = true) }.ifEmpty { parsed }.take(20)
            "trending" -> parsed.shuffled().take(20)
            else -> parsed.take(20)
        }
    }

    private fun fallbackOpenCatalogAnime(): List<OpenScreenMediaItem> {
        return (DiscoverCatalogSeeds.blenderStudioCatalog() + DiscoverCatalogSeeds.openCommonsCinemaSeeds())
            .filter {
                it.isAnime || it.category == com.emptysol.aeroplayer.discover.DiscoverCategory.INDIE_ANIMATION ||
                    it.genres.any { g -> g.contains("Animation", ignoreCase = true) }
            }
            .map { seed ->
                OpenScreenMediaItem(
                    id = seed.id,
                    title = seed.title,
                    subtitle = seed.licenseLabel,
                    imageUrl = seed.posterUrl.orEmpty(),
                    backdropUrl = seed.backdropUrl ?: seed.posterUrl.orEmpty(),
                    score = seed.rating?.toDouble(),
                    typeLabel = "ANIME",
                    mediaType = OpenScreenMediaType.ANIME,
                    year = seed.year,
                    genres = seed.genres,
                    overview = seed.synopsis.orEmpty()
                )
            }
    }

    private fun fallbackOpenCatalogMovies(section: String): List<OpenScreenMediaItem> {
        val seeds = (DiscoverCatalogSeeds.blenderStudioCatalog() + DiscoverCatalogSeeds.openCommonsCinemaSeeds())
            .filterNot { it.isSeries || it.isAnime }
            .map { seed ->
                OpenScreenMediaItem(
                    id = seed.id,
                    title = seed.title,
                    subtitle = seed.licenseLabel,
                    imageUrl = seed.posterUrl.orEmpty(),
                    backdropUrl = seed.backdropUrl ?: seed.posterUrl.orEmpty(),
                    score = seed.rating?.toDouble(),
                    typeLabel = "MOVIE",
                    mediaType = OpenScreenMediaType.MOVIE,
                    year = seed.year,
                    genres = seed.genres,
                    overview = seed.synopsis.orEmpty()
                )
            }
        return when (section) {
            "top_rated" -> seeds.sortedByDescending { it.score ?: 0.0 }
            "now_playing" -> seeds.sortedByDescending { it.year ?: 0 }
            else -> seeds
        }
    }

    companion object {
        private const val JIKAN_MIN_INTERVAL_MS = 380L
        private val jikanMutex = Mutex()
        @Volatile
        private var lastJikanRequestAtMs: Long = 0L

        private val ALLOWED_JIKAN_HOSTS = setOf("api.jikan.moe")
        private val ALLOWED_ANILIST_HOSTS = setOf("graphql.anilist.co")
        private val ALLOWED_TMDB_HOSTS = setOf("api.themoviedb.org")
        private val ALLOWED_TVMAZE_HOSTS = setOf("api.tvmaze.com")

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .callTimeout(14, TimeUnit.SECONDS)
            .build()

        fun tmdbImageUrl(path: String?, size: String = "w500"): String {
            val clean = path?.trim().orEmpty()
            if (clean.isBlank() || clean == "null") return ""
            return if (clean.startsWith("http://") || clean.startsWith("https://")) clean
            else "https://image.tmdb.org/t/p/$size$clean"
        }

        val ANIME_GENRES: List<OpenScreenGenre> = listOf(
            OpenScreenGenre(1, "Action"),
            OpenScreenGenre(2, "Adventure"),
            OpenScreenGenre(4, "Comedy"),
            OpenScreenGenre(8, "Drama"),
            OpenScreenGenre(10, "Fantasy"),
            OpenScreenGenre(14, "Horror"),
            OpenScreenGenre(7, "Mystery"),
            OpenScreenGenre(22, "Romance"),
            OpenScreenGenre(24, "Sci-Fi"),
            OpenScreenGenre(36, "Slice of Life"),
            OpenScreenGenre(30, "Sports"),
            OpenScreenGenre(37, "Supernatural"),
            OpenScreenGenre(41, "Suspense"),
            OpenScreenGenre(18, "Mecha"),
            OpenScreenGenre(19, "Music"),
            OpenScreenGenre(40, "Psychological"),
            OpenScreenGenre(13, "Historical"),
            OpenScreenGenre(27, "Shounen")
        )

        val DEFAULT_MOVIE_GENRES: List<OpenScreenGenre> = listOf(
            OpenScreenGenre(28, "Action"),
            OpenScreenGenre(12, "Adventure"),
            OpenScreenGenre(16, "Animation"),
            OpenScreenGenre(35, "Comedy"),
            OpenScreenGenre(80, "Crime"),
            OpenScreenGenre(18, "Drama"),
            OpenScreenGenre(14, "Fantasy"),
            OpenScreenGenre(27, "Horror"),
            OpenScreenGenre(878, "Sci-Fi"),
            OpenScreenGenre(53, "Thriller")
        )

        val DEFAULT_TV_GENRES: List<OpenScreenGenre> = listOf(
            OpenScreenGenre(10759, "Action & Adventure"),
            OpenScreenGenre(16, "Animation"),
            OpenScreenGenre(35, "Comedy"),
            OpenScreenGenre(80, "Crime"),
            OpenScreenGenre(18, "Drama"),
            OpenScreenGenre(9648, "Mystery"),
            OpenScreenGenre(10765, "Sci-Fi & Fantasy")
        )

        // ---- Pure Unit-Testable JSON Parsers ----

        fun parseJikanAnimeList(rawJson: String): List<OpenScreenMediaItem> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("data") ?: return emptyList()
            val seen = hashSetOf<String>()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optInt("mal_id", 0).takeIf { it > 0 }?.toString() ?: continue
                    if (!seen.add(id)) continue
                    val title = obj.optString("title_english").takeIf { it.isNotBlank() && it != "null" }
                        ?: obj.optString("title").trim()
                    if (title.isBlank()) continue
                    val subtitle = obj.optString("title_japanese").takeIf { it.isNotBlank() && it != "null" }
                        ?: obj.optString("title").takeIf { it != title }.orEmpty()
                    val jpg = obj.optJSONObject("images")?.optJSONObject("jpg")
                    val img = jpg?.optString("large_image_url").takeUnless { it.isNullOrBlank() }
                        ?: jpg?.optString("image_url").orEmpty()
                    val score = obj.optDouble("score", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
                    val genres = extractNameArray(obj.optJSONArray("genres"))
                    val year = obj.optInt("year", 0).takeIf { it > 1950 }
                    val eps = obj.optInt("episodes", 0).takeIf { it > 0 }
                    add(
                        OpenScreenMediaItem(
                            id = id,
                            title = title,
                            subtitle = subtitle,
                            imageUrl = img,
                            backdropUrl = img,
                            score = score,
                            typeLabel = obj.optString("type", "TV").uppercase(),
                            mediaType = OpenScreenMediaType.ANIME,
                            year = year,
                            ratingLabel = obj.optString("rating", ""),
                            genres = genres,
                            overview = obj.optString("synopsis", ""),
                            totalEpisodes = eps
                        )
                    )
                }
            }
        }

        fun parseJikanAnimeDetail(rawJson: String): OpenScreenDetail? {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val obj = root.optJSONObject("data") ?: return null
            val id = obj.optInt("mal_id", 0).takeIf { it > 0 }?.toString() ?: return null
            val title = obj.optString("title_english").takeIf { it.isNotBlank() && it != "null" }
                ?: obj.optString("title").trim()
            val subtitle = obj.optString("title_japanese").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            val jpg = obj.optJSONObject("images")?.optJSONObject("jpg")
            val img = jpg?.optString("large_image_url").takeUnless { it.isNullOrBlank() }
                ?: jpg?.optString("image_url").orEmpty()
            val score = obj.optDouble("score", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }
            val genres = extractNameArray(obj.optJSONArray("genres"))
            val studios = extractNameArray(obj.optJSONArray("studios"))
            val eps = obj.optInt("episodes", 0).takeIf { it > 0 }
            val year = obj.optInt("year", 0).takeIf { it > 1950 }
            val durationMin = Regex("(\\d+)").find(obj.optString("duration", ""))?.groupValues?.getOrNull(1)?.toIntOrNull()

            val relations = mutableListOf<OpenScreenRelation>()
            val relArr = obj.optJSONArray("relations")
            if (relArr != null) {
                for (i in 0 until relArr.length()) {
                    val relGroup = relArr.optJSONObject(i) ?: continue
                    val relLabel = relGroup.optString("relation", "Related")
                    val entries = relGroup.optJSONArray("entry") ?: continue
                    for (j in 0 until entries.length()) {
                        val e = entries.optJSONObject(j) ?: continue
                        if (!e.optString("type").equals("anime", ignoreCase = true)) continue
                        val relId = e.optInt("mal_id", 0).takeIf { it > 0 }?.toString() ?: continue
                        val relName = e.optString("name").trim()
                        if (relName.isNotBlank()) {
                            relations += OpenScreenRelation(
                                id = relId,
                                title = relName,
                                relationLabel = relLabel,
                                mediaType = OpenScreenMediaType.ANIME
                            )
                        }
                    }
                }
            }

            val item = OpenScreenMediaItem(
                id = id,
                title = title,
                subtitle = subtitle,
                imageUrl = img,
                backdropUrl = img,
                score = score,
                typeLabel = obj.optString("type", "TV").uppercase(),
                mediaType = OpenScreenMediaType.ANIME,
                year = year,
                ratingLabel = obj.optString("rating", ""),
                genres = genres,
                overview = obj.optString("synopsis", ""),
                totalEpisodes = eps
            )
            return OpenScreenDetail(
                item = item,
                synopsis = obj.optString("synopsis", ""),
                statusText = obj.optString("status", ""),
                runtimeMinutes = durationMin,
                totalEpisodes = eps,
                rank = obj.optInt("rank", 0).takeIf { it > 0 },
                popularity = obj.optInt("popularity", 0).takeIf { it > 0 },
                studios = studios,
                relations = relations
            )
        }

        fun parseJikanEpisodes(rawJson: String): List<OpenScreenEpisode> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("data") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val epNum = obj.optInt("mal_id", i + 1).coerceAtLeast(1)
                    val title = obj.optString("title").takeIf { it.isNotBlank() && it != "null" }
                        ?: "Episode $epNum"
                    val aired = obj.optString("aired").takeIf { it.isNotBlank() && it != "null" }?.take(10).orEmpty()
                    add(
                        OpenScreenEpisode(
                            episodeNumber = epNum,
                            seasonNumber = 1,
                            title = title,
                            airDate = aired,
                            hasAired = true,
                            isFiller = obj.optBoolean("filler", false)
                        )
                    )
                }
            }
        }

        fun parseAniListSubDubJson(rawJson: String): SubDubAvailability {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return SubDubAvailability()
            val media = root.optJSONObject("data")?.optJSONObject("Media") ?: return SubDubAvailability()
            val edges = media.optJSONObject("characters")?.optJSONArray("edges")
            var hasEng = false
            var hasJpn = media.optString("countryOfOrigin").equals("JP", ignoreCase = true)
            if (edges != null) {
                for (i in 0 until edges.length()) {
                    val vas = edges.optJSONObject(i)?.optJSONArray("voiceActors") ?: continue
                    for (j in 0 until vas.length()) {
                        when (vas.optJSONObject(j)?.optString("languageV2")) {
                            "English" -> hasEng = true
                            "Japanese" -> hasJpn = true
                        }
                    }
                }
            }
            val totalEps = media.optInt("episodes", 0).takeIf { it > 0 }
            return SubDubAvailability(
                hasSub = hasJpn || true,
                hasDub = hasEng,
                maxSubEp = totalEps,
                maxDubEp = if (hasEng) totalEps else null
            )
        }

        fun parseTmdbMovieList(rawJson: String): List<OpenScreenMediaItem> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("results") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optBoolean("adult", false)) continue
                    val id = o.optInt("id", 0).takeIf { it > 0 }?.toString() ?: continue
                    val title = o.optString("title").trim()
                    if (title.isBlank()) continue
                    val release = o.optString("release_date", "")
                    val year = release.take(4).toIntOrNull()
                    add(
                        OpenScreenMediaItem(
                            id = id,
                            title = title,
                            subtitle = release.take(4),
                            imageUrl = tmdbImageUrl(o.optString("poster_path"), "w500"),
                            backdropUrl = tmdbImageUrl(o.optString("backdrop_path"), "w1280"),
                            score = o.optDouble("vote_average", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
                            typeLabel = "MOVIE",
                            mediaType = OpenScreenMediaType.MOVIE,
                            year = year,
                            overview = o.optString("overview", "")
                        )
                    )
                }
            }
        }

        fun parseTmdbTvList(rawJson: String): List<OpenScreenMediaItem> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("results") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optInt("id", 0).takeIf { it > 0 }?.toString() ?: continue
                    val title = o.optString("name").trim()
                    if (title.isBlank()) continue
                    val firstAir = o.optString("first_air_date", "")
                    val year = firstAir.take(4).toIntOrNull()
                    add(
                        OpenScreenMediaItem(
                            id = id,
                            title = title,
                            subtitle = firstAir.take(4),
                            imageUrl = tmdbImageUrl(o.optString("poster_path"), "w500"),
                            backdropUrl = tmdbImageUrl(o.optString("backdrop_path"), "w1280"),
                            score = o.optDouble("vote_average", Double.NaN).takeIf { !it.isNaN() && it > 0.0 },
                            typeLabel = "TV",
                            mediaType = OpenScreenMediaType.TV,
                            year = year,
                            overview = o.optString("overview", "")
                        )
                    )
                }
            }
        }

        fun parseTmdbGenres(rawJson: String?): List<OpenScreenGenre> {
            if (rawJson.isNullOrBlank()) return emptyList()
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("genres") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optInt("id", 0).takeIf { it > 0 } ?: continue
                    val name = o.optString("name").trim()
                    if (name.isNotBlank()) add(OpenScreenGenre(id, name))
                }
            }
        }

        fun parseTmdbMovieDetail(rawJson: String, fallback: OpenScreenMediaItem): OpenScreenDetail {
            val o = runCatching { JSONObject(rawJson) }.getOrNull() ?: return OpenScreenDetail(item = fallback)
            val genres = extractNameArray(o.optJSONArray("genres"))
            val cast = parseTmdbCast(o.optJSONObject("credits")?.optJSONArray("cast"))
            val recs = o.optJSONObject("recommendations")?.let { parseTmdbMovieList(it.toString()) }.orEmpty().take(12)
            val imdbId = o.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.startsWith("tt") }
                ?: o.optString("imdb_id").takeIf { it.startsWith("tt") }
            val updatedItem = fallback.copy(
                title = o.optString("title").ifBlank { fallback.title },
                imageUrl = tmdbImageUrl(o.optString("poster_path"), "w500").ifBlank { fallback.imageUrl },
                backdropUrl = tmdbImageUrl(o.optString("backdrop_path"), "w1280").ifBlank { fallback.backdropUrl },
                score = o.optDouble("vote_average", Double.NaN).takeIf { !it.isNaN() && it > 0.0 } ?: fallback.score,
                genres = genres.ifEmpty { fallback.genres },
                overview = o.optString("overview").ifBlank { fallback.overview }
            )
            return OpenScreenDetail(
                item = updatedItem,
                tagline = o.optString("tagline", ""),
                synopsis = updatedItem.overview,
                statusText = o.optString("status", ""),
                runtimeMinutes = o.optInt("runtime", 0).takeIf { it > 0 },
                cast = cast,
                recommendations = recs,
                imdbId = imdbId
            )
        }

        fun parseTmdbTvDetail(rawJson: String, fallback: OpenScreenMediaItem): OpenScreenDetail {
            val o = runCatching { JSONObject(rawJson) }.getOrNull() ?: return OpenScreenDetail(item = fallback)
            val genres = extractNameArray(o.optJSONArray("genres"))
            val cast = parseTmdbCast(o.optJSONObject("credits")?.optJSONArray("cast"))
            val recs = o.optJSONObject("recommendations")?.let { parseTmdbTvList(it.toString()) }.orEmpty().take(12)
            val imdbId = o.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.startsWith("tt") }
            val seasonsArr = o.optJSONArray("seasons")
            val seasons = buildList {
                if (seasonsArr != null) {
                    for (i in 0 until seasonsArr.length()) {
                        val s = seasonsArr.optJSONObject(i) ?: continue
                        val sNum = s.optInt("season_number", 0)
                        if (sNum <= 0) continue
                        add(
                            OpenScreenSeasonSummary(
                                seasonNumber = sNum,
                                name = s.optString("name", "Season $sNum"),
                                episodeCount = s.optInt("episode_count", 0),
                                posterUrl = tmdbImageUrl(s.optString("poster_path"), "w342")
                            )
                        )
                    }
                }
            }
            val totalEps = o.optInt("number_of_episodes", 0).takeIf { it > 0 }
            val updatedItem = fallback.copy(
                title = o.optString("name").ifBlank { fallback.title },
                imageUrl = tmdbImageUrl(o.optString("poster_path"), "w500").ifBlank { fallback.imageUrl },
                backdropUrl = tmdbImageUrl(o.optString("backdrop_path"), "w1280").ifBlank { fallback.backdropUrl },
                score = o.optDouble("vote_average", Double.NaN).takeIf { !it.isNaN() && it > 0.0 } ?: fallback.score,
                genres = genres.ifEmpty { fallback.genres },
                overview = o.optString("overview").ifBlank { fallback.overview },
                totalEpisodes = totalEps
            )
            return OpenScreenDetail(
                item = updatedItem,
                tagline = o.optString("tagline", ""),
                synopsis = updatedItem.overview,
                statusText = o.optString("status", ""),
                totalSeasons = o.optInt("number_of_seasons", 0).takeIf { it > 0 },
                totalEpisodes = totalEps,
                cast = cast,
                seasons = seasons,
                recommendations = recs,
                imdbId = imdbId
            )
        }

        fun parseTmdbSeasonEpisodes(rawJson: String, seasonNumber: Int): List<OpenScreenEpisode> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val arr = root.optJSONArray("episodes") ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val epNum = o.optInt("episode_number", i + 1).coerceAtLeast(1)
                    add(
                        OpenScreenEpisode(
                            episodeNumber = epNum,
                            seasonNumber = seasonNumber,
                            title = o.optString("name", "Episode $epNum"),
                            overview = o.optString("overview", ""),
                            airDate = o.optString("air_date", ""),
                            runtimeMinutes = o.optInt("runtime", 0).takeIf { it > 0 },
                            stillUrl = tmdbImageUrl(o.optString("still_path"), "w500"),
                            hasAired = true
                        )
                    )
                }
            }
        }

        fun parseTvMazeShowsList(rawJson: String): List<OpenScreenMediaItem> {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    parseSingleTvMazeShow(o)?.let { add(it) }
                }
            }
        }

        fun parseTvMazeSearch(rawJson: String): List<OpenScreenMediaItem> {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val show = arr.optJSONObject(i)?.optJSONObject("show") ?: continue
                    parseSingleTvMazeShow(show)?.let { add(it) }
                }
            }
        }

        private fun parseSingleTvMazeShow(o: JSONObject): OpenScreenMediaItem? {
            val id = o.optInt("id", 0).takeIf { it > 0 } ?: return null
            val name = o.optString("name").trim()
            if (name.isBlank()) return null
            val imgObj = o.optJSONObject("image")
            val poster = imgObj?.optString("medium").takeUnless { it.isNullOrBlank() }
                ?: imgObj?.optString("original").orEmpty()
            val backdrop = imgObj?.optString("original").takeUnless { it.isNullOrBlank() } ?: poster
            val rating = o.optJSONObject("rating")?.optDouble("average", Double.NaN)?.takeIf { !it.isNaN() && it > 0.0 }
            val genresArr = o.optJSONArray("genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (g in 0 until genresArr.length()) {
                        val s = genresArr.optString(g).trim()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }
            val year = o.optString("premiered", "").take(4).toIntOrNull()
            val summary = o.optString("summary", "").replace(Regex("<[^>]+>"), "").trim()
            return OpenScreenMediaItem(
                id = "tvmaze_$id",
                title = name,
                subtitle = o.optString("status", "TV"),
                imageUrl = poster,
                backdropUrl = backdrop,
                score = rating,
                typeLabel = "TV",
                mediaType = OpenScreenMediaType.TV,
                year = year,
                genres = genres,
                overview = summary
            )
        }

        private fun parseTvMazeSeasons(rawJson: String): List<OpenScreenSeasonSummary> {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val num = o.optInt("number", i + 1).coerceAtLeast(1)
                    val epOrder = o.optInt("episodeOrder", 0)
                    add(
                        OpenScreenSeasonSummary(
                            seasonNumber = num,
                            name = o.optString("name").ifBlank { "Season $num" },
                            episodeCount = epOrder,
                            posterUrl = o.optJSONObject("image")?.optString("medium").orEmpty()
                        )
                    )
                }
            }
        }

        private fun parseTvMazeEpisodes(rawJson: String, seasonNumber: Int): List<OpenScreenEpisode> {
            val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    if (o.optInt("season", 1) != seasonNumber) continue
                    val epNum = o.optInt("number", i + 1).coerceAtLeast(1)
                    add(
                        OpenScreenEpisode(
                            episodeNumber = epNum,
                            seasonNumber = seasonNumber,
                            title = o.optString("name", "Episode $epNum"),
                            overview = o.optString("summary", "").replace(Regex("<[^>]+>"), "").trim(),
                            airDate = o.optString("airdate", ""),
                            runtimeMinutes = o.optInt("runtime", 0).takeIf { it > 0 },
                            stillUrl = o.optJSONObject("image")?.optString("medium").orEmpty()
                        )
                    )
                }
            }
        }

        private fun parseTmdbCast(arr: JSONArray?): List<OpenScreenCastMember> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until minOf(arr.length(), 12)) {
                    val o = arr.optJSONObject(i) ?: continue
                    val name = o.optString("name").trim()
                    if (name.isBlank()) continue
                    add(
                        OpenScreenCastMember(
                            id = o.optInt("id", i),
                            name = name,
                            character = o.optString("character", ""),
                            profileUrl = tmdbImageUrl(o.optString("profile_path"), "w185")
                        )
                    )
                }
            }
        }

        private fun extractNameArray(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val name = arr.optJSONObject(i)?.optString("name")?.trim().orEmpty()
                    if (name.isNotBlank()) add(name)
                }
            }
        }
    }
}
