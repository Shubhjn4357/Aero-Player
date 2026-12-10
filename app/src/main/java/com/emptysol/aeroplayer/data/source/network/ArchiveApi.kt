package com.emptysol.aeroplayer.data.source.network

import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.core.security.HttpStatusException
import com.emptysol.aeroplayer.core.security.RetryPolicy
import com.emptysol.aeroplayer.core.security.SourceRateLimiter
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.data.source.dto.ArchiveDtoParser
import com.emptysol.aeroplayer.data.source.dto.ArchiveMetadataResponse
import com.emptysol.aeroplayer.data.source.dto.ArchiveSearchResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Shared OkHttp client factory configured with explicit connect/read/write timeouts
 * and consistent AeroPlayer User-Agent headers.
 */
object HttpClientFactory {

    fun create(): OkHttpClient {
        return OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
}

/**
 * Documented Internet Archive Search & Metadata API client:
 * - Validates identifiers against `[A-Za-z0-9_-]{1,100}` to prevent path injection.
 * - Enforces HTTPS + host allowlisting (`archive.org`) via [SourceUrlValidator].
 * - Applies per-source rate limiting and exponential backoff via [RetryPolicy].
 */
class ArchiveApi(
    private val client: OkHttpClient = HttpClientFactory.create(),
    private val rateLimiter: SourceRateLimiter = SourceRateLimiter(),
    private val httpGetExecutor: (suspend (url: String) -> String)? = null
) {

    companion object {
        const val SOURCE_ID = "internet_archive"
        private const val SEARCH_ENDPOINT = "https://archive.org/advancedsearch.php"
        private const val METADATA_BASE = "https://archive.org/metadata"
        private val ALLOWED_HOSTS = setOf("archive.org")
        val IDENTIFIER_REGEX = Regex("^[A-Za-z0-9_-]{1,100}$")
    }

    suspend fun search(
        query: String,
        page: Int = 1,
        pageSize: Int = 30
    ): ArchiveSearchResponse = withContext(Dispatchers.IO) {
        require(query.isNotBlank()) { "Search query cannot be blank" }
        require(page >= 1) { "Page must be >= 1" }
        val safePageSize = pageSize.coerceIn(1, 50)

        val url = SEARCH_ENDPOINT.toHttpUrl().newBuilder()
            .addQueryParameter("q", query.trim())
            .addQueryParameter("fl[]", "identifier")
            .addQueryParameter("fl[]", "title")
            .addQueryParameter("fl[]", "description")
            .addQueryParameter("fl[]", "creator")
            .addQueryParameter("fl[]", "year")
            .addQueryParameter("fl[]", "mediatype")
            .addQueryParameter("fl[]", "licenseurl")
            .addQueryParameter("rows", safePageSize.toString())
            .addQueryParameter("page", page.toString())
            .addQueryParameter("output", "json")
            .build()
            .toString()

        val body = executeGet(url)
        ArchiveDtoParser.parseSearchResponse(body)
    }

    suspend fun getMetadata(
        identifier: String
    ): ArchiveMetadataResponse = withContext(Dispatchers.IO) {
        val cleanId = identifier.trim()
        require(IDENTIFIER_REGEX.matches(cleanId)) {
            "Invalid archive identifier: $identifier"
        }

        val url = "$METADATA_BASE/$cleanId"
        val body = executeGet(url)
        ArchiveDtoParser.parseMetadataResponse(body)
    }

    private suspend fun executeGet(url: String): String {
        val urlCheck = SourceUrlValidator.validateRemoteSourceUrl(
            rawUrl = url,
            allowedHosts = ALLOWED_HOSTS,
            requireHttps = true,
            requireStandardPort = true
        )
        require(urlCheck.isValid) { urlCheck.reason ?: "Blocked Archive API URL" }

        httpGetExecutor?.let { return it(url) }

        if (!rateLimiter.tryAcquire(SOURCE_ID, maxRequestsPerMinute = 45)) {
            throw HttpStatusException(429, "Local rate limit exceeded for $SOURCE_ID", retryAfterSeconds = 2L)
        }

        return RetryPolicy.execute(maxAttempts = 3) {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", "AeroPlayer/${BuildConfig.VERSION_NAME} (AuthorizedCatalogClient)")
                .header("Accept", "application/json")
                .get()
                .build()

            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    val retryAfter = response.header("Retry-After")?.toLongOrNull()
                    if (response.code == 429 && retryAfter != null) {
                        rateLimiter.recordRateLimitCooldown(SOURCE_ID, retryAfter)
                    }
                    throw HttpStatusException(
                        statusCode = response.code,
                        message = "Archive API HTTP ${response.code}",
                        retryAfterSeconds = retryAfter
                    )
                }
                response.body?.string().orEmpty()
            }
        }
    }
}
