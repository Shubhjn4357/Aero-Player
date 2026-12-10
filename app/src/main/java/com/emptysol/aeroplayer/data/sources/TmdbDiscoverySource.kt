package com.emptysol.aeroplayer.data.sources

import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.core.security.HttpStatusException
import com.emptysol.aeroplayer.core.security.RetryPolicy
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.data.metadata.TmdbMetadataProvider
import com.emptysol.aeroplayer.domain.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * Authorized TMDB v3 catalog discovery adapter backed by BuildConfig.TMDB_API_KEY
 * (configured via AI Studio Secrets panel). Gracefully reports "Not Configured" when
 * the API key is absent or still holds the template placeholder.
 */
class TmdbDiscoverySource(
    private val apiKeyOverride: String? = null,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
) : DiscoverySource {

    override val sourceId: String = "tmdb_catalog"
    override val displayName: String = "TMDB Movies & TV Catalog"
    override val category: SourceCategory = SourceCategory.METADATA_API

    private val allowedHosts = setOf("api.themoviedb.org")

    private fun resolveApiKey(): String {
        val raw = (apiKeyOverride ?: runCatching { BuildConfig.TMDB_API_KEY }.getOrDefault("")).trim()
        return if (raw.isBlank() || raw == "YOUR_TMDB_API_KEY" || raw == "null") "" else raw
    }

    fun isConfigured(): Boolean = resolveApiKey().isNotEmpty()

    override suspend fun search(query: String, filters: SearchFilters): SourceResult = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val key = resolveApiKey()
        if (key.isEmpty()) {
            return@withContext SourceResult(
                sourceId = sourceId,
                sourceDisplayName = displayName,
                items = emptyList(),
                totalFound = 0,
                page = filters.page,
                hasMore = false,
                latencyMs = 1L,
                errorMessage = "TMDB API key not configured (optional — add TMDB_API_KEY in Secrets)"
            )
        }

        val isBearer = key.length > 45 || key.startsWith("eyJ")
        val page = filters.page.coerceAtLeast(1)
        val endpoint = when {
            query.isNotBlank() && filters.mediaType == MediaType.MOVIE ->
                "search/movie?query=${URLEncoder.encode(query.trim(), "UTF-8")}&include_adult=false&page=$page"
            query.isNotBlank() && (filters.mediaType == MediaType.TV_SERIES || filters.mediaType == MediaType.ANIME) ->
                "search/tv?query=${URLEncoder.encode(query.trim(), "UTF-8")}&include_adult=false&page=$page"
            query.isNotBlank() ->
                "search/multi?query=${URLEncoder.encode(query.trim(), "UTF-8")}&include_adult=false&page=$page"
            filters.mediaType == MediaType.TV_SERIES -> "trending/tv/week?page=$page"
            else -> "trending/movie/week?page=$page"
        }

        val keyParam = if (isBearer) "" else "&api_key=${URLEncoder.encode(key, "UTF-8")}"
        val fullUrl = "https://api.themoviedb.org/3/$endpoint$keyParam"

        val urlCheck = SourceUrlValidator.validateRemoteSourceUrl(fullUrl, allowedHosts = allowedHosts)
        require(urlCheck.isValid) { urlCheck.reason ?: "Invalid TMDB URL" }

        val body = RetryPolicy.execute(maxAttempts = 2) {
            val reqBuilder = Request.Builder()
                .url(fullUrl)
                .header("Accept", "application/json")
                .header("User-Agent", "AeroPlayer/${BuildConfig.VERSION_NAME}")
            if (isBearer) {
                reqBuilder.header("Authorization", "Bearer $key")
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val retryAfter = resp.header("Retry-After")?.toLongOrNull()
                    throw HttpStatusException(resp.code, "TMDB HTTP ${resp.code}", retryAfter)
                }
                resp.body?.string().orEmpty()
            }
        }

        val candidates = TmdbMetadataProvider.parseTmdbSearchResults(body, filters.mediaType ?: MediaType.MOVIE)
        val items = candidates.map { cand ->
            SourceItem(
                itemId = cand.externalId,
                sourceId = sourceId,
                sourceDisplayName = displayName,
                title = cand.title,
                rawReleaseFilename = cand.title,
                mediaType = cand.mediaType,
                year = cand.releaseYear,
                posterUrl = cand.posterUrl.ifBlank { null },
                backdropUrl = cand.backdropUrl.ifBlank { null },
                overview = cand.synopsis.ifBlank { null },
                genres = cand.genres,
                rating = cand.rating.takeIf { it > 0f },
                authorized = true
            )
        }

        SourceResult(
            sourceId = sourceId,
            sourceDisplayName = displayName,
            items = items,
            totalFound = items.size,
            page = page,
            hasMore = items.size >= 15,
            latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        )
    }

    override suspend fun getDetails(itemId: String): SourceItem? {
        val provider = TmdbMetadataProvider(apiKeyOverride = apiKeyOverride)
        if (!provider.isAvailable()) return null
        val isTv = itemId.contains("_tv_")
        val detail = provider.fetchFullMetadata(itemId, if (isTv) MediaType.TV_SERIES else MediaType.MOVIE)
            ?: return null
        return SourceItem(
            itemId = detail.externalId,
            sourceId = sourceId,
            sourceDisplayName = displayName,
            title = detail.title,
            rawReleaseFilename = detail.title,
            mediaType = detail.mediaType,
            year = detail.releaseYear,
            posterUrl = detail.posterUrl.ifBlank { null },
            backdropUrl = detail.backdropUrl.ifBlank { null },
            overview = detail.synopsis.ifBlank { null },
            genres = detail.genres,
            rating = detail.rating.takeIf { it > 0f },
            authorized = true
        )
    }

    override suspend fun healthCheck(): SourceHealth {
        if (!isConfigured()) {
            return SourceHealth(
                sourceId = sourceId,
                displayName = displayName,
                isHealthy = false,
                latencyMs = 0L,
                statusMessage = "Not configured — set TMDB_API_KEY in AI Studio Secrets"
            )
        }
        val startMs = System.currentTimeMillis()
        return try {
            val res = search("", SearchFilters(page = 1, pageSize = 5))
            SourceHealth(
                sourceId = sourceId,
                displayName = displayName,
                isHealthy = res.isSuccess,
                latencyMs = (System.currentTimeMillis() - startMs).coerceAtLeast(1L),
                statusMessage = if (res.isSuccess) "Online (${res.items.size} trending items)" else (res.errorMessage ?: "Error")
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
}
