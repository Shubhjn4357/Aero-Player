package com.emptysol.aeroplayer.data.library

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.core.security.PlaybackSourcePolicy
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCustomCollectionEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueCustomCollectionItemEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDao
import com.emptysol.aeroplayer.data.database.catalogue.CataloguePendingIdentityReviewEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSearchHistoryEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceSyncRunEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueUserLibraryEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueWatchProgressEntity
import com.emptysol.aeroplayer.data.database.catalogue.CustomCollectionWithCount
import com.emptysol.aeroplayer.data.database.catalogue.LibraryItemWithMedia
import com.emptysol.aeroplayer.data.database.catalogue.MediaHubDao
import com.emptysol.aeroplayer.data.database.catalogue.WatchProgressWithMedia
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.domain.identity.TitleNormalizer
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.util.UUID

enum class WatchStatus(val label: String) {
    PLAN_TO_WATCH("Plan to Watch"),
    WATCHING("Watching"),
    COMPLETED("Completed"),
    ON_HOLD("On Hold"),
    DROPPED("Dropped")
}

/**
 * Phase 7 & 9 Room-Backed Personal Library, Custom Collections, Watch Progress,
 * Search History, SAF Local Video Importer, and JSON Backup/Restore Repository.
 */
class PersonalLibraryRepository(
    private val catalogueDao: CatalogueDao,
    private val mediaHubDao: MediaHubDao,
    private val catalogueRepository: CatalogueRepository = CatalogueRepository(catalogueDao),
    private val defaultProfileId: String = "default"
) {

    fun observeLibrary(profileId: String = defaultProfileId): Flow<List<LibraryItemWithMedia>> =
        mediaHubDao.observeLibraryWithMedia(profileId)

    fun observeLibraryByStatus(
        status: WatchStatus,
        profileId: String = defaultProfileId
    ): Flow<List<LibraryItemWithMedia>> =
        mediaHubDao.observeLibraryByStatus(profileId, status.name)

    fun observeContinueWatching(
        profileId: String = defaultProfileId,
        limit: Int = 20
    ): Flow<List<WatchProgressWithMedia>> =
        mediaHubDao.observeContinueWatching(profileId, limit)

    fun observeAllWatchProgress(
        profileId: String = defaultProfileId
    ): Flow<List<CatalogueWatchProgressEntity>> =
        mediaHubDao.observeAllWatchProgress(profileId)

    fun observeCustomCollections(profileId: String = defaultProfileId): Flow<List<CustomCollectionWithCount>> =
        mediaHubDao.observeCustomCollectionsWithCounts(profileId)

    fun observeSearchHistory(limit: Int = 15): Flow<List<CatalogueSearchHistoryEntity>> =
        mediaHubDao.observeSearchHistory(limit)

    fun observePendingIdentityReviews(): Flow<List<CataloguePendingIdentityReviewEntity>> =
        mediaHubDao.observePendingIdentityReviews()

    fun observeRecentSyncRuns(limit: Int = 20): Flow<List<CatalogueSourceSyncRunEntity>> =
        mediaHubDao.observeRecentSyncRuns(limit)

    suspend fun ensureMediaExistsInCatalogue(media: MediaItem) {
        if (catalogueDao.getMediaById(media.id) == null) {
            catalogueRepository.upsertDiscoveredBatch(
                mediaItems = listOf(media),
                releases = emptyList()
            )
        }
    }

    suspend fun upsertLibraryStatus(
        media: MediaItem,
        watchStatus: WatchStatus = WatchStatus.PLAN_TO_WATCH,
        isFavorite: Boolean? = null,
        inWatchlist: Boolean = true,
        userRating: Int? = null,
        notes: String? = null,
        profileId: String = defaultProfileId
    ) = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        ensureMediaExistsInCatalogue(media)
        val existing = mediaHubDao.getLibraryEntry(profileId, media.id)
        mediaHubDao.upsertLibraryEntry(
            CatalogueUserLibraryEntity(
                id = existing?.id ?: "${profileId}_${media.id}",
                profileId = profileId,
                mediaId = media.id,
                watchStatus = watchStatus.name,
                isFavorite = isFavorite ?: existing?.isFavorite ?: false,
                inWatchlist = inWatchlist,
                userRating = userRating ?: existing?.userRating,
                notes = notes ?: existing?.notes,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun saveWatchProgressCheckpoint(
        media: MediaItem,
        seasonNumber: Int = 0,
        episodeNumber: Int = 0,
        positionMs: Long,
        durationMs: Long,
        sourceUri: String?,
        episodeTitle: String? = null,
        profileId: String = defaultProfileId
    ) = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        ensureMediaExistsInCatalogue(media)
        val safePos = positionMs.coerceAtLeast(0L)
        val safeDur = durationMs.coerceAtLeast(0L)
        val completed = safeDur > 0L && (safePos.toDouble() / safeDur.toDouble()) >= 0.92

        mediaHubDao.upsertWatchProgress(
            CatalogueWatchProgressEntity(
                id = "${profileId}_${media.id}_s${seasonNumber}e${episodeNumber}",
                profileId = profileId,
                mediaId = media.id,
                seasonNumber = seasonNumber.coerceAtLeast(0),
                episodeNumber = episodeNumber.coerceAtLeast(0),
                positionMs = safePos,
                durationMs = safeDur,
                completed = completed,
                sourceUri = sourceUri,
                episodeTitle = episodeTitle,
                updatedAtMs = System.currentTimeMillis()
            )
        )

        // Automatically keep personal library watchStatus in sync
        val currentLib = mediaHubDao.getLibraryEntry(profileId, media.id)
        val nextStatus = if (completed && seasonNumber == 0 && episodeNumber == 0) {
            WatchStatus.COMPLETED
        } else {
            WatchStatus.WATCHING
        }
        mediaHubDao.upsertLibraryEntry(
            CatalogueUserLibraryEntity(
                id = currentLib?.id ?: "${profileId}_${media.id}",
                profileId = profileId,
                mediaId = media.id,
                watchStatus = nextStatus.name,
                isFavorite = currentLib?.isFavorite ?: false,
                inWatchlist = currentLib?.inWatchlist ?: true,
                userRating = currentLib?.userRating,
                notes = currentLib?.notes,
                updatedAtMs = System.currentTimeMillis()
            )
        )
    }

    suspend fun createCustomCollection(
        name: String,
        description: String? = null,
        profileId: String = defaultProfileId
    ): CatalogueCustomCollectionEntity = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val cleanName = name.trim()
        require(cleanName.isNotEmpty()) { "Collection name cannot be blank" }
        val now = System.currentTimeMillis()
        val entity = CatalogueCustomCollectionEntity(
            id = "col_${UUID.randomUUID().toString().take(12)}",
            profileId = profileId,
            name = cleanName,
            description = description?.trim()?.takeIf { it.isNotBlank() },
            createdAtMs = now,
            updatedAtMs = now
        )
        mediaHubDao.upsertCustomCollection(entity)
        entity
    }

    suspend fun deleteCustomCollection(collectionId: String) =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            mediaHubDao.deleteCustomCollection(collectionId)
        }

    suspend fun addMediaToCollection(collectionId: String, media: MediaItem) =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            ensureMediaExistsInCatalogue(media)
            mediaHubDao.addItemToCustomCollection(
                CatalogueCustomCollectionItemEntity(
                    collectionId = collectionId,
                    mediaId = media.id,
                    addedAtMs = System.currentTimeMillis()
                )
            )
        }

    suspend fun removeMediaFromCollection(collectionId: String, mediaId: String) =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            mediaHubDao.removeItemFromCustomCollection(collectionId, mediaId)
        }

    suspend fun recordSearchQuery(rawQuery: String) =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            val trimmed = rawQuery.trim()
            if (trimmed.length < 2) return@withContext
            val norm = TitleNormalizer.normalize(trimmed)
            if (norm.isBlank()) return@withContext
            mediaHubDao.upsertSearchHistory(
                CatalogueSearchHistoryEntity(
                    id = "sq_${norm.hashCode().toUInt().toString(16)}",
                    query = trimmed,
                    normalizedQuery = norm,
                    searchedAtMs = System.currentTimeMillis()
                )
            )
        }

    suspend fun clearSearchHistory() = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        mediaHubDao.clearSearchHistory()
    }

    suspend fun resolveIdentityReview(
        reviewId: String,
        sourceMediaIdToMerge: String?,
        targetMediaId: String?,
        decisionStatus: String
    ) = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        if (decisionStatus == "MERGED" && !sourceMediaIdToMerge.isNullOrBlank() && !targetMediaId.isNullOrBlank()) {
            mediaHubDao.mergeMediaRecordsTransaction(sourceMediaIdToMerge, targetMediaId)
        }
        mediaHubDao.updateIdentityReviewStatus(reviewId, decisionStatus)
    }

    // -------------------------------------------------------------------------
    // Export & Restore (SAF / JSON)
    // -------------------------------------------------------------------------

    suspend fun exportBackupJson(profileId: String = defaultProfileId): String =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            val lib = mediaHubDao.getAllLibraryEntries(profileId)
            val progress = mediaHubDao.getAllWatchProgress(profileId)
            val cols = mediaHubDao.getCustomCollectionsWithCounts(profileId).map { colWithCount ->
                val mediaIds = mediaHubDao.getMediaIdsInCustomCollection(colWithCount.collection.id)
                BackupCollectionRecord(
                    id = colWithCount.collection.id,
                    name = colWithCount.collection.name,
                    description = colWithCount.collection.description,
                    mediaIds = mediaIds,
                    createdAtMs = colWithCount.collection.createdAtMs,
                    updatedAtMs = colWithCount.collection.updatedAtMs
                )
            }
            LibraryBackupCodec.encode(
                LibraryBackupPayload(
                    profileId = profileId,
                    libraryEntries = lib,
                    watchProgress = progress,
                    customCollections = cols
                )
            )
        }

    suspend fun restoreBackupJson(
        rawJson: String,
        strategy: RestoreConflictStrategy = RestoreConflictStrategy.MERGE,
        profileId: String = defaultProfileId
    ): Result<Int> = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        runCatching {
            val payload = LibraryBackupCodec.decodeAndValidate(rawJson)
            if (strategy == RestoreConflictStrategy.REPLACE) {
                mediaHubDao.clearLibraryForProfile(profileId)
                mediaHubDao.clearWatchProgressForProfile(profileId)
                mediaHubDao.clearCustomCollectionsForProfile(profileId)
            }

            var restoredCount = 0

            // Ensure referenced media rows exist so FK constraints remain valid on fresh devices
            val referencedMediaIds = (
                payload.libraryEntries.map { it.mediaId } +
                    payload.watchProgress.map { it.mediaId } +
                    payload.customCollections.flatMap { it.mediaIds }
                ).distinct()

            for (mediaId in referencedMediaIds) {
                if (catalogueDao.getMediaById(mediaId) == null) {
                    val fallbackTitle = mediaId
                        .removePrefix("movie_")
                        .removePrefix("series_")
                        .removePrefix("anime_")
                        .replace('_', ' ')
                        .ifBlank { mediaId }
                    catalogueRepository.upsertDiscoveredBatch(
                        mediaItems = listOf(
                            MediaItem(
                                id = mediaId,
                                metadataId = null,
                                title = fallbackTitle,
                                normalizedTitle = TitleNormalizer.normalize(fallbackTitle),
                                mediaType = MediaType.MOVIE,
                                year = null,
                                posterUrl = null,
                                overview = null
                            )
                        ),
                        releases = emptyList()
                    )
                }
            }

            payload.libraryEntries.forEach { entry ->
                mediaHubDao.upsertLibraryEntry(entry.copy(profileId = profileId))
                restoredCount++
            }
            payload.watchProgress.forEach { progress ->
                mediaHubDao.upsertWatchProgress(progress.copy(profileId = profileId))
                restoredCount++
            }
            payload.customCollections.forEach { colRecord ->
                val (colEntity, itemEntities) = LibraryBackupCodec.toCollectionEntities(colRecord, profileId)
                mediaHubDao.upsertCustomCollection(colEntity)
                itemEntities.forEach { item ->
                    mediaHubDao.addItemToCustomCollection(item)
                }
                restoredCount++
            }
            restoredCount
        }
    }

    // -------------------------------------------------------------------------
    // Phase 9: Android SAF Local Video Import
    // -------------------------------------------------------------------------

    suspend fun importLocalSafVideos(
        context: Context,
        uris: List<Uri>
    ): List<MediaItem> = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val imported = mutableListOf<MediaItem>()
        val resolver = context.contentResolver

        for (uri in uris) {
            val uriStr = uri.toString()
            val policy = PlaybackSourcePolicy.validatePlaybackUri(uriStr)
            if (!policy.allowed) continue

            // Persist read permission across reboots where supported by the document provider
            runCatching {
                resolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            var displayName: String? = null
            var fileSize: Long? = null
            runCatching {
                resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0) displayName = cursor.getString(nameIdx)
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) fileSize = cursor.getLong(sizeIdx)
                    }
                }
            }

            val rawTitle = displayName?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')
                ?: "Local Video"

            val (mediaItem, _) = catalogueRepository.ingestRawRelease(
                rawTitleOrFilename = rawTitle,
                sourceId = "local_saf_import",
                streamUrl = uriStr,
                fileSize = fileSize,
                authorized = true
            )
            upsertLibraryStatus(
                media = mediaItem,
                watchStatus = WatchStatus.PLAN_TO_WATCH,
                inWatchlist = true
            )
            imported += mediaItem
        }
        imported
    }
}
