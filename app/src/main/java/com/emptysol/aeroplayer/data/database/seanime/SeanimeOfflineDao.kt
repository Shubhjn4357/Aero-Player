package com.emptysol.aeroplayer.data.database.seanime

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

/**
 * Room DAO for offline Seanime features: Continuity history, Playlists,
 * Missed Sequels, Auto-Downloader rules, and SAF Local Library scans.
 */
@Dao
interface SeanimeOfflineDao {

    // -------------------------------------------------------------------------
    // Continuity History
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContinuity(item: SeanimeContinuityEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertContinuityAll(items: List<SeanimeContinuityEntity>)

    @Query("SELECT * FROM seanime_continuity ORDER BY updatedAtMs DESC LIMIT :limit")
    fun observeContinuity(limit: Int = 40): Flow<List<SeanimeContinuityEntity>>

    @Query("SELECT * FROM seanime_continuity WHERE mediaId = :mediaId LIMIT 1")
    suspend fun getContinuityByMediaId(mediaId: Int): SeanimeContinuityEntity?

    @Query("DELETE FROM seanime_continuity WHERE mediaId = :mediaId")
    suspend fun deleteContinuity(mediaId: Int)

    // -------------------------------------------------------------------------
    // Playlists
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylist(playlist: SeanimePlaylistEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertPlaylistEpisodes(items: List<SeanimePlaylistEpisodeEntity>)

    @Transaction
    @Query("SELECT * FROM seanime_playlists ORDER BY updatedAtMs DESC")
    fun observePlaylistsWithItems(): Flow<List<SeanimePlaylistWithItems>>

    @Query("DELETE FROM seanime_playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: String)

    @Query("UPDATE seanime_playlist_episodes SET isCompleted = :completed WHERE id = :episodeId")
    suspend fun setPlaylistEpisodeCompleted(episodeId: String, completed: Boolean)

    // -------------------------------------------------------------------------
    // Missed Sequels
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMissedSequels(items: List<SeanimeMissedSequelEntity>)

    @Query("SELECT * FROM seanime_missed_sequels ORDER BY updatedAtMs DESC")
    fun observeMissedSequels(): Flow<List<SeanimeMissedSequelEntity>>

    @Query("DELETE FROM seanime_missed_sequels WHERE mediaId = :mediaId")
    suspend fun dismissMissedSequel(mediaId: Int)

    @Query("DELETE FROM seanime_missed_sequels")
    suspend fun clearMissedSequels()

    // -------------------------------------------------------------------------
    // Auto-Downloader Rules
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAutoRule(rule: SeanimeAutoDownloadRuleEntity)

    @Query("SELECT * FROM seanime_auto_download_rules ORDER BY enabled DESC, queryTitle ASC")
    fun observeAutoRules(): Flow<List<SeanimeAutoDownloadRuleEntity>>

    @Query("SELECT * FROM seanime_auto_download_rules WHERE enabled = 1")
    suspend fun getEnabledAutoRules(): List<SeanimeAutoDownloadRuleEntity>

    @Query("UPDATE seanime_auto_download_rules SET enabled = :enabled WHERE id = :ruleId")
    suspend fun setAutoRuleEnabled(ruleId: String, enabled: Boolean)

    @Query("UPDATE seanime_auto_download_rules SET lastMatchedTitle = :title, lastMatchedInfoHash = :infoHash, lastMatchedAtMs = :matchedAtMs WHERE id = :ruleId")
    suspend fun recordAutoRuleMatch(ruleId: String, title: String, infoHash: String, matchedAtMs: Long)

    @Query("DELETE FROM seanime_auto_download_rules WHERE id = :ruleId")
    suspend fun deleteAutoRule(ruleId: String)

    // -------------------------------------------------------------------------
    // SAF Local Library Matched Files
    // -------------------------------------------------------------------------

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLocalLibraryItems(items: List<SeanimeLocalLibraryItemEntity>)

    @Query("SELECT * FROM seanime_local_library_items ORDER BY scannedAtMs DESC")
    fun observeLocalLibraryItems(): Flow<List<SeanimeLocalLibraryItemEntity>>

    @Query("SELECT * FROM seanime_local_library_items WHERE matchedMediaId = :mediaId ORDER BY seasonNumber ASC, episodeNumber ASC")
    suspend fun getLocalFilesForMedia(mediaId: String): List<SeanimeLocalLibraryItemEntity>

    @Query("DELETE FROM seanime_local_library_items WHERE folderUri = :folderUri")
    suspend fun clearFolderItems(folderUri: String)

    @Query("DELETE FROM seanime_local_library_items")
    suspend fun clearAllLocalLibraryItems()
}
