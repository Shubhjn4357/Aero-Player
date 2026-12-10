package com.emptysol.aeroplayer.domain.repository

import com.emptysol.aeroplayer.domain.model.*
import kotlinx.coroutines.flow.Flow

/**
 * Phase 2 Domain Contract for the Unified Media Catalogue Repository.
 * Abstracts all Room database queries, FTS4 full-text search, deduplicated upserts,
 * season/episode hierarchy management, and user collections.
 */
interface ICatalogueRepository {
    fun observeCatalogueMedia(mediaType: MediaType? = null): Flow<List<MediaItem>>
    fun observeMediaAggregate(mediaId: String): Flow<MediaCatalogueAggregate?>
    fun observeCollection(collectionType: CollectionType): Flow<List<MediaItem>>
    fun observeSources(): Flow<List<CatalogueSourceInfo>>
    fun observeDownloadJobs(): Flow<List<CatalogueDownloadJob>>

    suspend fun searchCatalogueFts(query: String, mediaType: MediaType? = null, limit: Int = 50): List<MediaItem>
    suspend fun getMediaAggregate(mediaId: String): MediaCatalogueAggregate?
    suspend fun findReleaseByInfoHash(infoHash: String): ReleaseItem?
    suspend fun getReleasesForMedia(mediaId: String, season: Int? = null, episode: Int? = null): List<ReleaseItem>

    suspend fun upsertDiscoveredBatch(
        mediaItems: List<MediaItem>,
        releases: List<ReleaseItem>,
        seriesDetails: List<SeriesDetail> = emptyList(),
        seasons: List<SeasonItem> = emptyList(),
        episodes: List<EpisodeItem> = emptyList()
    )

    suspend fun ingestRawRelease(
        rawTitleOrFilename: String,
        sourceId: String,
        infoHash: String? = null,
        magnetOrTorrentUrl: String? = null,
        streamUrl: String? = null,
        fileSize: Long? = null,
        seeders: Int? = null,
        mediaTypeHint: MediaType? = null,
        authorized: Boolean = true
    ): Pair<MediaItem, ReleaseItem>

    suspend fun upsertSource(source: CatalogueSourceInfo)
    suspend fun setSourceEnabled(sourceId: String, enabled: Boolean)
    suspend fun upsertDownloadJob(job: CatalogueDownloadJob)
    suspend fun toggleCollectionEntry(mediaId: String, collectionType: CollectionType, userRating: Int? = null, notes: String? = null)
    suspend fun removeFromCollection(mediaId: String, collectionType: CollectionType)
}
