package com.emptysol.aeroplayer.ui.viewmodel

import com.emptysol.aeroplayer.data.metadata.MetadataCandidate
import com.emptysol.aeroplayer.data.metadata.MetadataMatchResult
import com.emptysol.aeroplayer.data.metadata.MetadataMatchingPipeline
import com.emptysol.aeroplayer.data.sources.DiscoverySourceOrchestrator
import com.emptysol.aeroplayer.data.sources.SearchFilters
import com.emptysol.aeroplayer.data.sources.SourceHealth
import com.emptysol.aeroplayer.domain.model.CollectionType
import com.emptysol.aeroplayer.domain.model.MediaCatalogueAggregate
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.model.ReleaseItem
import com.emptysol.aeroplayer.domain.repository.ICatalogueRepository
import com.emptysol.aeroplayer.playback.api.PlaybackRouteDecision
import com.emptysol.aeroplayer.playback.router.PlaybackRouter
import com.emptysol.aeroplayer.torrent.api.TorrentTransferSnapshot
import com.emptysol.aeroplayer.torrent.api.TorrentTransport
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class DiscoveryUiState(
    val isLoading: Boolean = false,
    val query: String = "",
    val selectedMediaType: MediaType? = null,
    val catalogueItems: List<MediaItem> = emptyList(),
    val sourceHealthList: List<SourceHealth> = emptyList(),
    val isolatedWarnings: Map<String, String> = emptyMap(),
    val isCollapsibleDrawerExpanded: Boolean = true
)

data class DetailsUiState(
    val isLoading: Boolean = false,
    val selectedAggregate: MediaCatalogueAggregate? = null,
    val selectedSeasonNumber: Int = 1,
    val metadataMatchResult: MetadataMatchResult? = null
)

data class DownloadQueueState(
    val activeTransfers: Map<String, TorrentTransferSnapshot> = emptyMap()
)

data class PlaybackPreparationState(
    val isPreparing: Boolean = false,
    val routeDecision: PlaybackRouteDecision? = null,
    val errorMessage: String? = null
)

/**
 * Phase 7 Reactive Discovery ViewModel / Controller exposing:
 *  - [DiscoveryUiState]
 *  - [DetailsUiState]
 *  - [DownloadQueueState]
 *  - [PlaybackPreparationState]
 */
class DiscoveryViewModel(
    private val catalogueRepository: ICatalogueRepository,
    private val orchestrator: DiscoverySourceOrchestrator,
    private val metadataPipeline: MetadataMatchingPipeline,
    private val torrentTransport: TorrentTransport,
    private val playbackRouter: PlaybackRouter,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
) {
    private val _discoveryState = MutableStateFlow(DiscoveryUiState())
    val discoveryState: StateFlow<DiscoveryUiState> = _discoveryState.asStateFlow()

    private val _detailsState = MutableStateFlow(DetailsUiState())
    val detailsState: StateFlow<DetailsUiState> = _detailsState.asStateFlow()

    private val _downloadQueueState = MutableStateFlow(DownloadQueueState())
    val downloadQueueState: StateFlow<DownloadQueueState> = _downloadQueueState.asStateFlow()

    private val _playbackPrepState = MutableStateFlow(PlaybackPreparationState())
    val playbackPrepState: StateFlow<PlaybackPreparationState> = _playbackPrepState.asStateFlow()

    init {
        scope.launch {
            torrentTransport.observeTransferStates().collect { transfers ->
                _downloadQueueState.update { it.copy(activeTransfers = transfers) }
            }
        }
    }

    suspend fun refreshDiscovery(
        query: String = _discoveryState.value.query,
        mediaType: MediaType? = _discoveryState.value.selectedMediaType,
        bypassCache: Boolean = false
    ) {
        _discoveryState.update {
            it.copy(isLoading = true, query = query, selectedMediaType = mediaType)
        }
        val response = orchestrator.searchAll(
            query = query,
            filters = SearchFilters(mediaType = mediaType),
            bypassCache = bypassCache
        )
        val warnings = response.sourceResults
            .filter { !it.isSuccess && !it.errorMessage.isNullOrBlank() }
            .associate { it.sourceId to it.errorMessage.orEmpty() }
        _discoveryState.update {
            it.copy(
                isLoading = false,
                catalogueItems = response.mergedCatalogueItems,
                sourceHealthList = response.sourceHealthSnapshot.values.toList(),
                isolatedWarnings = warnings
            )
        }
    }

    fun toggleCollapsibleDrawer() {
        _discoveryState.update {
            it.copy(isCollapsibleDrawerExpanded = !it.isCollapsibleDrawerExpanded)
        }
    }

    suspend fun openMediaDetails(mediaId: String) {
        _detailsState.update { it.copy(isLoading = true) }
        val aggregate = catalogueRepository.getMediaAggregate(mediaId)
        val matchResult = if (aggregate != null) {
            metadataPipeline.resolveForRelease(
                rawTitleOrFilename = aggregate.media.title,
                hintedYear = aggregate.media.year,
                hintedMediaType = aggregate.media.mediaType,
                targetMediaIdToEnrich = mediaId
            )
        } else null
        val refreshed = catalogueRepository.getMediaAggregate(mediaId) ?: aggregate
        _detailsState.update {
            it.copy(
                isLoading = false,
                selectedAggregate = refreshed,
                selectedSeasonNumber = refreshed?.seasons?.firstOrNull()?.season?.seasonNumber ?: 1,
                metadataMatchResult = matchResult
            )
        }
    }

    fun selectSeason(seasonNumber: Int) {
        _detailsState.update { it.copy(selectedSeasonNumber = seasonNumber) }
    }

    suspend fun applyManualMetadataCandidate(mediaId: String, candidate: MetadataCandidate) {
        val updated = metadataPipeline.applyManualMatch(mediaId, candidate)
        _detailsState.update { it.copy(selectedAggregate = updated) }
    }

    suspend fun toggleWatchlist(mediaId: String) {
        catalogueRepository.toggleCollectionEntry(mediaId, CollectionType.WATCHLIST)
    }

    suspend fun importAuthorizedMagnet(magnetUri: String): TorrentTransferSnapshot {
        return torrentTransport.importAuthorizedMagnet(magnetUri, sequentialPriority = true)
    }

    suspend fun preparePlayback(mediaId: String, title: String, release: ReleaseItem): PlaybackRouteDecision {
        _playbackPrepState.update { it.copy(isPreparing = true, errorMessage = null) }
        val decision = playbackRouter.resolveRoute(mediaId, title, release)
        playbackRouter.openMedia(decision)
        _playbackPrepState.update {
            it.copy(isPreparing = false, routeDecision = decision)
        }
        return decision
    }
}
