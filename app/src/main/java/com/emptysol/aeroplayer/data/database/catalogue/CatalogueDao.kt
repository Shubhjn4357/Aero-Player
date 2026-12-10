package com.emptysol.aeroplayer.data.database.catalogue

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Phase 2 Room DAO for the Unified Media Catalogue.
 * Supports reactive `Flow<T>` queries, FTS4 full-text search, relational tree reads,
 * and transaction-safe batch upserts.
 */
@Dao
interface CatalogueDao {

    // -------------------------------------------------------------------------
    // Reactive Flows
    // -------------------------------------------------------------------------

    @Query("SELECT * FROM catalogue_media_items ORDER BY updatedAtMs DESC")
    fun observeAllMedia(): Flow<List<CatalogueMediaEntity>>

    @Query("SELECT * FROM catalogue_media_items WHERE mediaType = :mediaType ORDER BY updatedAtMs DESC")
    fun observeMediaByType(mediaType: String): Flow<List<CatalogueMediaEntity>>

    @Transaction
    @Query("SELECT * FROM catalogue_media_items WHERE id = :mediaId LIMIT 1")
    fun observeMediaWithRelations(mediaId: String): Flow<CatalogueMediaWithRelations?>

    @Query(
        """
        SELECT m.* FROM catalogue_media_items m
        INNER JOIN catalogue_user_collections c ON m.id = c.mediaId
        WHERE c.collectionType = :collectionType
        ORDER BY c.addedAtMs DESC
        """
    )
    fun observeCollectionMedia(collectionType: String): Flow<List<CatalogueMediaEntity>>

    @Query("SELECT * FROM catalogue_sources ORDER BY displayName ASC")
    fun observeSources(): Flow<List<CatalogueSourceEntity>>

    @Query("SELECT * FROM catalogue_download_jobs ORDER BY updatedAtMs DESC")
    fun observeDownloadJobs(): Flow<List<CatalogueDownloadJobEntity>>

    // -------------------------------------------------------------------------
    // Direct Queries & FTS4 Full-Text Search
    // -------------------------------------------------------------------------

    @Transaction
    @Query("SELECT * FROM catalogue_media_items WHERE id = :mediaId LIMIT 1")
    suspend fun getMediaWithRelations(mediaId: String): CatalogueMediaWithRelations?

    @Query("SELECT * FROM catalogue_media_items WHERE id = :mediaId LIMIT 1")
    suspend fun getMediaById(mediaId: String): CatalogueMediaEntity?

    @Query(
        """
        SELECT m.* FROM catalogue_media_items m
        JOIN catalogue_media_fts fts ON m.rowid = fts.rowid
        WHERE catalogue_media_fts MATCH :ftsQuery
        ORDER BY m.matchConfidence DESC, m.updatedAtMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchMediaFts(ftsQuery: String, limit: Int = 50): List<CatalogueMediaEntity>

    @Query(
        """
        SELECT m.* FROM catalogue_media_items m
        JOIN catalogue_media_fts fts ON m.rowid = fts.rowid
        WHERE catalogue_media_fts MATCH :ftsQuery AND m.mediaType = :mediaType
        ORDER BY m.matchConfidence DESC, m.updatedAtMs DESC
        LIMIT :limit
        """
    )
    suspend fun searchMediaFtsByType(ftsQuery: String, mediaType: String, limit: Int = 50): List<CatalogueMediaEntity>

    @Query("SELECT * FROM catalogue_releases WHERE infoHash = :infoHash LIMIT 1")
    suspend fun findReleaseByInfoHash(infoHash: String): CatalogueReleaseEntity?

    @Query("SELECT * FROM catalogue_releases WHERE mediaId = :mediaId ORDER BY seeders DESC, discoveredAtMs DESC")
    suspend fun getReleasesForMedia(mediaId: String): List<CatalogueReleaseEntity>

    @Query(
        """
        SELECT * FROM catalogue_releases
        WHERE mediaId = :mediaId AND season = :season AND (episode = :episode OR isSeasonPack = 1)
        ORDER BY seeders DESC, discoveredAtMs DESC
        """
    )
    suspend fun getReleasesForEpisode(mediaId: String, season: Int, episode: Int): List<CatalogueReleaseEntity>

    // -------------------------------------------------------------------------
    // Upserts & Mutations
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMediaItems(items: List<CatalogueMediaEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMediaItem(item: CatalogueMediaEntity)

    @Query("INSERT INTO catalogue_media_fts(catalogue_media_fts) VALUES('rebuild')")
    suspend fun rebuildMediaFts()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeriesDetails(items: List<CatalogueSeriesEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSeasons(seasons: List<CatalogueSeasonEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertEpisodes(episodes: List<CatalogueEpisodeEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReleases(releases: List<CatalogueReleaseEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSource(source: CatalogueSourceEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSources(sources: List<CatalogueSourceEntity>)

    @Query("UPDATE catalogue_sources SET enabled = :enabled WHERE sourceId = :sourceId")
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDownloadJob(job: CatalogueDownloadJobEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCollectionEntry(entry: CatalogueCollectionEntity)

    @Query("DELETE FROM catalogue_user_collections WHERE mediaId = :mediaId AND collectionType = :collectionType")
    suspend fun deleteCollectionEntry(mediaId: String, collectionType: String)

    @Transaction
    suspend fun upsertCatalogueBatchTransaction(
        mediaItems: List<CatalogueMediaEntity>,
        seriesDetails: List<CatalogueSeriesEntity>,
        seasons: List<CatalogueSeasonEntity>,
        episodes: List<CatalogueEpisodeEntity>,
        releases: List<CatalogueReleaseEntity>
    ) {
        if (mediaItems.isNotEmpty()) {
            upsertMediaItems(mediaItems)
            rebuildMediaFts()
        }
        if (seriesDetails.isNotEmpty()) {
            upsertSeriesDetails(seriesDetails)
        }
        if (seasons.isNotEmpty()) {
            upsertSeasons(seasons)
        }
        if (episodes.isNotEmpty()) {
            upsertEpisodes(episodes)
        }
        if (releases.isNotEmpty()) {
            upsertReleases(releases)
        }
    }
}
