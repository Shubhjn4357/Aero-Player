package com.emptysol.aeroplayer.openscreen

import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.util.concurrent.ConcurrentHashMap

/**
 * Native Kotlin translation of openScreen's `src/utils/apiCache.ts`.
 * Provides thread-safe TTL in-memory caching and in-flight request deduplication
 * so rapid category/tab switching never hammers Jikan, AniList, or TMDB.
 */
object OpenScreenApiCache {

    private data class CacheEntry(
        val value: Any,
        val expiresAtMs: Long
    )

    private val cache = ConcurrentHashMap<String, CacheEntry>()
    private val inFlight = ConcurrentHashMap<String, Deferred<Any?>>()

    @Suppress("UNCHECKED_CAST")
    suspend fun <T : Any> cachedFetch(
        key: String,
        ttlMs: Long = DEFAULT_TTL_MS,
        nowMs: () -> Long = { System.currentTimeMillis() },
        fetcher: suspend () -> T
    ): T {
        val current = nowMs()
        val existing = cache[key]
        if (existing != null && existing.expiresAtMs > current) {
            return existing.value as T
        }

        val activeDeferred = inFlight[key]
        if (activeDeferred != null && activeDeferred.isActive) {
            val shared = runCatching { activeDeferred.await() as? T }.getOrNull()
            if (shared != null) return shared
        }

        return coroutineScope {
            val deferred = async {
                val result = fetcher()
                if (result !is Collection<*> || result.isNotEmpty()) {
                    cache[key] = CacheEntry(value = result, expiresAtMs = nowMs() + ttlMs)
                }
                result as Any
            }
            inFlight[key] = deferred
            try {
                deferred.await() as T
            } finally {
                inFlight.remove(key, deferred)
            }
        }
    }

    fun invalidate(key: String) {
        cache.remove(key)
    }

    fun clearAll() {
        cache.clear()
    }

    const val DEFAULT_TTL_MS = 15L * 60L * 1000L // 15 minutes
    const val LONG_TTL_MS = 2L * 60L * 60L * 1000L // 2 hours
}
