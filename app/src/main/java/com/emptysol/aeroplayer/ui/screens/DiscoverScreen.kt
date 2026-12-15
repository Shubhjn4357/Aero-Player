package com.emptysol.aeroplayer.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import com.emptysol.aeroplayer.core.security.PlaybackSourcePolicy
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceSyncRunEntity
import com.emptysol.aeroplayer.data.database.catalogue.CustomCollectionWithCount
import com.emptysol.aeroplayer.data.database.catalogue.LibraryItemWithMedia
import com.emptysol.aeroplayer.data.library.PersonalLibraryRepository
import com.emptysol.aeroplayer.data.library.RestoreConflictStrategy
import com.emptysol.aeroplayer.data.library.WatchStatus
import com.emptysol.aeroplayer.data.metadata.JikanMetadataProvider
import com.emptysol.aeroplayer.data.metadata.MetadataMatchingPipeline
import com.emptysol.aeroplayer.data.metadata.ScoredMetadataCandidate
import com.emptysol.aeroplayer.data.metadata.TmdbMetadataProvider
import com.emptysol.aeroplayer.data.metadata.TvMazeMetadataProvider
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.data.source.repository.ArchiveCatalogRepository
import com.emptysol.aeroplayer.data.source.repository.DiscoverySourceCatalogAdapter
import com.emptysol.aeroplayer.data.source.repository.MultiSourceCatalogRepository
import com.emptysol.aeroplayer.data.sources.AniListConnector
import com.emptysol.aeroplayer.data.sources.BlenderStudioDiscoverySource
import com.emptysol.aeroplayer.data.sources.DiscoverySource
import com.emptysol.aeroplayer.data.sources.InternetArchiveDiscoverySource
import com.emptysol.aeroplayer.data.sources.PublicDomainCatalogDiscoverySource
import com.emptysol.aeroplayer.data.sources.TmdbDiscoverySource
import com.emptysol.aeroplayer.data.sync.SourceSyncCoordinator
import com.emptysol.aeroplayer.data.sync.SourceSyncWorker
import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.domain.identity.TitleNormalizer
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.manga.*
import com.emptysol.aeroplayer.openscreen.*
import com.emptysol.aeroplayer.player.StreamHeaderRegistry
import com.emptysol.aeroplayer.resolver.*
import com.emptysol.aeroplayer.ui.components.*
import com.emptysol.aeroplayer.ui.navigation.DiscoverSessionState
import com.emptysol.aeroplayer.ui.navigation.DiscoverTabBackStack
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.PlaylistAddCheck
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

@OptIn(ExperimentalMaterial3Api::class, ExperimentalSharedTransitionApi::class)
@Composable
fun DiscoverScreen(
    onSwitchToLibrary: () -> Unit,
    onOpenTorrents: () -> Unit,
    onPlayStream: (title: String, streamUrl: String, subtitleUrl: String?) -> Unit,
    onPlayStreamQueue: (selectedIndex: Int, episodes: List<Pair<String, String>>) -> Unit = { idx, list ->
        list.getOrNull(idx)?.let { (t, u) -> onPlayStream(t, u, null) }
    },
    onStreamTorrentSequential: (title: String, torrentOrMagnetUrl: String) -> Unit = { _, _ -> },
    onDownloadDirect: (title: String, downloadUrl: String) -> Unit,
    onDownloadTorrent: (title: String, torrentOrMagnetUrl: String) -> Unit,
    sessionState: DiscoverSessionState = DiscoverSessionState(),
    onSessionStateChange: (DiscoverSessionState) -> Unit = {},
    activePlayerTitle: String? = null,
    onResumeActivePlayer: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current

    val repository = remember { DiscoverRepository() }
    val persistence = remember(context) { DiscoverPersistenceManager(context) }
    val appDb = remember(context) { AppDatabase.getDatabase(context) }
    val catalogueRepo = remember(appDb) { CatalogueRepository(appDb.catalogueDao()) }
    val personalLibraryRepo = remember(appDb, catalogueRepo) {
        PersonalLibraryRepository(appDb.catalogueDao(), appDb.mediaHubDao(), catalogueRepo)
    }
    val metadataPipeline = remember(catalogueRepo) {
        MetadataMatchingPipeline(
            providers = listOf(
                AniListConnector(),
                JikanMetadataProvider(),
                TvMazeMetadataProvider(),
                TmdbMetadataProvider()
            ),
            catalogueRepository = catalogueRepo
        )
    }

    val watchlistItems by persistence.watchlistItems.collectAsStateWithLifecycle()
    val watchProgressList by persistence.watchProgressList.collectAsStateWithLifecycle()
    val userReviews by persistence.userReviews.collectAsStateWithLifecycle()
    val customPlugins by persistence.customPlugins.collectAsStateWithLifecycle()

    val openScreenStore = remember(context) { OpenScreenStateStore(context) }
    val osWatchlist by openScreenStore.watchlist.collectAsStateWithLifecycle()
    val osWatchedMap by openScreenStore.watchedMap.collectAsStateWithLifecycle()
    var availableGenres by remember { mutableStateOf<List<OpenScreenGenre>>(emptyList()) }
    var selectedGenre by remember { mutableStateOf<OpenScreenGenre?>(null) }
    var selectedSubDubForDetail by remember { mutableStateOf<SubDubAvailability?>(null) }

    val customCollectionsFlow = remember(personalLibraryRepo) { personalLibraryRepo.observeCustomCollections() }
    val roomLibraryFlow = remember(personalLibraryRepo) { personalLibraryRepo.observeLibrary() }
    val searchHistoryFlow = remember(personalLibraryRepo) { personalLibraryRepo.observeSearchHistory() }
    val pendingReviewsFlow = remember(personalLibraryRepo) { personalLibraryRepo.observePendingIdentityReviews() }
    val recentSyncRunsFlow = remember(personalLibraryRepo) { personalLibraryRepo.observeRecentSyncRuns() }

    val customCollections by customCollectionsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val roomLibraryItems by roomLibraryFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val searchHistory by searchHistoryFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val pendingIdentityReviews by pendingReviewsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val recentSyncRuns by recentSyncRunsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var tabStack by remember { mutableStateOf(sessionState.tabStack) }
    val activeTab = tabStack.current
    fun selectTab(tab: DiscoverAppTab) {
        tabStack = tabStack.select(tab)
    }
    var selectedCategory by remember { mutableStateOf(sessionState.selectedCategory) }
    var selectedProvider by remember { mutableStateOf(sessionState.selectedProvider) }
    var searchQuery by remember { mutableStateOf(sessionState.searchQuery) }
    var activeSearchQuery by remember { mutableStateOf(sessionState.activeSearchQuery) }
    var isSearchExpanded by remember { mutableStateOf(sessionState.activeSearchQuery.isNotBlank()) }

    val archiveCatalogRepo = remember(catalogueRepo, metadataPipeline, appDb, customPlugins) {
        val providers = buildList {
            add(ArchiveCatalogRepository(catalogueRepository = catalogueRepo))
            add(DiscoverySourceCatalogAdapter(BlenderStudioDiscoverySource()))
            add(DiscoverySourceCatalogAdapter(PublicDomainCatalogDiscoverySource()))
            add(DiscoverySourceCatalogAdapter(AniListConnector()))
            val tmdb = TmdbDiscoverySource()
            if (tmdb.isConfigured()) add(DiscoverySourceCatalogAdapter(tmdb))
            customPlugins.filter {
                it.enabled && SourceUrlValidator.validateRemoteSourceUrl(it.endpointUrl.replace("{query}", "test")).isValid
            }.forEach { plugin ->
                add(
                    DiscoverySourceCatalogAdapter(
                        com.emptysol.aeroplayer.data.sources.TorznabRssDiscoverySource(
                            sourceId = plugin.id,
                            displayName = plugin.name,
                            endpointUrl = plugin.endpointUrl
                        )
                    )
                )
            }
        }
        MultiSourceCatalogRepository(
            providers = providers,
            metadataPipeline = metadataPipeline,
            mediaHubDao = appDb.mediaHubDao()
        )
    }

    var advancedFilter by remember { mutableStateOf(DiscoverAdvancedFilterState()) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showArchiveExplorerSheet by remember { mutableStateOf(false) }
    var releaseComparisonItem by remember { mutableStateOf<DiscoverItem?>(null) }
    var metadataReviewItem by remember { mutableStateOf<DiscoverItem?>(null) }
    var metadataCandidates by remember { mutableStateOf<List<ScoredMetadataCandidate>>(emptyList()) }
    var isLoadingMetadataCandidates by remember { mutableStateOf(false) }
    var isSyncingCatalog by remember { mutableStateOf(false) }

    var loadedItems by remember {
        mutableStateOf(repository.getInstantInitialItems(sessionState.selectedCategory, sessionState.selectedProvider))
    }
    var serverStatuses by remember { mutableStateOf<List<DiscoverServerStatus>>(emptyList()) }
    var tmdbActive by remember { mutableStateOf(repository.isTmdbConfigured()) }
    var isLoading by remember { mutableStateOf(loadedItems.isEmpty()) }
    var isPullRefreshing by remember { mutableStateOf(false) }
    var feedRefreshNonce by remember { mutableIntStateOf(0) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }
    var hasMorePages by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var loadMoreError by remember { mutableStateOf<String?>(null) }
    var feedGeneration by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current

    var selectedItemForSheet by remember { mutableStateOf(sessionState.selectedDetailItem) }
    var activeDetailTransitionKey by remember { mutableStateOf<String?>(null) }
    var isFetchingDetail by remember { mutableStateOf(false) }

    val airingTrackStore = remember(context) { AiringTrackStore(context) }
    val airingScheduleRepo = remember(airingTrackStore) { AiringScheduleRepository(trackStore = airingTrackStore) }
    val mediaGraphRepo = remember { MediaGraphRepository() }

    val trackedAiringSubs by airingTrackStore.trackedSubscriptions.collectAsStateWithLifecycle()
    val trackedAiringKeys = remember(trackedAiringSubs) { trackedAiringSubs.map { it.canonicalKey }.toSet() }
    var airingSlots by remember { mutableStateOf(airingTrackStore.loadCachedSchedule()) }
    var isLoadingSchedule by remember { mutableStateOf(false) }
    var scheduleFromCache by remember { mutableStateOf(airingSlots.isNotEmpty()) }
    var scheduleError by remember { mutableStateOf<String?>(null) }

    var activeMediaGraph by remember { mutableStateOf<MediaGraphSnapshot?>(null) }
    var isLoadingMediaGraph by remember { mutableStateOf(false) }

    // Decoupled Resolver Layer: Self-Hosted Media Servers (Jellyfin/Seanime), Cloud Debrid & Declarative JSON Manifests
    val serverAddonStore = remember(context) { ServerAndAddonConfigStore(context) }
    val debridStore = remember(context) { DebridAccountStore(context) }
    val debridClient = remember { DebridCloudClient() }
    val mangaHistoryStore = remember(context) { AeroMangaLocalHistoryStore(context) }
    val selfHostedClient = remember { SelfHostedServerClient() }
    val streamResolverManager = remember(serverAddonStore, debridStore, debridClient, selfHostedClient, appDb) {
        StreamResolverManager(
            configStore = serverAddonStore,
            serverClient = selfHostedClient,
            loadLocalMedia = { appDb.mediaDao().getAllMediaDirect() },
            debridStore = debridStore,
            debridClient = debridClient
        )
    }
    val connectedServers by serverAddonStore.servers.collectAsStateWithLifecycle()
    val jsonManifestAddons by serverAddonStore.addons.collectAsStateWithLifecycle()
    val debridAccounts by debridStore.accounts.collectAsStateWithLifecycle()
    val localCbzHistory by mangaHistoryStore.recentEntries.collectAsStateWithLifecycle()
    val aniFinStore = remember(context) { AniFinQueueStore(context) }
    val aniFinQueue by aniFinStore.queue.collectAsStateWithLifecycle()

    var isConnectingServer by remember { mutableStateOf(false) }
    var connectServerError by remember { mutableStateOf<String?>(null) }
    var isAddingManifest by remember { mutableStateOf(false) }
    var addManifestError by remember { mutableStateOf<String?>(null) }

    var debridCloudTorrents by remember { mutableStateOf<List<DebridCloudTorrentItem>>(emptyList()) }
    var isDebridBusy by remember { mutableStateOf(false) }
    var debridError by remember { mutableStateOf<String?>(null) }

    var showMangaReaderDialog by remember { mutableStateOf(false) }
    var serverMangaEntries by remember { mutableStateOf<List<AeroMangaEntry>>(emptyList()) }
    var selectedMangaEntry by remember { mutableStateOf<AeroMangaEntry?>(null) }
    var mangaChapters by remember { mutableStateOf<List<AeroMangaChapter>>(emptyList()) }
    var selectedMangaChapter by remember { mutableStateOf<AeroMangaChapter?>(null) }
    var mangaPages by remember { mutableStateOf<List<AeroMangaPage>>(emptyList()) }
    var mangaInitialPage by remember { mutableIntStateOf(0) }
    var isLoadingManga by remember { mutableStateOf(false) }
    var mangaError by remember { mutableStateOf<String?>(null) }

    var browsingServer by remember { mutableStateOf<SelfHostedServerConfig?>(null) }
    var browsingServerItems by remember { mutableStateOf<List<DiscoverItem>>(emptyList()) }
    var browsingServerCategory by remember { mutableStateOf(DiscoverCategory.ALL) }
    var browsingServerQuery by remember { mutableStateOf("") }
    var isLoadingServerLibrary by remember { mutableStateOf(false) }
    var serverLibraryError by remember { mutableStateOf<String?>(null) }

    var jfResumeAndNextUpItems by remember { mutableStateOf<List<DiscoverItem>>(emptyList()) }
    var jfLibraryHomeItems by remember { mutableStateOf<List<DiscoverItem>>(emptyList()) }
    var seerrTrendingItems by remember { mutableStateOf<List<DiscoverItem>>(emptyList()) }
    var isLoadingServersFeed by remember { mutableStateOf(false) }

    var jfActiveSessions by remember { mutableStateOf<List<JellyfinActiveSession>>(emptyList()) }
    var isLoadingJfSessions by remember { mutableStateOf(false) }

    var seanimeStatus by remember { mutableStateOf<SeanimeServerStatus?>(null) }
    var seanimeMissingEpisodes by remember { mutableStateOf<List<SeanimeMissingEpisodeEntry>>(emptyList()) }
    var seanimeTorrentQueue by remember { mutableStateOf<List<SeanimeTorrentItem>>(emptyList()) }
    var seanimeAutoRules by remember { mutableStateOf<List<SeanimeAutoDownloaderRule>>(emptyList()) }
    var isLoadingSeanimeHub by remember { mutableStateOf(false) }

    var showQuickConnectDialog by remember { mutableStateOf(false) }
    var quickConnectTargetUrl by remember { mutableStateOf("") }
    var quickConnectTargetName by remember { mutableStateOf("") }
    var quickConnectSession by remember { mutableStateOf<JellyfinQuickConnectSession?>(null) }
    var isQuickConnectBusy by remember { mutableStateOf(false) }
    var quickConnectError by remember { mutableStateOf<String?>(null) }

    var detailJfSegments by remember { mutableStateOf<List<JellyfinMediaSegment>>(emptyList()) }
    var detailJfPlaybackInfo by remember { mutableStateOf<JellyfinPlaybackMediaInfo?>(null) }
    var isDetailJfPlayed by remember { mutableStateOf(false) }

    var resolvedDetailStreams by remember { mutableStateOf<List<ResolvedStream>>(emptyList()) }
    var isResolvingDetailStreams by remember { mutableStateOf(false) }

    fun refreshDebridCloudCache() {
        val activeAcc = debridAccounts.filter { it.enabled }
        if (activeAcc.isEmpty()) {
            debridCloudTorrents = emptyList()
            return
        }
        val seanimeSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
        scope.launch {
            isDebridBusy = true
            debridError = null
            val list = activeAcc.flatMap { acc ->
                debridClient.fetchCachedTorrents(acc, seanimeSrv).getOrDefault(emptyList())
            }
            debridCloudTorrents = list
            isDebridBusy = false
        }
    }

    fun refreshServerMangaLibrary() {
        val seanimeSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
        if (seanimeSrv == null) {
            serverMangaEntries = emptyList()
            return
        }
        scope.launch {
            isLoadingManga = true
            mangaError = null
            selfHostedClient.fetchSeanimeMangaCollection(seanimeSrv)
                .onSuccess { serverMangaEntries = it }
                .onFailure { err -> mangaError = err.message }
            isLoadingManga = false
        }
    }

    fun refreshSeanimeWorkspace() {
        val seanimeSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
        if (seanimeSrv == null) {
            seanimeStatus = null
            seanimeMissingEpisodes = emptyList()
            seanimeTorrentQueue = emptyList()
            seanimeAutoRules = emptyList()
            return
        }
        scope.launch {
            isLoadingSeanimeHub = true
            supervisorScope {
                val stDef = async { selfHostedClient.fetchSeanimeStatus(seanimeSrv).getOrNull() }
                val missDef = async { selfHostedClient.fetchSeanimeMissingEpisodes(seanimeSrv).getOrDefault(emptyList()) }
                val torDef = async { selfHostedClient.fetchSeanimeTorrentQueue(seanimeSrv).getOrDefault(emptyList()) }
                val rulesDef = async { selfHostedClient.fetchSeanimeAutoDownloaderRules(seanimeSrv).getOrDefault(emptyList()) }
                seanimeStatus = stDef.await()
                seanimeMissingEpisodes = missDef.await()
                seanimeTorrentQueue = torDef.await()
                seanimeAutoRules = rulesDef.await()
            }
            isLoadingSeanimeHub = false
        }
    }

    fun refreshConnectedServersHomeFeed() {
        val active = connectedServers.filter { it.enabled }
        if (active.isEmpty()) {
            jfResumeAndNextUpItems = emptyList()
            jfLibraryHomeItems = emptyList()
            seerrTrendingItems = emptyList()
            seanimeMissingEpisodes = emptyList()
            return
        }
        scope.launch {
            isLoadingServersFeed = true
            supervisorScope {
                val jfServers = active.filter { it.serverType == SelfHostedServerType.JELLYFIN }
                val mediaServers = active.filter {
                    it.serverType == SelfHostedServerType.JELLYFIN || it.serverType == SelfHostedServerType.SEANIME
                }
                val seerrServers = active.filter { it.serverType == SelfHostedServerType.JELLYSEERR }
                val seanimeSrv = active.firstOrNull { it.serverType == SelfHostedServerType.SEANIME }

                val nextUpDeferred = async {
                    jfServers.map { srv ->
                        async {
                            val resume = selfHostedClient.fetchJellyfinResumeItems(srv, 10).getOrDefault(emptyList())
                            val nextUp = selfHostedClient.fetchJellyfinNextUp(srv, 10).getOrDefault(emptyList())
                            (resume + nextUp).distinctBy { it.id }
                        }
                    }.awaitAll().flatten()
                }
                val libraryDeferred = async {
                    mediaServers.map { srv ->
                        async {
                            selfHostedClient.fetchServerLibrary(srv, DiscoverCategory.ALL, "", 16).getOrDefault(emptyList())
                        }
                    }.awaitAll().flatten()
                }
                val seerrDeferred = async {
                    seerrServers.map { srv ->
                        async {
                            selfHostedClient.fetchServerLibrary(srv, DiscoverCategory.ALL, "", 16).getOrDefault(emptyList())
                        }
                    }.awaitAll().flatten()
                }
                val missingDeferred = async {
                    seanimeSrv?.let { selfHostedClient.fetchSeanimeMissingEpisodes(it).getOrDefault(emptyList()) } ?: emptyList()
                }

                jfResumeAndNextUpItems = nextUpDeferred.await()
                val fetchedLib = libraryDeferred.await()
                jfLibraryHomeItems = fetchedLib
                seerrTrendingItems = seerrDeferred.await()
                seanimeMissingEpisodes = missingDeferred.await()
                if (fetchedLib.isNotEmpty()) {
                    aniFinStore.syncAgainstLibraryItems(fetchedLib)
                }
            }
            isLoadingServersFeed = false
        }
    }

    LaunchedEffect(connectedServers) {
        refreshConnectedServersHomeFeed()
        refreshSeanimeWorkspace()
    }

    fun refreshJellyfinActiveSessions() {
        val jfServers = connectedServers.filter { it.enabled && it.serverType == SelfHostedServerType.JELLYFIN }
        if (jfServers.isEmpty()) {
            jfActiveSessions = emptyList()
            return
        }
        scope.launch {
            isLoadingJfSessions = true
            jfActiveSessions = jfServers.flatMap { srv ->
                selfHostedClient.fetchJellyfinActiveSessions(srv).getOrDefault(emptyList())
            }
            isLoadingJfSessions = false
        }
    }

    fun loadSelfHostedServerLibrary(
        server: SelfHostedServerConfig,
        category: DiscoverCategory = browsingServerCategory,
        query: String = browsingServerQuery
    ) {
        scope.launch {
            isLoadingServerLibrary = true
            serverLibraryError = null
            val result = selfHostedClient.fetchServerLibrary(
                config = server,
                categoryFilter = category,
                searchQuery = query
            )
            result.onSuccess { items ->
                browsingServerItems = items
            }.onFailure { err ->
                serverLibraryError = err.message ?: "Unable to load library from ${server.displayName}"
            }
            isLoadingServerLibrary = false
        }
    }

    fun resolveStreamsForDetail(item: DiscoverItem) {
        scope.launch {
            isResolvingDetailStreams = true
            val req = StreamResolveRequest.fromDiscoverItem(item)
            resolvedDetailStreams = runCatching {
                streamResolverManager.resolveAll(req, fallbackItem = item)
            }.getOrDefault(emptyList())
            isResolvingDetailStreams = false
        }
    }

    var offlineSyncProgress by remember { mutableStateOf(OfflineSyncQueueProgress()) }
    var offlineCacheStats by remember { mutableStateOf(persistence.getOfflineCacheStats()) }

    val watchAnalyticsSummary = remember(
        watchlistItems,
        watchProgressList,
        roomLibraryItems,
        userReviews,
        trackedAiringSubs
    ) {
        WatchAnalyticsCalculator.compute(
            watchlistItems = watchlistItems,
            watchProgressList = watchProgressList,
            roomLibraryItems = roomLibraryItems,
            userReviews = userReviews,
            trackedSubscriptions = trackedAiringSubs
        )
    }

    fun refreshWeeklySchedule(force: Boolean = false) {
        scope.launch {
            isLoadingSchedule = true
            val res = airingScheduleRepo.loadWeeklySchedule(forceRefresh = force)
            airingSlots = res.slots
            scheduleFromCache = res.fromCache
            scheduleError = res.errorMessage
            isLoadingSchedule = false
        }
    }

    // Load AniList + TVMaze weekly airing schedule lazily when Schedule tab is opened (avoids startup bursts)
    LaunchedEffect(activeTab) {
        if (activeTab == DiscoverAppTab.SCHEDULE && (airingSlots.isEmpty() || !airingTrackStore.isCacheFresh())) {
            refreshWeeklySchedule(force = false)
        }
    }

    // Load Media Graph (franchise relations, cast & studio credits), Jellyfin MediaSegments/PlaybackInfo & StreamResolverManager
    LaunchedEffect(selectedItemForSheet?.id) {
        val current = selectedItemForSheet
        if (current == null) {
            activeMediaGraph = null
            isLoadingMediaGraph = false
            resolvedDetailStreams = emptyList()
            isResolvingDetailStreams = false
            selectedSubDubForDetail = null
            detailJfSegments = emptyList()
            detailJfPlaybackInfo = null
            isDetailJfPlayed = false
        } else {
            activeMediaGraph = null
            isLoadingMediaGraph = true
            selectedSubDubForDetail = null
            detailJfSegments = emptyList()
            detailJfPlaybackInfo = null
            isDetailJfPlayed = false
            resolveStreamsForDetail(current)
            val jfIds = SelfHostedServerClient.extractJellyfinIds(current.id)
            if (jfIds != null) {
                connectedServers.firstOrNull { it.id == jfIds.first }?.let { srv ->
                    launch {
                        val segs = selfHostedClient.fetchJellyfinMediaSegments(srv, jfIds.second).getOrDefault(emptyList())
                        val pInfo = selfHostedClient.fetchJellyfinPlaybackInfo(srv, jfIds.second).getOrNull()
                        detailJfSegments = segs
                        detailJfPlaybackInfo = pInfo
                        current.bestStreamUrl?.let { url ->
                            JellyfinPlaybackSessionRegistry.register(
                                url,
                                JellyfinPlaybackSessionContext(
                                    server = srv,
                                    itemId = jfIds.second,
                                    playSessionId = pInfo?.playSessionId.orEmpty(),
                                    segments = segs,
                                    trickplay = pInfo?.trickplay
                                )
                            )
                        }
                    }
                }
            }
            if (current.isAnime || current.category == DiscoverCategory.ANIME) {
                launch {
                    selectedSubDubForDetail = repository.fetchAnimeSubDubAvailability(current)
                }
            }
            activeMediaGraph = runCatching {
                mediaGraphRepo.loadGraphForItem(current, loadedItems)
            }.getOrNull()
            isLoadingMediaGraph = false
        }
    }

    LaunchedEffect(selectedCategory) {
        selectedGenre = null
        availableGenres = repository.loadGenresForCategory(selectedCategory)
    }

    var newsArticles by remember { mutableStateOf(repository.defaultOpenSourceNewsSeeds()) }
    var selectedNewsSubCategory by remember { mutableStateOf(DiscoverNewsCategory.ALL) }
    var selectedNewsArticleForSheet by remember { mutableStateOf<DiscoverNewsArticle?>(null) }

    // Schedule periodic background catalog sync safely (no-op in tests without WorkManager init)
    LaunchedEffect(Unit) {
        runCatching { SourceSyncWorker.schedulePeriodicSync(context) }
    }

    // SAF Backup Export Launcher
    val exportSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = personalLibraryRepo.exportBackupJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                }.onSuccess {
                    Toast.makeText(context, "Library backup saved to file", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // SAF Backup Restore Launcher
    val importSafLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val res = runCatching {
                    val raw = context.contentResolver.openInputStream(uri)
                        ?.bufferedReader(Charsets.UTF_8)
                        ?.use { it.readText() }
                        .orEmpty()
                    personalLibraryRepo.restoreBackupJson(raw, RestoreConflictStrategy.MERGE).getOrThrow()
                }
                Toast.makeText(
                    context,
                    res.fold(
                        onSuccess = { count -> "Restored $count library records" },
                        onFailure = { err -> "Restore failed: ${err.message}" }
                    ),
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // SAF Local Video Import Launcher (Zero broad storage permissions)
    val importLocalVideosLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val imported = personalLibraryRepo.importLocalSafVideos(context, uris)
                Toast.makeText(
                    context,
                    if (imported.isNotEmpty()) "Imported ${imported.size} local video(s) into catalog" else "No readable video files selected",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    // SAF Local CBZ / ZIP Comic & Manga Archive Launcher (zero broad storage permissions)
    val openLocalCbzLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                isLoadingManga = true
                mangaError = null
                val displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "Local Manga.cbz"
                LocalCbzReaderEngine.inspectLocalCbz(context, uri, displayName)
                    .onSuccess { (entry, parsedPages) ->
                        mangaHistoryStore.saveEntry(entry)
                        selectedMangaEntry = entry
                        mangaChapters = emptyList()
                        selectedMangaChapter = null
                        mangaInitialPage = mangaHistoryStore.getLastPage(entry.id, "local_cbz")
                        mangaPages = parsedPages
                        showMangaReaderDialog = true
                    }
                    .onFailure { err ->
                        Toast.makeText(context, err.message ?: "Unable to read CBZ archive", Toast.LENGTH_LONG).show()
                    }
                isLoadingManga = false
            }
        }
    }

    // SAF AniFin Jellyfin Folder & NFO Manifest Export Launcher
    val exportAniFinManifestLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val json = aniFinStore.exportManifestJson()
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(json.toByteArray(Charsets.UTF_8))
                    }
                    aniFinQueue.forEach { qItem ->
                        aniFinStore.updateStatus(qItem.id, AniFinQueueStatus.EXPORTED)
                    }
                }.onSuccess {
                    Toast.makeText(context, "AniFin Jellyfin organizer manifest exported", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(context, "Export failed: ${err.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Responsive debounced search: fast 120ms remote trigger + instant frame-0 local filtering
    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed == activeSearchQuery) return@LaunchedEffect
        if (trimmed.isEmpty()) {
            activeSearchQuery = ""
        } else {
            delay(120L)
            activeSearchQuery = trimmed
        }
    }

    // Fetch live open-source news/events lazily only when user selects the News category
    LaunchedEffect(selectedCategory, selectedNewsSubCategory) {
        if (selectedCategory != DiscoverCategory.NEWS_EVENTS) return@LaunchedEffect
        val fetchedNews = repository.loadNewsAndEvents(category = selectedNewsSubCategory)
        if (fetchedNews.isNotEmpty()) {
            newsArticles = fetchedNews
        }
    }

    // Initial & filter-triggered load (Page 1) with instant local/cache hydration
    LaunchedEffect(selectedCategory, selectedProvider, activeSearchQuery, selectedGenre, customPlugins, feedRefreshNonce) {
        val gen = ++feedGeneration
        errorMessage = null
        loadMoreError = null
        currentPage = 1
        hasMorePages = true
        isLoadingMore = false
        val forcePullRefresh = isPullRefreshing

        val activeGenre = selectedGenre
        if (activeGenre != null && activeSearchQuery.isBlank()) {
            if (!forcePullRefresh) isLoading = true
            val genreItems = repository.loadItemsByGenre(selectedCategory, activeGenre, page = 1)
            if (gen != feedGeneration) return@LaunchedEffect
            loadedItems = genreItems
            hasMorePages = genreItems.isNotEmpty()
            errorMessage = if (genreItems.isEmpty()) "No titles found for ${activeGenre.name}." else null
            isLoading = false
            isPullRefreshing = false
        } else {
            // Instant zero-latency frame-0 seed or cached feed so users never stare at a blank skeleton
            val instant = if (forcePullRefresh) emptyList() else repository.getInstantInitialItems(
                category = selectedCategory,
                provider = selectedProvider,
                searchQuery = activeSearchQuery,
                customPlugins = customPlugins
            )
            if (activeSearchQuery.isNotBlank()) {
                // Immediately replace stale catalog items with instant matches (or empty) and show active search loading
                loadedItems = instant
                isLoading = true
            } else if (instant.isNotEmpty()) {
                loadedItems = instant
                isLoading = false
            } else if (!forcePullRefresh) {
                isLoading = true
            }

            val res = repository.loadFeed(
                category = selectedCategory,
                provider = selectedProvider,
                searchQuery = activeSearchQuery,
                page = 1,
                customPlugins = customPlugins,
                forceRefresh = forcePullRefresh
            )
            if (gen != feedGeneration) return@LaunchedEffect
            if (res.items.isNotEmpty() || instant.isEmpty()) {
                // If user already scrolled and loaded Page 2+ while Page 1 was hydrating, merge instead of wiping Page 2!
                loadedItems = if (currentPage > 1 && loadedItems.isNotEmpty()) {
                    DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(res.items + loadedItems)
                } else {
                    res.items
                }
            }
            serverStatuses = res.serverStatuses
            tmdbActive = res.tmdbActive
            errorMessage = if (loadedItems.isEmpty()) res.errorMessage else null
            hasMorePages = loadedItems.isNotEmpty() && selectedCategory != DiscoverCategory.BLENDER_4K
            isLoading = false
            isPullRefreshing = false

            // Gently pre-warm Page 2 of the active feed so scrolling down loads Page 2 instantly
            if (activeSearchQuery.isBlank() &&
                loadedItems.isNotEmpty() &&
                hasMorePages &&
                !com.emptysol.aeroplayer.core.BatterySaverPolicy.isEnabledFlow.value
            ) {
                delay(1_200L)
                if (gen == feedGeneration) {
                    repository.prefetchNextPage(
                        category = selectedCategory,
                        provider = selectedProvider,
                        nextPage = 2,
                        customPlugins = customPlugins
                    )
                }
            }
        }
    }

    // Load-on-demand pagination function with race guard, overlap skip & transient-error retry
    fun loadNextPage() {
        if (isLoading || isLoadingMore || !hasMorePages) return
        val requestGen = feedGeneration
        val nextPage = currentPage + 1
        isLoadingMore = true
        loadMoreError = null
        scope.launch {
            try {
                val activeGenre = selectedGenre
                if (activeGenre != null && activeSearchQuery.isBlank()) {
                    val moreGenre = repository.loadItemsByGenre(selectedCategory, activeGenre, page = nextPage)
                    if (requestGen != feedGeneration) return@launch
                    if (moreGenre.isEmpty()) {
                        if (nextPage <= 3) {
                            loadMoreError = "Couldn't load more"
                        } else {
                            hasMorePages = false
                        }
                    } else {
                        val prevCount = loadedItems.size
                        val combined = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(loadedItems + moreGenre)
                        loadedItems = combined
                        currentPage = nextPage
                        if (combined.size <= prevCount && nextPage >= 4) {
                            hasMorePages = false
                        }
                    }
                } else {
                    var targetPage = nextPage
                    var res = repository.loadFeed(
                        category = selectedCategory,
                        provider = selectedProvider,
                        searchQuery = activeSearchQuery,
                        page = targetPage,
                        customPlugins = customPlugins
                    )
                    if (requestGen != feedGeneration) return@launch

                    val prevCount = loadedItems.size
                    var combined = if (res.items.isNotEmpty()) {
                        DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(loadedItems + res.items)
                    } else {
                        loadedItems
                    }

                    // If Page 2 only returned overlapping titles or timed out transiently, try page 3 once automatically
                    if (combined.size <= prevCount && targetPage == 2 && activeSearchQuery.isBlank()) {
                        targetPage = 3
                        val retryRes = repository.loadFeed(
                            category = selectedCategory,
                            provider = selectedProvider,
                            searchQuery = activeSearchQuery,
                            page = targetPage,
                            customPlugins = customPlugins
                        )
                        if (requestGen != feedGeneration) return@launch
                        if (retryRes.items.isNotEmpty()) {
                            res = retryRes
                            combined = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(loadedItems + retryRes.items)
                        }
                    }

                    if (res.items.isEmpty()) {
                        // Never permanently kill pagination on Page 2/3 due to a transient timeout or rate limit
                        if (targetPage <= 3) {
                            loadMoreError = "Couldn't load more"
                        } else {
                            val allOffline = res.serverStatuses.isNotEmpty() && res.serverStatuses.all { !it.isOnline }
                            if (allOffline) {
                                loadMoreError = "Couldn't load more"
                            } else {
                                hasMorePages = false
                            }
                        }
                    } else {
                        loadedItems = combined
                        currentPage = targetPage
                        if (combined.size <= prevCount && targetPage >= 4) {
                            hasMorePages = false
                        }
                    }
                }
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                if (requestGen == feedGeneration) {
                    loadMoreError = "Couldn't load more"
                }
            } finally {
                if (requestGen == feedGeneration) {
                    isLoadingMore = false
                }
            }
        }
    }

    fun openDetailSheet(item: DiscoverItem) {
        selectedItemForSheet = item
        isFetchingDetail = true
        scope.launch {
            val jfIds = SelfHostedServerClient.extractJellyfinIds(item.id)
            val enriched = if (jfIds != null && item.isSeries && item.seasons.isEmpty()) {
                val srv = connectedServers.firstOrNull { it.id == jfIds.first }
                if (srv != null) {
                    val seasons = selfHostedClient.fetchJellyfinSeasonsAndEpisodes(srv, jfIds.second)
                        .getOrDefault(emptyList())
                    item.copy(seasons = seasons, isDetailEnriched = true)
                } else {
                    item
                }
            } else if (jfIds != null || item.id.startsWith("seanime:")) {
                item
            } else {
                repository.enrichItemDetails(item)
            }
            persistence.cacheItemMetadataOffline(enriched)
            if (selectedItemForSheet?.canonicalKey == item.canonicalKey || selectedItemForSheet?.id == item.id) {
                selectedItemForSheet = enriched
            }
            isFetchingDetail = false
        }
    }

    fun playItemWithTracking(
        item: DiscoverItem,
        title: String,
        streamUrl: String,
        subtitleUrl: String?,
        allowSelfHostedLan: Boolean = false
    ) {
        val isSelfHosted = allowSelfHostedLan || item.id.startsWith("jellyfin:") || item.id.startsWith("seanime:")
        val policy = PlaybackSourcePolicy.validatePlaybackUri(
            rawUri = streamUrl,
            allowSelfHostedLan = isSelfHosted
        )
        if (!policy.allowed) {
            Toast.makeText(context, policy.reason ?: "Blocked unsafe media source", Toast.LENGTH_SHORT).show()
            return
        }
        val jfIds = SelfHostedServerClient.extractJellyfinIds(item.id)
        if (jfIds != null) {
            connectedServers.firstOrNull { it.id == jfIds.first }?.let { srv ->
                StreamHeaderRegistry.registerHeaders(streamUrl, SelfHostedServerClient.buildJellyfinHeaders(srv))
                JellyfinPlaybackSessionRegistry.register(
                    streamUrl,
                    JellyfinPlaybackSessionContext(
                        server = srv,
                        itemId = jfIds.second,
                        playSessionId = detailJfPlaybackInfo?.playSessionId.orEmpty(),
                        segments = detailJfSegments,
                        trickplay = detailJfPlaybackInfo?.trickplay
                    )
                )
            }
        }
        scope.launch {
            persistence.recordWatchProgress(
                item = item,
                streamUrl = streamUrl,
                progressFraction = 0.18f
            )
            persistence.cacheItemMetadataOffline(item)
            runCatching {
                personalLibraryRepo.saveWatchProgressCheckpoint(
                    media = item.toDomainMediaItem(),
                    positionMs = 18_000L,
                    durationMs = 100_000L,
                    sourceUri = streamUrl
                )
            }
        }
        onPlayStream(title, streamUrl, subtitleUrl)
    }

    fun playResolvedStream(item: DiscoverItem, resolved: ResolvedStream) {
        val policy = streamResolverManager.prepareStreamForPlayback(resolved)
        if (!policy.allowed) {
            Toast.makeText(context, policy.reason ?: "Blocked unsafe resolved stream", Toast.LENGTH_SHORT).show()
            return
        }
        if (resolved.jellyfinServerId != null && resolved.jellyfinItemId != null) {
            connectedServers.firstOrNull { it.id == resolved.jellyfinServerId }?.let { srv ->
                scope.launch {
                    val segs = selfHostedClient.fetchJellyfinMediaSegments(srv, resolved.jellyfinItemId).getOrDefault(emptyList())
                    val pInfo = selfHostedClient.fetchJellyfinPlaybackInfo(srv, resolved.jellyfinItemId).getOrNull()
                    JellyfinPlaybackSessionRegistry.register(
                        resolved.streamUrl,
                        JellyfinPlaybackSessionContext(
                            server = srv,
                            itemId = resolved.jellyfinItemId,
                            playSessionId = pInfo?.playSessionId.orEmpty(),
                            segments = segs,
                            trickplay = pInfo?.trickplay
                        )
                    )
                }
            }
        }
        if (resolved.seanimeServerId != null && resolved.seanimeMediaId != null) {
            connectedServers.firstOrNull { it.id == resolved.seanimeServerId }?.let { srv ->
                SeanimePlaybackSessionRegistry.register(
                    resolved.streamUrl,
                    SeanimePlaybackContext(
                        server = srv,
                        mediaId = resolved.seanimeMediaId,
                        episodeNumber = resolved.seanimeEpisodeNumber ?: 1
                    )
                )
            }
        }
        playItemWithTracking(
            item = item,
            title = resolved.label.ifBlank { item.title },
            streamUrl = resolved.streamUrl,
            subtitleUrl = resolved.subtitles.firstOrNull()?.url,
            allowSelfHostedLan = resolved.isSelfHostedLan
        )
    }

    fun triggerManualCatalogSync() {
        if (isSyncingCatalog) return
        isSyncingCatalog = true
        scope.launch {
            val sources = buildList<DiscoverySource> {
                add(BlenderStudioDiscoverySource())
                add(PublicDomainCatalogDiscoverySource())
                add(InternetArchiveDiscoverySource())
                add(AniListConnector())
                val tmdb = TmdbDiscoverySource()
                if (tmdb.isConfigured()) add(tmdb)
            }
            val coordinator = SourceSyncCoordinator(
                sources = sources,
                catalogueRepository = catalogueRepo,
                mediaHubDao = appDb.mediaHubDao()
            )
            val results = coordinator.syncAllSources(maxPagesPerCategory = 1)
            val ingested = results.sumOf { it.itemsIngested }
            isSyncingCatalog = false
            Toast.makeText(context, "Catalog sync finished ($ingested items updated)", Toast.LENGTH_SHORT).show()
        }
    }

    fun openMetadataReviewFor(item: DiscoverItem) {
        metadataReviewItem = item
        metadataCandidates = emptyList()
        isLoadingMetadataCandidates = true
        scope.launch {
            val res = runCatching {
                metadataPipeline.resolveForRelease(
                    rawTitleOrFilename = item.title,
                    hintedYear = item.year,
                    hintedMediaType = item.toDomainMediaItem().mediaType
                )
            }.getOrNull()
            metadataCandidates = res?.candidates.orEmpty()
            isLoadingMetadataCandidates = false
        }
    }

    val watchlistKeys = remember(watchlistItems) {
        (watchlistItems.map { it.id } + watchlistItems.map { it.canonicalKey }).toSet()
    }

    // Persist Discover navigation session whenever tab/category/search/detail changes so
    // launching Player or Torrents and pressing Back restores the user's exact spot.
    LaunchedEffect(tabStack, selectedCategory, selectedProvider, searchQuery, activeSearchQuery, selectedItemForSheet) {
        onSessionStateChange(
            DiscoverSessionState(
                tabStack = tabStack,
                selectedCategory = selectedCategory,
                selectedProvider = selectedProvider,
                searchQuery = searchQuery,
                activeSearchQuery = activeSearchQuery,
                selectedDetailItem = selectedItemForSheet
            )
        )
    }

    // Priority BackHandler inside Discover: unwinds dialogs -> detail -> search -> tab history -> category filter.
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val openMenuDrawer: () -> Unit = { scope.launch { drawerState.open() } }
    val activeFilterCount = remember(selectedCategory, selectedProvider, selectedGenre, advancedFilter) {
        var count = 0
        if (selectedCategory != DiscoverCategory.ALL) count++
        if (selectedProvider != DiscoverProviderId.ALL_SOURCES) count++
        if (selectedGenre != null) count++
        if (advancedFilter.sortMode != "TOP_RATED") count++
        if (advancedFilter.minResolutionRank > 0 || advancedFilter.directStreamOnly) count++
        count
    }

    val hasInternalBackState = drawerState.isOpen ||
        showMangaReaderDialog ||
        browsingServer != null ||
        showArchiveExplorerSheet ||
        showFilterSheet ||
        releaseComparisonItem != null ||
        metadataReviewItem != null ||
        selectedNewsArticleForSheet != null ||
        selectedItemForSheet != null ||
        searchQuery.isNotBlank() ||
        activeSearchQuery.isNotBlank() ||
        tabStack.canPop ||
        selectedCategory != DiscoverCategory.ALL

    BackHandler(enabled = hasInternalBackState) {
        when {
            drawerState.isOpen -> scope.launch { drawerState.close() }
            showMangaReaderDialog -> showMangaReaderDialog = false
            browsingServer != null -> browsingServer = null
            showArchiveExplorerSheet -> showArchiveExplorerSheet = false
            showFilterSheet -> showFilterSheet = false
            releaseComparisonItem != null -> releaseComparisonItem = null
            metadataReviewItem != null -> metadataReviewItem = null
            selectedNewsArticleForSheet != null -> selectedNewsArticleForSheet = null
            selectedItemForSheet != null -> {
                selectedItemForSheet = null
                activeDetailTransitionKey = null
            }
            searchQuery.isNotBlank() || activeSearchQuery.isNotBlank() -> {
                searchQuery = ""
                activeSearchQuery = ""
                isSearchExpanded = false
            }
            tabStack.canPop -> tabStack = tabStack.pop()
            selectedCategory != DiscoverCategory.ALL -> selectedCategory = DiscoverCategory.ALL
        }
    }

    // Helper to open Detail with optional unique shared-element key for smooth hero transition
    fun openDetailWithTransition(item: DiscoverItem, originKey: String? = null) {
        activeDetailTransitionKey = originKey ?: "discover_detail_${item.id}"
        openDetailSheet(item)
    }

    // Global Reusable Slide-Out Menu Drawer + Adaptive Layout
    ModalNavigationDrawer(
        drawerState = drawerState,
        gesturesEnabled = selectedItemForSheet == null,
        drawerContent = {
            DiscoverNavigationDrawerSheet(
                selectedTab = activeTab,
                selectedCategory = selectedCategory,
                watchlistCount = watchlistItems.size,
                connectedServerCount = connectedServers.count { it.enabled },
                activePlayerTitle = activePlayerTitle,
                onSelectTab = { tab -> selectTab(tab) },
                onSelectCategory = { cat ->
                    selectedCategory = cat
                    selectedGenre = null
                    if (activeTab != DiscoverAppTab.HOME && activeTab != DiscoverAppTab.EXPLORE) {
                        selectTab(if (cat == DiscoverCategory.NEWS_EVENTS) DiscoverAppTab.HOME else DiscoverAppTab.EXPLORE)
                    }
                },
                onOpenFilters = { showFilterSheet = true },
                onOpenMangaReader = {
                    refreshServerMangaLibrary()
                    showMangaReaderDialog = true
                },
                onOpenTorrents = onOpenTorrents,
                onOpenArchiveExplorer = { showArchiveExplorerSheet = true },
                onSwitchToLibrary = onSwitchToLibrary,
                onResumeActivePlayer = onResumeActivePlayer,
                onCloseDrawer = { scope.launch { drawerState.close() } }
            )
        }
    ) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .testTag("discover_screen_root")
    ) {
        val isRailLayout = maxWidth >= 700.dp
        val isSideBySideLayout = maxWidth >= 840.dp
        val isSideDetailOpen = isSideBySideLayout && selectedItemForSheet != null
        val adaptiveGridColumns = when {
            isSideDetailOpen -> 2
            maxWidth >= 960.dp -> 4
            maxWidth >= 600.dp -> 3
            else -> 2
        }

        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            val sharedTransitionScope = this
            Row(modifier = Modifier.fillMaxSize()) {
                if (isRailLayout) {
                    DiscoverNavigationRail(
                        selectedTab = activeTab,
                        watchlistCount = watchlistItems.size,
                        activePlayerTitle = activePlayerTitle,
                        onSelectTab = { tab -> selectTab(tab) },
                        onSwitchToLibrary = onSwitchToLibrary,
                        onResumeActivePlayer = onResumeActivePlayer
                    )
                }

                Box(modifier = Modifier.weight(1.25f).fillMaxHeight()) {
                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        containerColor = MaterialTheme.colorScheme.background,
                        bottomBar = {
                            if (!isRailLayout) {
                                Column(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    // Compact 1-tap Now Playing bar when user paused Player & returned to Discover
                                    AnimatedVisibility(
                                        visible = !activePlayerTitle.isNullOrBlank() && selectedItemForSheet == null,
                                        enter = fadeIn(tween(180)) + slideInVertically { it / 2 },
                                        exit = fadeOut(tween(140)) + slideOutVertically { it / 2 }
                                    ) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            tonalElevation = 4.dp,
                                            shadowElevation = 6.dp,
                                            modifier = Modifier
                                                .padding(horizontal = 24.dp, vertical = 4.dp)
                                                .widthIn(max = 360.dp)
                                                .clip(RoundedCornerShape(50))
                                                .clickable(onClick = onResumeActivePlayer)
                                                .testTag("discover_resume_player_pill")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayCircleFilled,
                                                    contentDescription = "Return to Player",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Resume: ${activePlayerTitle.orEmpty()}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f, fill = false)
                                                )
                                            }
                                        }
                                    }

                                    DiscoverFloatingBottomDock(
                                        selectedTab = activeTab,
                                        watchlistCount = watchlistItems.size,
                                        onSelectTab = { tab -> selectTab(tab) }
                                    )
                                }
                            }
                        }
                    ) { innerPadding ->
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = innerPadding.calculateTopPadding())
                        ) {
                            AnimatedContent(
                                targetState = activeTab,
                                transitionSpec = {
                                    fadeIn(animationSpec = tween(170))
                                        .togetherWith(fadeOut(animationSpec = tween(120)))
                                },
                                label = "discover_tab_transition"
                            ) { currentTab ->
                                when (currentTab) {
                DiscoverAppTab.HOME -> {
                    val unifiedHomeItems = remember(loadedItems, jfLibraryHomeItems, seerrTrendingItems, activeSearchQuery) {
                        if (activeSearchQuery.isBlank()) {
                            loadedItems
                        } else {
                            val srvMatches = (jfLibraryHomeItems + seerrTrendingItems).filter {
                                it.title.contains(activeSearchQuery, ignoreCase = true) ||
                                    it.genres.any { g -> g.contains(activeSearchQuery, ignoreCase = true) }
                            }
                            DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(srvMatches + loadedItems)
                        }
                    }
                    DiscoverHomeTabContent(
                        allItems = unifiedHomeItems,
                        newsArticles = newsArticles,
                        airingSlots = airingSlots,
                        trackedAiringKeys = trackedAiringKeys,
                        selectedNewsSubCategory = selectedNewsSubCategory,
                        watchProgressList = watchProgressList,
                        watchlistKeys = watchlistKeys,
                        connectedServers = connectedServers,
                        jfResumeAndNextUpItems = jfResumeAndNextUpItems,
                        jfLibraryHomeItems = jfLibraryHomeItems,
                        seerrTrendingItems = seerrTrendingItems,
                        seanimeMissingEpisodes = seanimeMissingEpisodes,
                        isLoadingServersFeed = isLoadingServersFeed,
                        onRefreshServersFeed = { refreshConnectedServersHomeFeed() },
                        onBrowseSelfHostedServer = { srv ->
                            browsingServer = srv
                            browsingServerCategory = DiscoverCategory.ALL
                            browsingServerQuery = ""
                            browsingServerItems = emptyList()
                            loadSelfHostedServerLibrary(srv, DiscoverCategory.ALL, "")
                        },
                        onSelectMissingSeriesTitle = { title ->
                            searchQuery = title
                            activeSearchQuery = title
                            selectTab(DiscoverAppTab.EXPLORE)
                        },
                        selectedCategory = selectedCategory,
                        selectedProvider = selectedProvider,
                        isSearchExpanded = isSearchExpanded,
                        searchQuery = searchQuery,
                        activeSearchQuery = activeSearchQuery,
                        isLoading = isLoading,
                        isLoadingMore = isLoadingMore,
                        hasMorePages = hasMorePages,
                        currentPage = currentPage,
                        loadMoreError = loadMoreError,
                        gridColumns = adaptiveGridColumns,
                        tmdbActive = tmdbActive,
                        errorMessage = errorMessage,
                        onSelectCategory = { selectedCategory = it },
                        onSelectNewsSubCategory = { selectedNewsSubCategory = it },
                        onSelectNewsArticle = { selectedNewsArticleForSheet = it },
                        onToggleTrackAiringSlot = { slot ->
                            val nowTracked = airingTrackStore.toggleTrack(slot)
                            Toast.makeText(
                                context,
                                if (nowTracked) "Auto-tracking \"${slot.title}\"" else "Removed \"${slot.title}\" from tracking",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onSearchAiringTitle = { title ->
                            searchQuery = title
                            activeSearchQuery = title
                            selectTab(DiscoverAppTab.EXPLORE)
                        },
                        onOpenFullSchedule = { selectTab(DiscoverAppTab.SCHEDULE) },
                        onSelectProvider = { selectedProvider = it },
                        onToggleSearch = {
                            isSearchExpanded = !isSearchExpanded
                            if (!isSearchExpanded && activeSearchQuery.isNotEmpty()) {
                                searchQuery = ""
                                activeSearchQuery = ""
                            }
                        },
                        onSearchQueryChange = { searchQuery = it },
                        onSubmitSearch = {
                            val trimmed = searchQuery.trim()
                            activeSearchQuery = trimmed
                            focusManager.clearFocus()
                            if (trimmed.length >= 2) {
                                scope.launch { personalLibraryRepo.recordSearchQuery(trimmed) }
                            }
                        },
                        onClearSearch = {
                            searchQuery = ""
                            activeSearchQuery = ""
                        },
                        onSwitchToLibrary = onSwitchToLibrary,
                        onOpenTorrents = onOpenTorrents,
                        onOpenMangaReader = {
                            refreshServerMangaLibrary()
                            showMangaReaderDialog = true
                        },
                        onOpenSourcesTab = { selectTab(DiscoverAppTab.SOURCES) },
                        onOpenExploreCategory = { cat ->
                            selectedCategory = cat
                            selectTab(DiscoverAppTab.EXPLORE)
                        },
                        onOpenDetail = { openDetailWithTransition(it) },
                        onQuickPlay = { item ->
                            val stream = item.bestStreamUrl
                            val torrent = item.bestTorrentOrMagnet
                            when {
                                !stream.isNullOrBlank() -> playItemWithTracking(item, item.title, stream, item.subtitleTracks.firstOrNull()?.url)
                                !torrent.isNullOrBlank() -> onStreamTorrentSequential(item.title, torrent)
                                else -> openDetailWithTransition(item)
                            }
                        },
                        onResumeWatchProgress = { entry ->
                            if (entry.lastStreamUrl.isNotBlank()) {
                                onPlayStream(entry.title, entry.lastStreamUrl, null)
                            } else if (!entry.torrentUrl.isNullOrBlank()) {
                                onStreamTorrentSequential(entry.title, entry.torrentUrl)
                            }
                        },
                        onToggleWatchlist = { item ->
                            scope.launch { persistence.toggleWatchlist(item) }
                        },
                        activeFilterCount = activeFilterCount,
                        isRefreshing = isPullRefreshing,
                        onRefresh = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            isPullRefreshing = true
                            feedRefreshNonce++
                        },
                        onOpenMenuDrawer = openMenuDrawer,
                        onOpenFilterSheet = { showFilterSheet = true },
                        onLoadMore = { loadNextPage() }
                    )
                }

                DiscoverAppTab.SCHEDULE -> {
                    DiscoverScheduleTabContent(
                        slots = airingSlots,
                        trackedSubscriptions = trackedAiringSubs,
                        catalogItems = loadedItems,
                        isLoading = isLoadingSchedule,
                        isFromCache = scheduleFromCache,
                        errorMessage = scheduleError,
                        onOpenMenuDrawer = openMenuDrawer,
                        onRefresh = { refreshWeeklySchedule(force = true) },
                        onToggleTrack = { slot ->
                            val nowTracked = airingTrackStore.toggleTrack(slot)
                            Toast.makeText(
                                context,
                                if (nowTracked) "Auto-tracking \"${slot.title}\"" else "Stopped tracking \"${slot.title}\"",
                                Toast.LENGTH_SHORT
                            ).show()
                        },
                        onFindOrPlaySlot = { slot, matchedItem ->
                            if (matchedItem != null) {
                                openDetailWithTransition(matchedItem)
                            } else {
                                searchQuery = slot.title
                                activeSearchQuery = slot.title
                                selectTab(DiscoverAppTab.EXPLORE)
                            }
                        },
                        onMatchCatalog = { slot ->
                            airingScheduleRepo.matchCatalogItemForSlot(slot, loadedItems)
                        }
                    )
                }

                DiscoverAppTab.EXPLORE -> {
                    val unifiedExploreItems = remember(loadedItems, jfLibraryHomeItems, seerrTrendingItems, activeSearchQuery, selectedCategory) {
                        val extraPool = (jfLibraryHomeItems + seerrTrendingItems).filter { extra ->
                            val catOk = selectedCategory == DiscoverCategory.ALL || extra.category == selectedCategory
                            val queryOk = activeSearchQuery.isBlank() ||
                                extra.title.contains(activeSearchQuery, ignoreCase = true) ||
                                extra.genres.any { g -> g.contains(activeSearchQuery, ignoreCase = true) }
                            catOk && queryOk
                        }
                        if (extraPool.isEmpty()) loadedItems
                        else DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(extraPool + loadedItems)
                    }
                    DiscoverExploreTabContent(
                        allItems = unifiedExploreItems,
                        watchlistKeys = watchlistKeys,
                        selectedCategory = selectedCategory,
                        selectedProvider = selectedProvider,
                        availableGenres = availableGenres,
                        selectedGenre = selectedGenre,
                        advancedFilter = advancedFilter,
                        searchQuery = searchQuery,
                        activeSearchQuery = activeSearchQuery,
                        isLoading = isLoading,
                        isLoadingMore = isLoadingMore,
                        hasMorePages = hasMorePages,
                        currentPage = currentPage,
                        loadMoreError = loadMoreError,
                        gridColumns = adaptiveGridColumns,
                        onSelectCategory = { selectedCategory = it },
                        onSelectProvider = { selectedProvider = it },
                        onSelectGenre = { genre -> selectedGenre = genre },
                        onUpdateSortMode = { mode -> advancedFilter = advancedFilter.copy(sortMode = mode) },
                        onOpenFilterSheet = { showFilterSheet = true },
                        onSearchQueryChange = { searchQuery = it },
                        onSubmitSearch = {
                            val trimmed = searchQuery.trim()
                            activeSearchQuery = trimmed
                            focusManager.clearFocus()
                            if (trimmed.length >= 2) {
                                scope.launch { personalLibraryRepo.recordSearchQuery(trimmed) }
                            }
                        },
                        onClearSearch = {
                            searchQuery = ""
                            activeSearchQuery = ""
                        },
                        onOpenDetail = { openDetailSheet(it) },
                        onQuickPlay = { item ->
                            val stream = item.bestStreamUrl
                            if (!stream.isNullOrBlank()) {
                                playItemWithTracking(item, item.title, stream, item.subtitleTracks.firstOrNull()?.url)
                            } else {
                                openDetailSheet(item)
                            }
                        },
                        onToggleWatchlist = { item ->
                            scope.launch {
                                persistence.toggleWatchlist(item)
                                runCatching {
                                    personalLibraryRepo.upsertLibraryStatus(
                                        media = item.toDomainMediaItem(),
                                        watchStatus = WatchStatus.PLAN_TO_WATCH,
                                        inWatchlist = !watchlistKeys.contains(item.canonicalKey)
                                    )
                                }
                            }
                        },
                        activeFilterCount = activeFilterCount,
                        isRefreshing = isPullRefreshing,
                        onRefresh = {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            isPullRefreshing = true
                            feedRefreshNonce++
                        },
                        onOpenMenuDrawer = openMenuDrawer,
                        onClearAllFilters = {
                            selectedCategory = DiscoverCategory.ALL
                            selectedProvider = DiscoverProviderId.ALL_SOURCES
                            selectedGenre = null
                            advancedFilter = DiscoverAdvancedFilterState()
                            searchQuery = ""
                            activeSearchQuery = ""
                        },
                        onLoadMore = { loadNextPage() }
                    )
                }

                DiscoverAppTab.WATCHLIST -> {
                    DiscoverWatchlistTabContent(
                        onOpenMenuDrawer = openMenuDrawer,
                        watchlistItems = watchlistItems,
                        osWatchlist = osWatchlist,
                        watchProgressList = watchProgressList,
                        userReviews = userReviews,
                        customCollections = customCollections,
                        roomLibraryItems = roomLibraryItems,
                        allLoadedItems = loadedItems,
                        watchAnalyticsSummary = watchAnalyticsSummary,
                        offlineSyncProgress = offlineSyncProgress,
                        cachedItemCount = offlineCacheStats.first,
                        cachedSizeKb = offlineCacheStats.second / 1024L,
                        aniFinQueue = aniFinQueue,
                        onSyncAniFinLibrary = {
                            val synced = aniFinStore.syncAgainstLibraryItems(jfLibraryHomeItems)
                            Toast.makeText(context, "Matched $synced items with connected Jellyfin/Seanime libraries", Toast.LENGTH_SHORT).show()
                        },
                        onExportAniFinManifest = {
                            exportAniFinManifestLauncher.launch("anifin_jellyfin_organizer.json")
                        },
                        onClearAniFinCompleted = { aniFinStore.clearCompletedOrExported() },
                        onRemoveAniFinItem = { aniFinStore.removeItem(it) },
                        onDownloadAniFinItem = { qItem ->
                            val u = qItem.sourceUrl
                            if (!u.isNullOrBlank()) {
                                if (u.startsWith("magnet:", true) || u.endsWith(".torrent", true)) {
                                    onDownloadTorrent(qItem.compliantFilename, u)
                                } else {
                                    onDownloadDirect(qItem.compliantFilename, u)
                                }
                            }
                        },
                        onUpdateOsWatchStatus = { osItem, status ->
                            openScreenStore.updateWatchlistStatus(osItem.id, osItem.mediaType, status)
                        },
                        onUpdateOsWatchProgress = { osItem, nextEp ->
                            openScreenStore.updateWatchlistProgress(osItem.id, osItem.mediaType, nextEp)
                        },
                        onRemoveOsWatchItem = { osItem ->
                            openScreenStore.removeFromWatchlist(osItem.id, osItem.mediaType)
                        },
                        onOpenOsWatchItemDetail = { osItem ->
                            val discoverMapped = OpenScreenMediaItem(
                                id = osItem.id,
                                title = osItem.title,
                                subtitle = osItem.subtitle,
                                imageUrl = osItem.imageUrl,
                                score = osItem.score,
                                typeLabel = osItem.typeLabel,
                                mediaType = osItem.mediaType,
                                totalEpisodes = osItem.totalEps
                            ).toDiscoverItem()
                            openDetailSheet(discoverMapped)
                        },
                        onRunOfflinePreCache = {
                            if (!offlineSyncProgress.isRunning) {
                                scope.launch {
                                    val targets = (watchlistItems + trackedAiringSubs.mapNotNull { sub ->
                                        loadedItems.firstOrNull {
                                            TitleNormalizer.normalize(it.title) == TitleNormalizer.normalize(sub.title)
                                        }
                                    }).distinctBy { it.canonicalKey }
                                    if (targets.isEmpty()) {
                                        Toast.makeText(context, "Save titles to Watchlist or Auto-Track shows first", Toast.LENGTH_SHORT).show()
                                        return@launch
                                    }
                                    offlineSyncProgress = OfflineSyncQueueProgress(
                                        isRunning = true,
                                        completedItems = 0,
                                        totalItems = targets.size
                                    )
                                    targets.forEachIndexed { idx, item ->
                                        runCatching { persistence.cacheItemMetadataOffline(item) }
                                        offlineSyncProgress = offlineSyncProgress.copy(completedItems = idx + 1)
                                    }
                                    offlineCacheStats = persistence.getOfflineCacheStats()
                                    offlineSyncProgress = OfflineSyncQueueProgress(
                                        isRunning = false,
                                        completedItems = targets.size,
                                        totalItems = targets.size,
                                        lastCompletedLabel = "Synced ${targets.size} packs"
                                    )
                                    Toast.makeText(context, "Pre-cached ${targets.size} offline metadata & subtitle packs", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onOpenDetail = { openDetailSheet(it) },
                        onPlayRoomLibraryItem = { entry ->
                            scope.launch {
                                val releases = appDb.catalogueDao().getReleasesForMedia(entry.media.id)
                                val streamUrl = releases.firstOrNull { !it.streamUrl.isNullOrBlank() }?.streamUrl
                                if (streamUrl != null) {
                                    val policy = PlaybackSourcePolicy.validatePlaybackUri(streamUrl)
                                    if (policy.allowed) {
                                        onPlayStream(entry.media.title, streamUrl, releases.firstOrNull()?.subtitleUrl)
                                    } else {
                                        Toast.makeText(context, policy.reason ?: "Blocked playback URI", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    Toast.makeText(context, "No playable stream attached to \"${entry.media.title}\"", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        onQuickPlay = { item ->
                            val stream = item.bestStreamUrl
                            if (!stream.isNullOrBlank()) {
                                playItemWithTracking(item, item.title, stream, item.subtitleTracks.firstOrNull()?.url)
                            } else {
                                openDetailSheet(item)
                            }
                        },
                        onResumeProgress = { entry ->
                            if (entry.lastStreamUrl.isNotBlank()) {
                                onPlayStream(entry.title, entry.lastStreamUrl, null)
                            } else if (!entry.torrentUrl.isNullOrBlank()) {
                                onStreamTorrentSequential(entry.title, entry.torrentUrl)
                            }
                        },
                        onRemoveProgress = { key ->
                            scope.launch { persistence.removeWatchProgress(key) }
                        },
                        onToggleWatchlist = { item ->
                            scope.launch { persistence.toggleWatchlist(item) }
                        },
                        onCreateCollection = { name, desc ->
                            scope.launch {
                                personalLibraryRepo.createCustomCollection(name, desc)
                                Toast.makeText(context, "Created list \"$name\"", Toast.LENGTH_SHORT).show()
                            }
                        },
                        onDeleteCollection = { colId ->
                            scope.launch {
                                personalLibraryRepo.deleteCustomCollection(colId)
                            }
                        },
                        onImportLocalVideos = {
                            importLocalVideosLauncher.launch(arrayOf("video/*"))
                        },
                        onExportSafBackup = {
                            exportSafLauncher.launch("aero_library_backup.json")
                        },
                        onImportSafBackup = {
                            importSafLauncher.launch(arrayOf("application/json", "text/plain"))
                        },
                        onExportBackup = {
                            val json = persistence.exportWatchDataJson()
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(ClipData.newPlainText("AeroDiscoverBackup", json))
                            Toast.makeText(context, "Watchlist & Progress JSON copied to clipboard", Toast.LENGTH_SHORT).show()
                        },
                        onImportBackup = { rawJson ->
                            scope.launch {
                                val res = persistence.importWatchDataJson(rawJson)
                                Toast.makeText(
                                    context,
                                    if (res.isSuccess) "Watchlist & Progress restored!" else "Invalid backup JSON",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }

                DiscoverAppTab.SOURCES -> {
                    DiscoverSourcesTabContent(
                        onOpenMenuDrawer = openMenuDrawer,
                        selectedProvider = selectedProvider,
                        serverStatuses = serverStatuses,
                        tmdbActive = tmdbActive,
                        customPlugins = customPlugins,
                        persistence = persistence,
                        recentSyncRuns = recentSyncRuns,
                        isSyncingNow = isSyncingCatalog,
                        connectedServers = connectedServers,
                        isConnectingServer = isConnectingServer,
                        connectServerError = connectServerError,
                        jfActiveSessions = jfActiveSessions,
                        isLoadingJfSessions = isLoadingJfSessions,
                        onRefreshJfSessions = { refreshJellyfinActiveSessions() },
                        aniFinQueue = aniFinQueue,
                        onSyncAniFinLibrary = {
                            val synced = aniFinStore.syncAgainstLibraryItems(jfLibraryHomeItems)
                            Toast.makeText(context, "Matched $synced items with connected libraries", Toast.LENGTH_SHORT).show()
                        },
                        onExportAniFinManifest = {
                            exportAniFinManifestLauncher.launch("anifin_jellyfin_organizer.json")
                        },
                        onClearAniFinCompleted = { aniFinStore.clearCompletedOrExported() },
                        onRemoveAniFinItem = { aniFinStore.removeItem(it) },
                        onDownloadAniFinItem = { qItem ->
                            val u = qItem.sourceUrl
                            if (!u.isNullOrBlank()) {
                                if (u.startsWith("magnet:", true) || u.endsWith(".torrent", true)) {
                                    onDownloadTorrent(qItem.compliantFilename, u)
                                } else {
                                    onDownloadDirect(qItem.compliantFilename, u)
                                }
                            }
                        },
                        onOpenQuickConnect = { baseUrl, dName ->
                            quickConnectTargetUrl = baseUrl
                            quickConnectTargetName = dName
                            quickConnectSession = null
                            quickConnectError = null
                            showQuickConnectDialog = true
                        },
                        seanimeStatus = seanimeStatus,
                        seanimeMissingEpisodes = seanimeMissingEpisodes,
                        seanimeTorrentQueue = seanimeTorrentQueue,
                        seanimeAutoRules = seanimeAutoRules,
                        isLoadingSeanimeHub = isLoadingSeanimeHub,
                        catalogItemsForMatcher = loadedItems,
                        onTriggerSeanimeScan = {
                            val srv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                            if (srv != null) {
                                scope.launch {
                                    isLoadingSeanimeHub = true
                                    selfHostedClient.triggerSeanimeLibraryScan(srv)
                                        .onSuccess {
                                            Toast.makeText(context, "Anime library scan triggered on ${srv.displayName}", Toast.LENGTH_SHORT).show()
                                            refreshConnectedServersHomeFeed()
                                            refreshSeanimeWorkspace()
                                        }
                                        .onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Scan failed", Toast.LENGTH_SHORT).show()
                                            isLoadingSeanimeHub = false
                                        }
                                }
                            }
                        },
                        onRefreshSeanimeWorkspace = { refreshSeanimeWorkspace() },
                        onSyncSeanimeOfflineSnapshot = {
                            val srv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                            if (srv != null) {
                                scope.launch {
                                    selfHostedClient.fetchSeanimeOfflineSnapshot(srv)
                                        .onSuccess { cnt ->
                                            Toast.makeText(context, "Offline continuity snapshot synced ($cnt entries)", Toast.LENGTH_SHORT).show()
                                            refreshConnectedServersHomeFeed()
                                        }
                                        .onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Offline snapshot sync failed", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            }
                        },
                        onToggleSeanimeAutoRule = { rule, enabled ->
                            val srv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                            if (srv != null) {
                                scope.launch {
                                    selfHostedClient.toggleSeanimeAutoDownloaderRule(srv, rule, enabled)
                                        .onSuccess { refreshSeanimeWorkspace() }
                                        .onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Could not update rule", Toast.LENGTH_SHORT).show()
                                        }
                                }
                            }
                        },
                        onPickLocalAnimeFile = { importLocalVideosLauncher.launch(arrayOf("video/*")) },
                        onStageParsedAnimeInOrganizer = { parsed, matchedCatalog ->
                            val staged = AniFinOrganizerEngine.buildQueueItem(
                                animeTitle = matchedCatalog?.title ?: parsed.animeTitle,
                                year = matchedCatalog?.year,
                                seasonNumber = parsed.seasonNumber,
                                episodeNumber = parsed.episodeNumber,
                                episodeTitle = "Episode ${parsed.episodeNumber}",
                                synopsis = matchedCatalog?.synopsis,
                                streamType = parsed.resolution ?: "SUB"
                            )
                            aniFinStore.enqueueItem(staged)
                            Toast.makeText(context, "Staged ${staged.compliantFilename}", Toast.LENGTH_SHORT).show()
                        },
                        jsonManifestAddons = jsonManifestAddons,
                        isAddingManifest = isAddingManifest,
                        addManifestError = addManifestError,
                        onConnectSelfHostedServer = { type, baseUrl, displayName, apiKey, username, password ->
                            scope.launch {
                                isConnectingServer = true
                                connectServerError = null
                                val res = selfHostedClient.connectAndAuthenticate(
                                    serverType = type,
                                    rawBaseUrl = baseUrl,
                                    displayName = displayName,
                                    apiKey = apiKey,
                                    username = username,
                                    password = password
                                )
                                res.onSuccess { cfg ->
                                    serverAddonStore.upsertServer(cfg)
                                    Toast.makeText(context, "Connected to ${cfg.displayName}", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    connectServerError = err.message ?: "Connection failed"
                                }
                                isConnectingServer = false
                            }
                        },
                        onBrowseSelfHostedServer = { srv ->
                            browsingServer = srv
                            browsingServerCategory = DiscoverCategory.ALL
                            browsingServerQuery = ""
                            browsingServerItems = emptyList()
                            loadSelfHostedServerLibrary(srv, DiscoverCategory.ALL, "")
                        },
                        onToggleSelfHostedServerEnabled = { id, enabled ->
                            serverAddonStore.toggleServerEnabled(id, enabled)
                        },
                        onRemoveSelfHostedServer = { id ->
                            serverAddonStore.removeServer(id)
                        },
                        onAddJsonManifest = { rawUrl, allowLan ->
                            scope.launch {
                                isAddingManifest = true
                                addManifestError = null
                                val res = JsonManifestStreamProvider.fetchAndValidateManifest(
                                    rawManifestUrl = rawUrl,
                                    allowSelfHostedLan = allowLan
                                )
                                res.onSuccess { addon ->
                                    serverAddonStore.upsertAddon(addon)
                                    Toast.makeText(context, "Added JSON Manifest: ${addon.name}", Toast.LENGTH_SHORT).show()
                                }.onFailure { err ->
                                    addManifestError = err.message ?: "Could not load manifest.json"
                                }
                                isAddingManifest = false
                            }
                        },
                        onImportJsonRepositoryIndex = { indexUrl ->
                            scope.launch {
                                isAddingManifest = true
                                addManifestError = null
                                debridClient.fetchJsonRepositoryIndex(indexUrl)
                                    .onSuccess { parseRes ->
                                        parseRes.acceptedEntries.forEach { entry ->
                                            JsonManifestStreamProvider.fetchAndValidateManifest(entry.manifestUrl)
                                                .onSuccess { serverAddonStore.upsertAddon(it) }
                                        }
                                        val msg = buildString {
                                            append("Imported ${parseRes.acceptedEntries.size} JSON manifest(s)")
                                            if (parseRes.rejectedScriptCount > 0) {
                                                append(" • ${parseRes.rejectedScriptCount} script/DCL entries skipped")
                                            }
                                        }
                                        Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                                    }
                                    .onFailure { err ->
                                        addManifestError = err.message ?: "Could not load JSON repository index"
                                    }
                                isAddingManifest = false
                            }
                        },
                        debridAccounts = debridAccounts,
                        debridCloudTorrents = debridCloudTorrents,
                        isDebridBusy = isDebridBusy,
                        debridError = debridError,
                        onConnectDebrid = { provider, token, label ->
                            val seanimeSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                            scope.launch {
                                isDebridBusy = true
                                debridError = null
                                debridClient.authenticateAccount(provider, token, label, seanimeSrv)
                                    .onSuccess { acc ->
                                        debridStore.upsertAccount(acc)
                                        Toast.makeText(context, "Connected ${acc.displayName} (${acc.username})", Toast.LENGTH_SHORT).show()
                                        refreshDebridCloudCache()
                                    }
                                    .onFailure { err ->
                                        debridError = err.message ?: "Debrid connection failed"
                                        isDebridBusy = false
                                    }
                            }
                        },
                        onToggleDebridEnabled = { id, en -> debridStore.toggleEnabled(id, en) },
                        onRemoveDebridAccount = { id -> debridStore.removeAccount(id) },
                        onRefreshDebridCloud = { refreshDebridCloudCache() },
                        onPlayDebridFile = { acc, file ->
                            val seanimeSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                            scope.launch {
                                debridClient.resolveDirectStreamUrl(acc, file, seanimeSrv)
                                    .onSuccess { streamUrl ->
                                        onPlayStream(file.fileName, streamUrl, null)
                                    }
                                    .onFailure { err ->
                                        Toast.makeText(context, err.message ?: "Unable to unrestrict stream", Toast.LENGTH_SHORT).show()
                                    }
                            }
                        },
                        onOpenMangaReader = {
                            refreshServerMangaLibrary()
                            showMangaReaderDialog = true
                        },
                        onToggleJsonManifestEnabled = { id, enabled ->
                            serverAddonStore.toggleAddonEnabled(id, enabled)
                        },
                        onRemoveJsonManifest = { id ->
                            serverAddonStore.removeAddon(id)
                        },
                        onTriggerManualSync = { triggerManualCatalogSync() },
                        onOpenArchiveExplorer = { showArchiveExplorerSheet = true },
                        onSelectProvider = {
                            selectedProvider = it
                            selectTab(DiscoverAppTab.HOME)
                        },
                        onAddCustomPlugin = { name, url, type ->
                            val validation = SourceUrlValidator.validateRemoteSourceUrl(
                                rawUrl = url,
                                requireHttps = false,
                                requireStandardPort = false
                            )
                            if (!validation.isValid) {
                                Toast.makeText(context, validation.reason ?: "Invalid source URL", Toast.LENGTH_LONG).show()
                            } else {
                                scope.launch {
                                    persistence.addCustomPlugin(
                                        name = name,
                                        type = type,
                                        endpointUrl = validation.normalizedUrl ?: url
                                    )
                                }
                            }
                        },
                        onRemoveCustomPlugin = { id ->
                            scope.launch {
                                persistence.removeCustomPlugin(id)
                            }
                        },
                        onClearOfflineCache = { onCleared ->
                            scope.launch {
                                persistence.clearOfflineCache()
                                onCleared()
                            }
                        }
                    )
                }
            }
        }
                    }
                }
            }

            // Adaptive Tablet / Landscape Side-by-Side Detail Pane (>= 840dp)
            AnimatedVisibility(
                visible = isSideDetailOpen,
                enter = slideInHorizontally(
                    initialOffsetX = { it / 2 },
                    animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow)
                ) + fadeIn(tween(220)) + expandHorizontally(expandFrom = Alignment.End),
                exit = slideOutHorizontally(
                    targetOffsetX = { it / 2 },
                    animationSpec = tween(180)
                ) + fadeOut(tween(150)) + shrinkHorizontally(shrinkTowards = Alignment.End)
            ) {
                selectedItemForSheet?.let { detailItem ->
                    val osMedia = remember(detailItem) { detailItem.toOpenScreenMediaItem() }
                    val osWatchEntry = remember(osWatchlist, osMedia.id, osMedia.mediaType) {
                        osWatchlist.firstOrNull { it.id == osMedia.id && it.mediaType == osMedia.mediaType }
                    }
                    val watchedEpKeys = remember(osWatchedMap, osMedia.id, osMedia.mediaType) {
                        val compositeKey = OpenScreenStateStore.mediaCompositeKey(osMedia.mediaType, osMedia.id)
                        osWatchedMap[compositeKey]?.filterValues { it > 0 }?.keys ?: emptySet()
                    }
                    val isSaved = watchlistKeys.contains(detailItem.id) ||
                        watchlistKeys.contains(detailItem.canonicalKey) ||
                        osWatchEntry != null
                    val existingRev = userReviews[detailItem.id] ?: userReviews[detailItem.canonicalKey]

                    Row(
                        modifier = Modifier
                            .widthIn(min = 360.dp, max = 470.dp)
                            .fillMaxHeight()
                    ) {
                        VerticalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                        DiscoverDetailPaneContent(
                            item = detailItem,
                            isEnriching = isFetchingDetail,
                            isInWatchlist = isSaved,
                            existingReview = existingRev,
                            isSidePane = true,
                            onDismiss = {
                                selectedItemForSheet = null
                                activeDetailTransitionKey = null
                            },
                            onToggleWatchlist = {
                                scope.launch { persistence.toggleWatchlist(detailItem) }
                                if (osWatchEntry == null) {
                                    openScreenStore.addOrUpdateWatchlist(osMedia, OpenScreenWatchStatus.PLAN_TO_WATCH)
                                } else {
                                    openScreenStore.removeFromWatchlist(osMedia.id, osMedia.mediaType)
                                }
                            },
                            onSaveReview = { rating, moods, notes ->
                                scope.launch {
                                    persistence.saveUserReview(
                                        itemId = detailItem.id,
                                        title = detailItem.title,
                                        ratingOutOfTen = rating,
                                        moodTags = moods,
                                        note = notes
                                    )
                                }
                                Toast.makeText(context, "Saved rating ($rating/10) & mood tags", Toast.LENGTH_SHORT).show()
                            },
                            onStreamUrl = { title, url, subUrl ->
                                playItemWithTracking(detailItem, title, url, subUrl)
                            },
                            onStreamEpisodeQueue = { _, selectedEp, seasonEpisodes ->
                                val isSelfHosted = detailItem.id.startsWith("jellyfin:") || detailItem.id.startsWith("seanime:")
                                val jfHeaders = SelfHostedServerClient.extractJellyfinIds(detailItem.id)?.let { (srvId, _) ->
                                    connectedServers.firstOrNull { it.id == srvId }?.let { SelfHostedServerClient.buildJellyfinHeaders(it) }
                                }
                                val playableEpisodes = seasonEpisodes.filter { ep ->
                                    val url = ep.streamUrl
                                    !url.isNullOrBlank() && PlaybackSourcePolicy.validatePlaybackUri(url, allowSelfHostedLan = isSelfHosted).allowed
                                }
                                if (!jfHeaders.isNullOrEmpty()) {
                                    playableEpisodes.forEach { ep ->
                                        ep.streamUrl?.let { StreamHeaderRegistry.registerHeaders(it, jfHeaders) }
                                    }
                                }
                                val queuePairs = playableEpisodes.map { ep ->
                                    "${detailItem.title} - S${ep.seasonNumber}E${ep.episodeNumber} ${ep.title}" to ep.streamUrl.orEmpty()
                                }
                                val selectedIdx = playableEpisodes.indexOfFirst {
                                    it.episodeNumber == selectedEp.episodeNumber && it.title == selectedEp.title
                                }.coerceAtLeast(0)
                                openScreenStore.saveContinueWatching(
                                    item = osMedia,
                                    seasonNumber = selectedEp.seasonNumber,
                                    epNumber = selectedEp.episodeNumber,
                                    epTitle = selectedEp.title
                                )
                                scope.launch {
                                    persistence.recordWatchProgress(
                                        item = detailItem,
                                        streamUrl = selectedEp.streamUrl,
                                        seasonNumber = selectedEp.seasonNumber,
                                        episodeNumber = selectedEp.episodeNumber,
                                        episodeTitle = "S${selectedEp.seasonNumber}E${selectedEp.episodeNumber} • ${selectedEp.title}",
                                        progressFraction = 0.14f
                                    )
                                }
                                if (queuePairs.isNotEmpty()) {
                                    onPlayStreamQueue(selectedIdx, queuePairs)
                                } else if (!selectedEp.streamUrl.isNullOrBlank()) {
                                    playItemWithTracking(
                                        item = detailItem,
                                        title = "${detailItem.title} - ${selectedEp.title}",
                                        streamUrl = selectedEp.streamUrl,
                                        subtitleUrl = selectedEp.subtitles.firstOrNull()?.url,
                                        allowSelfHostedLan = isSelfHosted
                                    )
                                }
                            },
                            onStreamTorrentSequential = { title, magnetOrTorrent ->
                                onStreamTorrentSequential(title, magnetOrTorrent)
                            },
                            onDownloadDirect = { title, url ->
                                onDownloadDirect(title, url)
                            },
                            onDownloadTorrent = { title, magnetOrTorrent ->
                                onDownloadTorrent(title, magnetOrTorrent)
                            },
                            onSelectRelatedTitle = { relatedTitle ->
                                searchQuery = relatedTitle
                                activeSearchQuery = relatedTitle
                                selectTab(DiscoverAppTab.EXPLORE)
                            },
                            mediaGraph = activeMediaGraph,
                            isLoadingMediaGraph = isLoadingMediaGraph,
                            resolvedStreams = resolvedDetailStreams,
                            isResolvingStreams = isResolvingDetailStreams,
                            onRefreshResolvedStreams = { resolveStreamsForDetail(detailItem) },
                            onPlayResolvedStream = { resolved ->
                                playResolvedStream(detailItem, resolved)
                            },
                            openScreenWatchStatus = osWatchEntry?.status,
                            watchedEpisodeKeys = watchedEpKeys,
                            subDubAvailability = selectedSubDubForDetail,
                            onSelectOpenScreenWatchStatus = { status ->
                                if (status == null) {
                                    openScreenStore.removeFromWatchlist(osMedia.id, osMedia.mediaType)
                                    Toast.makeText(context, "Removed from tracking status", Toast.LENGTH_SHORT).show()
                                } else {
                                    openScreenStore.addOrUpdateWatchlist(osMedia, status)
                                    if (!watchlistKeys.contains(detailItem.id) && !watchlistKeys.contains(detailItem.canonicalKey)) {
                                        scope.launch { persistence.toggleWatchlist(detailItem) }
                                    }
                                    Toast.makeText(context, "Marked as ${status.label}", Toast.LENGTH_SHORT).show()
                                }
                            },
                            onToggleEpisodeWatched = { sNum, epNum ->
                                val nowWatched = openScreenStore.toggleEpisodeWatched(osMedia.id, osMedia.mediaType, sNum, epNum)
                                if (nowWatched) {
                                    openScreenStore.syncWatchlistProgress(osMedia, epNum)
                                }
                            },
                            onSelectTvSeason = { seasonNum ->
                                scope.launch {
                                    val fetchedEps = repository.fetchTvSeasonEpisodes(detailItem, seasonNum)
                                    if (fetchedEps.isNotEmpty() && selectedItemForSheet?.id == detailItem.id) {
                                        val currentSheetItem = selectedItemForSheet ?: return@launch
                                        val updatedSeasons = currentSheetItem.seasons.map { s ->
                                            if (s.seasonNumber == seasonNum) s.copy(episodes = fetchedEps) else s
                                        }
                                        selectedItemForSheet = currentSheetItem.copy(seasons = updatedSeasons)
                                    }
                                }
                            },
                            onResolveEpisodeStream = { ep ->
                                scope.launch {
                                    Toast.makeText(
                                        context,
                                        "Resolving S${ep.seasonNumber}E${ep.episodeNumber} across connected servers & add-ons...",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                    val epReq = StreamResolveRequest.fromDiscoverItem(
                                        item = detailItem,
                                        seasonNumber = ep.seasonNumber,
                                        episodeNumber = ep.episodeNumber
                                    )
                                    val resolved = runCatching {
                                        streamResolverManager.resolveAll(epReq, fallbackItem = detailItem)
                                    }.getOrDefault(emptyList())
                                    if (resolved.isNotEmpty()) {
                                        resolvedDetailStreams = resolved
                                        openScreenStore.saveContinueWatching(
                                            item = osMedia,
                                            seasonNumber = ep.seasonNumber,
                                            epNumber = ep.episodeNumber,
                                            epTitle = ep.title
                                        )
                                        playResolvedStream(detailItem, resolved.first())
                                    } else {
                                        Toast.makeText(
                                            context,
                                            "No playable stream matched S${ep.seasonNumber}E${ep.episodeNumber}. Add a Jellyfin/Seanime server or JSON stream manifest in Sources.",
                                            Toast.LENGTH_LONG
                                        ).show()
                                    }
                                }
                            },
                            onSelectStudioOrGenre = { tag ->
                                searchQuery = tag
                                activeSearchQuery = tag
                                selectTab(DiscoverAppTab.EXPLORE)
                            },
                            availableCollections = customCollections,
                            onOpenReleaseComparison = { releaseComparisonItem = detailItem },
                            onOpenMetadataReview = { openMetadataReviewFor(detailItem) },
                            onAddToCollection = { colId ->
                                scope.launch {
                                    personalLibraryRepo.addMediaToCollection(colId, detailItem.toDomainMediaItem())
                                    Toast.makeText(context, "Added \"${detailItem.title}\" to list", Toast.LENGTH_SHORT).show()
                                }
                            },
                            jellyfinSegments = detailJfSegments,
                            jellyfinPlaybackInfo = detailJfPlaybackInfo,
                            isJellyfinPlayed = isDetailJfPlayed,
                            hasJellyseerrServer = connectedServers.any { it.enabled && it.serverType == SelfHostedServerType.JELLYSEERR },
                            onToggleJellyfinPlayed = {
                                val jfIds = SelfHostedServerClient.extractJellyfinIds(detailItem.id)
                                val srv = jfIds?.let { pair -> connectedServers.firstOrNull { it.id == pair.first } }
                                if (jfIds != null && srv != null) {
                                    val nextState = !isDetailJfPlayed
                                    scope.launch {
                                        selfHostedClient.markJellyfinItemPlayed(srv, jfIds.second, nextState)
                                            .onSuccess {
                                                isDetailJfPlayed = it
                                                Toast.makeText(context, if (it) "Marked watched on Jellyfin" else "Marked unwatched on Jellyfin", Toast.LENGTH_SHORT).show()
                                            }
                                            .onFailure { err ->
                                                Toast.makeText(context, err.message ?: "Unable to sync watched status", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                }
                            },
                            onQueueAniFinItem = {
                                val queued = aniFinStore.enqueueFromDiscoverItem(
                                    item = detailItem,
                                    streamType = if (selectedSubDubForDetail?.hasDub == true) "SUB/DUB" else "SUB"
                                )
                                Toast.makeText(
                                    context,
                                    "Queued ${queued.size} episode(s) in AniFin (${queued.firstOrNull()?.relativeFolderPath})",
                                    Toast.LENGTH_SHORT
                                ).show()
                            },
                            onQueueAniFinEpisode = { ep ->
                                val built = aniFinStore.enqueueFromDiscoverEpisode(
                                    item = detailItem,
                                    episode = ep,
                                    streamType = if (selectedSubDubForDetail?.isDubAvailable(ep.episodeNumber) == true) "DUB" else "SUB"
                                )
                                Toast.makeText(context, "AniFin staged: ${built.compliantFilename}", Toast.LENGTH_SHORT).show()
                            },
                            onRequestJellyseerr = {
                                val seerrSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.JELLYSEERR }
                                val tmdbId = Regex("(?:tmdb[:_-]|seerr:[^:]+:(?:movie|tv):)(\\d+)").find(detailItem.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                if (seerrSrv == null) {
                                    Toast.makeText(context, "Connect a Jellyseerr server in Sources first", Toast.LENGTH_SHORT).show()
                                } else if (tmdbId == null) {
                                    Toast.makeText(context, "This catalog item has no TMDB ID to request on Jellyseerr", Toast.LENGTH_SHORT).show()
                                } else {
                                    val mType = if (detailItem.isSeries) "tv" else "movie"
                                    scope.launch {
                                        selfHostedClient.submitSeerrRequest(seerrSrv, mType, tmdbId)
                                            .onSuccess { res ->
                                                Toast.makeText(context, "Jellyseerr request submitted (${res.statusLabel})", Toast.LENGTH_SHORT).show()
                                            }
                                            .onFailure { err ->
                                                Toast.makeText(context, err.message ?: "Jellyseerr request failed", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                }
                            },
                            hasAnimeServer = connectedServers.any { it.enabled && it.serverType == SelfHostedServerType.SEANIME },
                            seanimeMissingEntry = seanimeMissingEpisodes.firstOrNull { miss ->
                                val seanimeId = SelfHostedServerClient.extractSeanimeIds(detailItem.id)?.second
                                (seanimeId != null && miss.mediaId == seanimeId) ||
                                    TitleNormalizer.normalize(miss.seriesTitle) == TitleNormalizer.normalize(detailItem.title)
                            },
                            seanimeCurrentProgress = osWatchEntry?.progressEp ?: 0,
                            onSyncSeanimeAniList = { status, nextEp ->
                                val srv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                                val explicitId = SelfHostedServerClient.extractSeanimeIds(detailItem.id)?.second
                                    ?: Regex("anilist[_:](\\d+)").find(detailItem.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
                                    ?: jfLibraryHomeItems.firstOrNull {
                                        it.id.startsWith("seanime:") &&
                                            TitleNormalizer.normalize(it.title) == TitleNormalizer.normalize(detailItem.title)
                                    }?.let { SelfHostedServerClient.extractSeanimeIds(it.id)?.second }

                                val mappedLocalStatus = when (status) {
                                    SeanimeAniListStatus.CURRENT -> OpenScreenWatchStatus.WATCHING
                                    SeanimeAniListStatus.PLANNING -> OpenScreenWatchStatus.PLAN_TO_WATCH
                                    SeanimeAniListStatus.COMPLETED -> OpenScreenWatchStatus.COMPLETED
                                    SeanimeAniListStatus.PAUSED -> OpenScreenWatchStatus.ON_HOLD
                                    SeanimeAniListStatus.DROPPED -> OpenScreenWatchStatus.DROPPED
                                }
                                openScreenStore.addOrUpdateWatchlist(osMedia, mappedLocalStatus)
                                if (nextEp > 0) openScreenStore.updateWatchlistProgress(osMedia.id, osMedia.mediaType, nextEp)

                                if (srv == null || explicitId == null) {
                                    Toast.makeText(context, "Updated local Aero tracking (${status.label} • Ep $nextEp)", Toast.LENGTH_SHORT).show()
                                } else {
                                    scope.launch {
                                        selfHostedClient.updateSeanimeAniListEntry(srv, explicitId, status, progress = nextEp)
                                            .onSuccess {
                                                Toast.makeText(context, "Synced ${status.label} (Ep $nextEp) to server & AniList", Toast.LENGTH_SHORT).show()
                                                refreshConnectedServersHomeFeed()
                                            }
                                            .onFailure { err ->
                                                Toast.makeText(context, err.message ?: "Server AniList sync failed", Toast.LENGTH_SHORT).show()
                                            }
                                    }
                                }
                            }
                        )
                    }
                }
            }
            }

            // Compact / Medium Smooth Spring + Shared-Bounds Full-Surface Detail Overlay
            AnimatedVisibility(
                visible = !isSideBySideLayout && selectedItemForSheet != null,
                enter = fadeIn(animationSpec = tween(210)) +
                    scaleIn(
                        initialScale = 0.93f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioLowBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ) +
                    slideInVertically(
                        initialOffsetY = { it / 8 },
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioNoBouncy,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    ),
                exit = fadeOut(animationSpec = tween(160)) +
                    scaleOut(targetScale = 0.94f, animationSpec = tween(160)) +
                    slideOutVertically(targetOffsetY = { it / 10 }, animationSpec = tween(160))
            ) {
                val animatedVisibilityScope = this
                selectedItemForSheet?.let { detailItem ->
                    val osMedia = remember(detailItem) { detailItem.toOpenScreenMediaItem() }
                    val osWatchEntry = remember(osWatchlist, osMedia.id, osMedia.mediaType) {
                        osWatchlist.firstOrNull { it.id == osMedia.id && it.mediaType == osMedia.mediaType }
                    }
                    val watchedEpKeys = remember(osWatchedMap, osMedia.id, osMedia.mediaType) {
                        val compositeKey = OpenScreenStateStore.mediaCompositeKey(osMedia.mediaType, osMedia.id)
                        osWatchedMap[compositeKey]?.filterValues { it > 0 }?.keys ?: emptySet()
                    }
                    val isSaved = watchlistKeys.contains(detailItem.id) ||
                        watchlistKeys.contains(detailItem.canonicalKey) ||
                        osWatchEntry != null
                    val existingRev = userReviews[detailItem.id] ?: userReviews[detailItem.canonicalKey]
                    val sharedHeroMod = with(sharedTransitionScope) {
                        val key = activeDetailTransitionKey ?: "discover_detail_${detailItem.id}"
                        Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(key = key),
                            animatedVisibilityScope = animatedVisibilityScope
                        )
                    }
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.surfaceContainerLow
                    ) {
                        DiscoverDetailPaneContent(
                            item = detailItem,
                            isEnriching = isFetchingDetail,
                            isInWatchlist = isSaved,
                            existingReview = existingRev,
                            isSidePane = false,
                            heroImageModifier = sharedHeroMod,
                            onDismiss = {
                                selectedItemForSheet = null
                                activeDetailTransitionKey = null
                            },
            onToggleWatchlist = {
                scope.launch { persistence.toggleWatchlist(detailItem) }
                if (osWatchEntry == null) {
                    openScreenStore.addOrUpdateWatchlist(osMedia, OpenScreenWatchStatus.PLAN_TO_WATCH)
                } else {
                    openScreenStore.removeFromWatchlist(osMedia.id, osMedia.mediaType)
                }
            },
            onSaveReview = { rating, moods, notes ->
                scope.launch {
                    persistence.saveUserReview(
                        itemId = detailItem.id,
                        title = detailItem.title,
                        ratingOutOfTen = rating,
                        moodTags = moods,
                        note = notes
                    )
                }
                Toast.makeText(context, "Saved rating ($rating/10) & mood tags", Toast.LENGTH_SHORT).show()
            },
            onStreamUrl = { title, url, subUrl ->
                playItemWithTracking(detailItem, title, url, subUrl)
            },
            onStreamEpisodeQueue = { _, selectedEp, seasonEpisodes ->
                val isSelfHosted = detailItem.id.startsWith("jellyfin:") || detailItem.id.startsWith("seanime:")
                val jfHeaders = SelfHostedServerClient.extractJellyfinIds(detailItem.id)?.let { (srvId, _) ->
                    connectedServers.firstOrNull { it.id == srvId }?.let { SelfHostedServerClient.buildJellyfinHeaders(it) }
                }
                val playableEpisodes = seasonEpisodes.filter { ep ->
                    val url = ep.streamUrl
                    !url.isNullOrBlank() && PlaybackSourcePolicy.validatePlaybackUri(url, allowSelfHostedLan = isSelfHosted).allowed
                }
                if (!jfHeaders.isNullOrEmpty()) {
                    playableEpisodes.forEach { ep ->
                        ep.streamUrl?.let { StreamHeaderRegistry.registerHeaders(it, jfHeaders) }
                    }
                }
                val queuePairs = playableEpisodes.map { ep ->
                    "${detailItem.title} - S${ep.seasonNumber}E${ep.episodeNumber} ${ep.title}" to ep.streamUrl.orEmpty()
                }
                val selectedIdx = playableEpisodes.indexOfFirst {
                    it.episodeNumber == selectedEp.episodeNumber && it.title == selectedEp.title
                }.coerceAtLeast(0)

                openScreenStore.saveContinueWatching(
                    item = osMedia,
                    seasonNumber = selectedEp.seasonNumber,
                    epNumber = selectedEp.episodeNumber,
                    epTitle = selectedEp.title
                )
                scope.launch {
                    persistence.recordWatchProgress(
                        item = detailItem,
                        streamUrl = selectedEp.streamUrl,
                        seasonNumber = selectedEp.seasonNumber,
                        episodeNumber = selectedEp.episodeNumber,
                        episodeTitle = "S${selectedEp.seasonNumber}E${selectedEp.episodeNumber} • ${selectedEp.title}",
                        progressFraction = 0.14f
                    )
                }
                if (queuePairs.isNotEmpty()) {
                    onPlayStreamQueue(selectedIdx, queuePairs)
                } else if (!selectedEp.streamUrl.isNullOrBlank()) {
                    playItemWithTracking(
                        item = detailItem,
                        title = "${detailItem.title} - ${selectedEp.title}",
                        streamUrl = selectedEp.streamUrl,
                        subtitleUrl = selectedEp.subtitles.firstOrNull()?.url,
                        allowSelfHostedLan = isSelfHosted
                    )
                }
            },
            onStreamTorrentSequential = { title, magnetOrTorrent ->
                selectedItemForSheet = null
                onStreamTorrentSequential(title, magnetOrTorrent)
            },
            onDownloadDirect = { title, url ->
                selectedItemForSheet = null
                onDownloadDirect(title, url)
            },
            onDownloadTorrent = { title, magnetOrTorrent ->
                selectedItemForSheet = null
                onDownloadTorrent(title, magnetOrTorrent)
            },
            onSelectRelatedTitle = { relatedTitle ->
                selectedItemForSheet = null
                activeDetailTransitionKey = null
                searchQuery = relatedTitle
                activeSearchQuery = relatedTitle
                selectTab(DiscoverAppTab.EXPLORE)
            },
            mediaGraph = activeMediaGraph,
            isLoadingMediaGraph = isLoadingMediaGraph,
            resolvedStreams = resolvedDetailStreams,
            isResolvingStreams = isResolvingDetailStreams,
            onRefreshResolvedStreams = { resolveStreamsForDetail(detailItem) },
            onPlayResolvedStream = { resolved ->
                playResolvedStream(detailItem, resolved)
            },
            openScreenWatchStatus = osWatchEntry?.status,
            watchedEpisodeKeys = watchedEpKeys,
            subDubAvailability = selectedSubDubForDetail,
            onSelectOpenScreenWatchStatus = { status ->
                if (status == null) {
                    openScreenStore.removeFromWatchlist(osMedia.id, osMedia.mediaType)
                    Toast.makeText(context, "Removed from tracking status", Toast.LENGTH_SHORT).show()
                } else {
                    openScreenStore.addOrUpdateWatchlist(osMedia, status)
                    if (!watchlistKeys.contains(detailItem.id) && !watchlistKeys.contains(detailItem.canonicalKey)) {
                        scope.launch { persistence.toggleWatchlist(detailItem) }
                    }
                    Toast.makeText(context, "Marked as ${status.label}", Toast.LENGTH_SHORT).show()
                }
            },
            onToggleEpisodeWatched = { sNum, epNum ->
                val nowWatched = openScreenStore.toggleEpisodeWatched(osMedia.id, osMedia.mediaType, sNum, epNum)
                if (nowWatched) {
                    openScreenStore.syncWatchlistProgress(osMedia, epNum)
                }
            },
            onSelectTvSeason = { seasonNum ->
                scope.launch {
                    val fetchedEps = repository.fetchTvSeasonEpisodes(detailItem, seasonNum)
                    if (fetchedEps.isNotEmpty() && selectedItemForSheet?.id == detailItem.id) {
                        val currentSheetItem = selectedItemForSheet ?: return@launch
                        val updatedSeasons = currentSheetItem.seasons.map { s ->
                            if (s.seasonNumber == seasonNum) s.copy(episodes = fetchedEps) else s
                        }
                        selectedItemForSheet = currentSheetItem.copy(seasons = updatedSeasons)
                    }
                }
            },
            onResolveEpisodeStream = { ep ->
                scope.launch {
                    Toast.makeText(
                        context,
                        "Resolving S${ep.seasonNumber}E${ep.episodeNumber} across connected servers & add-ons...",
                        Toast.LENGTH_SHORT
                    ).show()
                    val epReq = StreamResolveRequest.fromDiscoverItem(
                        item = detailItem,
                        seasonNumber = ep.seasonNumber,
                        episodeNumber = ep.episodeNumber
                    )
                    val resolved = runCatching {
                        streamResolverManager.resolveAll(epReq, fallbackItem = detailItem)
                    }.getOrDefault(emptyList())
                    if (resolved.isNotEmpty()) {
                        resolvedDetailStreams = resolved
                        openScreenStore.saveContinueWatching(
                            item = osMedia,
                            seasonNumber = ep.seasonNumber,
                            epNumber = ep.episodeNumber,
                            epTitle = ep.title
                        )
                        playResolvedStream(detailItem, resolved.first())
                    } else {
                        Toast.makeText(
                            context,
                            "No playable stream matched S${ep.seasonNumber}E${ep.episodeNumber}. Add a Jellyfin/Seanime server or JSON stream manifest in Sources.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            },
            onSelectStudioOrGenre = { tag ->
                selectedItemForSheet = null
                activeDetailTransitionKey = null
                searchQuery = tag
                activeSearchQuery = tag
                selectTab(DiscoverAppTab.EXPLORE)
            },
            availableCollections = customCollections,
            onOpenReleaseComparison = {
                releaseComparisonItem = detailItem
            },
            onOpenMetadataReview = {
                openMetadataReviewFor(detailItem)
            },
            onAddToCollection = { colId ->
                scope.launch {
                    personalLibraryRepo.addMediaToCollection(colId, detailItem.toDomainMediaItem())
                    Toast.makeText(context, "Added \"${detailItem.title}\" to list", Toast.LENGTH_SHORT).show()
                }
            },
            jellyfinSegments = detailJfSegments,
            jellyfinPlaybackInfo = detailJfPlaybackInfo,
            isJellyfinPlayed = isDetailJfPlayed,
            hasJellyseerrServer = connectedServers.any { it.enabled && it.serverType == SelfHostedServerType.JELLYSEERR },
            onToggleJellyfinPlayed = {
                val jfIds = SelfHostedServerClient.extractJellyfinIds(detailItem.id)
                val srv = jfIds?.let { pair -> connectedServers.firstOrNull { it.id == pair.first } }
                if (jfIds != null && srv != null) {
                    val nextState = !isDetailJfPlayed
                    scope.launch {
                        selfHostedClient.markJellyfinItemPlayed(srv, jfIds.second, nextState)
                            .onSuccess {
                                isDetailJfPlayed = it
                                Toast.makeText(context, if (it) "Marked watched on Jellyfin" else "Marked unwatched on Jellyfin", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, err.message ?: "Unable to sync watched status", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            },
            onQueueAniFinItem = {
                val queued = aniFinStore.enqueueFromDiscoverItem(
                    item = detailItem,
                    streamType = if (selectedSubDubForDetail?.hasDub == true) "SUB/DUB" else "SUB"
                )
                Toast.makeText(
                    context,
                    "Queued ${queued.size} episode(s) in AniFin (${queued.firstOrNull()?.relativeFolderPath})",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onQueueAniFinEpisode = { ep ->
                val built = aniFinStore.enqueueFromDiscoverEpisode(
                    item = detailItem,
                    episode = ep,
                    streamType = if (selectedSubDubForDetail?.isDubAvailable(ep.episodeNumber) == true) "DUB" else "SUB"
                )
                Toast.makeText(
                    context,
                    "AniFin staged: ${built.compliantFilename}",
                    Toast.LENGTH_SHORT
                ).show()
            },
            onRequestJellyseerr = {
                val seerrSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.JELLYSEERR }
                val tmdbId = Regex("(?:tmdb[:_-]|seerr:[^:]+:(?:movie|tv):)(\\d+)").find(detailItem.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (seerrSrv == null) {
                    Toast.makeText(context, "Connect a Jellyseerr server in Sources first", Toast.LENGTH_SHORT).show()
                } else if (tmdbId == null) {
                    Toast.makeText(context, "This catalog item has no TMDB ID to request on Jellyseerr", Toast.LENGTH_SHORT).show()
                } else {
                    val mType = if (detailItem.isSeries) "tv" else "movie"
                    scope.launch {
                        selfHostedClient.submitSeerrRequest(seerrSrv, mType, tmdbId)
                            .onSuccess { res ->
                                Toast.makeText(context, "Jellyseerr request submitted (${res.statusLabel})", Toast.LENGTH_SHORT).show()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, err.message ?: "Jellyseerr request failed", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            },
            hasAnimeServer = connectedServers.any { it.enabled && it.serverType == SelfHostedServerType.SEANIME },
            seanimeMissingEntry = seanimeMissingEpisodes.firstOrNull { miss ->
                val seanimeId = SelfHostedServerClient.extractSeanimeIds(detailItem.id)?.second
                (seanimeId != null && miss.mediaId == seanimeId) ||
                    TitleNormalizer.normalize(miss.seriesTitle) == TitleNormalizer.normalize(detailItem.title)
            },
            seanimeCurrentProgress = osWatchEntry?.progressEp ?: 0,
            onSyncSeanimeAniList = { status, nextEp ->
                val srv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                val explicitId = SelfHostedServerClient.extractSeanimeIds(detailItem.id)?.second
                    ?: Regex("anilist[_:](\\d+)").find(detailItem.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    ?: jfLibraryHomeItems.firstOrNull {
                        it.id.startsWith("seanime:") &&
                            TitleNormalizer.normalize(it.title) == TitleNormalizer.normalize(detailItem.title)
                    }?.let { SelfHostedServerClient.extractSeanimeIds(it.id)?.second }

                val mappedLocalStatus = when (status) {
                    SeanimeAniListStatus.CURRENT -> OpenScreenWatchStatus.WATCHING
                    SeanimeAniListStatus.PLANNING -> OpenScreenWatchStatus.PLAN_TO_WATCH
                    SeanimeAniListStatus.COMPLETED -> OpenScreenWatchStatus.COMPLETED
                    SeanimeAniListStatus.PAUSED -> OpenScreenWatchStatus.ON_HOLD
                    SeanimeAniListStatus.DROPPED -> OpenScreenWatchStatus.DROPPED
                }
                openScreenStore.addOrUpdateWatchlist(osMedia, mappedLocalStatus)
                if (nextEp > 0) openScreenStore.updateWatchlistProgress(osMedia.id, osMedia.mediaType, nextEp)

                if (srv == null || explicitId == null) {
                    Toast.makeText(context, "Updated local Aero tracking (${status.label} • Ep $nextEp)", Toast.LENGTH_SHORT).show()
                } else {
                    scope.launch {
                        selfHostedClient.updateSeanimeAniListEntry(srv, explicitId, status, progress = nextEp)
                            .onSuccess {
                                Toast.makeText(context, "Synced ${status.label} (Ep $nextEp) to server & AniList", Toast.LENGTH_SHORT).show()
                                refreshConnectedServersHomeFeed()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, err.message ?: "Server AniList sync failed", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            }
                        )
                    }
                }
            }
        }
    }
    }

    if (showQuickConnectDialog) {
        JellyfinQuickConnectDialog(
            serverUrl = quickConnectTargetUrl,
            session = quickConnectSession,
            isBusy = isQuickConnectBusy,
            errorMessage = quickConnectError,
            onInitiate = {
                scope.launch {
                    isQuickConnectBusy = true
                    quickConnectError = null
                    selfHostedClient.initiateQuickConnect(quickConnectTargetUrl)
                        .onSuccess { sess -> quickConnectSession = sess }
                        .onFailure { err -> quickConnectError = err.message ?: "Quick Connect failed" }
                    isQuickConnectBusy = false
                }
            },
            onCompletePairing = {
                val secret = quickConnectSession?.secret ?: return@JellyfinQuickConnectDialog
                scope.launch {
                    isQuickConnectBusy = true
                    quickConnectError = null
                    selfHostedClient.completeQuickConnectSignIn(
                        rawBaseUrl = quickConnectTargetUrl,
                        secret = secret,
                        displayName = quickConnectTargetName
                    ).onSuccess { cfg ->
                        serverAddonStore.upsertServer(cfg)
                        showQuickConnectDialog = false
                        Toast.makeText(context, "Paired ${cfg.displayName} via Quick Connect", Toast.LENGTH_SHORT).show()
                    }.onFailure { err ->
                        quickConnectError = err.message ?: "Approve code on Jellyfin server first"
                    }
                    isQuickConnectBusy = false
                }
            },
            onDismiss = { showQuickConnectDialog = false }
        )
    }

    // Unified All-in-One Filter & Sort Modal Sheet
    if (showFilterSheet) {
        DiscoverUnifiedFilterSheet(
            selectedCategory = selectedCategory,
            selectedProvider = selectedProvider,
            availableGenres = availableGenres,
            selectedGenre = selectedGenre,
            currentFilter = advancedFilter,
            searchHistory = searchHistory.map { it.query },
            onApplyAll = { cat, prov, genre, filter ->
                selectedCategory = cat
                selectedProvider = prov
                selectedGenre = genre
                advancedFilter = filter
            },
            onSelectHistoryQuery = { query ->
                searchQuery = query
                activeSearchQuery = query
            },
            onClearHistory = {
                scope.launch { personalLibraryRepo.clearSearchHistory() }
            },
            onDismiss = { showFilterSheet = false }
        )
    }

    // Phase 12: Authorized Internet Archive API Explorer Modal Sheet
    if (showArchiveExplorerSheet) {
        AuthorizedCatalogExplorerSheet(
            catalogRepository = archiveCatalogRepo,
            onPlayStream = { title, url, subUrl ->
                val policy = PlaybackSourcePolicy.validatePlaybackUri(url)
                if (policy.allowed) {
                    onPlayStream(title, url, subUrl)
                } else {
                    Toast.makeText(context, policy.reason ?: "Blocked unsafe media source", Toast.LENGTH_SHORT).show()
                }
            },
            onDownloadFile = { title, url ->
                onDownloadDirect(title, url)
            },
            onDismiss = { showArchiveExplorerSheet = false }
        )
    }

    // Self-Hosted Media Server Library Browser Sheet (Jellyfin & Seanime)
    browsingServer?.let { activeSrv ->
        SelfHostedLibraryBrowserSheet(
            server = activeSrv,
            items = browsingServerItems,
            selectedCategory = browsingServerCategory,
            searchQuery = browsingServerQuery,
            isLoading = isLoadingServerLibrary,
            errorMessage = serverLibraryError,
            onSelectCategory = { cat ->
                browsingServerCategory = cat
                loadSelfHostedServerLibrary(activeSrv, cat, browsingServerQuery)
            },
            onSearchQueryChange = { q ->
                browsingServerQuery = q
                loadSelfHostedServerLibrary(activeSrv, browsingServerCategory, q)
            },
            onRefresh = {
                loadSelfHostedServerLibrary(activeSrv, browsingServerCategory, browsingServerQuery)
            },
            onSelectItem = { srvItem ->
                browsingServer = null
                openDetailSheet(srvItem)
            },
            onDismiss = { browsingServer = null }
        )
    }

    // Technical Release Comparison Sheet (Phase 5)
    releaseComparisonItem?.let { compItem ->
        ReleaseComparisonBottomSheet(
            item = compItem,
            onPlayStream = { title, url, subUrl ->
                releaseComparisonItem = null
                selectedItemForSheet = null
                playItemWithTracking(compItem, title, url, subUrl)
            },
            onStreamTorrent = { title, magnet ->
                releaseComparisonItem = null
                selectedItemForSheet = null
                onStreamTorrentSequential(title, magnet)
            },
            onDismiss = { releaseComparisonItem = null }
        )
    }

    // Metadata Candidate & Identity Conflict Review Sheet (Phases 4 & 6)
    metadataReviewItem?.let { reviewItem ->
        MetadataAndIdentityReviewSheet(
            title = reviewItem.title,
            metadataCandidates = metadataCandidates,
            pendingReviews = pendingIdentityReviews,
            isLoadingCandidates = isLoadingMetadataCandidates,
            onSelectMetadataCandidate = { scored ->
                val cand = scored.candidate
                scope.launch {
                    runCatching {
                        metadataPipeline.applyManualMatch(reviewItem.id, cand)
                    }
                }
                val updated = reviewItem.copy(
                    title = cand.title.ifBlank { reviewItem.title },
                    year = cand.releaseYear ?: reviewItem.year,
                    posterUrl = cand.posterUrl.ifBlank { reviewItem.posterUrl },
                    backdropUrl = cand.backdropUrl.ifBlank { reviewItem.backdropUrl },
                    synopsis = cand.synopsis.ifBlank { reviewItem.synopsis },
                    rating = if (cand.rating > 0f) cand.rating else reviewItem.rating
                )
                if (selectedItemForSheet?.id == reviewItem.id) {
                    selectedItemForSheet = updated
                }
                metadataReviewItem = null
                Toast.makeText(context, "Applied verified metadata from ${cand.providerId}", Toast.LENGTH_SHORT).show()
            },
            onResolveIdentityReview = { reviewId, status ->
                scope.launch {
                    personalLibraryRepo.resolveIdentityReview(
                        reviewId = reviewId,
                        sourceMediaIdToMerge = null,
                        targetMediaId = null,
                        decisionStatus = status
                    )
                }
            },
            onDismiss = { metadataReviewItem = null }
        )
    }

    // Open-Source News & Airing Event Reader Bottom Sheet
    selectedNewsArticleForSheet?.let { newsItem ->
        DiscoverNewsArticleSheet(
            article = newsItem,
            onDismiss = { selectedNewsArticleForSheet = null },
            onSearchRelatedInCatalogue = { relatedTitle ->
                selectedNewsArticleForSheet = null
                selectedCategory = DiscoverCategory.ALL
                searchQuery = relatedTitle
                activeSearchQuery = relatedTitle
            },
            onCopyExternalLink = { link ->
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText("AeroNewsLink", link))
                Toast.makeText(context, "Source link copied: $link", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // Unified Native Aero Manga Reader Dialog (Connected Manga Server + SAF Local CBZ/ZIP)
    if (showMangaReaderDialog) {
        val seanimeSrv = connectedServers.firstOrNull { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
        AeroMangaReaderDialog(
            serverMangaEntries = serverMangaEntries,
            localCbzEntries = localCbzHistory,
            selectedManga = selectedMangaEntry,
            chapters = mangaChapters,
            selectedChapter = selectedMangaChapter,
            pages = mangaPages,
            isLoading = isLoadingManga,
            errorMessage = mangaError,
            hasMangaServer = seanimeSrv != null,
            onRefreshServerManga = { refreshServerMangaLibrary() },
            onPickLocalCbz = {
                openLocalCbzLauncher.launch(
                    arrayOf(
                        "application/vnd.comicbook+zip",
                        "application/x-cbz",
                        "application/zip",
                        "application/octet-stream"
                    )
                )
            },
            onSelectManga = { entry ->
                selectedMangaEntry = entry
                selectedMangaChapter = null
                mangaPages = emptyList()
                mangaChapters = emptyList()
                mangaError = null
                if (entry.sourceMode == AeroMangaSourceMode.LOCAL_CBZ && !entry.localUriString.isNullOrBlank()) {
                    val uri = runCatching { android.net.Uri.parse(entry.localUriString) }.getOrNull()
                    if (uri != null) {
                        scope.launch {
                            isLoadingManga = true
                            LocalCbzReaderEngine.inspectLocalCbz(context, uri, entry.title)
                                .onSuccess { (_, parsedPages) ->
                                    mangaInitialPage = mangaHistoryStore.getLastPage(entry.id, "local_cbz")
                                    mangaPages = parsedPages
                                }
                                .onFailure { err ->
                                    mangaError = err.message ?: "Unable to re-open local CBZ file"
                                }
                            isLoadingManga = false
                        }
                    }
                } else if (seanimeSrv != null && entry.mediaId > 0) {
                    scope.launch {
                        isLoadingManga = true
                        selfHostedClient.fetchSeanimeMangaChapters(seanimeSrv, entry.mediaId, entry.providerId.orEmpty())
                            .onSuccess { mangaChapters = it }
                            .onFailure { err -> mangaError = err.message ?: "Failed to load chapters" }
                        isLoadingManga = false
                    }
                }
            },
            onBackToMangaList = {
                selectedMangaEntry = null
                selectedMangaChapter = null
                mangaChapters = emptyList()
                mangaPages = emptyList()
                mangaError = null
            },
            onSelectChapter = { ch ->
                val activeManga = selectedMangaEntry ?: return@AeroMangaReaderDialog
                selectedMangaChapter = ch
                mangaPages = emptyList()
                mangaError = null
                if (seanimeSrv != null && activeManga.mediaId > 0) {
                    scope.launch {
                        isLoadingManga = true
                        selfHostedClient.fetchSeanimeMangaPages(
                            config = seanimeSrv,
                            mediaId = activeManga.mediaId,
                            chapterId = ch.id,
                            providerId = ch.providerId.ifBlank { activeManga.providerId.orEmpty() }
                        ).onSuccess { loaded ->
                            mangaInitialPage = mangaHistoryStore.getLastPage(activeManga.id, ch.id)
                            mangaPages = loaded
                        }.onFailure { err ->
                            mangaError = err.message ?: "Failed to load chapter pages"
                        }
                        isLoadingManga = false
                    }
                }
            },
            onCloseReaderView = {
                if (selectedMangaEntry?.sourceMode == AeroMangaSourceMode.LOCAL_CBZ) {
                    selectedMangaEntry = null
                }
                selectedMangaChapter = null
                mangaPages = emptyList()
            },
            onMarkChapterRead = { entry, ch ->
                if (seanimeSrv != null && entry.mediaId > 0) {
                    scope.launch {
                        selfHostedClient.updateSeanimeMangaProgress(
                            config = seanimeSrv,
                            mediaId = entry.mediaId,
                            chapterNumber = ch.chapterNumber.toInt().coerceAtLeast(1)
                        ).onSuccess {
                            Toast.makeText(context, "Synced Ch ${ch.numberLabel} to Server & AniList", Toast.LENGTH_SHORT).show()
                            refreshServerMangaLibrary()
                        }.onFailure { err ->
                            Toast.makeText(context, err.message ?: "Manga sync failed", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onSavePageProgress = { mId, cId, pIdx ->
                mangaHistoryStore.saveLastPage(mId, cId, pIdx)
            },
            initialPageIndex = mangaInitialPage,
            onDismiss = { showMangaReaderDialog = false }
        )
    }
}

/**
 * 1. HOME TAB (Tight, Gap-Free Layout Blending Ref 2, Ref 3, Ref 4 & Open-Source News/Events)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverHomeTabContent(
    allItems: List<DiscoverItem>,
    newsArticles: List<DiscoverNewsArticle>,
    airingSlots: List<AiringScheduleSlot>,
    trackedAiringKeys: Set<String>,
    selectedNewsSubCategory: DiscoverNewsCategory,
    watchProgressList: List<DiscoverWatchProgress>,
    watchlistKeys: Set<String>,
    connectedServers: List<SelfHostedServerConfig>,
    jfResumeAndNextUpItems: List<DiscoverItem>,
    jfLibraryHomeItems: List<DiscoverItem>,
    seerrTrendingItems: List<DiscoverItem>,
    seanimeMissingEpisodes: List<SeanimeMissingEpisodeEntry>,
    isLoadingServersFeed: Boolean,
    onRefreshServersFeed: () -> Unit,
    onBrowseSelfHostedServer: (SelfHostedServerConfig) -> Unit,
    onSelectMissingSeriesTitle: (String) -> Unit,
    selectedCategory: DiscoverCategory,
    selectedProvider: DiscoverProviderId,
    isSearchExpanded: Boolean,
    searchQuery: String,
    activeSearchQuery: String,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMorePages: Boolean,
    currentPage: Int,
    loadMoreError: String? = null,
    gridColumns: Int = 2,
    tmdbActive: Boolean,
    errorMessage: String?,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onSelectNewsSubCategory: (DiscoverNewsCategory) -> Unit,
    onSelectNewsArticle: (DiscoverNewsArticle) -> Unit,
    onToggleTrackAiringSlot: (AiringScheduleSlot) -> Unit,
    onSearchAiringTitle: (String) -> Unit,
    onOpenFullSchedule: () -> Unit,
    onSelectProvider: (DiscoverProviderId) -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onSwitchToLibrary: () -> Unit,
    onOpenTorrents: () -> Unit,
    onOpenMangaReader: () -> Unit = {},
    onOpenSourcesTab: () -> Unit,
    onOpenExploreCategory: (DiscoverCategory) -> Unit,
    onOpenDetail: (DiscoverItem) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onResumeWatchProgress: (DiscoverWatchProgress) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit,
    activeFilterCount: Int = 0,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onOpenMenuDrawer: () -> Unit = {},
    onOpenFilterSheet: () -> Unit = {},
    onLoadMore: () -> Unit
) {
    val listState = rememberLazyListState()
    val latestOnLoadMore by rememberUpdatedState(onLoadMore)
    val effectiveSearchQuery = searchQuery.trim().ifEmpty { activeSearchQuery }
    val isSearchPending = searchQuery.trim().isNotEmpty() && searchQuery.trim() != activeSearchQuery
    val uniqueItems = remember(allItems, effectiveSearchQuery, isSearchPending) {
        val deduped = allItems.distinctBy { it.id }
        if (isSearchPending && effectiveSearchQuery.isNotBlank()) {
            deduped.filter { item ->
                item.title.contains(effectiveSearchQuery, ignoreCase = true) ||
                    item.genres.any { it.contains(effectiveSearchQuery, ignoreCase = true) } ||
                    (item.synopsis?.contains(effectiveSearchQuery, ignoreCase = true) == true)
            }
        } else {
            deduped
        }
    }

    // Reliable snapshotFlow infinite-scroll trigger: automatically re-arms after each page & handles tall screens
    LaunchedEffect(
        listState,
        isLoading,
        isLoadingMore,
        hasMorePages,
        loadMoreError,
        currentPage,
        uniqueItems.size,
        selectedCategory,
        activeSearchQuery
    ) {
        if (isLoading || isLoadingMore || !hasMorePages || loadMoreError != null || selectedCategory == DiscoverCategory.NEWS_EVENTS) {
            return@LaunchedEffect
        }
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val reachedNearBottom = totalItems > 2 && lastVisibleIndex >= totalItems - 5
            val fitsWithoutScrolling = totalItems > 2 && layoutInfo.visibleItemsInfo.isNotEmpty() && !listState.canScrollForward
            reachedNearBottom || fitsWithoutScrolling
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                if (nearEnd) {
                    latestOnLoadMore()
                }
            }
    }

    val heroItem = remember(uniqueItems) {
        uniqueItems.firstOrNull { it.backdropUrl != null || it.posterUrl != null }
    }
    val topRankedHits = remember(uniqueItems) {
        uniqueItems.sortedByDescending { it.rating ?: 0f }.take(10)
    }
    val movieItems = remember(uniqueItems) {
        uniqueItems.filter { it.category == DiscoverCategory.MOVIES || it.category == DiscoverCategory.SCIFI_NOIR || it.category == DiscoverCategory.BLENDER_4K }.take(14)
    }
    val seriesItems = remember(uniqueItems) {
        uniqueItems.filter { it.category == DiscoverCategory.WEB_SERIES }.take(14)
    }
    val animeItems = remember(uniqueItems) {
        uniqueItems.filter { it.category == DiscoverCategory.ANIME || it.category == DiscoverCategory.INDIE_ANIMATION }.take(14)
    }
    val safeColumns = gridColumns.coerceIn(2, 4)
    val browseMoreRows = remember(uniqueItems, heroItem, topRankedHits, selectedCategory, effectiveSearchQuery, safeColumns) {
        val gridItems = if (selectedCategory == DiscoverCategory.ALL && effectiveSearchQuery.isBlank()) {
            val featuredIds = buildSet {
                heroItem?.id?.let { add(it) }
                topRankedHits.forEach { add(it.id) }
            }
            uniqueItems.filterNot { it.id in featuredIds }.ifEmpty { uniqueItems }
        } else {
            uniqueItems
        }
        gridItems.chunked(safeColumns)
    }

    val homePullRefreshState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = homePullRefreshState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = homePullRefreshState,
                isRefreshing = isRefreshing,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_feed_list"),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        // Calm, Single-Row Clean Top Bar (Menu Drawer + Title + Search + Filter + Compact Library Icon)
        item(key = "home_header", contentType = "header") {
            DiscoverCleanTopBar(
                title = "Discover",
                onOpenMenuDrawer = onOpenMenuDrawer,
                showSearchButton = true,
                isSearchOpen = isSearchExpanded || searchQuery.isNotBlank() || activeSearchQuery.isNotBlank(),
                onToggleSearch = onToggleSearch,
                showFilterButton = true,
                activeFilterCount = activeFilterCount,
                onOpenFilterSheet = onOpenFilterSheet,
                trailingContent = {
                    IconButton(
                        onClick = onSwitchToLibrary,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("discover_switch_to_library")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideoLibrary,
                            contentDescription = "Switch to Local Player Library",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                },
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                onSubmitSearch = onSubmitSearch,
                onClearSearch = onClearSearch,
                searchPlaceholder = "Search movies, series, anime...",
                searchInputTestTag = "discover_search_input",
                isSearchLoading = (isLoading || isSearchPending) && effectiveSearchQuery.isNotBlank()
            )
        }

        // Focused 4-Pill Primary Category Row (Secondary categories live cleanly in the Menu Drawer & Filter Sheet)
        item(key = "home_categories", contentType = "chips") {
            val primaryCategories = remember(selectedCategory) {
                val base = listOf(
                    DiscoverCategory.ALL,
                    DiscoverCategory.MOVIES,
                    DiscoverCategory.WEB_SERIES,
                    DiscoverCategory.ANIME
                )
                if (selectedCategory in base) base else base + selectedCategory
            }
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(primaryCategories, key = { it.name }) { cat ->
                    val isSelected = selectedCategory == cat
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelectCategory(cat) }
                            .testTag("discover_cat_${cat.name}")
                    ) {
                        Text(
                            text = cat.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                        )
                    }
                }
            }
        }

        // Dedicated News Hub when "News" category pill is selected
        if (selectedCategory == DiscoverCategory.NEWS_EVENTS) {
            item(key = "home_news_header", contentType = "header") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "News & Releases",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(DiscoverNewsCategory.entries, key = { it.name }) { newsCat ->
                            val active = selectedNewsSubCategory == newsCat
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { onSelectNewsSubCategory(newsCat) }
                                    .testTag("discover_news_subcat_${newsCat.name}")
                            ) {
                                Text(
                                    text = newsCat.label,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }
                        }
                    }
                }
            }

            items(newsArticles.distinctBy { it.id }, key = { "news_full_${it.id}" }, contentType = { "news_card" }) { article ->
                DiscoverNewsEventCard(
                    article = article,
                    onClick = { onSelectNewsArticle(article) },
                    onSearchRelatedTitle = { related ->
                        onSelectCategory(DiscoverCategory.ALL)
                        onSearchQueryChange(related)
                        onSubmitSearch()
                    }
                )
            }
        } else if ((isLoading || isSearchPending) && uniqueItems.isEmpty()) {
            item(key = "home_skeleton", contentType = "skeleton") {
                DiscoverFullSkeletonPlaceholder(
                    columns = safeColumns,
                    includeHero = effectiveSearchQuery.isBlank()
                )
            }
        } else if (!isLoading && !isSearchPending && effectiveSearchQuery.isNotBlank() && uniqueItems.isEmpty()) {
            item(key = "home_search_empty", contentType = "empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "No results for \"$effectiveSearchQuery\"",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onClearSearch) {
                            Text("Clear search", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else if (!errorMessage.isNullOrBlank() && uniqueItems.isEmpty()) {
            item(key = "home_error_empty", contentType = "empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = errorMessage,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            // 1. Clean Featured Spotlight Hero (only when browsing without search)
            if (heroItem != null && effectiveSearchQuery.isBlank()) {
                item(key = "home_hero", contentType = "hero") {
                    AeroHeroWatchNowSpotlight(
                        title = heroItem.title,
                        subtitle = listOfNotNull(
                            heroItem.year?.toString(),
                            heroItem.category.displayName,
                            heroItem.durationLabel.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        posterOrBackdropUrl = heroItem.posterUrl ?: heroItem.backdropUrl,
                        ratingText = heroItem.rating?.let { String.format(java.util.Locale.US, "%.1f", it) },
                        qualityBadge = heroItem.bestSource?.qualityLabel,
                        isInWatchlist = watchlistKeys.contains(heroItem.canonicalKey) || watchlistKeys.contains(heroItem.id),
                        onWatchNow = { onQuickPlay(heroItem) },
                        onOpenDetails = { onOpenDetail(heroItem) },
                        onToggleWatchlist = { onToggleWatchlist(heroItem) }
                    )
                }
            }

            // 2. Continue Watching (only shown when user has active watch progress)
            if (watchProgressList.isNotEmpty() && effectiveSearchQuery.isBlank()) {
                item(key = "home_continue_watching", contentType = "carousel") {
                    DiscoverContinueWatchingSection(
                        progressList = watchProgressList,
                        onResume = onResumeWatchProgress
                    )
                }
            }

            // 3. Connected Personal Media Servers (only shown when a server is connected)
            if (connectedServers.any { it.enabled } && effectiveSearchQuery.isBlank() && selectedCategory == DiscoverCategory.ALL) {
                item(key = "home_connected_servers", contentType = "servers") {
                    JellyfinDiscoverHomeSection(
                        connectedServers = connectedServers,
                        resumeAndNextUpItems = jfResumeAndNextUpItems,
                        serverLibraryItems = jfLibraryHomeItems,
                        seerrTrendingItems = seerrTrendingItems,
                        seanimeMissingEpisodes = seanimeMissingEpisodes,
                        isLoadingServersFeed = isLoadingServersFeed,
                        watchlistKeys = watchlistKeys,
                        onRefreshServersFeed = onRefreshServersFeed,
                        onBrowseServer = onBrowseSelfHostedServer,
                        onSelectMissingSeriesTitle = onSelectMissingSeriesTitle,
                        onOpenDetail = onOpenDetail,
                        onQuickPlay = onQuickPlay,
                        onToggleWatchlist = onToggleWatchlist
                    )
                }
            }

            // 4. Clean Curated Carousels + Infinite-Scroll "Browse More" Grid in ALL mode
            if (selectedCategory == DiscoverCategory.ALL && effectiveSearchQuery.isBlank()) {
                if (topRankedHits.isNotEmpty()) {
                    item(key = "home_top_10", contentType = "carousel") {
                        DiscoverCarouselSectionHeader(
                            title = "Top 10 Ranked",
                            subtitle = "",
                            onSeeAll = { onOpenExploreCategory(DiscoverCategory.ALL) }
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            itemsIndexed(topRankedHits, key = { idx, it -> "rank_${idx}_${it.id}" }) { index, item ->
                                DiscoverRankedPosterCard(
                                    item = item,
                                    rankNumber = index + 1,
                                    isInWatchlist = watchlistKeys.contains(item.canonicalKey),
                                    onClick = { onOpenDetail(item) },
                                    onQuickPlay = { onQuickPlay(item) },
                                    onToggleWatchlist = { onToggleWatchlist(item) }
                                )
                            }
                        }
                    }
                }

                if (movieItems.isNotEmpty()) {
                    item(key = "home_movies_carousel", contentType = "carousel") {
                        DiscoverHorizontalCarousel(
                            title = "Movies",
                            subtitle = "",
                            items = movieItems,
                            watchlistKeys = watchlistKeys,
                            onSeeAll = { onOpenExploreCategory(DiscoverCategory.MOVIES) },
                            onOpenDetail = onOpenDetail,
                            onQuickPlay = onQuickPlay,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    }
                }

                if (seriesItems.isNotEmpty()) {
                    item(key = "home_series_carousel", contentType = "carousel") {
                        DiscoverHorizontalCarousel(
                            title = "Web-Series & TV",
                            subtitle = "",
                            items = seriesItems,
                            watchlistKeys = watchlistKeys,
                            onSeeAll = { onOpenExploreCategory(DiscoverCategory.WEB_SERIES) },
                            onOpenDetail = onOpenDetail,
                            onQuickPlay = onQuickPlay,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    }
                }

                if (animeItems.isNotEmpty()) {
                    item(key = "home_anime_carousel", contentType = "carousel") {
                        DiscoverHorizontalCarousel(
                            title = "Popular Anime",
                            subtitle = "",
                            items = animeItems,
                            watchlistKeys = watchlistKeys,
                            onSeeAll = { onOpenExploreCategory(DiscoverCategory.ANIME) },
                            onOpenDetail = onOpenDetail,
                            onQuickPlay = onQuickPlay,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    }
                }

                // Infinite-Scroll Vertical Grid so additional titles appear seamlessly as you scroll
                if (browseMoreRows.isNotEmpty()) {
                    item(key = "home_browse_more_header", contentType = "section_header") {
                        DiscoverCarouselSectionHeader(
                            title = "Browse More",
                            subtitle = "",
                            onSeeAll = { onOpenExploreCategory(DiscoverCategory.ALL) }
                        )
                    }

                    itemsIndexed(
                        items = browseMoreRows,
                        key = { idx, pair -> "home_all_grid_${idx}_${pair.first().id}" },
                        contentType = { _, _ -> "poster_grid_row" }
                    ) { _, rowPair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 5.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (item in rowPair) {
                                Box(modifier = Modifier.weight(1f)) {
                                    DiscoverRankedPosterCard(
                                        item = item,
                                        isInWatchlist = watchlistKeys.contains(item.canonicalKey),
                                        cardWidth = Dp.Unspecified,
                                        onClick = { onOpenDetail(item) },
                                        onQuickPlay = { onQuickPlay(item) },
                                        onToggleWatchlist = { onToggleWatchlist(item) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            repeat((safeColumns - rowPair.size).coerceAtLeast(0)) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            } else {
                // Filtered Category or Search Results Adaptive Grid
                item(key = "home_filtered_header", contentType = "section_header") {
                    DiscoverCarouselSectionHeader(
                        title = if (effectiveSearchQuery.isNotBlank()) "Results for \"$effectiveSearchQuery\"" else selectedCategory.displayName,
                        subtitle = ""
                    )
                }

                itemsIndexed(
                    items = browseMoreRows,
                    key = { idx, pair -> "home_cat_grid_${idx}_${pair.first().id}" },
                    contentType = { _, _ -> "poster_grid_row" }
                ) { _, rowPair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 5.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        for (item in rowPair) {
                            Box(modifier = Modifier.weight(1f)) {
                                DiscoverRankedPosterCard(
                                    item = item,
                                    isInWatchlist = watchlistKeys.contains(item.canonicalKey),
                                    cardWidth = Dp.Unspecified,
                                    onClick = { onOpenDetail(item) },
                                    onQuickPlay = { onQuickPlay(item) },
                                    onToggleWatchlist = { onToggleWatchlist(item) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        repeat((safeColumns - rowPair.size).coerceAtLeast(0)) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Pagination Footer with smooth shimmer loading, auto-load on visible & one-tap retry
            item(key = "home_pagination_footer", contentType = "footer") {
                DiscoverPaginationFooterLoader(
                    isLoadingMore = isLoadingMore,
                    hasMorePages = hasMorePages,
                    currentPage = currentPage,
                    loadMoreError = loadMoreError,
                    columns = safeColumns,
                    autoLoadOnVisible = !isLoading,
                    onLoadMoreClick = onLoadMore
                )
            }
        }
    }
    }
}

/**
 * 2. EXPLORE TAB (Infinite-Scroll Grid + Sort & Category Filters)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DiscoverExploreTabContent(
    allItems: List<DiscoverItem>,
    watchlistKeys: Set<String>,
    selectedCategory: DiscoverCategory,
    selectedProvider: DiscoverProviderId,
    availableGenres: List<OpenScreenGenre>,
    selectedGenre: OpenScreenGenre?,
    advancedFilter: DiscoverAdvancedFilterState,
    searchQuery: String,
    activeSearchQuery: String,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMorePages: Boolean,
    currentPage: Int = 1,
    loadMoreError: String? = null,
    gridColumns: Int = 2,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onSelectProvider: (DiscoverProviderId) -> Unit,
    onSelectGenre: (OpenScreenGenre?) -> Unit,
    onUpdateSortMode: (String) -> Unit,
    onOpenFilterSheet: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onOpenDetail: (DiscoverItem) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit,
    activeFilterCount: Int = 0,
    isRefreshing: Boolean = false,
    onRefresh: () -> Unit = {},
    onOpenMenuDrawer: () -> Unit = {},
    onClearAllFilters: () -> Unit = {},
    onLoadMore: () -> Unit
) {
    val listState = rememberLazyListState()
    val latestOnLoadMore by rememberUpdatedState(onLoadMore)
    var exploreSearchOpen by remember { mutableStateOf(searchQuery.isNotBlank() || activeSearchQuery.isNotBlank()) }

    val effectiveExploreQuery = searchQuery.trim().ifEmpty { activeSearchQuery }
    val isExploreSearchPending = searchQuery.trim().isNotEmpty() && searchQuery.trim() != activeSearchQuery

    val sortedItems = remember(allItems, advancedFilter, effectiveExploreQuery, isExploreSearchPending) {
        val filtered = allItems.distinctBy { it.id }.filter { item ->
            val maxRes = item.sources.maxOfOrNull { it.resolutionRank } ?: 0
            val passesRes = advancedFilter.minResolutionRank <= 0 || maxRes >= advancedFilter.minResolutionRank
            val passesDirect = !advancedFilter.directStreamOnly || !item.bestStreamUrl.isNullOrBlank()
            val passesTyped = !isExploreSearchPending || effectiveExploreQuery.isBlank() ||
                item.title.contains(effectiveExploreQuery, ignoreCase = true) ||
                item.genres.any { it.contains(effectiveExploreQuery, ignoreCase = true) } ||
                (item.synopsis?.contains(effectiveExploreQuery, ignoreCase = true) == true)
            passesRes && passesDirect && passesTyped
        }
        when (advancedFilter.sortMode) {
            "NEWEST" -> filtered.sortedByDescending { it.releaseYear ?: 0 }
            "SOURCES" -> filtered.sortedByDescending { it.mergedSources.size }
            "QUALITY" -> filtered.sortedByDescending { item ->
                val best = item.bestSource
                (best?.resolutionRank ?: 0) * 10 + (best?.healthScore ?: 0)
            }
            else -> filtered.sortedByDescending { it.rating ?: 0f }
        }
    }
    val safeColumns = gridColumns.coerceIn(2, 4)
    val exploreRows = remember(sortedItems, safeColumns) { sortedItems.chunked(safeColumns) }

    // Reliable snapshotFlow infinite-scroll trigger for Explore grid (handles phone + tablet + re-arming)
    LaunchedEffect(
        listState,
        isLoading,
        isLoadingMore,
        hasMorePages,
        loadMoreError,
        currentPage,
        sortedItems.size,
        selectedCategory,
        selectedGenre,
        activeSearchQuery
    ) {
        if (isLoading || isLoadingMore || !hasMorePages || loadMoreError != null) {
            return@LaunchedEffect
        }
        snapshotFlow {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            val reachedNearBottom = totalItems > 1 && lastVisible >= totalItems - 5
            val fitsWithoutScrolling = totalItems > 1 && layoutInfo.visibleItemsInfo.isNotEmpty() && !listState.canScrollForward
            reachedNearBottom || fitsWithoutScrolling
        }
            .distinctUntilChanged()
            .collect { nearEnd ->
                if (nearEnd) {
                    latestOnLoadMore()
                }
            }
    }

    val explorePullRefreshState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        state = explorePullRefreshState,
        modifier = Modifier.fillMaxSize(),
        indicator = {
            PullToRefreshDefaults.Indicator(
                state = explorePullRefreshState,
                isRefreshing = isRefreshing,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) {
    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_explore_list"),
        contentPadding = PaddingValues(bottom = 96.dp)
    ) {
        // Ultra-Clean Top Bar: Menu Drawer + Title + Search Toggle + Unified Filter Sheet Trigger
        item(key = "explore_header", contentType = "header") {
            DiscoverCleanTopBar(
                title = "Explore",
                subtitle = "Browse open catalog",
                onOpenMenuDrawer = onOpenMenuDrawer,
                showSearchButton = true,
                isSearchOpen = exploreSearchOpen || searchQuery.isNotBlank() || activeSearchQuery.isNotBlank(),
                onToggleSearch = {
                    if (exploreSearchOpen && activeSearchQuery.isNotBlank()) {
                        onClearSearch()
                    }
                    exploreSearchOpen = !exploreSearchOpen
                },
                showFilterButton = true,
                activeFilterCount = activeFilterCount,
                onOpenFilterSheet = onOpenFilterSheet,
                searchQuery = searchQuery,
                onSearchQueryChange = onSearchQueryChange,
                onSubmitSearch = onSubmitSearch,
                onClearSearch = onClearSearch,
                searchPlaceholder = "Search movies, series, anime...",
                searchInputTestTag = "discover_explore_search_input",
                isSearchLoading = (isLoading || isExploreSearchPending) && effectiveExploreQuery.isNotBlank()
            )
        }

        // Only shows compact removable filter pills when filters/search are actually active — 0dp clutter by default!
        item(key = "explore_active_filters", contentType = "chips") {
            DiscoverActiveFilterStrip(
                selectedCategory = selectedCategory,
                selectedProvider = selectedProvider,
                selectedGenre = selectedGenre,
                advancedFilter = advancedFilter,
                activeSearchQuery = activeSearchQuery,
                onClearCategory = { onSelectCategory(DiscoverCategory.ALL) },
                onClearProvider = { onSelectProvider(DiscoverProviderId.ALL_SOURCES) },
                onClearGenre = { onSelectGenre(null) },
                onClearSortAndQuality = { onUpdateSortMode("TOP_RATED") },
                onClearSearch = onClearSearch,
                onClearAll = onClearAllFilters
            )
        }

        if ((isLoading || isExploreSearchPending) && sortedItems.isEmpty()) {
            item(key = "explore_skeleton", contentType = "skeleton") {
                DiscoverFullSkeletonPlaceholder(columns = safeColumns, includeHero = false)
            }
        } else if (!isLoading && !isExploreSearchPending && effectiveExploreQuery.isNotBlank() && sortedItems.isEmpty()) {
            item(key = "explore_search_empty", contentType = "empty") {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SearchOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "No results for \"$effectiveExploreQuery\"",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        TextButton(onClick = onClearSearch) {
                            Text("Clear search", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        } else {
            itemsIndexed(
                items = exploreRows,
                key = { idx, pair -> "explore_grid_${idx}_${pair.first().id}" },
                contentType = { _, _ -> "poster_grid_row" }
            ) { _, pair ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    for (item in pair) {
                        Box(modifier = Modifier.weight(1f)) {
                            DiscoverRankedPosterCard(
                                item = item,
                                isInWatchlist = watchlistKeys.contains(item.canonicalKey),
                                cardWidth = Dp.Unspecified,
                                onClick = { onOpenDetail(item) },
                                onQuickPlay = { onQuickPlay(item) },
                                onToggleWatchlist = { onToggleWatchlist(item) },
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    repeat((safeColumns - pair.size).coerceAtLeast(0)) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }

            item(key = "explore_pagination_footer", contentType = "footer") {
                DiscoverPaginationFooterLoader(
                    isLoadingMore = isLoadingMore,
                    hasMorePages = hasMorePages,
                    currentPage = currentPage,
                    loadMoreError = loadMoreError,
                    columns = safeColumns,
                    autoLoadOnVisible = !isLoading,
                    onLoadMoreClick = onLoadMore
                )
            }
        }
    }
    }
}

/**
 * 3. WATCHLIST & CONTINUE WATCHING TAB (Ref 4 "Favorite" + Ref 6 "Flick" Reviews + Backup/Restore)
 */
@Composable
private fun DiscoverWatchlistTabContent(
    onOpenMenuDrawer: () -> Unit = {},
    watchlistItems: List<DiscoverItem>,
    osWatchlist: List<OpenScreenWatchlistItem>,
    watchProgressList: List<DiscoverWatchProgress>,
    userReviews: Map<String, DiscoverUserReview>,
    customCollections: List<CustomCollectionWithCount>,
    roomLibraryItems: List<LibraryItemWithMedia>,
    allLoadedItems: List<DiscoverItem>,
    watchAnalyticsSummary: WatchAnalyticsSummary,
    offlineSyncProgress: OfflineSyncQueueProgress,
    cachedItemCount: Int,
    cachedSizeKb: Long,
    aniFinQueue: List<AniFinOrganizationQueueItem>,
    onSyncAniFinLibrary: () -> Unit,
    onExportAniFinManifest: () -> Unit,
    onClearAniFinCompleted: () -> Unit,
    onRemoveAniFinItem: (String) -> Unit,
    onDownloadAniFinItem: (AniFinOrganizationQueueItem) -> Unit,
    onUpdateOsWatchStatus: (OpenScreenWatchlistItem, OpenScreenWatchStatus) -> Unit,
    onUpdateOsWatchProgress: (OpenScreenWatchlistItem, Int) -> Unit,
    onRemoveOsWatchItem: (OpenScreenWatchlistItem) -> Unit,
    onOpenOsWatchItemDetail: (OpenScreenWatchlistItem) -> Unit,
    onRunOfflinePreCache: () -> Unit,
    onOpenDetail: (DiscoverItem) -> Unit,
    onPlayRoomLibraryItem: (LibraryItemWithMedia) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onResumeProgress: (DiscoverWatchProgress) -> Unit,
    onRemoveProgress: (String) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit,
    onCreateCollection: (name: String, description: String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onImportLocalVideos: () -> Unit,
    onExportSafBackup: () -> Unit,
    onImportSafBackup: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: (String) -> Unit
) {
    var activeSegment by remember { mutableStateOf("SAVED") }
    var filterMode by remember { mutableStateOf("ALL") }
    var osStatusFilter by remember { mutableStateOf<OpenScreenWatchStatus?>(null) }
    var osTypeFilter by remember { mutableStateOf<OpenScreenMediaType?>(null) }
    var showBackupMenu by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }

    val watchlistKeys = remember(watchlistItems) { watchlistItems.map { it.canonicalKey }.toSet() }

    val filteredOsTracker = remember(osWatchlist, osStatusFilter, osTypeFilter) {
        osWatchlist.filter { entry ->
            (osStatusFilter == null || entry.status == osStatusFilter) &&
                (osTypeFilter == null || entry.mediaType == osTypeFilter)
        }
    }

    val filteredList = remember(watchlistItems, userReviews, filterMode) {
        when (filterMode) {
            "TOP_RATED" -> watchlistItems.sortedByDescending {
                userReviews[it.canonicalKey]?.userRating?.toFloat() ?: it.rating ?: 0f
            }
            "REVIEWED" -> watchlistItems.filter { userReviews.containsKey(it.canonicalKey) }
            else -> watchlistItems
        }
    }
    val watchlistRows = remember(filteredList) { filteredList.distinctBy { it.id }.chunked(2) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_watchlist_tab_content"),
        contentPadding = PaddingValues(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Calm Top Bar + Overflow Backup Menu
        item(key = "wl_top_bar") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                DiscoverCleanTopBar(
                    title = "Watchlist",
                    subtitle = "${watchlistItems.size} saved • ${osWatchlist.size} tracked",
                    onOpenMenuDrawer = onOpenMenuDrawer,
                    trailingContent = {
                        Box {
                            IconButton(
                                onClick = { showBackupMenu = true },
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("watchlist_backup_menu_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MoreVert,
                                    contentDescription = "Backup and Watchlist Tools"
                                )
                            }
                            DropdownMenu(
                                expanded = showBackupMenu,
                                onDismissRequest = { showBackupMenu = false }
                            ) {
                                DropdownMenuItem(
                                    text = { Text("Export Backup JSON") },
                                    leadingIcon = { Icon(Icons.Default.Upload, contentDescription = null) },
                                    onClick = {
                                        showBackupMenu = false
                                        onExportBackup()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Import Backup JSON") },
                                    leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) },
                                    onClick = {
                                        showBackupMenu = false
                                        showImportDialog = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Export File Backup") },
                                    leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null) },
                                    onClick = {
                                        showBackupMenu = false
                                        onExportSafBackup()
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Restore File Backup") },
                                    leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null) },
                                    onClick = {
                                        showBackupMenu = false
                                        onImportSafBackup()
                                    }
                                )
                            }
                        }
                    }
                )

                // Clean 3-Segment Switcher keeps Watchlist calm and human-friendly
                DiscoverCleanSegmentedRow(
                    options = listOf(
                        "SAVED" to "Saved (${watchlistItems.size})",
                        "TRACKING" to "Tracking (${osWatchlist.size})",
                        "TOOLS" to "Lists & Tools"
                    ),
                    selectedKey = activeSegment,
                    onSelect = { activeSegment = it }
                )
            }
        }

        when (activeSegment) {
            "SAVED" -> {
                // Compact filter chips for Saved
                item(key = "wl_saved_filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            listOf(
                                "ALL" to "All Saved",
                                "TOP_RATED" to "Top Rated",
                                "REVIEWED" to "Reviewed (${userReviews.size})"
                            ),
                            key = { it.first }
                        ) { (key, label) ->
                            FilterChip(
                                selected = filterMode == key,
                                onClick = { filterMode = key },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                if (watchProgressList.isNotEmpty()) {
                    item(key = "wl_continue_watching") {
                        DiscoverContinueWatchingSection(
                            progressList = watchProgressList,
                            onResume = onResumeProgress
                        )
                    }
                }

                if (filteredList.isEmpty()) {
                    item(key = "wl_empty") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(28.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.FavoriteBorder,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "Your Watchlist is Empty",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Tap the heart icon on any movie, series, or anime to save it here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    itemsIndexed(
                        items = watchlistRows,
                        key = { idx, pair -> "wl_grid_${idx}_${pair.first().id}" },
                        contentType = { _, _ -> "poster_grid_row" }
                    ) { _, pair ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            for (item in pair) {
                                Box(modifier = Modifier.weight(1f)) {
                                    DiscoverRankedPosterCard(
                                        item = item,
                                        isInWatchlist = watchlistKeys.contains(item.canonicalKey),
                                        cardWidth = Dp.Unspecified,
                                        onClick = { onOpenDetail(item) },
                                        onQuickPlay = { onQuickPlay(item) },
                                        onToggleWatchlist = { onToggleWatchlist(item) },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                }
                            }
                            if (pair.size == 1) {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            "TRACKING" -> {
                item(key = "wl_tracker_filters") {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        item(key = "trk_all") {
                            FilterChip(
                                selected = osStatusFilter == null,
                                onClick = { osStatusFilter = null },
                                label = { Text("All (${osWatchlist.size})") }
                            )
                        }
                        items(OpenScreenWatchStatus.entries, key = { it.name }) { st ->
                            val count = osWatchlist.count { it.status == st }
                            FilterChip(
                                selected = osStatusFilter == st,
                                onClick = { osStatusFilter = if (osStatusFilter == st) null else st },
                                label = { Text("${st.shortLabel} ($count)") }
                            )
                        }
                    }
                }

                if (filteredOsTracker.isEmpty()) {
                    item(key = "wl_tracker_empty") {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PlaylistAddCheck,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No Tracked Shows Yet",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Open any movie, series, or anime and choose Watching or Plan to Watch to track episodes here.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    items(filteredOsTracker, key = { "os_wl_${it.mediaType.key}_${it.id}" }) { osEntry ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onOpenOsWatchItemDetail(osEntry) }
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        var statusMenuOpen by remember { mutableStateOf(false) }
                                        Text(
                                            text = osEntry.title,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Box {
                                            Text(
                                                text = "${osEntry.mediaType.displayName} • ${osEntry.status.label} ▾",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.clickable { statusMenuOpen = true }
                                            )
                                            DropdownMenu(
                                                expanded = statusMenuOpen,
                                                onDismissRequest = { statusMenuOpen = false }
                                            ) {
                                                OpenScreenWatchStatus.entries.forEach { option ->
                                                    DropdownMenuItem(
                                                        text = { Text(option.label) },
                                                        onClick = {
                                                            statusMenuOpen = false
                                                            onUpdateOsWatchStatus(osEntry, option)
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        OutlinedButton(
                                            onClick = { onUpdateOsWatchProgress(osEntry, (osEntry.progressEp - 1).coerceAtLeast(0)) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Text("-1", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        Text(
                                            text = if (osEntry.totalEps != null) "${osEntry.progressEp}/${osEntry.totalEps}" else "Ep ${osEntry.progressEp}",
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 4.dp)
                                        )
                                        FilledTonalButton(
                                            onClick = { onUpdateOsWatchProgress(osEntry, osEntry.progressEp + 1) },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                            modifier = Modifier.height(32.dp)
                                        ) {
                                            Text("+1", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                        }
                                        IconButton(
                                            onClick = { onRemoveOsWatchItem(osEntry) },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Remove ${osEntry.title}",
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                                osEntry.totalEps?.takeIf { it > 0 }?.let { total ->
                                    LinearProgressIndicator(
                                        progress = { (osEntry.progressEp.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(50))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            else -> {
                // "TOOLS" segment: Custom Collections, Local Library, AniFin Organizer & Stats cleanly grouped
                item(key = "wl_collections") {
                    CustomCollectionsSection(
                        collections = customCollections,
                        onCreateCollection = onCreateCollection,
                        onDeleteCollection = onDeleteCollection,
                        onImportLocalVideos = onImportLocalVideos,
                        onExportSafBackup = onExportSafBackup,
                        onImportSafBackup = onImportSafBackup
                    )
                }

                if (roomLibraryItems.isNotEmpty()) {
                    item(key = "wl_room_lib") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Local & Personal Library (${roomLibraryItems.size})",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(roomLibraryItems, key = { it.libraryEntry.id }) { item ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .width(196.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onPlayRoomLibraryItem(item) }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = item.media.title,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = item.libraryEntry.watchStatus.replace('_', ' '),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.primary
                                                )
                                            }
                                            Icon(
                                                imageVector = Icons.Default.PlayCircleOutline,
                                                contentDescription = "Play ${item.media.title}",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "wl_anifin") {
                    Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        AniFinOrganizerQueueCard(
                            queueItems = aniFinQueue,
                            onSyncWithLibrary = onSyncAniFinLibrary,
                            onExportManifest = onExportAniFinManifest,
                            onClearCompleted = onClearAniFinCompleted,
                            onRemoveItem = onRemoveAniFinItem,
                            onDownloadOrOpenSource = onDownloadAniFinItem
                        )
                    }
                }

                item(key = "wl_analytics") {
                    WatchStatsAndOfflineQueuePanel(
                        summary = watchAnalyticsSummary,
                        offlineSyncProgress = offlineSyncProgress,
                        cachedItemCount = cachedItemCount,
                        cachedSizeKb = cachedSizeKb,
                        onRunOfflinePreCache = onRunOfflinePreCache
                    )
                }
            }
        }
    }

    if (showImportDialog) {
        AlertDialog(
            onDismissRequest = { showImportDialog = false },
            title = { Text("Import Watchlist & Progress JSON") },
            text = {
                OutlinedTextField(
                    value = importJsonInput,
                    onValueChange = { importJsonInput = it },
                    placeholder = { Text("Paste exported JSON backup here...") },
                    minLines = 4,
                    maxLines = 8,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onImportBackup(importJsonInput)
                        showImportDialog = false
                        importJsonInput = ""
                    }
                ) {
                    Text("Restore")
                }
            },
            dismissButton = {
                TextButton(onClick = { showImportDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * 4. SOURCES, CUSTOM INDEXER PLUG-IN MANAGER & OFFLINE CACHE TAB
 */
@Composable
private fun DiscoverSourcesTabContent(
    onOpenMenuDrawer: () -> Unit = {},
    selectedProvider: DiscoverProviderId,
    serverStatuses: List<DiscoverServerStatus>,
    tmdbActive: Boolean,
    customPlugins: List<CustomDiscoverSourcePlugin>,
    persistence: DiscoverPersistenceManager,
    recentSyncRuns: List<CatalogueSourceSyncRunEntity>,
    isSyncingNow: Boolean,
    connectedServers: List<SelfHostedServerConfig>,
    isConnectingServer: Boolean,
    connectServerError: String?,
    jfActiveSessions: List<JellyfinActiveSession>,
    isLoadingJfSessions: Boolean,
    onRefreshJfSessions: () -> Unit,
    aniFinQueue: List<AniFinOrganizationQueueItem>,
    onSyncAniFinLibrary: () -> Unit,
    onExportAniFinManifest: () -> Unit,
    onClearAniFinCompleted: () -> Unit,
    onRemoveAniFinItem: (String) -> Unit,
    onDownloadAniFinItem: (AniFinOrganizationQueueItem) -> Unit,
    onOpenQuickConnect: (String, String) -> Unit,
    seanimeStatus: SeanimeServerStatus?,
    seanimeMissingEpisodes: List<SeanimeMissingEpisodeEntry>,
    seanimeTorrentQueue: List<SeanimeTorrentItem>,
    seanimeAutoRules: List<SeanimeAutoDownloaderRule>,
    isLoadingSeanimeHub: Boolean,
    catalogItemsForMatcher: List<DiscoverItem>,
    onTriggerSeanimeScan: () -> Unit,
    onRefreshSeanimeWorkspace: () -> Unit,
    onSyncSeanimeOfflineSnapshot: () -> Unit = {},
    onToggleSeanimeAutoRule: (SeanimeAutoDownloaderRule, Boolean) -> Unit,
    onPickLocalAnimeFile: () -> Unit,
    onStageParsedAnimeInOrganizer: (SeanimeParsedAnimeFilename, DiscoverItem?) -> Unit,
    jsonManifestAddons: List<JsonManifestAddonConfig>,
    isAddingManifest: Boolean,
    addManifestError: String?,
    onConnectSelfHostedServer: (SelfHostedServerType, String, String, String, String, String) -> Unit,
    onBrowseSelfHostedServer: (SelfHostedServerConfig) -> Unit,
    onToggleSelfHostedServerEnabled: (String, Boolean) -> Unit,
    onRemoveSelfHostedServer: (String) -> Unit,
    onAddJsonManifest: (String, Boolean) -> Unit,
    onImportJsonRepositoryIndex: (String) -> Unit = {},
    debridAccounts: List<DebridAccountConfig> = emptyList(),
    debridCloudTorrents: List<DebridCloudTorrentItem> = emptyList(),
    isDebridBusy: Boolean = false,
    debridError: String? = null,
    onConnectDebrid: (DebridProviderType, String, String) -> Unit = { _, _, _ -> },
    onToggleDebridEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onRemoveDebridAccount: (String) -> Unit = {},
    onRefreshDebridCloud: () -> Unit = {},
    onPlayDebridFile: (DebridAccountConfig, DebridCloudFile) -> Unit = { _, _ -> },
    onOpenMangaReader: () -> Unit = {},
    onToggleJsonManifestEnabled: (String, Boolean) -> Unit,
    onRemoveJsonManifest: (String) -> Unit,
    onTriggerManualSync: () -> Unit,
    onOpenArchiveExplorer: () -> Unit,
    onSelectProvider: (DiscoverProviderId) -> Unit,
    onAddCustomPlugin: (name: String, endpointUrl: String, pluginType: String) -> Unit,
    onRemoveCustomPlugin: (String) -> Unit,
    onClearOfflineCache: (() -> Unit) -> Unit
) {
    var pluginName by remember { mutableStateOf("") }
    var pluginUrl by remember { mutableStateOf("") }
    var pluginType by remember { mutableStateOf("TORZNAB_RSS") }
    var cacheStats by remember { mutableStateOf(persistence.getOfflineCacheStats()) }
    val hasJellyfinServer = remember(connectedServers) {
        connectedServers.any { it.enabled && it.serverType == SelfHostedServerType.JELLYFIN }
    }
    val hasSeanimeServer = remember(connectedServers) {
        connectedServers.any { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
    }

    var expandWorkspace by remember { mutableStateOf(hasSeanimeServer || aniFinQueue.isNotEmpty()) }
    var expandDebrid by remember { mutableStateOf(debridAccounts.isNotEmpty()) }
    var expandManifests by remember { mutableStateOf(jsonManifestAddons.isNotEmpty() || customPlugins.isNotEmpty()) }
    var expandCatalogProviders by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_sources_tab_content"),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "sources_header") {
            DiscoverCleanTopBar(
                title = "Sources",
                subtitle = "${connectedServers.count { it.enabled }} active servers • Expand tools below",
                onOpenMenuDrawer = onOpenMenuDrawer,
                modifier = Modifier.padding(horizontal = 0.dp)
            )
        }

        // Primary Card: Self-Hosted Media Servers (always open)
        item(key = "sources_servers_card") {
            SelfHostedServersManagerCard(
                servers = connectedServers,
                isConnecting = isConnectingServer,
                statusError = connectServerError,
                onConnectServer = onConnectSelfHostedServer,
                onOpenQuickConnect = onOpenQuickConnect,
                onBrowseServer = onBrowseSelfHostedServer,
                onToggleServerEnabled = onToggleSelfHostedServerEnabled,
                onRemoveServer = onRemoveSelfHostedServer
            )
        }

        if (hasJellyfinServer) {
            item(key = "sources_jf_sessions") {
                JellyfinActiveSessionsCard(
                    hasJellyfinServer = hasJellyfinServer,
                    sessions = jfActiveSessions,
                    isLoading = isLoadingJfSessions,
                    onRefreshSessions = onRefreshJfSessions
                )
            }
        }

        // Collapsible Section 1: Aero Anime Workspace & Organizer
        item(key = "sources_workspace_accordion") {
            DiscoverExpandableSourceSection(
                title = "Anime Workspace & Organizer",
                subtitle = if (hasSeanimeServer) "Connected • ${seanimeMissingEpisodes.size} missing" else "Filename parser, scanner & Jellyfin organizer",
                expanded = expandWorkspace,
                onToggle = { expandWorkspace = !expandWorkspace },
                testTag = "sources_toggle_workspace"
            ) {
                AeroAnimeWorkspaceCard(
                    hasSeanimeServer = hasSeanimeServer,
                    serverStatus = seanimeStatus,
                    missingEpisodes = seanimeMissingEpisodes,
                    torrentQueue = seanimeTorrentQueue,
                    autoRules = seanimeAutoRules,
                    isBusy = isLoadingSeanimeHub,
                    catalogItems = catalogItemsForMatcher,
                    onTriggerLibraryScan = onTriggerSeanimeScan,
                    onRefreshWorkspace = onRefreshSeanimeWorkspace,
                    onSyncOfflineSnapshot = onSyncSeanimeOfflineSnapshot,
                    onToggleAutoRule = onToggleSeanimeAutoRule,
                    onPickLocalAnimeFile = onPickLocalAnimeFile,
                    onStageParsedAnimeInOrganizer = onStageParsedAnimeInOrganizer
                )
                Spacer(modifier = Modifier.height(10.dp))
                AniFinOrganizerQueueCard(
                    queueItems = aniFinQueue,
                    onSyncWithLibrary = onSyncAniFinLibrary,
                    onExportManifest = onExportAniFinManifest,
                    onClearCompleted = onClearAniFinCompleted,
                    onRemoveItem = onRemoveAniFinItem,
                    onDownloadOrOpenSource = onDownloadAniFinItem
                )
            }
        }

        // Collapsible Section 2: Cloud Debrid & Manga Reader
        item(key = "sources_debrid_accordion") {
            DiscoverExpandableSourceSection(
                title = "Cloud Debrid & Manga Reader",
                subtitle = if (debridAccounts.isNotEmpty()) "${debridAccounts.size} debrid account(s) linked" else "TorBox, Real-Debrid, AllDebrid & local CBZ reader",
                expanded = expandDebrid,
                onToggle = { expandDebrid = !expandDebrid },
                testTag = "sources_toggle_debrid"
            ) {
                AeroCloudDebridCard(
                    accounts = debridAccounts,
                    cloudTorrents = debridCloudTorrents,
                    isBusy = isDebridBusy,
                    statusError = debridError,
                    hasSeanimeServer = hasSeanimeServer,
                    onConnectAccount = onConnectDebrid,
                    onToggleAccountEnabled = onToggleDebridEnabled,
                    onRemoveAccount = onRemoveDebridAccount,
                    onRefreshCloudFiles = onRefreshDebridCloud,
                    onPlayDebridFile = onPlayDebridFile,
                    onOpenMangaReader = onOpenMangaReader
                )
            }
        }

        // Collapsible Section 3: JSON Manifests & Custom Torznab/RSS Feeds
        item(key = "sources_manifests_accordion") {
            DiscoverExpandableSourceSection(
                title = "JSON Manifests & Custom Indexers",
                subtitle = "${jsonManifestAddons.size} manifest(s) • ${customPlugins.size} custom feed(s)",
                expanded = expandManifests,
                onToggle = { expandManifests = !expandManifests },
                testTag = "sources_toggle_manifests"
            ) {
                JsonManifestAddonsCard(
                    addons = jsonManifestAddons,
                    isAdding = isAddingManifest,
                    statusError = addManifestError,
                    onAddManifest = onAddJsonManifest,
                    onImportJsonRepositoryIndex = onImportJsonRepositoryIndex,
                    onToggleAddonEnabled = onToggleJsonManifestEnabled,
                    onRemoveAddon = onRemoveJsonManifest
                )
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Custom Torznab & RSS 2.0 Feeds",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            listOf(
                                "TORZNAB_RSS" to "Torznab XML",
                                "JSON_RSS_FEED" to "RSS 2.0"
                            ).forEach { (typeKey, typeLabel) ->
                                val selected = pluginType == typeKey
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { pluginType = typeKey }
                                ) {
                                    Text(
                                        text = typeLabel,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        OutlinedTextField(
                            value = pluginName,
                            onValueChange = { pluginName = it },
                            label = { Text("Feed Name") },
                            placeholder = { Text("e.g. My Anime Indexer") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discover_custom_plugin_name")
                        )
                        OutlinedTextField(
                            value = pluginUrl,
                            onValueChange = { pluginUrl = it },
                            label = { Text("XML / RSS URL") },
                            placeholder = {
                                Text(
                                    if (pluginType == "TORZNAB_RSS") "https://example.org/torznab/api?t=search&q={query}"
                                    else "https://example.org/feed/torrents.xml"
                                )
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("discover_custom_plugin_url")
                        )
                        Button(
                            onClick = {
                                if (pluginName.isNotBlank() && pluginUrl.isNotBlank()) {
                                    onAddCustomPlugin(pluginName, pluginUrl, pluginType)
                                    pluginName = ""
                                    pluginUrl = ""
                                }
                            },
                            shape = RoundedCornerShape(50),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 44.dp)
                                .testTag("discover_add_custom_plugin_btn")
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Custom Feed", fontWeight = FontWeight.Bold)
                        }
                        if (customPlugins.isNotEmpty()) {
                            HorizontalDivider()
                            customPlugins.forEach { plugin ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(plugin.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = plugin.endpointUrl,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    IconButton(onClick = { onRemoveCustomPlugin(plugin.id) }) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Remove custom source",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Collapsible Section 4: Open Catalog Providers, Cache & Sync
        item(key = "sources_providers_accordion") {
            DiscoverExpandableSourceSection(
                title = "Open Catalog Providers & Cache",
                subtitle = "${selectedProvider.displayName} • ${cacheStats.first} cached",
                expanded = expandCatalogProviders,
                onToggle = { expandCatalogProviders = !expandCatalogProviders },
                testTag = "sources_toggle_providers"
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(
                        onClick = onOpenArchiveExplorer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("open_archive_api_explorer_btn")
                    ) {
                        Icon(Icons.Default.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Internet Archive Explorer", fontWeight = FontWeight.Bold)
                    }

                    DiscoverProviderId.entries.forEach { prov ->
                        val status = serverStatuses.find { it.providerId == prov }
                        val isSelected = selectedProvider == prov
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectProvider(prov) }
                                .testTag("discover_server_option_${prov.name}")
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(prov.displayName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = if (status != null && status.resultCount > 0) {
                                            "${status.resultCount} items • ${status.latencyMs}ms"
                                        } else {
                                            prov.subtitle
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                RadioButton(selected = isSelected, onClick = { onSelectProvider(prov) })
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Offline Cache", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                Text(
                                    text = "${cacheStats.first} items (${cacheStats.second / 1024} KB) • ${if (tmdbActive) "TMDB Active" else "Jikan + TVMaze"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = {
                                    onClearOfflineCache { cacheStats = persistence.getOfflineCacheStats() }
                                },
                                shape = RoundedCornerShape(50)
                            ) {
                                Text("Clear", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }

                    SourceSyncHealthAndAttributionPanel(
                        recentRuns = recentSyncRuns,
                        isSyncingNow = isSyncingNow,
                        onTriggerManualSync = onTriggerManualSync
                    )
                }
            }
        }

        item(key = "sources_bottom_spacer") {
            Spacer(modifier = Modifier.height(96.dp))
        }
    }
}

@Composable
private fun DiscoverExpandableSourceSection(
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    testTag: String,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp)
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
                    .testTag(testTag),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = if (expanded) "Collapse $title" else "Expand $title",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
                    content = content
                )
            }
        }
    }
}

private fun DiscoverItem.toDomainMediaItem(): MediaItem {
    val mappedType = when (category) {
        DiscoverCategory.ANIME, DiscoverCategory.INDIE_ANIMATION -> MediaType.ANIME
        DiscoverCategory.WEB_SERIES -> MediaType.TV_SERIES
        else -> MediaType.MOVIE
    }
    return MediaItem(
        id = id,
        metadataId = archiveIdentifier,
        metadataProvider = metadataSource.name,
        title = title,
        normalizedTitle = TitleNormalizer.normalize(title),
        mediaType = mappedType,
        year = year,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        overview = synopsis,
        rating = rating
    )
}

@Composable
private fun DiscoverContinueWatchingSection(
    progressList: List<DiscoverWatchProgress>,
    onResume: (DiscoverWatchProgress) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
    ) {
        DiscoverCarouselSectionHeader(
            title = "Continue Watching",
            subtitle = "Resume right where you left off"
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            itemsIndexed(
                items = progressList.distinctBy { it.canonicalKey },
                key = { idx, entry -> "cw_${idx}_${entry.canonicalKey}" }
            ) { _, entry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .width(240.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onResume(entry) }
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(115.dp)
                        ) {
                            DiscoverAsyncImage(
                                imageUrl = entry.posterUrl,
                                title = entry.title,
                                categoryLabel = entry.categoryName,
                                showLoader = false,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.35f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Resume",
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier
                                            .padding(10.dp)
                                            .size(22.dp)
                                    )
                                }
                            }
                        }
                        LinearProgressIndicator(
                            progress = { entry.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text(
                                text = entry.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = entry.lastEpisodeTitle ?: "Tap to resume stream",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiscoverCarouselSectionHeader(
    title: String,
    subtitle: String,
    onSeeAll: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onBackground
            )
            if (subtitle.isNotBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (onSeeAll != null) {
            Text(
                text = "See all",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onSeeAll)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
private fun DiscoverHorizontalCarousel(
    title: String,
    subtitle: String,
    items: List<DiscoverItem>,
    watchlistKeys: Set<String>,
    onSeeAll: () -> Unit,
    onOpenDetail: (DiscoverItem) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit
) {
    val safeItems = remember(items) { items.distinctBy { it.id } }
    Column(modifier = Modifier.fillMaxWidth()) {
        DiscoverCarouselSectionHeader(
            title = title,
            subtitle = subtitle,
            onSeeAll = onSeeAll
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(safeItems, key = { idx, item -> "car_${title}_${idx}_${item.id}" }) { _, item ->
                DiscoverRankedPosterCard(
                    item = item,
                    isInWatchlist = watchlistKeys.contains(item.canonicalKey),
                    onClick = { onOpenDetail(item) },
                    onQuickPlay = { onQuickPlay(item) },
                    onToggleWatchlist = { onToggleWatchlist(item) }
                )
            }
        }
    }
}

@Composable
private fun DiscoverFullSkeletonPlaceholder(
    columns: Int = 2,
    includeHero: Boolean = true
) {
    val safeCols = columns.coerceIn(2, 4)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp)
            .testTag("discover_shimmer_skeleton_placeholder"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (includeHero) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
                    .clip(RoundedCornerShape(24.dp))
            ) {
                DiscoverShimmerSkeleton(modifier = Modifier.fillMaxSize())
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DiscoverShimmerSkeleton(
                        modifier = Modifier
                            .width(72.dp)
                            .height(20.dp)
                            .clip(RoundedCornerShape(50))
                    )
                    DiscoverShimmerSkeleton(
                        modifier = Modifier
                            .fillMaxWidth(0.65f)
                            .height(22.dp)
                            .clip(RoundedCornerShape(8.dp))
                    )
                    DiscoverShimmerSkeleton(
                        modifier = Modifier
                            .width(126.dp)
                            .height(34.dp)
                            .clip(RoundedCornerShape(50))
                    )
                }
            }
        }

        // Section title shimmer bar
        DiscoverShimmerSkeleton(
            modifier = Modifier
                .width(148.dp)
                .height(16.dp)
                .clip(RoundedCornerShape(8.dp))
        )

        // Two rows of adaptive poster shimmer cards
        repeat(2) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                repeat(safeCols) {
                    DiscoverPosterShimmerCard(
                        modifier = Modifier.weight(1f),
                        posterHeight = 186.dp
                    )
                }
            }
        }
    }
}
