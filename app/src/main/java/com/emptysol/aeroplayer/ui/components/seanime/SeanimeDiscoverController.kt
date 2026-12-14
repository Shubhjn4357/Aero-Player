package com.emptysol.aeroplayer.ui.components.seanime

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.*
import com.emptysol.aeroplayer.data.database.seanime.SeanimeAutoDownloadRuleEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeLocalLibraryItemEntity
import com.emptysol.aeroplayer.data.sources.ExtToDiscoverySource
import com.emptysol.aeroplayer.discover.CustomDiscoverSourcePlugin
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverRepository
import com.emptysol.aeroplayer.resolver.DebridAccountConfig
import com.emptysol.aeroplayer.resolver.DebridCloudTorrentItem
import com.emptysol.aeroplayer.resolver.SelfHostedServerConfig
import com.emptysol.aeroplayer.resolver.SelfHostedServerType
import com.emptysol.aeroplayer.resolver.seanime.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

/**
 * Unified Compose state holder coordinating BOTH standalone on-device Room/AniList/Nyaa/Ext.to
 * features AND optional self-hosted Seanime server sync (Watch Party removed).
 */
@Stable
class SeanimeDiscoverStateHolder(
    private val scope: CoroutineScope,
    context: Context? = null,
    val apiService: SeanimeApiService = SeanimeApiService(),
    val streamingService: SeanimeStreamingApiService = SeanimeStreamingApiService(),
    val webSocketClient: SeanimeWebSocketClient = SeanimeWebSocketClient(),
    val standalonePipeline: StandaloneTorrentDebridPipeline = StandaloneTorrentDebridPipeline()
) {
    val offlineRepo: OfflineLibraryRepository? = context?.let { OfflineLibraryRepository(it.applicationContext) }

    var continuityItems by mutableStateOf<List<SeanimeContinuityItem>>(emptyList())
    var upcomingEpisodes by mutableStateOf<List<SeanimeUpcomingEpisode>>(emptyList())
    var missedSequels by mutableStateOf<List<SeanimeMissedSequel>>(emptyList())
    var playlists by mutableStateOf<List<SeanimePlaylist>>(emptyList())
    var offlinePlaylistIds by mutableStateOf<Map<Int, String>>(emptyMap())
    var aniListStats by mutableStateOf<SeanimeAniListStats?>(null)
    var scanSummaries by mutableStateOf<List<SeanimeScanSummary>>(emptyList())
    var fileTreeRoot by mutableStateOf<SeanimeFileTreeNode?>(null)
    var autoItems by mutableStateOf<List<SeanimeAutoDownloaderItem>>(emptyList())
    var offlineAutoRules by mutableStateOf<List<SeanimeAutoDownloadRuleEntity>>(emptyList())
    var localLibraryItems by mutableStateOf<List<SeanimeLocalLibraryItemEntity>>(emptyList())
    var autoSelectProfile by mutableStateOf<SeanimeAutoSelectProfile?>(SeanimeAutoSelectProfile())

    var aniListUsername by mutableStateOf(
        context?.let { SeanimeDirectAniListAndFillerService.loadUsername(it) }.orEmpty()
    )
    var isSyncingAniList by mutableStateOf(false)
    var isScanningSafFolder by mutableStateOf(false)
    var statusBanner by mutableStateOf<String?>(null)

    var detailOnlineProviders by mutableStateOf<List<SeanimeOnlineStreamProvider>>(emptyList())
    var detailOnlineEpisodes by mutableStateOf<List<SeanimeOnlineStreamEpisode>>(emptyList())
    var detailTorrentResults by mutableStateOf<List<SeanimeScoredCandidate>>(emptyList())
    var mergedIndexerResults by mutableStateOf<List<MergedTorrentRelease>>(emptyList())
    var detailFillerEpisodes by mutableStateOf<Map<Int, Boolean>>(emptyMap())
    var isLoadingDetailTools by mutableStateOf(false)

    init {
        offlineRepo?.let { repo ->
            scope.launch {
                repo.observeContinuityItems().collectLatest { offlineList ->
                    if (offlineList.isNotEmpty() || continuityItems.isEmpty()) {
                        continuityItems = offlineList
                    }
                }
            }
            scope.launch {
                repo.observePlaylistsRaw().collectLatest { rawLists ->
                    offlinePlaylistIds = rawLists.associate { it.playlist.id.hashCode() to it.playlist.id }
                    if (rawLists.isNotEmpty() || playlists.isEmpty()) {
                        playlists = rawLists.map { wrapper ->
                            SeanimePlaylist(
                                dbId = wrapper.playlist.id.hashCode(),
                                name = wrapper.playlist.name,
                                episodes = wrapper.items.sortedBy { it.sortOrder }.map { ep ->
                                    SeanimePlaylistEpisode(
                                        mediaId = ep.mediaId,
                                        mediaTitle = ep.displayTitle,
                                        episodeNumber = ep.episodeNumber,
                                        displayTitle = ep.displayTitle,
                                        episodeTitle = ep.episodeTitle,
                                        filePath = ep.streamOrLocalUri,
                                        isCompleted = ep.isCompleted,
                                        watchType = SeanimePlaylistWatchType.fromApi(ep.watchType)
                                    )
                                }
                            )
                        }
                    }
                }
            }
            scope.launch {
                repo.observeMissedSequels().collectLatest { offlineSeq ->
                    if (offlineSeq.isNotEmpty() || missedSequels.isEmpty()) {
                        missedSequels = offlineSeq
                    }
                }
            }
            scope.launch {
                repo.observeAutoRules().collectLatest { rules -> offlineAutoRules = rules }
            }
            scope.launch {
                repo.observeLocalLibraryItems().collectLatest { items -> localLibraryItems = items }
            }
        }
    }

    fun activeSeanimeServer(servers: List<SelfHostedServerConfig>): SelfHostedServerConfig? =
        servers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }

    fun syncServerConnection(servers: List<SelfHostedServerConfig>) {
        val srv = activeSeanimeServer(servers)
        if (srv == null) {
            webSocketClient.disconnect()
            if (aniListUsername.isNotBlank()) {
                syncDirectAniList(aniListUsername)
            }
            return
        }
        webSocketClient.connect(srv)
        refreshAll(srv)
    }

    fun refreshAll(srv: SelfHostedServerConfig) {
        scope.launch {
            supervisorScope {
                val contDef = async { apiService.fetchContinuityHistory(srv).getOrDefault(emptyList()) }
                val upDef = async { apiService.fetchUpcomingEpisodes(srv).getOrDefault(emptyList()) }
                val seqDef = async { apiService.fetchMissedSequels(srv).getOrDefault(emptyList()) }
                val plDef = async { apiService.fetchPlaylists(srv).getOrDefault(emptyList()) }
                val stDef = async { apiService.fetchAniListStats(srv).getOrNull() }
                val scanDef = async { apiService.fetchScanSummaries(srv).getOrDefault(emptyList()) }
                val treeDef = async { apiService.fetchFileTree(srv).getOrNull() }
                val autoDef = async { streamingService.fetchAutoDownloaderItems(srv).getOrDefault(emptyList()) }
                val profDef = async { streamingService.fetchAutoSelectProfile(srv).getOrNull() }

                val serverCont = contDef.await()
                if (serverCont.isNotEmpty()) continuityItems = serverCont
                upcomingEpisodes = upDef.await()
                val serverSeq = seqDef.await()
                if (serverSeq.isNotEmpty()) missedSequels = serverSeq
                val serverPl = plDef.await()
                if (serverPl.isNotEmpty()) playlists = serverPl
                aniListStats = stDef.await() ?: aniListStats
                val serverScans = scanDef.await()
                if (serverScans.isNotEmpty()) scanSummaries = serverScans
                fileTreeRoot = treeDef.await() ?: fileTreeRoot
                autoItems = autoDef.await()
                autoSelectProfile = profDef.await() ?: autoSelectProfile
            }
        }
    }

    fun syncDirectAniList(username: String, oauthToken: String = "") {
        val repo = offlineRepo ?: return
        scope.launch {
            isSyncingAniList = true
            statusBanner = null
            repo.syncDirectAniList(username, oauthToken)
                .onSuccess { snap ->
                    aniListUsername = snap.username
                    if (snap.stats != null) aniListStats = snap.stats
                    if (snap.missedSequels.isNotEmpty()) missedSequels = snap.missedSequels
                    if (snap.nextUpEpisodes.isNotEmpty()) upcomingEpisodes = snap.nextUpEpisodes
                    statusBanner = "Synced AniList profile ${snap.username} (${snap.watchingItems.size} watching)"
                }
                .onFailure { err ->
                    statusBanner = err.message ?: "AniList sync failed"
                }
            isSyncingAniList = false
        }
    }

    fun scanSafFolder(treeUri: Uri, candidates: List<SeanimeMatchCandidate>) {
        val repo = offlineRepo ?: return
        scope.launch {
            isScanningSafFolder = true
            val report = repo.scanSafFolder(treeUri, candidates)
            scanSummaries = listOf(report.summary) + scanSummaries.take(4)
            fileTreeRoot = report.fileTree
            statusBanner = "Scanned ${report.summary.totalFiles} files (${report.summary.matchedFiles} matched)"
            isScanningSafFolder = false
        }
    }

    fun loadJikanFillerForMalId(malId: Int) {
        val repo = offlineRepo ?: return
        if (malId <= 0) return
        scope.launch {
            repo.fetchJikanFillerEpisodes(malId).onSuccess { eps ->
                detailFillerEpisodes = eps.associate { it.number to it.isFiller }
            }
        }
    }

    fun clearDetailTools() {
        detailOnlineProviders = emptyList()
        detailOnlineEpisodes = emptyList()
        detailTorrentResults = emptyList()
        mergedIndexerResults = emptyList()
        detailFillerEpisodes = emptyMap()
        isLoadingDetailTools = false
    }

    fun loadOnlineEpisodes(srv: SelfHostedServerConfig, mediaId: Int, providerId: String, dubbed: Boolean) {
        scope.launch {
            isLoadingDetailTools = true
            val providers = if (detailOnlineProviders.isEmpty()) {
                streamingService.fetchOnlineStreamProviders(srv).getOrDefault(emptyList()).also {
                    detailOnlineProviders = it
                }
            } else detailOnlineProviders
            val targetProvider = providerId.ifBlank { providers.firstOrNull()?.id.orEmpty() }
            detailOnlineEpisodes = streamingService.fetchOnlineStreamEpisodes(
                config = srv,
                mediaId = mediaId,
                provider = targetProvider,
                dubbed = dubbed
            ).getOrDefault(emptyList())
            isLoadingDetailTools = false
        }
    }

    fun searchStandaloneMergedTorrents(
        query: String,
        category: DiscoverCategory,
        customPlugins: List<CustomDiscoverSourcePlugin>,
        extMirrorOverride: String? = null
    ) {
        scope.launch {
            isLoadingDetailTools = true
            val profile = autoSelectProfile ?: SeanimeAutoSelectProfile()
            val merged = standalonePipeline.searchAndRankStandalone(
                query = query,
                category = category,
                customPlugins = customPlugins,
                profile = profile,
                extMirrorOverride = extMirrorOverride
            )
            mergedIndexerResults = merged
            detailTorrentResults = SeanimeAutoSelectEngine.scoreAndRank(
                candidates = merged.map { it.toSeanimeCandidate() },
                profile = profile
            )
            isLoadingDetailTools = false
        }
    }

    fun playStandaloneBestRelease(
        title: String,
        query: String,
        category: DiscoverCategory,
        customPlugins: List<CustomDiscoverSourcePlugin>,
        debridAccounts: List<DebridAccountConfig>,
        cachedCloudTorrents: List<DebridCloudTorrentItem>,
        onDirectDebridStream: (title: String, streamUrl: String) -> Unit,
        onLocalTorrentStream: (title: String, magnetOrTorrentUrl: String) -> Unit
    ) {
        scope.launch {
            isLoadingDetailTools = true
            val profile = autoSelectProfile ?: SeanimeAutoSelectProfile()
            val merged = if (mergedIndexerResults.isNotEmpty()) {
                mergedIndexerResults
            } else {
                standalonePipeline.searchAndRankStandalone(query, category, customPlugins, profile).also {
                    mergedIndexerResults = it
                    detailTorrentResults = SeanimeAutoSelectEngine.scoreAndRank(
                        candidates = it.map { m -> m.toSeanimeCandidate() },
                        profile = profile
                    )
                }
            }
            standalonePipeline.resolveBestPlaybackTarget(
                title = title,
                mergedReleases = merged,
                profile = profile,
                debridAccounts = debridAccounts,
                cachedCloudTorrents = cachedCloudTorrents
            ).onSuccess { target ->
                when (target) {
                    is StandalonePlaybackTarget.DebridDirectStream -> {
                        statusBanner = "Playing via Debrid (${target.candidate.resolution.ifBlank { "HD" }})"
                        onDirectDebridStream(target.title, target.streamUrl)
                    }
                    is StandalonePlaybackTarget.LocalTorrentStream -> {
                        statusBanner = "Streaming release (${target.candidate.seeders} seeders)"
                        onLocalTorrentStream(target.title, target.magnetOrTorrentUrl)
                    }
                }
            }.onFailure { err ->
                statusBanner = err.message ?: "No matching releases found"
            }
            isLoadingDetailTools = false
        }
    }

    fun searchAndRankTorrents(srv: SelfHostedServerConfig, query: String, episodeNumber: Int) {
        scope.launch {
            isLoadingDetailTools = true
            val raw = streamingService.searchTorrents(srv, query, episodeNumber).getOrDefault(emptyList())
            val profile = autoSelectProfile ?: SeanimeAutoSelectProfile()
            detailTorrentResults = SeanimeAutoSelectEngine.scoreAndRank(raw, profile)
            isLoadingDetailTools = false
        }
    }
}

@Composable
fun rememberSeanimeDiscoverStateHolder(
    scope: CoroutineScope,
    context: Context? = null
): SeanimeDiscoverStateHolder =
    remember(scope, context) { SeanimeDiscoverStateHolder(scope = scope, context = context) }
