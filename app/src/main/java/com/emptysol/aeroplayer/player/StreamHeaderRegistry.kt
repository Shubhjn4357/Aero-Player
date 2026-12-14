package com.emptysol.aeroplayer.player

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Thread-safe, sanitized per-URL HTTP header registry used by both Media3 ExoPlayer
 * and LibVLC when playing streams from self-hosted servers (e.g. Jellyfin X-Emby-Token)
 * or declarative JSON stream providers that require custom Referer / Authorization headers.
 *
 * Security:
 * - Strictly strips CR/LF and control characters from header names and values.
 * - Validates header names against RFC-7230 token characters.
 * - Caps header entries per URL and total tracked URLs to prevent memory abuse.
 */
object StreamHeaderRegistry {

    private const val MAX_URLS = 64
    private const val MAX_HEADERS_PER_URL = 16
    private const val MAX_HEADER_VALUE_LEN = 2048

    private val HEADER_NAME_REGEX = Regex("^[A-Za-z0-9!#$%&'*+.^_`|~-]{1,64}$")

    private val headersByUrl = ConcurrentHashMap<String, Map<String, String>>()
    private val insertionOrder = java.util.Collections.synchronizedList(mutableListOf<String>())

    fun sanitizeHeaders(raw: Map<String, String>?): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        val clean = LinkedHashMap<String, String>()
        for ((rawName, rawValue) in raw) {
            if (clean.size >= MAX_HEADERS_PER_URL) break
            val name = rawName.trim()
            if (!HEADER_NAME_REGEX.matches(name)) continue
            if (name.equals("Host", ignoreCase = true) ||
                name.equals("Content-Length", ignoreCase = true) ||
                name.equals("Transfer-Encoding", ignoreCase = true)
            ) {
                continue
            }
            val value = rawValue
                .replace("\r", "")
                .replace("\n", "")
                .filter { ch -> ch == '\t' || ch.code in 0x20..0x7E }
                .trim()
                .take(MAX_HEADER_VALUE_LEN)
            if (value.isNotEmpty()) {
                clean[name] = value
            }
        }
        return clean
    }

    fun registerHeaders(url: String, headers: Map<String, String>) {
        val key = normalizeKey(url)
        if (key.isEmpty()) return
        val sanitized = sanitizeHeaders(headers)
        if (sanitized.isEmpty()) {
            headersByUrl.remove(key)
            insertionOrder.remove(key)
            return
        }
        headersByUrl[key] = sanitized
        synchronized(insertionOrder) {
            insertionOrder.remove(key)
            insertionOrder.add(key)
            while (insertionOrder.size > MAX_URLS) {
                val oldest = insertionOrder.removeAt(0)
                headersByUrl.remove(oldest)
            }
        }
    }

    fun getHeadersForUrl(url: String?): Map<String, String> {
        val key = normalizeKey(url ?: return emptyMap())
        if (key.isEmpty()) return emptyMap()
        headersByUrl[key]?.let { return it }
        // Fallback match ignoring query string if the exact URL has query parameters appended by redirects
        val base = key.substringBefore('?')
        return headersByUrl.entries.firstOrNull { it.key.substringBefore('?') == base }?.value ?: emptyMap()
    }

    fun clearForUrl(url: String) {
        val key = normalizeKey(url)
        headersByUrl.remove(key)
        insertionOrder.remove(key)
    }

    fun clearAll() {
        headersByUrl.clear()
        insertionOrder.clear()
    }

    private fun normalizeKey(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return ""
        return trimmed
    }

    fun findHeaderIgnoreCase(headers: Map<String, String>, targetName: String): String? {
        val lower = targetName.lowercase(Locale.ROOT)
        return headers.entries.firstOrNull { it.key.lowercase(Locale.ROOT) == lower }?.value
    }
}
