package com.emptysol.aeroplayer.data.database.seanime

import androidx.compose.runtime.Immutable
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Offline Room entities powering standalone Seanime-compatible library features
 * (Continuity, Playlists, Missed Sequels, Auto-Downloader Rules, and SAF Matched Files).
 */

@Immutable
@Entity(
    tableName = "seanime_continuity",
    indices = [Index(value = ["updatedAtMs"])]
)
data class SeanimeContinuityEntity(
    @PrimaryKey val mediaId: Int,
    val title: String,
    val posterUrl: String? = null,
    val episodeNumber: Int,
    val currentTimeSec: Double,
    val durationSec: Double,
    val filepath: String = "",
    val kind: String = "onlinestream",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "seanime_playlists",
    indices = [Index(value = ["updatedAtMs"])]
)
data class SeanimePlaylistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "seanime_playlist_episodes",
    foreignKeys = [
        ForeignKey(
            entity = SeanimePlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["playlistId"]),
        Index(value = ["playlistId", "sortOrder"])
    ]
)
data class SeanimePlaylistEpisodeEntity(
    @PrimaryKey val id: String,
    val playlistId: String,
    val mediaId: Int = 0,
    val episodeNumber: Int = 1,
    val displayTitle: String,
    val episodeTitle: String = "",
    val streamOrLocalUri: String = "",
    val watchType: String = "localfile",
    val isCompleted: Boolean = false,
    val sortOrder: Int = 0
)

data class SeanimePlaylistWithItems(
    @Embedded val playlist: SeanimePlaylistEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "playlistId"
    )
    val items: List<SeanimePlaylistEpisodeEntity>
)

@Immutable
@Entity(
    tableName = "seanime_missed_sequels",
    indices = [Index(value = ["updatedAtMs"])]
)
data class SeanimeMissedSequelEntity(
    @PrimaryKey val mediaId: Int,
    val title: String,
    val coverImage: String? = null,
    val format: String = "TV",
    val episodes: Int = 0,
    val parentMediaId: Int = 0,
    val parentTitle: String = "",
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Immutable
@Entity(
    tableName = "seanime_auto_download_rules",
    indices = [Index(value = ["enabled"])]
)
data class SeanimeAutoDownloadRuleEntity(
    @PrimaryKey val id: String,
    val mediaId: Int = 0,
    val queryTitle: String,
    val releaseGroup: String = "",
    val resolution: String = "1080p",
    val excludeTerms: String = "",
    val episodeFilter: String = "",
    val feedUrl: String = "",
    val minSeeders: Int = 2,
    val enabled: Boolean = true,
    val autoEnqueue: Boolean = true,
    val lastMatchedTitle: String = "",
    val lastMatchedInfoHash: String = "",
    val lastMatchedAtMs: Long = 0L
)

@Immutable
@Entity(
    tableName = "seanime_local_library_items",
    indices = [
        Index(value = ["normalizedTitle"]),
        Index(value = ["matchedMediaId"]),
        Index(value = ["scannedAtMs"])
    ]
)
data class SeanimeLocalLibraryItemEntity(
    @PrimaryKey val uriString: String,
    val displayName: String,
    val folderUri: String = "",
    val parsedTitle: String,
    val normalizedTitle: String,
    val episodeNumber: Int? = null,
    val seasonNumber: Int? = null,
    val resolution: String = "",
    val releaseGroup: String = "",
    val matchedMediaId: String? = null,
    val matchedTitle: String? = null,
    val matchConfidence: Double = 0.0,
    val isMangaArchive: Boolean = false,
    val fileSizeBytes: Long = 0L,
    val scannedAtMs: Long = System.currentTimeMillis()
)
