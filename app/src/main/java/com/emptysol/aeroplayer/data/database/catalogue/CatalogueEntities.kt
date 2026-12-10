package com.emptysol.aeroplayer.data.database.catalogue

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Fts4
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * Phase 2 Room Catalogue Entities, FTS4 Virtual Table, Foreign Keys, Indexes & Relations
 * (Specification Sections 4, 5, and 10.7).
 */

@Entity(
    tableName = "catalogue_sources",
    indices = [
        Index(value = ["category"]),
        Index(value = ["enabled"])
    ]
)
data class CatalogueSourceEntity(
    @PrimaryKey
    val sourceId: String,
    val displayName: String,
    val category: String,
    val endpointUrl: String? = null,
    val enabled: Boolean = true,
    val timeoutMs: Long = 10_000L,
    val rateLimitPerMinute: Int = 30,
    val isHealthy: Boolean = true,
    val lastLatencyMs: Long = 0L,
    val lastCheckedAtMs: Long = 0L
)

@Entity(
    tableName = "catalogue_media_items",
    indices = [
        Index(value = ["normalizedTitle"]),
        Index(value = ["mediaType"]),
        Index(value = ["metadataId"]),
        Index(value = ["year"]),
        Index(value = ["updatedAtMs"])
    ]
)
data class CatalogueMediaEntity(
    @PrimaryKey
    val id: String,
    val metadataId: String?,
    val metadataProvider: String?,
    val title: String,
    val normalizedTitle: String,
    val mediaType: String,
    val year: Int?,
    val posterUrl: String?,
    val backdropUrl: String?,
    val overview: String?,
    val genresCsv: String = "",
    val rating: Float? = null,
    val runtimeMinutes: Int? = null,
    val studioOrNetwork: String? = null,
    val matchConfidence: Float = 1.0f,
    val isAmbiguousMatch: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

/**
 * FTS4 Full-Text Search virtual table synchronized with `catalogue_media_items` via SQLite triggers
 * and DAO upserts for instant prefix/token search across title, normalized title, overview, genres, and studio.
 */
@Fts4(contentEntity = CatalogueMediaEntity::class)
@Entity(tableName = "catalogue_media_fts")
data class CatalogueMediaFtsEntity(
    @PrimaryKey
    @ColumnInfo(name = "rowid")
    val rowId: Int,
    val title: String,
    val normalizedTitle: String,
    val overview: String?,
    val genresCsv: String,
    val studioOrNetwork: String?
)

@Entity(
    tableName = "catalogue_series",
    foreignKeys = [
        ForeignKey(
            entity = CatalogueMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["mediaId"], unique = true)]
)
data class CatalogueSeriesEntity(
    @PrimaryKey
    val mediaId: String,
    val status: String? = null,
    val totalSeasons: Int = 0,
    val totalEpisodes: Int = 0,
    val officialSite: String? = null,
    val castCsv: String = ""
)

@Entity(
    tableName = "catalogue_seasons",
    foreignKeys = [
        ForeignKey(
            entity = CatalogueMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId"]),
        Index(value = ["mediaId", "seasonNumber"], unique = true)
    ]
)
data class CatalogueSeasonEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val seasonNumber: Int,
    val title: String,
    val overview: String? = null,
    val posterUrl: String? = null,
    val episodeCount: Int = 0,
    val airYear: Int? = null,
    val isSpecialSeason: Boolean = false
)

@Entity(
    tableName = "catalogue_episodes",
    foreignKeys = [
        ForeignKey(
            entity = CatalogueMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CatalogueSeasonEntity::class,
            parentColumns = ["id"],
            childColumns = ["seasonId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId"]),
        Index(value = ["seasonId"]),
        Index(value = ["mediaId", "seasonNumber", "episodeNumber"])
    ]
)
data class CatalogueEpisodeEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val seasonId: String,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val absoluteEpisodeNumber: Int? = null,
    val title: String,
    val overview: String? = null,
    val stillUrl: String? = null,
    val airDate: String? = null,
    val runtimeMinutes: Int? = null,
    val isSpecialOrOva: Boolean = false
)

@Entity(
    tableName = "catalogue_releases",
    foreignKeys = [
        ForeignKey(
            entity = CatalogueMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId"]),
        Index(value = ["episodeId"]),
        Index(value = ["infoHash"]),
        Index(value = ["sourceId"]),
        Index(value = ["mediaId", "season", "episode"])
    ]
)
data class CatalogueReleaseEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val episodeId: String? = null,
    val infoHash: String?,
    val sourceId: String,
    val title: String,
    val rawFilename: String,
    val season: Int?,
    val episode: Int?,
    val additionalEpisodesCsv: String = "",
    val isSeasonPack: Boolean = false,
    val quality: String?,
    val codec: String? = null,
    val container: String? = null,
    val audio: String? = null,
    val hdrFormat: String? = null,
    val edition: String? = null,
    val releaseGroup: String? = null,
    val fileSize: Long?,
    val seeders: Int? = null,
    val streamUrl: String? = null,
    val magnetOrTorrentUrl: String? = null,
    val subtitleUrl: String? = null,
    val contentFingerprint: String? = null,
    val extractionConfidence: Float = 0.8f,
    val authorized: Boolean = true,
    val discoveredAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalogue_download_jobs",
    foreignKeys = [
        ForeignKey(
            entity = CatalogueMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId"]),
        Index(value = ["releaseId"]),
        Index(value = ["infoHash"]),
        Index(value = ["status"])
    ]
)
data class CatalogueDownloadJobEntity(
    @PrimaryKey
    val jobId: String,
    val releaseId: String,
    val mediaId: String,
    val episodeId: String? = null,
    val infoHash: String?,
    val transportType: String,
    val status: String,
    val progress: Float,
    val downloadedBytes: Long,
    val totalBytes: Long,
    val saveUriOrPath: String?,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalogue_user_collections",
    foreignKeys = [
        ForeignKey(
            entity = CatalogueMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["mediaId"]),
        Index(value = ["collectionType"]),
        Index(value = ["mediaId", "collectionType"], unique = true)
    ]
)
data class CatalogueCollectionEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val collectionType: String,
    val userRating: Int? = null,
    val notes: String? = null,
    val addedAtMs: Long = System.currentTimeMillis()
)

/**
 * Room `@Relation` POJO for loading a complete media hierarchy in a single transaction.
 */
data class CatalogueMediaWithRelations(
    @Embedded
    val media: CatalogueMediaEntity,

    @Relation(
        parentColumn = "id",
        entityColumn = "mediaId"
    )
    val seriesDetail: CatalogueSeriesEntity?,

    @Relation(
        parentColumn = "id",
        entityColumn = "mediaId"
    )
    val seasons: List<CatalogueSeasonEntity>,

    @Relation(
        parentColumn = "id",
        entityColumn = "mediaId"
    )
    val episodes: List<CatalogueEpisodeEntity>,

    @Relation(
        parentColumn = "id",
        entityColumn = "mediaId"
    )
    val releases: List<CatalogueReleaseEntity>,

    @Relation(
        parentColumn = "id",
        entityColumn = "mediaId"
    )
    val collections: List<CatalogueCollectionEntity>
)
