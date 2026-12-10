package com.emptysol.aeroplayer.data.database.catalogue

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * Extended Room entities for unified MediaHub catalog intelligence (v28):
 * - Multi-title aliases & deterministic external IDs (Phase 4)
 * - Per-source release availability & seeder observations without cross-source summing (Phase 5)
 * - Pending identity/metadata conflict reviews & field-level provenance (Phase 4 & 6)
 * - Profile-scoped personal library, per-episode watch progress, custom collections (Phase 7)
 * - Per-category source sync cursors, sync run diagnostics, and search history (Phase 3 & 8)
 */

@Entity(
    tableName = "catalogue_media_aliases",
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
        Index(value = ["normalizedAlias"])
    ]
)
data class CatalogueMediaAliasEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val aliasTitle: String,
    val normalizedAlias: String,
    val language: String? = null
)

@Entity(
    tableName = "catalogue_media_external_ids",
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
        Index(value = ["provider", "externalId"], unique = true)
    ]
)
data class CatalogueMediaExternalIdEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val provider: String,
    val externalId: String
)

/**
 * Tracks time-stamped availability & seeder/leecher observations per (releaseId, sourceId).
 * Seeder intelligence MUST always read the latest observation per source and NEVER sum
 * seeders across duplicate sources for the same release.
 */
@Entity(
    tableName = "catalogue_source_observations",
    foreignKeys = [
        ForeignKey(
            entity = CatalogueReleaseEntity::class,
            parentColumns = ["id"],
            childColumns = ["releaseId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["releaseId"]),
        Index(value = ["sourceId"]),
        Index(value = ["releaseId", "sourceId", "observedAtMs"])
    ]
)
data class CatalogueSourceObservationEntity(
    @PrimaryKey
    val id: String,
    val releaseId: String,
    val sourceId: String,
    val seeders: Int? = null,
    val leechers: Int? = null,
    val observedAtMs: Long = System.currentTimeMillis(),
    val isAvailable: Boolean = true
)

@Entity(
    tableName = "catalogue_pending_identity_reviews",
    indices = [
        Index(value = ["status"]),
        Index(value = ["createdAtMs"])
    ]
)
data class CataloguePendingIdentityReviewEntity(
    @PrimaryKey
    val id: String,
    val incomingTitle: String,
    val incomingCategory: String,
    val incomingYear: Int? = null,
    val sourceId: String,
    val candidateMediaIdsCsv: String,
    val topConfidence: Float,
    val status: String = "PENDING", // PENDING, MERGED, CREATED_NEW, DISMISSED
    val createdAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalogue_metadata_provenance",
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
        Index(value = ["mediaId", "fieldName"], unique = true)
    ]
)
data class CatalogueMetadataProvenanceEntity(
    @PrimaryKey
    val id: String,
    val mediaId: String,
    val fieldName: String,
    val providerId: String,
    val confidence: Float,
    val updatedAtMs: Long = System.currentTimeMillis(),
    val expiresAtMs: Long = System.currentTimeMillis() + 7L * 24L * 60L * 60L * 1000L
)

@Entity(
    tableName = "catalogue_user_library",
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
        Index(value = ["profileId", "watchStatus"]),
        Index(value = ["profileId", "isFavorite"]),
        Index(value = ["profileId", "mediaId"], unique = true)
    ]
)
data class CatalogueUserLibraryEntity(
    @PrimaryKey
    val id: String,
    val profileId: String = "default",
    val mediaId: String,
    val watchStatus: String = "PLAN_TO_WATCH", // PLAN_TO_WATCH, WATCHING, COMPLETED, ON_HOLD, DROPPED
    val isFavorite: Boolean = false,
    val inWatchlist: Boolean = true,
    val userRating: Int? = null,
    val notes: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalogue_watch_progress",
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
        Index(value = ["profileId", "updatedAtMs"]),
        Index(value = ["profileId", "mediaId", "seasonNumber", "episodeNumber"], unique = true)
    ]
)
data class CatalogueWatchProgressEntity(
    @PrimaryKey
    val id: String,
    val profileId: String = "default",
    val mediaId: String,
    val seasonNumber: Int = 0,
    val episodeNumber: Int = 0,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val completed: Boolean = false,
    val sourceUri: String? = null,
    val episodeTitle: String? = null,
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalogue_custom_collections",
    indices = [Index(value = ["profileId"])]
)
data class CatalogueCustomCollectionEntity(
    @PrimaryKey
    val id: String,
    val profileId: String = "default",
    val name: String,
    val description: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalogue_custom_collection_items",
    primaryKeys = ["collectionId", "mediaId"],
    foreignKeys = [
        ForeignKey(
            entity = CatalogueCustomCollectionEntity::class,
            parentColumns = ["id"],
            childColumns = ["collectionId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = CatalogueMediaEntity::class,
            parentColumns = ["id"],
            childColumns = ["mediaId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["collectionId"]),
        Index(value = ["mediaId"])
    ]
)
data class CatalogueCustomCollectionItemEntity(
    val collectionId: String,
    val mediaId: String,
    val addedAtMs: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "catalogue_source_sync_states",
    indices = [
        Index(value = ["sourceId", "categoryKey"], unique = true),
        Index(value = ["sourceId"])
    ]
)
data class CatalogueSourceSyncStateEntity(
    @PrimaryKey
    val id: String,
    val sourceId: String,
    val categoryKey: String,
    val cursorToken: String? = null,
    val lastSyncAtMs: Long = 0L,
    val lastSuccessAtMs: Long = 0L,
    val consecutiveFailures: Int = 0,
    val backoffUntilMs: Long = 0L
)

@Entity(
    tableName = "catalogue_source_sync_runs",
    indices = [
        Index(value = ["sourceId"]),
        Index(value = ["startedAtMs"])
    ]
)
data class CatalogueSourceSyncRunEntity(
    @PrimaryKey
    val id: String,
    val sourceId: String,
    val startedAtMs: Long,
    val finishedAtMs: Long,
    val status: String, // SUCCESS, PARTIAL, FAILED, SKIPPED_BACKOFF
    val itemsFetched: Int = 0,
    val itemsIngested: Int = 0,
    val errorMessage: String? = null
)

@Entity(
    tableName = "catalogue_search_history",
    indices = [
        Index(value = ["normalizedQuery"], unique = true),
        Index(value = ["searchedAtMs"])
    ]
)
data class CatalogueSearchHistoryEntity(
    @PrimaryKey
    val id: String,
    val query: String,
    val normalizedQuery: String,
    val searchedAtMs: Long = System.currentTimeMillis()
)

/**
 * Projection returning each custom collection together with its SQL-computed item count.
 */
data class CustomCollectionWithCount(
    @Embedded
    val collection: CatalogueCustomCollectionEntity,
    val itemCount: Int
)

/**
 * Projection pairing a user library entry with its canonical media item.
 */
data class LibraryItemWithMedia(
    @Embedded
    val libraryEntry: CatalogueUserLibraryEntity,
    @Embedded(prefix = "media_")
    val media: CatalogueMediaEntity
)

/**
 * Projection pairing a watch-progress checkpoint with its canonical media item.
 */
data class WatchProgressWithMedia(
    @Embedded
    val progress: CatalogueWatchProgressEntity,
    @Embedded(prefix = "media_")
    val media: CatalogueMediaEntity
)
