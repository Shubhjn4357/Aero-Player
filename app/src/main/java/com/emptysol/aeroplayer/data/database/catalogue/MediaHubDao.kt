package com.emptysol.aeroplayer.data.database.catalogue

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for Phase 3–8 unified catalog intelligence:
 * - Identity aliases, external IDs, and pending conflict reviews
 * - Per-source release observations (latest per source, never cross-source summed)
 * - Field-level metadata provenance & cache expiration
 * - Profile-scoped Personal Library, per-episode Watch Progress, Continue Watching, and Custom Collections
 * - Source Sync States, Sync Run history, and Search History
 */
@Dao
interface MediaHubDao {

    // -------------------------------------------------------------------------
    // Identity: External IDs, Aliases & Pending Reviews
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExternalId(entity: CatalogueMediaExternalIdEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExternalIds(entities: List<CatalogueMediaExternalIdEntity>)

    @Query("SELECT * FROM catalogue_media_external_ids WHERE provider = :provider AND externalId = :externalId LIMIT 1")
    suspend fun findByExternalId(provider: String, externalId: String): CatalogueMediaExternalIdEntity?

    @Query("SELECT * FROM catalogue_media_external_ids WHERE mediaId = :mediaId")
    suspend fun getExternalIdsForMedia(mediaId: String): List<CatalogueMediaExternalIdEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAliases(aliases: List<CatalogueMediaAliasEntity>)

    @Query("SELECT * FROM catalogue_media_aliases WHERE normalizedAlias = :normalizedAlias")
    suspend fun findAliasesByNormalized(normalizedAlias: String): List<CatalogueMediaAliasEntity>

    @Query("SELECT * FROM catalogue_media_aliases WHERE mediaId = :mediaId")
    suspend fun getAliasesForMedia(mediaId: String): List<CatalogueMediaAliasEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPendingIdentityReview(review: CataloguePendingIdentityReviewEntity)

    @Query("SELECT * FROM catalogue_pending_identity_reviews WHERE status = 'PENDING' ORDER BY createdAtMs DESC")
    fun observePendingIdentityReviews(): Flow<List<CataloguePendingIdentityReviewEntity>>

    @Query("SELECT * FROM catalogue_pending_identity_reviews WHERE status = 'PENDING' ORDER BY createdAtMs DESC")
    suspend fun getPendingIdentityReviews(): List<CataloguePendingIdentityReviewEntity>

    @Query("UPDATE catalogue_pending_identity_reviews SET status = :status WHERE id = :reviewId")
    suspend fun updateIdentityReviewStatus(reviewId: String, status: String)

    @Query("UPDATE catalogue_releases SET mediaId = :targetMediaId WHERE mediaId = :sourceMediaId")
    suspend fun reassignReleasesToMedia(sourceMediaId: String, targetMediaId: String)

    @Query("UPDATE catalogue_media_aliases SET mediaId = :targetMediaId WHERE mediaId = :sourceMediaId")
    suspend fun reassignAliasesToMedia(sourceMediaId: String, targetMediaId: String)

    @Query("DELETE FROM catalogue_media_items WHERE id = :mediaId")
    suspend fun deleteMediaById(mediaId: String)

    @Transaction
    suspend fun mergeMediaRecordsTransaction(sourceMediaId: String, targetMediaId: String) {
        if (sourceMediaId == targetMediaId) return
        reassignReleasesToMedia(sourceMediaId, targetMediaId)
        reassignAliasesToMedia(sourceMediaId, targetMediaId)
        deleteMediaById(sourceMediaId)
    }

    // -------------------------------------------------------------------------
    // Per-Source Observations (Latest per source — NEVER sum across sources)
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObservation(observation: CatalogueSourceObservationEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertObservations(observations: List<CatalogueSourceObservationEntity>)

    @Query(
        """
        SELECT o.* FROM catalogue_source_observations o
        INNER JOIN (
            SELECT releaseId, sourceId, MAX(observedAtMs) AS maxObserved
            FROM catalogue_source_observations
            WHERE releaseId = :releaseId
            GROUP BY releaseId, sourceId
        ) latest
        ON o.releaseId = latest.releaseId
            AND o.sourceId = latest.sourceId
            AND o.observedAtMs = latest.maxObserved
        WHERE o.releaseId = :releaseId
        """
    )
    suspend fun getLatestObservationsPerSourceForRelease(releaseId: String): List<CatalogueSourceObservationEntity>

    @Query(
        """
        SELECT o.* FROM catalogue_source_observations o
        INNER JOIN (
            SELECT releaseId, sourceId, MAX(observedAtMs) AS maxObserved
            FROM catalogue_source_observations
            WHERE releaseId IN (:releaseIds)
            GROUP BY releaseId, sourceId
        ) latest
        ON o.releaseId = latest.releaseId
            AND o.sourceId = latest.sourceId
            AND o.observedAtMs = latest.maxObserved
        WHERE o.releaseId IN (:releaseIds)
        """
    )
    suspend fun getLatestObservationsPerSourceForReleases(releaseIds: List<String>): List<CatalogueSourceObservationEntity>

    // -------------------------------------------------------------------------
    // Metadata Provenance & Cache TTL
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMetadataProvenance(entries: List<CatalogueMetadataProvenanceEntity>)

    @Query("SELECT * FROM catalogue_metadata_provenance WHERE mediaId = :mediaId")
    suspend fun getMetadataProvenance(mediaId: String): List<CatalogueMetadataProvenanceEntity>

    @Query("DELETE FROM catalogue_metadata_provenance WHERE expiresAtMs < :nowMs")
    suspend fun pruneExpiredMetadataProvenance(nowMs: Long)

    // -------------------------------------------------------------------------
    // Personal Library & Watch Status
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLibraryEntry(entry: CatalogueUserLibraryEntity)

    @Query("SELECT * FROM catalogue_user_library WHERE profileId = :profileId AND mediaId = :mediaId LIMIT 1")
    suspend fun getLibraryEntry(profileId: String, mediaId: String): CatalogueUserLibraryEntity?

    @Query("SELECT * FROM catalogue_user_library WHERE profileId = :profileId ORDER BY updatedAtMs DESC")
    suspend fun getAllLibraryEntries(profileId: String): List<CatalogueUserLibraryEntity>

    @Query("DELETE FROM catalogue_user_library WHERE profileId = :profileId AND mediaId = :mediaId")
    suspend fun deleteLibraryEntry(profileId: String, mediaId: String)

    @Query("DELETE FROM catalogue_user_library WHERE profileId = :profileId")
    suspend fun clearLibraryForProfile(profileId: String)

    @Query(
        """
        SELECT l.*,
            m.id AS media_id, m.metadataId AS media_metadataId, m.metadataProvider AS media_metadataProvider,
            m.title AS media_title, m.normalizedTitle AS media_normalizedTitle, m.mediaType AS media_mediaType,
            m.year AS media_year, m.posterUrl AS media_posterUrl, m.backdropUrl AS media_backdropUrl,
            m.overview AS media_overview, m.genresCsv AS media_genresCsv, m.rating AS media_rating,
            m.runtimeMinutes AS media_runtimeMinutes, m.studioOrNetwork AS media_studioOrNetwork,
            m.matchConfidence AS media_matchConfidence, m.isAmbiguousMatch AS media_isAmbiguousMatch,
            m.updatedAtMs AS media_updatedAtMs
        FROM catalogue_user_library l
        INNER JOIN catalogue_media_items m ON l.mediaId = m.id
        WHERE l.profileId = :profileId
        ORDER BY l.updatedAtMs DESC
        """
    )
    fun observeLibraryWithMedia(profileId: String = "default"): Flow<List<LibraryItemWithMedia>>

    @Query(
        """
        SELECT l.*,
            m.id AS media_id, m.metadataId AS media_metadataId, m.metadataProvider AS media_metadataProvider,
            m.title AS media_title, m.normalizedTitle AS media_normalizedTitle, m.mediaType AS media_mediaType,
            m.year AS media_year, m.posterUrl AS media_posterUrl, m.backdropUrl AS media_backdropUrl,
            m.overview AS media_overview, m.genresCsv AS media_genresCsv, m.rating AS media_rating,
            m.runtimeMinutes AS media_runtimeMinutes, m.studioOrNetwork AS media_studioOrNetwork,
            m.matchConfidence AS media_matchConfidence, m.isAmbiguousMatch AS media_isAmbiguousMatch,
            m.updatedAtMs AS media_updatedAtMs
        FROM catalogue_user_library l
        INNER JOIN catalogue_media_items m ON l.mediaId = m.id
        WHERE l.profileId = :profileId AND l.watchStatus = :watchStatus
        ORDER BY l.updatedAtMs DESC
        """
    )
    fun observeLibraryByStatus(profileId: String, watchStatus: String): Flow<List<LibraryItemWithMedia>>

    // -------------------------------------------------------------------------
    // Watch Progress & Continue Watching
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertWatchProgress(progress: CatalogueWatchProgressEntity)

    @Query(
        """
        SELECT * FROM catalogue_watch_progress
        WHERE profileId = :profileId AND mediaId = :mediaId
          AND seasonNumber = :seasonNumber AND episodeNumber = :episodeNumber
        LIMIT 1
        """
    )
    suspend fun getWatchProgress(
        profileId: String,
        mediaId: String,
        seasonNumber: Int = 0,
        episodeNumber: Int = 0
    ): CatalogueWatchProgressEntity?

    @Query("SELECT * FROM catalogue_watch_progress WHERE profileId = :profileId ORDER BY updatedAtMs DESC")
    suspend fun getAllWatchProgress(profileId: String): List<CatalogueWatchProgressEntity>

    @Query("SELECT * FROM catalogue_watch_progress WHERE profileId = :profileId ORDER BY updatedAtMs DESC")
    fun observeAllWatchProgress(profileId: String = "default"): Flow<List<CatalogueWatchProgressEntity>>

    @Query("DELETE FROM catalogue_watch_progress WHERE profileId = :profileId AND mediaId = :mediaId")
    suspend fun deleteWatchProgressForMedia(profileId: String, mediaId: String)

    @Query("DELETE FROM catalogue_watch_progress WHERE profileId = :profileId")
    suspend fun clearWatchProgressForProfile(profileId: String)

    @Query(
        """
        SELECT p.*,
            m.id AS media_id, m.metadataId AS media_metadataId, m.metadataProvider AS media_metadataProvider,
            m.title AS media_title, m.normalizedTitle AS media_normalizedTitle, m.mediaType AS media_mediaType,
            m.year AS media_year, m.posterUrl AS media_posterUrl, m.backdropUrl AS media_backdropUrl,
            m.overview AS media_overview, m.genresCsv AS media_genresCsv, m.rating AS media_rating,
            m.runtimeMinutes AS media_runtimeMinutes, m.studioOrNetwork AS media_studioOrNetwork,
            m.matchConfidence AS media_matchConfidence, m.isAmbiguousMatch AS media_isAmbiguousMatch,
            m.updatedAtMs AS media_updatedAtMs
        FROM catalogue_watch_progress p
        INNER JOIN catalogue_media_items m ON p.mediaId = m.id
        WHERE p.profileId = :profileId AND p.completed = 0 AND p.positionMs > 0
        ORDER BY p.updatedAtMs DESC
        LIMIT :limit
        """
    )
    fun observeContinueWatching(profileId: String = "default", limit: Int = 20): Flow<List<WatchProgressWithMedia>>

    // -------------------------------------------------------------------------
    // Custom Collections with SQL COUNT
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCustomCollection(collection: CatalogueCustomCollectionEntity)

    @Query("DELETE FROM catalogue_custom_collections WHERE id = :collectionId")
    suspend fun deleteCustomCollection(collectionId: String)

    @Query("DELETE FROM catalogue_custom_collections WHERE profileId = :profileId")
    suspend fun clearCustomCollectionsForProfile(profileId: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItemToCustomCollection(item: CatalogueCustomCollectionItemEntity)

    @Query("DELETE FROM catalogue_custom_collection_items WHERE collectionId = :collectionId AND mediaId = :mediaId")
    suspend fun removeItemFromCustomCollection(collectionId: String, mediaId: String)

    @Query(
        """
        SELECT c.*, COUNT(ci.mediaId) AS itemCount
        FROM catalogue_custom_collections c
        LEFT JOIN catalogue_custom_collection_items ci ON c.id = ci.collectionId
        WHERE c.profileId = :profileId
        GROUP BY c.id
        ORDER BY c.updatedAtMs DESC
        """
    )
    fun observeCustomCollectionsWithCounts(profileId: String = "default"): Flow<List<CustomCollectionWithCount>>

    @Query(
        """
        SELECT c.*, COUNT(ci.mediaId) AS itemCount
        FROM catalogue_custom_collections c
        LEFT JOIN catalogue_custom_collection_items ci ON c.id = ci.collectionId
        WHERE c.profileId = :profileId
        GROUP BY c.id
        ORDER BY c.updatedAtMs DESC
        """
    )
    suspend fun getCustomCollectionsWithCounts(profileId: String = "default"): List<CustomCollectionWithCount>

    @Query(
        """
        SELECT m.* FROM catalogue_media_items m
        INNER JOIN catalogue_custom_collection_items ci ON m.id = ci.mediaId
        WHERE ci.collectionId = :collectionId
        ORDER BY ci.addedAtMs DESC
        """
    )
    fun observeItemsInCustomCollection(collectionId: String): Flow<List<CatalogueMediaEntity>>

    @Query("SELECT mediaId FROM catalogue_custom_collection_items WHERE collectionId = :collectionId")
    suspend fun getMediaIdsInCustomCollection(collectionId: String): List<String>

    @Query("SELECT collectionId FROM catalogue_custom_collection_items WHERE mediaId = :mediaId")
    suspend fun getCollectionIdsForMedia(mediaId: String): List<String>

    // -------------------------------------------------------------------------
    // Source Sync State & Diagnostics History
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncState(state: CatalogueSourceSyncStateEntity)

    @Query("SELECT * FROM catalogue_source_sync_states WHERE sourceId = :sourceId AND categoryKey = :categoryKey LIMIT 1")
    suspend fun getSyncState(sourceId: String, categoryKey: String): CatalogueSourceSyncStateEntity?

    @Query("SELECT * FROM catalogue_source_sync_states ORDER BY lastSyncAtMs DESC")
    fun observeAllSyncStates(): Flow<List<CatalogueSourceSyncStateEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncRun(run: CatalogueSourceSyncRunEntity)

    @Query("SELECT * FROM catalogue_source_sync_runs ORDER BY startedAtMs DESC LIMIT :limit")
    fun observeRecentSyncRuns(limit: Int = 30): Flow<List<CatalogueSourceSyncRunEntity>>

    @Query("SELECT * FROM catalogue_source_sync_runs WHERE sourceId = :sourceId ORDER BY startedAtMs DESC LIMIT :limit")
    suspend fun getRecentSyncRunsForSource(sourceId: String, limit: Int = 10): List<CatalogueSourceSyncRunEntity>

    // -------------------------------------------------------------------------
    // Search History & SQL-Backed Catalog Filtering/Sorting
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSearchHistory(entry: CatalogueSearchHistoryEntity)

    @Query("SELECT * FROM catalogue_search_history ORDER BY searchedAtMs DESC LIMIT :limit")
    fun observeSearchHistory(limit: Int = 15): Flow<List<CatalogueSearchHistoryEntity>>

    @Query("DELETE FROM catalogue_search_history WHERE id = :id")
    suspend fun deleteSearchHistoryItem(id: String)

    @Query("DELETE FROM catalogue_search_history")
    suspend fun clearSearchHistory()

    @Query(
        """
        SELECT m.* FROM catalogue_media_items m
        WHERE (:mediaType IS NULL OR m.mediaType = :mediaType)
          AND (:minYear IS NULL OR m.year >= :minYear)
          AND (:maxYear IS NULL OR m.year <= :maxYear)
          AND (:minRating IS NULL OR m.rating >= :minRating)
          AND (:query IS NULL OR :query = '' OR m.title LIKE '%' || :query || '%' OR m.normalizedTitle LIKE '%' || :query || '%' OR m.genresCsv LIKE '%' || :query || '%')
          AND (:minResolutionRank = 0 OR EXISTS (
                SELECT 1 FROM catalogue_releases r
                WHERE r.mediaId = m.id AND (
                    (:minResolutionRank <= 720 AND (r.quality LIKE '%720%' OR r.quality LIKE '%1080%' OR r.quality LIKE '%1440%' OR r.quality LIKE '%2160%' OR r.quality LIKE '%4K%'))
                    OR (:minResolutionRank = 1080 AND (r.quality LIKE '%1080%' OR r.quality LIKE '%1440%' OR r.quality LIKE '%2160%' OR r.quality LIKE '%4K%'))
                    OR (:minResolutionRank >= 2160 AND (r.quality LIKE '%2160%' OR r.quality LIKE '%4K%'))
                )
          ))
        ORDER BY
            CASE WHEN :sortBy = 'RATING_DESC' THEN COALESCE(m.rating, 0.0) END DESC,
            CASE WHEN :sortBy = 'YEAR_DESC' THEN COALESCE(m.year, 0) END DESC,
            CASE WHEN :sortBy = 'TITLE_ASC' THEN m.title END ASC,
            CASE WHEN :sortBy = 'UPDATED_DESC' THEN m.updatedAtMs END DESC,
            m.updatedAtMs DESC
        LIMIT :limit OFFSET :offset
        """
    )
    suspend fun queryFilteredCatalog(
        mediaType: String? = null,
        query: String? = null,
        minYear: Int? = null,
        maxYear: Int? = null,
        minRating: Float? = null,
        minResolutionRank: Int = 0,
        sortBy: String = "UPDATED_DESC",
        limit: Int = 50,
        offset: Int = 0
    ): List<CatalogueMediaEntity>
}
