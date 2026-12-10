package com.emptysol.aeroplayer.data.sources

import com.emptysol.aeroplayer.domain.model.MediaType

/**
 * Phase 3 Provider-Independent Source Discovery Contract (Specification Section 2 & Section 10.4).
 *
 * Every connector (Internet Archive, Blender Studio 4K, Open Torznab / RSS feeds,
 * User-Imported Magnets, Local MediaStore) implements this exact interface so adding
 * or disabling a source never requires modifying ViewModels or player logic.
 */
interface DiscoverySource {
    val sourceId: String
    val displayName: String
    val category: SourceCategory
        get() = SourceCategory.PUBLIC_DOMAIN_CATALOGUE

    suspend fun search(
        query: String,
        filters: SearchFilters = SearchFilters()
    ): SourceResult

    suspend fun getDetails(
        itemId: String
    ): SourceItem?

    suspend fun healthCheck(): SourceHealth
}

enum class SourceCategory(val displayTitle: String) {
    OPEN_LICENSED_TORRENT_FEED("Open-licensed torrent feeds"),
    PUBLIC_DOMAIN_CATALOGUE("Public-domain catalogues"),
    INTERNET_ARCHIVE("Internet Archive"),
    USER_IMPORTED_MAGNETS("User-imported magnet links"),
    METADATA_API("TMDB / TV metadata APIs"),
    LOCAL_MEDIASTORE("Local MediaStore")
}

data class SearchFilters(
    val mediaType: MediaType? = null,
    val genre: String? = null,
    val year: Int? = null,
    val minResolution: String? = null,
    val page: Int = 1,
    val pageSize: Int = 20,
    val includeTorrents: Boolean = true,
    val includeDirectStreams: Boolean = true
)

data class SourceItem(
    val itemId: String,
    val sourceId: String,
    val sourceDisplayName: String,
    val title: String,
    val rawReleaseFilename: String = title,
    val mediaType: MediaType = MediaType.MOVIE,
    val year: Int? = null,
    val season: Int? = null,
    val episode: Int? = null,
    val isSeasonPack: Boolean = false,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val overview: String? = null,
    val genres: List<String> = emptyList(),
    val rating: Float? = null,
    val quality: String? = null,
    val codec: String? = null,
    val container: String? = null,
    val audio: String? = null,
    val hdrFormat: String? = null,
    val edition: String? = null,
    val infoHash: String? = null,
    val magnetOrTorrentUrl: String? = null,
    val streamUrl: String? = null,
    val subtitleUrl: String? = null,
    val fileSizeBytes: Long? = null,
    val seeders: Int? = null,
    val authorized: Boolean = true
)

data class SourceResult(
    val sourceId: String,
    val sourceDisplayName: String,
    val items: List<SourceItem>,
    val totalFound: Int = items.size,
    val page: Int = 1,
    val hasMore: Boolean = false,
    val fromCache: Boolean = false,
    val latencyMs: Long = 0L,
    val errorMessage: String? = null
) {
    val isSuccess: Boolean get() = errorMessage == null
}

data class SourceHealth(
    val sourceId: String,
    val displayName: String,
    val isHealthy: Boolean,
    val latencyMs: Long,
    val statusMessage: String,
    val checkedAtMs: Long = System.currentTimeMillis()
)

data class SourceRegistrationConfig(
    val sourceId: String,
    val enabled: Boolean = true,
    val timeoutMs: Long = 8_000L,
    val maxRetries: Int = 1,
    val initialBackoffMs: Long = 250L,
    val rateLimitPerMinute: Int = 30
)

data class OrchestratedDiscoveryResponse(
    val query: String,
    val filters: SearchFilters,
    val sourceResults: List<SourceResult>,
    val mergedCatalogueItems: List<com.emptysol.aeroplayer.domain.model.MediaItem>,
    val releasesByMediaId: Map<String, List<com.emptysol.aeroplayer.domain.model.ReleaseItem>>,
    val sourceHealthSnapshot: Map<String, SourceHealth>,
    val totalLatencyMs: Long
)
