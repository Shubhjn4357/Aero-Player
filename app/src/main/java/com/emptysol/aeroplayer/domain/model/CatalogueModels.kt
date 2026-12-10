package com.emptysol.aeroplayer.domain.model

/**
 * Phase 2 Domain Models for Aero Discovery:
 * Unified Media Catalogue, TV Series/Seasons/Episodes hierarchy, Technical Release metadata,
 * 4-Level Deduplication identity models, and Repository contracts.
 */

enum class MediaType {
    MOVIE,
    TV_SERIES,
    ANIME,
    DOCUMENTARY,
    SHORT_FILM
}

enum class CollectionType {
    WATCHLIST,
    FAVORITES,
    CONTINUE_WATCHING,
    DOWNLOADED
}

/**
 * Technical metadata extracted from a release filename or torrent title
 * (Specification Section 3.A).
 */
data class MediaRelease(
    val title: String,
    val year: Int?,
    val season: Int?,
    val episode: Int?,
    val resolution: String?,
    val codec: String?,
    val container: String?,
    val audio: String?,
    val releaseGroup: String?,
    val additionalEpisodes: List<Int> = emptyList(),
    val absoluteEpisode: Int? = null,
    val isSeasonPack: Boolean = false,
    val isSpecialOrOva: Boolean = false,
    val edition: String? = null,
    val hdrFormat: String? = null,
    val sourceType: String? = null,
    val originalFilename: String = "",
    val extractionConfidence: Float = 0.0f
)

/**
 * Canonical media record in the unified catalogue (Specification Section 4).
 */
data class MediaItem(
    val id: String,
    val metadataId: String?,
    val metadataProvider: String? = null,
    val title: String,
    val normalizedTitle: String,
    val mediaType: MediaType,
    val year: Int?,
    val posterUrl: String?,
    val backdropUrl: String? = null,
    val overview: String?,
    val genres: List<String> = emptyList(),
    val rating: Float? = null,
    val runtimeMinutes: Int? = null,
    val studioOrNetwork: String? = null,
    val matchConfidence: Float = 1.0f,
    val isAmbiguousMatch: Boolean = false,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class SeriesDetail(
    val mediaId: String,
    val status: String? = null,
    val totalSeasons: Int = 0,
    val totalEpisodes: Int = 0,
    val officialSite: String? = null,
    val castNames: List<String> = emptyList()
)

data class SeasonItem(
    val id: String,
    val mediaId: String,
    val seasonNumber: Int,
    val title: String,
    val overview: String? = null,
    val posterUrl: String? = null,
    val episodeCount: Int = 0,
    val airYear: Int? = null,
    val isSpecialSeason: Boolean = seasonNumber == 0
)

data class EpisodeItem(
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

/**
 * Specific streamable or downloadable release attached to a MediaItem (or EpisodeItem)
 * (Specification Section 4).
 */
data class ReleaseItem(
    val id: String,
    val mediaId: String,
    val episodeId: String? = null,
    val infoHash: String?,
    val sourceId: String,
    val title: String,
    val rawFilename: String = title,
    val season: Int?,
    val episode: Int?,
    val additionalEpisodes: List<Int> = emptyList(),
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

data class CatalogueSourceInfo(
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

data class CatalogueDownloadJob(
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

data class UserCollectionEntry(
    val id: String,
    val mediaId: String,
    val collectionType: CollectionType,
    val userRating: Int? = null,
    val notes: String? = null,
    val addedAtMs: Long = System.currentTimeMillis()
)

/**
 * Rich hierarchy aggregate returned by the catalogue for Movie, TV Show, or Anime detail screens.
 */
data class SeasonWithEpisodesAndReleases(
    val season: SeasonItem,
    val episodes: List<EpisodeWithReleases>,
    val seasonPackReleases: List<ReleaseItem>
)

data class EpisodeWithReleases(
    val episode: EpisodeItem,
    val releases: List<ReleaseItem>
)

data class MediaCatalogueAggregate(
    val media: MediaItem,
    val seriesDetail: SeriesDetail?,
    val directReleases: List<ReleaseItem>,
    val seasons: List<SeasonWithEpisodesAndReleases>,
    val collections: List<UserCollectionEntry>
)
