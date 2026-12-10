package com.emptysol.aeroplayer.data.metadata

import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * TMDB Metadata Provider supporting v3 API key or v4 Read Access Bearer token via BuildConfig.TMDB_API_KEY.
 */
class TmdbMetadataProvider(
    private val apiKeyOverride: String? = null,
    private val httpFetcher: (suspend (url: String, headers: Map<String, String>) -> String?)? = null
) : MetadataProvider {
    override val providerId: String = "tmdb"
    override val displayName: String = "TMDB"

    private fun resolveApiKey(): String {
        val raw = (apiKeyOverride ?: BuildConfig.TMDB_API_KEY).trim()
        return if (raw.isBlank() || raw == "YOUR_TMDB_API_KEY" || raw == "null") "" else raw
    }

    override fun isAvailable(): Boolean = resolveApiKey().isNotEmpty()

    override suspend fun searchCandidates(
        normalizedTitle: String,
        year: Int?,
        mediaType: MediaType
    ): List<MetadataCandidate> = withContext(Dispatchers.IO) {
        val key = resolveApiKey()
        if (key.isEmpty() || normalizedTitle.isBlank()) return@withContext emptyList()

        val encodedQuery = URLEncoder.encode(normalizedTitle, "UTF-8")
        val endpoint = when (mediaType) {
            MediaType.MOVIE -> "search/movie"
            MediaType.TV_SERIES, MediaType.ANIME -> "search/tv"
            else -> "search/multi"
        }
        val isBearer = key.length > 45 || key.startsWith("eyJ")
        val yearParam = if (year != null && mediaType == MediaType.MOVIE) "&year=$year" else ""
        val keyParam = if (isBearer) "" else "&api_key=${URLEncoder.encode(key, "UTF-8")}"
        val url = "https://api.themoviedb.org/3/$endpoint?query=$encodedQuery&include_adult=false$yearParam$keyParam"
        val headers = if (isBearer) mapOf("Authorization" to "Bearer $key") else emptyMap()

        val body = fetchString(url, headers) ?: return@withContext emptyList()
        parseTmdbSearchResults(body, mediaType)
    }

    override suspend fun fetchFullMetadata(
        externalId: String,
        mediaType: MediaType
    ): MetadataCandidate? = withContext(Dispatchers.IO) {
        val key = resolveApiKey()
        if (key.isEmpty() || externalId.isBlank()) return@withContext null
        val rawId = externalId.removePrefix("tmdb_movie_").removePrefix("tmdb_tv_").removePrefix("tmdb_")
        val isTv = mediaType == MediaType.TV_SERIES || mediaType == MediaType.ANIME || externalId.contains("_tv_")
        val path = if (isTv) "tv/$rawId" else "movie/$rawId"
        val isBearer = key.length > 45 || key.startsWith("eyJ")
        val keyParam = if (isBearer) "" else "?api_key=${URLEncoder.encode(key, "UTF-8")}"
        val url = "https://api.themoviedb.org/3/$path$keyParam"
        val headers = if (isBearer) mapOf("Authorization" to "Bearer $key") else emptyMap()

        val body = fetchString(url, headers) ?: return@withContext null
        parseTmdbDetail(body, isTv)
    }

    private suspend fun fetchString(url: String, headers: Map<String, String>): String? {
        httpFetcher?.let { return it(url, headers) }
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else {
                null
            }
        }.getOrNull()
    }

    companion object {
        fun parseTmdbSearchResults(jsonString: String, defaultMediaType: MediaType): List<MetadataCandidate> {
            return runCatching {
                val root = JSONObject(jsonString)
                val results = root.optJSONArray("results") ?: JSONArray()
                val out = mutableListOf<MetadataCandidate>()
                for (i in 0 until results.length()) {
                    val obj = results.optJSONObject(i) ?: continue
                    val id = obj.optInt("id", -1)
                    if (id <= 0) continue
                    val rawMediaType = obj.optString("media_type", "")
                    val isTv = rawMediaType == "tv" || defaultMediaType == MediaType.TV_SERIES || defaultMediaType == MediaType.ANIME || obj.has("name")
                    val title = if (isTv) obj.optString("name", obj.optString("title")) else obj.optString("title", obj.optString("name"))
                    if (title.isBlank()) continue
                    val originalTitle = if (isTv) obj.optString("original_name", title) else obj.optString("original_title", title)
                    val dateStr = if (isTv) obj.optString("first_air_date") else obj.optString("release_date")
                    val year = dateStr.take(4).toIntOrNull()
                    val posterPath = obj.optString("poster_path", "").takeIf { it.isNotBlank() && it != "null" }
                    val backdropPath = obj.optString("backdrop_path", "").takeIf { it.isNotBlank() && it != "null" }
                    out += MetadataCandidate(
                        externalId = if (isTv) "tmdb_tv_$id" else "tmdb_movie_$id",
                        providerId = "tmdb",
                        title = title,
                        originalTitle = originalTitle,
                        releaseYear = year,
                        mediaType = if (isTv) {
                            if (defaultMediaType == MediaType.ANIME) MediaType.ANIME else MediaType.TV_SERIES
                        } else MediaType.MOVIE,
                        posterUrl = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: "",
                        backdropUrl = backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" } ?: "",
                        synopsis = obj.optString("overview", ""),
                        rating = obj.optDouble("vote_average", 0.0).toFloat()
                    )
                }
                out
            }.getOrDefault(emptyList())
        }

        fun parseTmdbDetail(jsonString: String, isTv: Boolean): MetadataCandidate? {
            return runCatching {
                val obj = JSONObject(jsonString)
                val id = obj.optInt("id", -1)
                if (id <= 0) return null
                val title = if (isTv) obj.optString("name", obj.optString("title")) else obj.optString("title", obj.optString("name"))
                val originalTitle = if (isTv) obj.optString("original_name", title) else obj.optString("original_title", title)
                val dateStr = if (isTv) obj.optString("first_air_date") else obj.optString("release_date")
                val year = dateStr.take(4).toIntOrNull()
                val posterPath = obj.optString("poster_path", "").takeIf { it.isNotBlank() && it != "null" }
                val backdropPath = obj.optString("backdrop_path", "").takeIf { it.isNotBlank() && it != "null" }
                val genresArr = obj.optJSONArray("genres") ?: JSONArray()
                val genres = (0 until genresArr.length()).mapNotNull {
                    genresArr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() }
                }
                val seasonsArr = obj.optJSONArray("seasons") ?: JSONArray()
                val seasons = (0 until seasonsArr.length()).mapNotNull { idx ->
                    val sObj = seasonsArr.optJSONObject(idx) ?: return@mapNotNull null
                    val sNum = sObj.optInt("season_number", -1)
                    if (sNum < 0) return@mapNotNull null
                    val sPoster = sObj.optString("poster_path", "").takeIf { it.isNotBlank() && it != "null" }
                    MetadataSeasonCandidate(
                        seasonNumber = sNum,
                        title = sObj.optString("name", "Season $sNum"),
                        episodeCount = sObj.optInt("episode_count", 0),
                        posterUrl = sPoster?.let { "https://image.tmdb.org/t/p/w500$it" } ?: ""
                    )
                }
                MetadataCandidate(
                    externalId = if (isTv) "tmdb_tv_$id" else "tmdb_movie_$id",
                    providerId = "tmdb",
                    title = title,
                    originalTitle = originalTitle,
                    releaseYear = year,
                    mediaType = if (isTv) MediaType.TV_SERIES else MediaType.MOVIE,
                    posterUrl = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" } ?: "",
                    backdropUrl = backdropPath?.let { "https://image.tmdb.org/t/p/w1280$it" } ?: "",
                    synopsis = obj.optString("overview", ""),
                    rating = obj.optDouble("vote_average", 0.0).toFloat(),
                    runtimeMinutes = obj.optInt("runtime", 0),
                    genres = genres,
                    totalEpisodes = obj.optInt("number_of_episodes", 0).takeIf { it > 0 },
                    seasons = seasons
                )
            }.getOrNull()
        }
    }
}

/**
 * TVMaze Open REST API Provider (Zero API Key required, CC-BY-SA).
 */
class TvMazeMetadataProvider(
    private val httpFetcher: (suspend (url: String) -> String?)? = null
) : MetadataProvider {
    override val providerId: String = "tvmaze"
    override val displayName: String = "TVMaze"

    override suspend fun searchCandidates(
        normalizedTitle: String,
        year: Int?,
        mediaType: MediaType
    ): List<MetadataCandidate> = withContext(Dispatchers.IO) {
        if (normalizedTitle.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(normalizedTitle, "UTF-8")
        val url = "https://api.tvmaze.com/search/shows?q=$encoded"
        val body = fetchString(url) ?: return@withContext emptyList()
        parseTvMazeSearch(body)
    }

    override suspend fun fetchFullMetadata(
        externalId: String,
        mediaType: MediaType
    ): MetadataCandidate? = withContext(Dispatchers.IO) {
        val rawId = externalId.removePrefix("tvmaze_")
        if (rawId.isBlank()) return@withContext null
        val url = "https://api.tvmaze.com/shows/$rawId?embed[]=seasons&embed[]=episodes"
        val body = fetchString(url) ?: return@withContext null
        parseTvMazeDetail(body)
    }

    private suspend fun fetchString(url: String): String? {
        httpFetcher?.let { return it(url) }
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        }.getOrNull()
    }

    companion object {
        fun parseTvMazeSearch(jsonString: String): List<MetadataCandidate> {
            return runCatching {
                val arr = JSONArray(jsonString)
                val out = mutableListOf<MetadataCandidate>()
                for (i in 0 until arr.length()) {
                    val item = arr.optJSONObject(i) ?: continue
                    val show = item.optJSONObject("show") ?: continue
                    parseShowObject(show)?.let { out += it }
                }
                out
            }.getOrDefault(emptyList())
        }

        fun parseTvMazeDetail(jsonString: String): MetadataCandidate? {
            return runCatching {
                val show = JSONObject(jsonString)
                parseShowObject(show)
            }.getOrNull()
        }

        private fun parseShowObject(show: JSONObject): MetadataCandidate? {
            val id = show.optInt("id", -1)
            if (id <= 0) return null
            val name = show.optString("name", "")
            if (name.isBlank()) return null
            val premiered = show.optString("premiered", "")
            val year = premiered.take(4).toIntOrNull()
            val imageObj = show.optJSONObject("image")
            val poster = imageObj?.optString("original") ?: imageObj?.optString("medium") ?: ""
            val ratingObj = show.optJSONObject("rating")
            val rating = ratingObj?.optDouble("average", 0.0)?.let { if (it.isNaN()) 0.0 else it }?.toFloat() ?: 0f
            val genresArr = show.optJSONArray("genres") ?: JSONArray()
            val genres = (0 until genresArr.length()).mapNotNull { genresArr.optString(it).takeIf { g -> g.isNotBlank() } }
            val rawSummary = show.optString("summary", "").replace(Regex("<[^>]*>"), "").trim()

            val embedded = show.optJSONObject("_embedded")
            val episodesArr = embedded?.optJSONArray("episodes") ?: JSONArray()
            val episodesBySeason = mutableMapOf<Int, MutableList<MetadataEpisodeCandidate>>()
            for (i in 0 until episodesArr.length()) {
                val ep = episodesArr.optJSONObject(i) ?: continue
                val sNum = ep.optInt("season", 1)
                val eNum = ep.optInt("number", i + 1)
                val epImg = ep.optJSONObject("image")?.optString("original")
                    ?: ep.optJSONObject("image")?.optString("medium") ?: ""
                val epSummary = ep.optString("summary", "").replace(Regex("<[^>]*>"), "").trim()
                episodesBySeason.getOrPut(sNum) { mutableListOf() } += MetadataEpisodeCandidate(
                    seasonNumber = sNum,
                    episodeNumber = eNum,
                    title = ep.optString("name", "Episode $eNum"),
                    overview = epSummary,
                    runtimeMinutes = ep.optInt("runtime", 0),
                    stillUrl = epImg,
                    airDate = ep.optString("airdate", "")
                )
            }
            val seasons = episodesBySeason.entries.sortedBy { it.key }.map { (sNum, eps) ->
                MetadataSeasonCandidate(
                    seasonNumber = sNum,
                    title = "Season $sNum",
                    episodeCount = eps.size,
                    posterUrl = poster,
                    episodes = eps.sortedBy { it.episodeNumber }
                )
            }

            return MetadataCandidate(
                externalId = "tvmaze_$id",
                providerId = "tvmaze",
                title = name,
                originalTitle = name,
                releaseYear = year,
                mediaType = if (genres.any { it.equals("Anime", ignoreCase = true) }) MediaType.ANIME else MediaType.TV_SERIES,
                posterUrl = poster,
                backdropUrl = poster,
                synopsis = rawSummary,
                rating = rating,
                runtimeMinutes = show.optInt("averageRuntime", show.optInt("runtime", 0)),
                genres = genres,
                totalEpisodes = episodesArr.length().takeIf { it > 0 },
                seasons = seasons
            )
        }
    }
}

/**
 * Jikan Open API v4 Provider (Zero API Key required, MyAnimeList Open REST Wrapper).
 */
class JikanMetadataProvider(
    private val httpFetcher: (suspend (url: String) -> String?)? = null
) : MetadataProvider {
    override val providerId: String = "jikan"
    override val displayName: String = "Jikan Anime"

    override suspend fun searchCandidates(
        normalizedTitle: String,
        year: Int?,
        mediaType: MediaType
    ): List<MetadataCandidate> = withContext(Dispatchers.IO) {
        if (normalizedTitle.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(normalizedTitle, "UTF-8")
        val url = "https://api.jikan.moe/v4/anime?q=$encoded&limit=10"
        val body = fetchString(url) ?: return@withContext emptyList()
        parseJikanSearch(body)
    }

    override suspend fun fetchFullMetadata(
        externalId: String,
        mediaType: MediaType
    ): MetadataCandidate? = withContext(Dispatchers.IO) {
        val rawId = externalId.removePrefix("jikan_")
        if (rawId.isBlank()) return@withContext null
        val detailUrl = "https://api.jikan.moe/v4/anime/$rawId"
        val body = fetchString(detailUrl) ?: return@withContext null
        val root = runCatching { JSONObject(body).optJSONObject("data") }.getOrNull() ?: return@withContext null
        parseJikanAnimeObject(root)
    }

    private suspend fun fetchString(url: String): String? {
        httpFetcher?.let { return it(url) }
        return runCatching {
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
                requestMethod = "GET"
                setRequestProperty("Accept", "application/json")
            }
            if (conn.responseCode in 200..299) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        }.getOrNull()
    }

    companion object {
        fun parseJikanSearch(jsonString: String): List<MetadataCandidate> {
            return runCatching {
                val root = JSONObject(jsonString)
                val dataArr = root.optJSONArray("data") ?: JSONArray()
                val out = mutableListOf<MetadataCandidate>()
                for (i in 0 until dataArr.length()) {
                    val obj = dataArr.optJSONObject(i) ?: continue
                    parseJikanAnimeObject(obj)?.let { out += it }
                }
                out
            }.getOrDefault(emptyList())
        }

        fun parseJikanAnimeObject(obj: JSONObject): MetadataCandidate? {
            val malId = obj.optInt("mal_id", -1)
            if (malId <= 0) return null
            val title = obj.optString("title_english").takeIf { it.isNotBlank() && it != "null" }
                ?: obj.optString("title", "")
            if (title.isBlank()) return null
            val originalTitle = obj.optString("title", title)
            val year = obj.optInt("year", 0).takeIf { it > 1900 }
                ?: obj.optJSONObject("aired")?.optJSONObject("prop")?.optJSONObject("from")?.optInt("year", 0)?.takeIf { it > 1900 }
            val images = obj.optJSONObject("images")?.optJSONObject("jpg")
            val poster = images?.optString("large_image_url")?.takeIf { it.isNotBlank() }
                ?: images?.optString("image_url") ?: ""
            val trailerImg = obj.optJSONObject("trailer")?.optJSONObject("images")?.optString("maximum_image_url") ?: poster
            val episodesCount = obj.optInt("episodes", 0).takeIf { it > 0 }
            val genresArr = obj.optJSONArray("genres") ?: JSONArray()
            val genres = (0 until genresArr.length()).mapNotNull {
                genresArr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() }
            }
            val seasons = if ((episodesCount ?: 0) > 0) {
                listOf(
                    MetadataSeasonCandidate(
                        seasonNumber = 1,
                        title = "Season 1",
                        episodeCount = episodesCount ?: 0,
                        posterUrl = poster
                    )
                )
            } else emptyList()

            return MetadataCandidate(
                externalId = "jikan_$malId",
                providerId = "jikan",
                title = title,
                originalTitle = originalTitle,
                releaseYear = year,
                mediaType = MediaType.ANIME,
                posterUrl = poster,
                backdropUrl = trailerImg.ifBlank { poster },
                synopsis = obj.optString("synopsis", ""),
                rating = obj.optDouble("score", 0.0).let { if (it.isNaN()) 0.0 else it }.toFloat(),
                genres = genres,
                totalEpisodes = episodesCount,
                seasons = seasons
            )
        }
    }
}
