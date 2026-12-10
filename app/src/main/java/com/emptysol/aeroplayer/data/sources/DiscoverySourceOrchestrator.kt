package com.emptysol.aeroplayer.data.sources

import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.ReleaseItem
import com.emptysol.aeroplayer.domain.repository.ICatalogueRepository
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Phase 3 Source Registry & Concurrent Discovery Orchestrator (Specification Section 2 & Section 10.4).
 *
 * Capabilities:
 * - Enable / disable individual sources at runtime.
 * - Source-specific timeouts (`withTimeout`).
 * - Retry with exponential backoff for transient network failures.
 * - Per-source sliding-window rate limiting (`rateLimitPerMinute`).
 * - Strict error isolation (`supervisorScope` / `runCatching` per source) — one failing or timed-out
 *   source NEVER breaks the discovery screen.
 * - Concurrent search across all enabled sources on `LayerDispatchers.discoverNetworkDispatcher`.
 * - TTL result caching & live source health telemetry.
 * - Automatic normalization, 4-level deduplication, source attribution, and optional persistence
 *   into the Phase 2 `ICatalogueRepository` Room database.
 */
class DiscoverySourceOrchestrator(
    private val catalogueRepository: ICatalogueRepository? = null,
    private val dispatcher: CoroutineDispatcher = LayerDispatchers.discoverNetworkDispatcher,
    private val cacheTtlMs: Long = 120_000L
) {
    private data class RegisteredSourceEntry(
        val source: DiscoverySource,
        var config: SourceRegistrationConfig
    )

    private data class CachedResultEntry(
        val result: SourceResult,
        val cachedAtMs: Long
    )

    private val sources = ConcurrentHashMap<String, RegisteredSourceEntry>()
    private val requestTimestampsBySource = ConcurrentHashMap<String, CopyOnWriteArrayList<Long>>()
    private val healthBySource = ConcurrentHashMap<String, SourceHealth>()
    private val resultCache = ConcurrentHashMap<String, CachedResultEntry>()

    fun registerSource(
        source: DiscoverySource,
        config: SourceRegistrationConfig = SourceRegistrationConfig(sourceId = source.sourceId)
    ) {
        sources[source.sourceId] = RegisteredSourceEntry(source, config)
    }

    fun unregisterSource(sourceId: String) {
        sources.remove(sourceId)
        healthBySource.remove(sourceId)
    }

    fun setSourceEnabled(sourceId: String, enabled: Boolean) {
        sources[sourceId]?.let { entry ->
            entry.config = entry.config.copy(enabled = enabled)
        }
    }

    fun updateSourceConfig(config: SourceRegistrationConfig) {
        sources[config.sourceId]?.let { entry ->
            entry.config = config
        }
    }

    fun isSourceEnabled(sourceId: String): Boolean {
        return sources[sourceId]?.config?.enabled == true
    }

    fun getRegisteredSources(): List<Pair<DiscoverySource, SourceRegistrationConfig>> {
        return sources.values.map { it.source to it.config }.sortedBy { it.first.displayName }
    }

    fun getSourceHealthSnapshot(): Map<String, SourceHealth> {
        return healthBySource.toMap()
    }

    fun clearCache() {
        resultCache.clear()
    }

    /**
     * Executes concurrent searches across all enabled sources (or a subset of `targetSourceIds`),
     * isolating timeouts, rate limits, and errors per source, then normalizes and deduplicates
     * all results into canonical `MediaItem`s and `ReleaseItem`s.
     */
    suspend fun searchAll(
        query: String,
        filters: SearchFilters = SearchFilters(),
        targetSourceIds: Set<String>? = null,
        bypassCache: Boolean = false
    ): OrchestratedDiscoveryResponse = withContext(dispatcher) {
        val overallStartMs = System.currentTimeMillis()
        val activeEntries = sources.values.filter { entry ->
            entry.config.enabled && (targetSourceIds == null || targetSourceIds.contains(entry.source.sourceId))
        }

        val perSourceResults = coroutineScope {
            activeEntries.map { entry ->
                async {
                    executeIsolatedSourceSearch(
                        source = entry.source,
                        config = entry.config,
                        query = query,
                        filters = filters,
                        bypassCache = bypassCache
                    )
                }
            }.awaitAll()
        }

        val allMediaItems = mutableListOf<MediaItem>()
        val allReleaseItems = mutableListOf<ReleaseItem>()

        for (sourceResult in perSourceResults) {
            if (!sourceResult.isSuccess) continue
            for (item in sourceResult.items) {
                val (media, release) = convertSourceItemToDomainPair(item)
                allMediaItems.add(media)
                allReleaseItems.add(release)
            }
        }

        val deduplicated = CatalogueDeduplicator.deduplicateCatalogueBatch(
            mediaItems = allMediaItems,
            releases = allReleaseItems
        )

        if (catalogueRepository != null && deduplicated.mediaItems.isNotEmpty()) {
            val flatReleases = deduplicated.releasesByMediaId.values.flatten()
            runCatching {
                catalogueRepository.upsertDiscoveredBatch(
                    mediaItems = deduplicated.mediaItems,
                    releases = flatReleases
                )
            }
        }

        OrchestratedDiscoveryResponse(
            query = query,
            filters = filters,
            sourceResults = perSourceResults,
            mergedCatalogueItems = deduplicated.mediaItems,
            releasesByMediaId = deduplicated.releasesByMediaId,
            sourceHealthSnapshot = healthBySource.toMap(),
            totalLatencyMs = (System.currentTimeMillis() - overallStartMs).coerceAtLeast(1L)
        )
    }

    suspend fun refreshAllHealthChecks(): Map<String, SourceHealth> = withContext(dispatcher) {
        val entries = sources.values.toList()
        coroutineScope {
            entries.map { entry ->
                async {
                    val health = try {
                        withTimeout(entry.config.timeoutMs) {
                            entry.source.healthCheck()
                        }
                    } catch (t: Throwable) {
                        SourceHealth(
                            sourceId = entry.source.sourceId,
                            displayName = entry.source.displayName,
                            isHealthy = false,
                            latencyMs = entry.config.timeoutMs,
                            statusMessage = "Health check failed: ${t.message ?: t::class.simpleName}"
                        )
                    }
                    healthBySource[entry.source.sourceId] = health
                    health
                }
            }.awaitAll()
        }
        healthBySource.toMap()
    }

    private suspend fun executeIsolatedSourceSearch(
        source: DiscoverySource,
        config: SourceRegistrationConfig,
        query: String,
        filters: SearchFilters,
        bypassCache: Boolean
    ): SourceResult {
        val cacheKey = "${source.sourceId}|${query.trim().lowercase()}|$filters"
        val now = System.currentTimeMillis()

        if (!bypassCache) {
            val cached = resultCache[cacheKey]
            if (cached != null && (now - cached.cachedAtMs) <= cacheTtlMs) {
                return cached.result.copy(fromCache = true)
            }
        }

        if (!acquireRateLimitPermit(source.sourceId, config.rateLimitPerMinute, now)) {
            val rateLimitedHealth = SourceHealth(
                sourceId = source.sourceId,
                displayName = source.displayName,
                isHealthy = true,
                latencyMs = 0L,
                statusMessage = "Rate limited (${config.rateLimitPerMinute}/min)"
            )
            healthBySource[source.sourceId] = rateLimitedHealth
            return SourceResult(
                sourceId = source.sourceId,
                sourceDisplayName = source.displayName,
                items = emptyList(),
                errorMessage = "Rate limit exceeded (${config.rateLimitPerMinute} requests/min)"
            )
        }

        var attempt = 0
        var lastError: Throwable? = null
        val startMs = System.currentTimeMillis()

        while (attempt <= config.maxRetries) {
            try {
                val rawResult = withTimeout(config.timeoutMs) {
                    source.search(query, filters)
                }
                val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
                val attributedItems = rawResult.items.map {
                    it.copy(sourceId = source.sourceId, sourceDisplayName = source.displayName)
                }
                val finalResult = rawResult.copy(
                    sourceId = source.sourceId,
                    sourceDisplayName = source.displayName,
                    items = attributedItems,
                    latencyMs = latency
                )
                resultCache[cacheKey] = CachedResultEntry(finalResult, System.currentTimeMillis())
                healthBySource[source.sourceId] = SourceHealth(
                    sourceId = source.sourceId,
                    displayName = source.displayName,
                    isHealthy = true,
                    latencyMs = latency,
                    statusMessage = "OK (${finalResult.items.size} items in ${latency}ms)"
                )
                return finalResult
            } catch (t: Throwable) {
                lastError = t
                attempt++
                if (attempt <= config.maxRetries) {
                    val backoff = config.initialBackoffMs * (1L shl (attempt - 1))
                    delay(backoff)
                }
            }
        }

        val failedLatency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
        val errMsg = lastError?.message ?: lastError?.javaClass?.simpleName ?: "Source error"
        healthBySource[source.sourceId] = SourceHealth(
            sourceId = source.sourceId,
            displayName = source.displayName,
            isHealthy = false,
            latencyMs = failedLatency,
            statusMessage = "Error: $errMsg"
        )
        return SourceResult(
            sourceId = source.sourceId,
            sourceDisplayName = source.displayName,
            items = emptyList(),
            latencyMs = failedLatency,
            errorMessage = errMsg
        )
    }

    private fun acquireRateLimitPermit(sourceId: String, maxPerMinute: Int, nowMs: Long): Boolean {
        if (maxPerMinute <= 0) return false
        val list = requestTimestampsBySource.getOrPut(sourceId) { CopyOnWriteArrayList() }
        val cutoff = nowMs - 60_000L
        list.removeAll { it < cutoff }
        if (list.size >= maxPerMinute) {
            return false
        }
        list.add(nowMs)
        return true
    }

    private fun convertSourceItemToDomainPair(item: SourceItem): Pair<MediaItem, ReleaseItem> {
        val parsed = ReleaseFilenameParser.parse(item.rawReleaseFilename.ifBlank { item.title })
        val resolvedTitle = item.title.ifBlank { parsed.title }
        val resolvedYear = item.year ?: parsed.year
        val canonicalMediaId = CatalogueDeduplicator.computeCanonicalMediaKey(
            title = resolvedTitle,
            year = resolvedYear,
            mediaType = item.mediaType
        )
        val normHash = CatalogueDeduplicator.normalizeInfoHash(item.infoHash ?: item.magnetOrTorrentUrl)
        val seasonNum = item.season ?: parsed.season
        val episodeNum = item.episode ?: parsed.episode
        val releaseId = if (normHash != null) {
            "rel_${normHash}_${seasonNum ?: 0}_${episodeNum ?: 0}"
        } else {
            "rel_${item.sourceId}_${item.itemId}"
        }

        val mediaItem = MediaItem(
            id = canonicalMediaId,
            metadataId = null,
            title = resolvedTitle,
            normalizedTitle = ReleaseFilenameParser.normalizeTitleForMatching(resolvedTitle),
            mediaType = item.mediaType,
            year = resolvedYear,
            posterUrl = item.posterUrl,
            backdropUrl = item.backdropUrl,
            overview = item.overview,
            genres = item.genres,
            rating = item.rating,
            matchConfidence = parsed.extractionConfidence.coerceAtLeast(0.75f)
        )

        val releaseItem = ReleaseItem(
            id = releaseId,
            mediaId = canonicalMediaId,
            infoHash = normHash,
            sourceId = item.sourceId,
            title = resolvedTitle,
            rawFilename = item.rawReleaseFilename,
            season = seasonNum,
            episode = episodeNum,
            additionalEpisodes = parsed.additionalEpisodes,
            isSeasonPack = item.isSeasonPack || parsed.isSeasonPack,
            quality = item.quality ?: parsed.resolution,
            codec = item.codec ?: parsed.codec,
            container = item.container ?: parsed.container,
            audio = item.audio ?: parsed.audio,
            hdrFormat = item.hdrFormat ?: parsed.hdrFormat,
            edition = item.edition ?: parsed.edition,
            releaseGroup = parsed.releaseGroup,
            fileSize = item.fileSizeBytes,
            seeders = item.seeders,
            streamUrl = item.streamUrl,
            magnetOrTorrentUrl = item.magnetOrTorrentUrl,
            subtitleUrl = item.subtitleUrl,
            extractionConfidence = parsed.extractionConfidence,
            authorized = item.authorized
        )

        return mediaItem to releaseItem
    }
}
