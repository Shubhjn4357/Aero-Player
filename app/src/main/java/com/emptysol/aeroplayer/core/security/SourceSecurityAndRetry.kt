package com.emptysol.aeroplayer.core.security

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.net.InetAddress
import java.net.URI
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.min
import kotlin.random.Random

/**
 * Security validation for remote catalog/API endpoints and user-configured feeds.
 * Enforces HTTPS, rejects embedded userInfo credentials, rejects non-standard ports when strict,
 * and blocks loopback, private RFC1918, and cloud metadata / link-local hosts.
 */
object SourceUrlValidator {

    data class ValidationResult(
        val isValid: Boolean,
        val normalizedUrl: String? = null,
        val reason: String? = null
    )

    private val BLOCKED_HOSTNAMES = setOf(
        "localhost",
        "localhost.localdomain",
        "ip6-localhost",
        "ip6-loopback",
        "metadata.google.internal",
        "metadata"
    )

    fun validateRemoteSourceUrl(
        rawUrl: String,
        allowedHosts: Set<String>? = null,
        requireHttps: Boolean = true,
        requireStandardPort: Boolean = true
    ): ValidationResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isBlank()) {
            return ValidationResult(false, reason = "URL cannot be empty")
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return ValidationResult(false, reason = "Malformed URL syntax")

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (requireHttps && scheme != "https") {
            return ValidationResult(false, reason = "Only HTTPS endpoints are permitted")
        }
        if (!requireHttps && scheme != "https" && scheme != "http") {
            return ValidationResult(false, reason = "Unsupported URL scheme: $scheme")
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return ValidationResult(false, reason = "Embedded credentials in URL are not allowed")
        }

        val host = uri.host?.lowercase(Locale.ROOT)?.trim()?.trimEnd('.')
        if (host.isNullOrBlank()) {
            return ValidationResult(false, reason = "URL must include a valid host")
        }

        if (requireStandardPort && uri.port != -1) {
            val expected = if (scheme == "https") 443 else 80
            if (uri.port != expected) {
                return ValidationResult(false, reason = "Non-standard port ${uri.port} is blocked")
            }
        }

        if (isPrivateOrLocalHost(host)) {
            return ValidationResult(false, reason = "Loopback, private, or link-local host blocked: $host")
        }

        if (allowedHosts != null && allowedHosts.isNotEmpty()) {
            val normalizedAllowed = allowedHosts.map { it.lowercase(Locale.ROOT).trim() }.toSet()
            if (host !in normalizedAllowed) {
                return ValidationResult(false, reason = "Host '$host' is not in the authorized host allowlist")
            }
        }

        return ValidationResult(isValid = true, normalizedUrl = uri.normalize().toString())
    }

    /**
     * Validation specifically for user-configured self-hosted media servers (e.g. Jellyfin, Seanime).
     * Allows user's LAN RFC1918 addresses and custom ports (such as :8096 or :43211),
     * while still strictly blocking cloud metadata hosts (169.254.169.254, metadata.google.internal),
     * wildcard 0.0.0.0, embedded URL credentials, and non-HTTP schemes.
     */
    fun validateSelfHostedServerUrl(rawUrl: String): ValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isBlank()) {
            return ValidationResult(false, reason = "Server URL cannot be empty")
        }
        val uri = runCatching { URI(trimmed) }.getOrNull()
            ?: return ValidationResult(false, reason = "Malformed server URL syntax")

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        if (scheme != "http" && scheme != "https") {
            return ValidationResult(false, reason = "Server URL must start with http:// or https://")
        }
        if (!uri.userInfo.isNullOrBlank()) {
            return ValidationResult(false, reason = "Do not embed credentials inside the URL")
        }
        val host = uri.host?.lowercase(Locale.ROOT)?.trim()?.trimEnd('.')
        if (host.isNullOrBlank()) {
            return ValidationResult(false, reason = "Server URL must include a valid host or LAN IP")
        }
        if (uri.port != -1 && uri.port !in 1..65535) {
            return ValidationResult(false, reason = "Invalid port number")
        }
        if (isCloudMetadataOrWildcardHost(host)) {
            return ValidationResult(false, reason = "Blocked metadata or invalid host: $host")
        }
        return ValidationResult(isValid = true, normalizedUrl = uri.normalize().toString().trimEnd('/'))
    }

    fun isCloudMetadataOrWildcardHost(host: String): Boolean {
        val clean = host.lowercase(Locale.ROOT).removeSurrounding("[", "]")
        if (clean == "metadata.google.internal" || clean == "metadata" || clean == "0.0.0.0" || clean == "::") {
            return true
        }
        val ipv4Parts = clean.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            if (a == 0) return true
            if (a == 169 && b == 254) return true
        }
        if (clean.startsWith("fe80:")) return true
        return false
    }

    fun isPrivateOrLocalHost(host: String): Boolean {
        val clean = host.lowercase(Locale.ROOT).removeSurrounding("[", "]")
        if (clean in BLOCKED_HOSTNAMES || clean.endsWith(".local") || clean.endsWith(".internal")) {
            return true
        }
        // Fast literal IPv4/IPv6 checks without triggering DNS
        if (clean == "::1" || clean == "0:0:0:0:0:0:0:1" || clean.startsWith("fe80:") || clean.startsWith("fc") || clean.startsWith("fd")) {
            return true
        }
        val ipv4Parts = clean.split('.')
        if (ipv4Parts.size == 4 && ipv4Parts.all { it.toIntOrNull() in 0..255 }) {
            val a = ipv4Parts[0].toInt()
            val b = ipv4Parts[1].toInt()
            if (a == 0 || a == 10 || a == 127) return true
            if (a == 169 && b == 254) return true // Link-local / cloud metadata
            if (a == 172 && b in 16..31) return true
            if (a == 192 && b == 168) return true
            if (a == 100 && b in 64..127) return true // CGNAT
            return false
        }
        // Only inspect numeric/literal addresses via InetAddress if it looks like an IP literal
        if (clean.contains(':')) {
            val addr = runCatching { InetAddress.getByName(clean) }.getOrNull() ?: return true
            if (addr.isAnyLocalAddress || addr.isLoopbackAddress || addr.isLinkLocalAddress || addr.isSiteLocalAddress) {
                return true
            }
        }
        return false
    }
}

/**
 * Validates playback URIs before passing them to Media3 ExoPlayer or LibVLC.
 */
object PlaybackSourcePolicy {

    data class PlaybackValidation(
        val allowed: Boolean,
        val reason: String? = null
    )

    fun validatePlaybackUri(rawUri: String, allowSelfHostedLan: Boolean = false): PlaybackValidation {
        val trimmed = rawUri.trim()
        if (trimmed.isBlank()) return PlaybackValidation(false, "Empty playback URI")

        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("javascript:") || lower.startsWith("data:")) {
            return PlaybackValidation(false, "Unsafe URI scheme rejected")
        }

        // Android SAF / MediaStore content URIs are explicitly permitted
        if (lower.startsWith("content://")) {
            return PlaybackValidation(true)
        }

        // Local file URIs must not contain path traversal sequences
        if (lower.startsWith("file://") || trimmed.startsWith("/")) {
            if (trimmed.contains("../") || trimmed.contains("..\\")) {
                return PlaybackValidation(false, "Path traversal sequence rejected")
            }
            return PlaybackValidation(true)
        }

        // Remote streams: validate host & block metadata endpoints
        val remoteCheck = if (allowSelfHostedLan) {
            SourceUrlValidator.validateSelfHostedServerUrl(trimmed)
        } else {
            SourceUrlValidator.validateRemoteSourceUrl(
                rawUrl = trimmed,
                allowedHosts = null,
                requireHttps = false,
                requireStandardPort = false
            )
        }
        return if (remoteCheck.isValid) {
            PlaybackValidation(true)
        } else {
            PlaybackValidation(false, remoteCheck.reason)
        }
    }
}

/**
 * HTTP status classification and exponential-backoff retry policy.
 * - Never swallows CancellationException.
 * - Never retries 400, 401, 403, 404 client errors.
 * - Honors Retry-After on HTTP 429 Too Many Requests.
 */
class HttpStatusException(
    val statusCode: Int,
    override val message: String,
    val retryAfterSeconds: Long? = null
) : Exception(message)

object RetryPolicy {

    fun isRetryableStatus(statusCode: Int): Boolean {
        return when (statusCode) {
            400, 401, 403, 404, 410, 422 -> false
            408, 429 -> true
            in 500..599 -> true
            else -> false
        }
    }

    suspend fun <T> execute(
        maxAttempts: Int = 3,
        initialDelayMs: Long = 350L,
        maxDelayMs: Long = 6_000L,
        jitterFactor: Double = 0.2,
        delayFn: suspend (Long) -> Unit = { delay(it) },
        block: suspend (attempt: Int) -> T
    ): T {
        val attempts = maxAttempts.coerceAtLeast(1)
        var lastError: Throwable? = null

        for (attempt in 1..attempts) {
            try {
                return block(attempt)
            } catch (ce: CancellationException) {
                throw ce
            } catch (http: HttpStatusException) {
                lastError = http
                if (attempt >= attempts || !isRetryableStatus(http.statusCode)) {
                    throw http
                }
                val retryDelay = if (http.statusCode == 429 && http.retryAfterSeconds != null) {
                    (http.retryAfterSeconds.coerceIn(1L, 60L)) * 1000L
                } else {
                    computeBackoffMs(attempt, initialDelayMs, maxDelayMs, jitterFactor)
                }
                delayFn(retryDelay)
            } catch (e: Exception) {
                lastError = e
                if (attempt >= attempts) throw e
                delayFn(computeBackoffMs(attempt, initialDelayMs, maxDelayMs, jitterFactor))
            }
        }
        throw lastError ?: IllegalStateException("RetryPolicy exhausted without result")
    }

    private fun computeBackoffMs(
        attempt: Int,
        initialDelayMs: Long,
        maxDelayMs: Long,
        jitterFactor: Double
    ): Long {
        val exp = initialDelayMs * (1L shl (attempt - 1).coerceAtMost(10))
        val capped = min(exp, maxDelayMs)
        if (jitterFactor <= 0.0) return capped
        val spread = (capped * jitterFactor).toLong().coerceAtLeast(1L)
        return (capped + Random.nextLong(-spread, spread + 1)).coerceAtLeast(50L)
    }
}

/**
 * Per-source sliding-window rate limiter with HTTP 429 cooldown enforcement.
 */
class SourceRateLimiter(
    private val nowMsProvider: () -> Long = { System.currentTimeMillis() }
) {
    private val requestLog = ConcurrentHashMap<String, CopyOnWriteArrayList<Long>>()
    private val cooldownUntilBySource = ConcurrentHashMap<String, Long>()

    fun tryAcquire(sourceId: String, maxRequestsPerMinute: Int): Boolean {
        val now = nowMsProvider()
        val cooldownUntil = cooldownUntilBySource[sourceId] ?: 0L
        if (now < cooldownUntil) return false
        if (maxRequestsPerMinute <= 0) return false

        val timestamps = requestLog.getOrPut(sourceId) { CopyOnWriteArrayList() }
        val windowStart = now - 60_000L
        timestamps.removeAll { it < windowStart }
        if (timestamps.size >= maxRequestsPerMinute) {
            return false
        }
        timestamps.add(now)
        return true
    }

    fun recordRateLimitCooldown(sourceId: String, retryAfterSeconds: Long) {
        val safeSec = retryAfterSeconds.coerceIn(1L, 300L)
        cooldownUntilBySource[sourceId] = nowMsProvider() + (safeSec * 1000L)
    }

    fun remainingCooldownMs(sourceId: String): Long {
        return ((cooldownUntilBySource[sourceId] ?: 0L) - nowMsProvider()).coerceAtLeast(0L)
    }
}
