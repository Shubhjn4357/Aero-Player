package com.emptysol.aeroplayer.data.sources

import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.core.security.HttpStatusException
import com.emptysol.aeroplayer.core.security.RetryPolicy
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.data.metadata.MetadataCandidate
import com.emptysol.aeroplayer.data.metadata.MetadataProvider
import com.emptysol.aeroplayer.data.metadata.MetadataSeasonCandidate
import com.emptysol.aeroplayer.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Authorized public AniList GraphQL v2 connector (https://graphql.anilist.co — zero API key required).
 * Implements both [DiscoverySource] (for unified multi-source catalog discovery & background sync)
 * and [MetadataProvider] (for anime metadata enrichment with romaji/english/native aliases).
 */
class AniListConnector(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val graphqlExecutor: (suspend (query: String, variables: JSONObject) -> String)? = null
) : DiscoverySource, MetadataProvider {

    override val sourceId: String = "anilist_graphql"
    override val providerId: String = "anilist"
    override val displayName: String = "AniList Public Anime Catalog"
    override val category: SourceCategory = SourceCategory.METADATA_API

    companion object {
        const val ENDPOINT = "https://graphql.anilist.co"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val ALLOWED_HOSTS = setOf("graphql.anilist.co")

        private val SEARCH_MEDIA_QUERY = """
            query (${'$'}page: Int, ${'$'}perPage: Int, ${'$'}search: String, ${'$'}year: Int) {
              Page(page: ${'$'}page, perPage: ${'$'}perPage) {
                pageInfo {
                  total
                  currentPage
                  hasNextPage
                }
                media(type: ANIME, search: ${'$'}search, seasonYear: ${'$'}year, sort: [POPULARITY_DESC, SCORE_DESC], isAdult: false) {
                  id
                  title {
                    english
                    romaji
                    native
                  }
                  synonyms
                  seasonYear
                  episodes
                  duration
                  averageScore
                  description(asHtml: false)
                  genres
                  coverImage {
                    extraLarge
                    large
                  }
                  bannerImage
                  status
                  studios(isMain: true) {
                    nodes {
                      name
                    }
                  }
                }
              }
            }
        """.trimIndent()

        private val MEDIA_BY_ID_QUERY = """
            query (${'$'}id: Int) {
              Media(id: ${'$'}id, type: ANIME) {
                id
                title {
                  english
                  romaji
                  native
                }
                synonyms
                seasonYear
                episodes
                duration
                averageScore
                description(asHtml: false)
                genres
                coverImage {
                  extraLarge
                  large
                }
                bannerImage
                status
                studios(isMain: true) {
                  nodes {
                    name
                  }
                }
              }
            }
        """.trimIndent()

        fun parseSearchPage(rawJson: String): Pair<Boolean, List<AniListMediaRecord>> {
            return runCatching {
                val root = JSONObject(rawJson)
                val pageObj = root.optJSONObject("data")?.optJSONObject("Page") ?: return false to emptyList()
                val hasNext = pageObj.optJSONObject("pageInfo")?.optBoolean("hasNextPage", false) ?: false
                val arr = pageObj.optJSONArray("media") ?: JSONArray()
                val items = (0 until arr.length()).mapNotNull { idx ->
                    arr.optJSONObject(idx)?.let(::parseMediaObject)
                }
                hasNext to items
            }.getOrDefault(false to emptyList())
        }

        fun parseSingleMedia(rawJson: String): AniListMediaRecord? {
            return runCatching {
                val mediaObj = JSONObject(rawJson).optJSONObject("data")?.optJSONObject("Media") ?: return null
                parseMediaObject(mediaObj)
            }.getOrNull()
        }

        private fun parseMediaObject(obj: JSONObject): AniListMediaRecord? {
            val id = obj.optInt("id", -1)
            if (id <= 0) return null
            val titleObj = obj.optJSONObject("title")
            val english = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
            val romaji = titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
            val nativeTitle = titleObj?.optString("native")?.takeIf { it.isNotBlank() && it != "null" }
            val primaryTitle = english ?: romaji ?: nativeTitle ?: return null

            val synonyms = mutableListOf<String>()
            romaji?.let { if (it != primaryTitle) synonyms += it }
            nativeTitle?.let { if (it != primaryTitle) synonyms += it }
            obj.optJSONArray("synonyms")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i)?.takeIf { it.isNotBlank() && it != "null" }?.let { synonyms += it }
                }
            }

            val genres = mutableListOf<String>()
            obj.optJSONArray("genres")?.let { arr ->
                for (i in 0 until arr.length()) {
                    arr.optString(i)?.takeIf { it.isNotBlank() }?.let { genres += it }
                }
            }

            val coverObj = obj.optJSONObject("coverImage")
            val poster = coverObj?.optString("extraLarge")?.takeIf { it.isNotBlank() && it != "null" }
                ?: coverObj?.optString("large")?.takeIf { it.isNotBlank() && it != "null" }
            val banner = obj.optString("bannerImage").takeIf { it.isNotBlank() && it != "null" } ?: poster

            val score = obj.optInt("averageScore", 0).takeIf { it > 0 }?.let { it / 10.0f }
            val description = obj.optString("description", "")
                .replace(Regex("<[^>]*>"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .takeIf { it.isNotBlank() && it != "null" }

            val studioName = obj.optJSONObject("studios")
                ?.optJSONArray("nodes")
                ?.optJSONObject(0)
                ?.optString("name")
                ?.takeIf { it.isNotBlank() && it != "null" }

            return AniListMediaRecord(
                id = id,
                title = primaryTitle,
                originalTitle = romaji ?: nativeTitle ?: primaryTitle,
                aliases = synonyms.distinct(),
                year = obj.optInt("seasonYear", 0).takeIf { it > 1950 },
                episodes = obj.optInt("episodes", 0).takeIf { it > 0 },
                durationMinutes = obj.optInt("duration", 0).takeIf { it > 0 },
                ratingOutOfTen = score,
                overview = description,
                genres = genres,
                posterUrl = poster,
                backdropUrl = banner,
                studio = studioName
            )
        }
    }

    data class AniListMediaRecord(
        val id: Int,
        val title: String,
        val originalTitle: String,
        val aliases: List<String>,
        val year: Int?,
        val episodes: Int?,
        val durationMinutes: Int?,
        val ratingOutOfTen: Float?,
        val overview: String?,
        val genres: List<String>,
        val posterUrl: String?,
        val backdropUrl: String?,
        val studio: String?
    )

    // -------------------------------------------------------------------------
    // DiscoverySource Implementation
    // -------------------------------------------------------------------------

    override suspend fun search(query: String, filters: SearchFilters): SourceResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        if (filters.mediaType != null && filters.mediaType != MediaType.ANIME) {
            return@withContext SourceResult(
                sourceId = sourceId,
                sourceDisplayName = displayName,
                items = emptyList(),
                totalFound = 0,
                page = filters.page,
                hasMore = false,
                latencyMs = 1L
            )
        }

        val variables = JSONObject().apply {
            put("page", filters.page.coerceAtLeast(1))
            put("perPage", filters.pageSize.coerceIn(5, 25))
            if (query.isNotBlank()) put("search", query.trim())
            if (filters.year != null) put("year", filters.year)
        }

        val rawJson = executeGraphQl(SEARCH_MEDIA_QUERY, variables)
        val (hasNext, records) = parseSearchPage(rawJson)
        val items = records.map { rec ->
            SourceItem(
                itemId = "anilist_${rec.id}",
                sourceId = sourceId,
                sourceDisplayName = displayName,
                title = rec.title,
                rawReleaseFilename = rec.title,
                mediaType = MediaType.ANIME,
                year = rec.year,
                posterUrl = rec.posterUrl,
                backdropUrl = rec.backdropUrl,
                overview = rec.overview,
                genres = rec.genres,
                rating = rec.ratingOutOfTen,
                authorized = true
            )
        }

        SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = items,
            totalFound = items.size,
            page = filters.page,
            hasMore = hasNext,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? = withContext(Dispatchers.IO) {
        val numericId = itemId.removePrefix("anilist_").toIntOrNull() ?: return@withContext null
        val variables = JSONObject().put("id", numericId)
        val raw = runCatching { executeGraphQl(MEDIA_BY_ID_QUERY, variables) }.getOrNull() ?: return@withContext null
        val rec = parseSingleMedia(raw) ?: return@withContext null
        SourceItem(
            itemId = "anilist_${rec.id}",
            sourceId = sourceId,
            sourceDisplayName = displayName,
            title = rec.title,
            rawReleaseFilename = rec.title,
            mediaType = MediaType.ANIME,
            year = rec.year,
            posterUrl = rec.posterUrl,
            backdropUrl = rec.backdropUrl,
            overview = rec.overview,
            genres = rec.genres,
            rating = rec.ratingOutOfTen,
            authorized = true
        )
    }

    override suspend fun healthCheck(): SourceHealth = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        try {
            val res = search("", SearchFilters(page = 1, pageSize = 1, mediaType = MediaType.ANIME))
            SourceHealth(
                sourceId = sourceId,
                displayName = displayName,
                isHealthy = res.isSuccess,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                statusMessage = "Online (AniList GraphQL • ${res.items.size} sample)"
            )
        } catch (t: Throwable) {
            SourceHealth(
                sourceId = sourceId,
                displayName = displayName,
                isHealthy = false,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                statusMessage = t.message ?: "Unreachable"
            )
        }
    }

    // -------------------------------------------------------------------------
    // MetadataProvider Implementation
    // -------------------------------------------------------------------------

    override suspend fun searchCandidates(
        normalizedTitle: String,
        year: Int?,
        mediaType: MediaType
    ): List<MetadataCandidate> = withContext(Dispatchers.IO) {
        if (normalizedTitle.isBlank()) return@withContext emptyList()
        if (mediaType != MediaType.ANIME && mediaType != MediaType.TV_SERIES) return@withContext emptyList()

        val variables = JSONObject().apply {
            put("page", 1)
            put("perPage", 8)
            put("search", normalizedTitle)
            if (year != null) put("year", year)
        }

        val raw = runCatching { executeGraphQl(SEARCH_MEDIA_QUERY, variables) }.getOrNull() ?: return@withContext emptyList()
        val (_, records) = parseSearchPage(raw)
        records.map { it.toMetadataCandidate() }
    }

    override suspend fun fetchFullMetadata(
        externalId: String,
        mediaType: MediaType
    ): MetadataCandidate? = withContext(Dispatchers.IO) {
        val numericId = externalId.removePrefix("anilist_").toIntOrNull() ?: return@withContext null
        val variables = JSONObject().put("id", numericId)
        val raw = runCatching { executeGraphQl(MEDIA_BY_ID_QUERY, variables) }.getOrNull() ?: return@withContext null
        parseSingleMedia(raw)?.toMetadataCandidate()
    }

    private fun AniListMediaRecord.toMetadataCandidate(): MetadataCandidate {
        val seasons = if ((episodes ?: 0) > 0) {
            listOf(
                MetadataSeasonCandidate(
                    seasonNumber = 1,
                    title = "Season 1",
                    episodeCount = episodes ?: 0,
                    posterUrl = posterUrl.orEmpty()
                )
            )
        } else {
            emptyList()
        }
        return MetadataCandidate(
            externalId = "anilist_$id",
            providerId = providerId,
            title = title,
            originalTitle = originalTitle,
            releaseYear = year,
            mediaType = MediaType.ANIME,
            posterUrl = posterUrl.orEmpty(),
            backdropUrl = backdropUrl.orEmpty(),
            synopsis = overview.orEmpty(),
            rating = ratingOutOfTen ?: 0f,
            runtimeMinutes = durationMinutes ?: 0,
            genres = genres,
            totalEpisodes = episodes,
            seasons = seasons
        )
    }

    private suspend fun executeGraphQl(query: String, variables: JSONObject): String {
        graphqlExecutor?.let { return it(query, variables) }

        val check = SourceUrlValidator.validateRemoteSourceUrl(
            rawUrl = ENDPOINT,
            allowedHosts = ALLOWED_HOSTS,
            requireHttps = true
        )
        require(check.isValid) { check.reason ?: "Blocked AniList endpoint" }

        val payload = JSONObject()
            .put("query", query)
            .put("variables", variables)
            .toString()

        return RetryPolicy.execute(maxAttempts = 2) {
            val req = Request.Builder()
                .url(ENDPOINT)
                .header("User-Agent", "AeroPlayer/${BuildConfig.VERSION_NAME} (OpenMediaDiscover)")
                .header("Accept", "application/json")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val retryAfter = resp.header("Retry-After")?.toLongOrNull()
                    throw HttpStatusException(resp.code, "AniList HTTP ${resp.code}", retryAfter)
                }
                resp.body?.string().orEmpty()
            }
        }
    }
}
