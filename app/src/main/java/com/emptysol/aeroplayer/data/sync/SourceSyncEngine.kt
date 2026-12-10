package com.emptysol.aeroplayer.data.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.core.security.SourceRateLimiter
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceObservationEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceSyncRunEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceSyncStateEntity
import com.emptysol.aeroplayer.data.database.catalogue.MediaHubDao
import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.data.sources.AniListConnector
import com.emptysol.aeroplayer.data.sources.BlenderStudioDiscoverySource
import com.emptysol.aeroplayer.data.sources.DiscoverySource
import com.emptysol.aeroplayer.data.sources.InternetArchiveDiscoverySource
import com.emptysol.aeroplayer.data.sources.PublicDomainCatalogDiscoverySource
import com.emptysol.aeroplayer.data.sources.SearchFilters
import com.emptysol.aeroplayer.data.sources.SourceItem
import com.emptysol.aeroplayer.data.sources.TmdbDiscoverySource
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.model.ReleaseItem
import com.emptysol.aeroplayer.domain.repository.ICatalogueRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.TimeUnit

data class SourceSyncSummary(
    val sourceId: String,
    val status: String,
    val itemsFetched: Int,
    val itemsIngested: Int,
    val errorMessage: String? = null
)

/**
 * Phase 8 Background & Manual Source Synchronization Coordinator:
 * - Isolates failures per source (supervisorScope) so one outage never aborts other sources.
 * - Uses an explicit bounded `for` loop with `break` on empty pages / `!hasMore`.
 * - Persists per-category cursor state ONLY AFTER Room transactional ingestion commits.
 * - Records per-source availability/seeder observations and sync run diagnostics in Room.
 */
class SourceSyncCoordinator(
    private val sources: List<DiscoverySource>,
    private val catalogueRepository: ICatalogueRepository,
    private val mediaHubDao: MediaHubDao,
    private val rateLimiter: SourceRateLimiter = SourceRateLimiter()
) {

    suspend fun syncAllSources(
        categories: List<MediaType> = listOf(MediaType.MOVIE, MediaType.TV_SERIES, MediaType.ANIME),
        maxPagesPerCategory: Int = 2,
        nowMs: Long = System.currentTimeMillis()
    ): List<SourceSyncSummary> = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        supervisorScope {
            sources.map { source ->
                async {
                    syncSingleSource(
                        source = source,
                        categories = categories,
                        maxPagesPerCategory = maxPagesPerCategory,
                        nowMs = nowMs
                    )
                }
            }.awaitAll()
        }
    }

    suspend fun syncSingleSource(
        source: DiscoverySource,
        categories: List<MediaType> = listOf(MediaType.MOVIE, MediaType.ANIME),
        maxPagesPerCategory: Int = 2,
        nowMs: Long = System.currentTimeMillis()
    ): SourceSyncSummary {
        val runStarted = nowMs
        var totalFetched = 0
        var totalIngested = 0
        var lastError: String? = null

        try {
            for (mediaType in categories) {
                val categoryKey = mediaType.name
                val prevState = mediaHubDao.getSyncState(source.sourceId, categoryKey)
                if (prevState != null && prevState.backoffUntilMs > nowMs) {
                    continue
                }

                val startPage = prevState?.cursorToken?.toIntOrNull()?.coerceAtLeast(1) ?: 1

                for (pageOffset in 0 until maxPagesPerCategory.coerceAtLeast(1)) {
                    val page = startPage + pageOffset
                    if (!rateLimiter.tryAcquire(source.sourceId, maxRequestsPerMinute = 30)) {
                        lastError = "Rate limited"
                        break
                    }

                    val result = source.search(
                        query = "",
                        filters = SearchFilters(mediaType = mediaType, page = page, pageSize = 20)
                    )

                    if (!result.isSuccess) {
                        lastError = result.errorMessage ?: "Source returned error"
                        val failures = (prevState?.consecutiveFailures ?: 0) + 1
                        val backoffMs = (failures * 60_000L).coerceAtMost(30 * 60_000L)
                        mediaHubDao.upsertSyncState(
                            CatalogueSourceSyncStateEntity(
                                id = "${source.sourceId}_$categoryKey",
                                sourceId = source.sourceId,
                                categoryKey = categoryKey,
                                cursorToken = prevState?.cursorToken,
                                lastSyncAtMs = System.currentTimeMillis(),
                                lastSuccessAtMs = prevState?.lastSuccessAtMs ?: 0L,
                                consecutiveFailures = failures,
                                backoffUntilMs = System.currentTimeMillis() + backoffMs
                            )
                        )
                        break
                    }

                    if (result.items.isEmpty()) {
                        // Reset cursor back to page 1 after reaching end of catalog
                        mediaHubDao.upsertSyncState(
                            CatalogueSourceSyncStateEntity(
                                id = "${source.sourceId}_$categoryKey",
                                sourceId = source.sourceId,
                                categoryKey = categoryKey,
                                cursorToken = "1",
                                lastSyncAtMs = System.currentTimeMillis(),
                                lastSuccessAtMs = System.currentTimeMillis(),
                                consecutiveFailures = 0,
                                backoffUntilMs = 0L
                            )
                        )
                        break
                    }

                    totalFetched += result.items.size
                    val ingestedCount = ingestPageAndObservations(result.items, source.sourceId)
                    totalIngested += ingestedCount

                    // Persist cursor ONLY AFTER transactional ingestion succeeds
                    val nextCursor = if (result.hasMore) (page + 1).toString() else "1"
                    mediaHubDao.upsertSyncState(
                        CatalogueSourceSyncStateEntity(
                            id = "${source.sourceId}_$categoryKey",
                            sourceId = source.sourceId,
                            categoryKey = categoryKey,
                            cursorToken = nextCursor,
                            lastSyncAtMs = System.currentTimeMillis(),
                            lastSuccessAtMs = System.currentTimeMillis(),
                            consecutiveFailures = 0,
                            backoffUntilMs = 0L
                        )
                    )

                    if (!result.hasMore) break
                }
            }

            val status = when {
                lastError == null -> "SUCCESS"
                totalIngested > 0 -> "PARTIAL"
                else -> "FAILED"
            }

            mediaHubDao.insertSyncRun(
                CatalogueSourceSyncRunEntity(
                    id = "sync_${UUID.randomUUID().toString().take(12)}",
                    sourceId = source.sourceId,
                    startedAtMs = runStarted,
                    finishedAtMs = System.currentTimeMillis(),
                    status = status,
                    itemsFetched = totalFetched,
                    itemsIngested = totalIngested,
                    errorMessage = lastError
                )
            )

            return SourceSyncSummary(
                sourceId = source.sourceId,
                status = status,
                itemsFetched = totalFetched,
                itemsIngested = totalIngested,
                errorMessage = lastError
            )
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            val msg = t.message ?: t::class.simpleName ?: "Sync failed"
            mediaHubDao.insertSyncRun(
                CatalogueSourceSyncRunEntity(
                    id = "sync_${UUID.randomUUID().toString().take(12)}",
                    sourceId = source.sourceId,
                    startedAtMs = runStarted,
                    finishedAtMs = System.currentTimeMillis(),
                    status = "FAILED",
                    itemsFetched = totalFetched,
                    itemsIngested = totalIngested,
                    errorMessage = msg
                )
            )
            return SourceSyncSummary(
                sourceId = source.sourceId,
                status = "FAILED",
                itemsFetched = totalFetched,
                itemsIngested = totalIngested,
                errorMessage = msg
            )
        }
    }

    private suspend fun ingestPageAndObservations(
        items: List<SourceItem>,
        sourceId: String
    ): Int {
        val mediaItems = mutableListOf<MediaItem>()
        val releases = mutableListOf<ReleaseItem>()
        val observations = mutableListOf<CatalogueSourceObservationEntity>()
        val observedAt = System.currentTimeMillis()

        for (item in items) {
            val parsed = ReleaseFilenameParser.parse(item.rawReleaseFilename.ifBlank { item.title })
            val title = item.title.ifBlank { parsed.title }
            val year = item.year ?: parsed.year
            val mediaId = CatalogueDeduplicator.computeCanonicalMediaKey(
                title = title,
                year = year,
                mediaType = item.mediaType
            )
            val normHash = CatalogueDeduplicator.normalizeInfoHash(item.infoHash ?: item.magnetOrTorrentUrl)
            val releaseId = if (normHash != null) {
                "rel_${normHash}_${item.season ?: parsed.season ?: 0}_${item.episode ?: parsed.episode ?: 0}"
            } else {
                "rel_${sourceId}_${item.itemId}"
            }

            mediaItems += MediaItem(
                id = mediaId,
                metadataId = if (item.itemId.startsWith("anilist_") || item.itemId.startsWith("tmdb_")) item.itemId else null,
                metadataProvider = sourceId,
                title = title,
                normalizedTitle = ReleaseFilenameParser.normalizeTitleForMatching(title),
                mediaType = item.mediaType,
                year = year,
                posterUrl = item.posterUrl,
                backdropUrl = item.backdropUrl,
                overview = item.overview,
                genres = item.genres,
                rating = item.rating
            )

            releases += ReleaseItem(
                id = releaseId,
                mediaId = mediaId,
                infoHash = normHash,
                sourceId = sourceId,
                title = title,
                rawFilename = item.rawReleaseFilename,
                season = item.season ?: parsed.season,
                episode = item.episode ?: parsed.episode,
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
                authorized = item.authorized
            )

            observations += CatalogueSourceObservationEntity(
                id = "obs_${releaseId}_${sourceId}_$observedAt",
                releaseId = releaseId,
                sourceId = sourceId,
                seeders = item.seeders,
                leechers = null,
                observedAtMs = observedAt,
                isAvailable = true
            )
        }

        catalogueRepository.upsertDiscoveredBatch(
            mediaItems = mediaItems,
            releases = releases
        )

        // Persist per-source observations after releases exist in Room
        runCatching {
            mediaHubDao.insertObservations(observations)
        }

        return mediaItems.size
    }
}

/**
 * WorkManager CoroutineWorker for periodic & manual background catalog sync.
 */
class SourceSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        return try {
            val db = AppDatabase.getDatabase(applicationContext)
            val repo = CatalogueRepository(db.catalogueDao())
            val sources = buildList<DiscoverySource> {
                add(BlenderStudioDiscoverySource())
                add(PublicDomainCatalogDiscoverySource())
                add(InternetArchiveDiscoverySource())
                add(AniListConnector())
                val tmdb = TmdbDiscoverySource()
                if (tmdb.isConfigured()) add(tmdb)
            }
            val coordinator = SourceSyncCoordinator(
                sources = sources,
                catalogueRepository = repo,
                mediaHubDao = db.mediaHubDao()
            )
            coordinator.syncAllSources(maxPagesPerCategory = 1)
            Result.success()
        } catch (ce: CancellationException) {
            throw ce
        } catch (_: Throwable) {
            Result.retry()
        }
    }

    companion object {
        const val PERIODIC_WORK_NAME = "aero_catalog_periodic_sync"
        const val IMMEDIATE_WORK_NAME = "aero_catalog_immediate_sync"

        fun schedulePeriodicSync(context: Context, repeatIntervalHours: Long = 12L) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .setRequiresBatteryNotLow(true)
                .build()

            val request = PeriodicWorkRequestBuilder<SourceSyncWorker>(
                repeatIntervalHours.coerceAtLeast(1L),
                TimeUnit.HOURS
            )
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniquePeriodicWork(
                    PERIODIC_WORK_NAME,
                    ExistingPeriodicWorkPolicy.KEEP,
                    request
                )
        }

        fun enqueueImmediateSync(context: Context) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(NetworkType.CONNECTED)
                .build()

            val request = OneTimeWorkRequestBuilder<SourceSyncWorker>()
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context.applicationContext)
                .enqueueUniqueWork(
                    IMMEDIATE_WORK_NAME,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
        }
    }
}
