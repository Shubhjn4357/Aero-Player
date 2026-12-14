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
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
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
import com.emptysol.aeroplayer.resolver.seanime.*
import com.emptysol.aeroplayer.ui.components.*
import com.emptysol.aeroplayer.ui.components.seanime.*
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.supervisorScope

@OptIn(ExperimentalMaterial3Api::class)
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
    onDownloadTorrent: (title: String, torrentOrMagnetUrl: String) -> Unit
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

    var activeTab by remember { mutableStateOf(DiscoverAppTab.HOME) }
    var selectedCategory by remember { mutableStateOf(DiscoverCategory.ALL) }
    var selectedProvider by remember { mutableStateOf(DiscoverProviderId.ALL_COMBINED) }
    var searchQuery by remember { mutableStateOf("") }
    var activeSearchQuery by remember { mutableStateOf("") }
    var isSearchExpanded by remember { mutableStateOf(false) }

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

    var loadedItems by remember { mutableStateOf<List<DiscoverItem>>(emptyList()) }
    var serverStatuses by remember { mutableStateOf<List<DiscoverServerStatus>>(emptyList()) }
    var tmdbActive by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(true) }
    var isLoadingMore by remember { mutableStateOf(false) }
    var currentPage by remember { mutableIntStateOf(1) }
    var hasMorePages by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    var selectedItemForSheet by remember { mutableStateOf<DiscoverItem?>(null) }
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
    val seanimeState = rememberSeanimeDiscoverStateHolder(scope, context)
    val seanimeLiveState by seanimeState.webSocketClient.liveState.collectAsStateWithLifecycle()
    var showCommandPalette by remember { mutableStateOf(false) }
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    var activeOfflineSheetMode by remember { mutableStateOf<DiscoverDrawerSheetMode?>(null) }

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
        seanimeState.syncServerConnection(connectedServers)
    }

    DisposableEffect(Unit) {
        onDispose {
            seanimeState.webSocketClient.disconnect()
        }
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

    // Stagger AniList + TVMaze weekly airing schedule slightly after initial frame & primary feed
    LaunchedEffect(Unit) {
        delay(350L)
        refreshWeeklySchedule(force = false)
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
            seanimeState.clearDetailTools()
        } else {
            activeMediaGraph = null
            isLoadingMediaGraph = true
            selectedSubDubForDetail = null
            detailJfSegments = emptyList()
            detailJfPlaybackInfo = null
            isDetailJfPlayed = false
            seanimeState.clearDetailTools()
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

    val safFolderScanLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    treeUri,
                    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            val matchPool = (loadedItems + jfLibraryHomeItems).distinctBy { it.title }.map {
                SeanimeMatchCandidate(
                    id = it.id,
                    title = it.title,
                    year = it.year
                )
            }
            seanimeState.scanSafFolder(treeUri, matchPool)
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

    // Dynamic debounced search: updates results smoothly as user types
    LaunchedEffect(searchQuery) {
        val trimmed = searchQuery.trim()
        if (trimmed == activeSearchQuery) return@LaunchedEffect
        if (trimmed.isEmpty()) {
            activeSearchQuery = ""
        } else {
            delay(320L)
            activeSearchQuery = trimmed
        }
    }

    // Fetch live open-source anime, web-series & movie news/events slightly staggered to avoid startup network bursts
    LaunchedEffect(selectedNewsSubCategory) {
        delay(500L)
        val fetchedNews = repository.loadNewsAndEvents(category = selectedNewsSubCategory)
        if (fetchedNews.isNotEmpty()) {
            newsArticles = fetchedNews
        }
    }

    // Initial & filter-triggered load (Page 1)
    LaunchedEffect(selectedCategory, selectedProvider, activeSearchQuery, selectedGenre, customPlugins) {
        isLoading = true
        errorMessage = null
        currentPage = 1
        hasMorePages = true
        val activeGenre = selectedGenre
        if (activeGenre != null && activeSearchQuery.isBlank()) {
            val genreItems = repository.loadItemsByGenre(selectedCategory, activeGenre, page = 1)
            loadedItems = genreItems
            hasMorePages = genreItems.isNotEmpty()
            errorMessage = if (genreItems.isEmpty()) "No titles found for ${activeGenre.name}." else null
            isLoading = false
        } else {
            val res = repository.loadFeed(
                category = selectedCategory,
                provider = selectedProvider,
                searchQuery = activeSearchQuery,
                page = 1,
                customPlugins = customPlugins
            )
            loadedItems = res.items
            serverStatuses = res.serverStatuses
            tmdbActive = res.tmdbActive
            errorMessage = res.errorMessage
            hasMorePages = res.items.isNotEmpty()
            isLoading = false

            // Proactively prefetch adjacent categories only after UI settles and Battery Saver is off
            if (activeSearchQuery.isBlank() &&
                res.items.isNotEmpty() &&
                !com.emptysol.aeroplayer.core.BatterySaverPolicy.isEnabledFlow.value
            ) {
                delay(2000L)
                val nextCats = DiscoverCategory.entries.filter { it != selectedCategory }.take(2)
                repository.prefetchCategories(nextCats, selectedProvider)
                res.items.firstOrNull()?.let { repository.prefetchItemDetails(it) }
            }
        }
    }

    // Load-on-demand pagination function
    fun loadNextPage() {
        if (isLoading || isLoadingMore || !hasMorePages) return
        val nextPage = currentPage + 1
        isLoadingMore = true
        scope.launch {
            val activeGenre = selectedGenre
            if (activeGenre != null && activeSearchQuery.isBlank()) {
                val moreGenre = repository.loadItemsByGenre(selectedCategory, activeGenre, page = nextPage)
                if (moreGenre.isEmpty()) {
                    hasMorePages = false
                } else {
                    val combined = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(loadedItems + moreGenre)
                    if (combined.size <= loadedItems.size && nextPage >= 3) hasMorePages = false
                    loadedItems = combined
                    currentPage = nextPage
                }
            } else {
                val res = repository.loadFeed(
                    category = selectedCategory,
                    provider = selectedProvider,
                    searchQuery = activeSearchQuery,
                    page = nextPage,
                    customPlugins = customPlugins
                )
                if (res.items.isEmpty()) {
                    hasMorePages = false
                } else {
                    val combined = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(loadedItems + res.items)
                    if (combined.size <= loadedItems.size && nextPage >= 3) {
                        hasMorePages = false
                    }
                    loadedItems = combined
                    currentPage = nextPage
                }
            }
            isLoadingMore = false
        }
    }

    fun openDetailSheet(item: DiscoverItem) {
        selectedItemForSheet = item
        isFetchingDetail = true
        seanimeState.clearDetailTools()
        if (item.isAnime) {
            val malId = Regex("jikan_(\\d+)").find(item.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
            if (malId != null && malId > 0) {
                seanimeState.loadJikanFillerForMalId(malId)
            }
        }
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
            val epMatch = Regex("(?:Ep|E)\\s*(\\d+)", RegexOption.IGNORE_CASE).find(title)
                ?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 1
            val explicitMediaId = SelfHostedServerClient.extractSeanimeIds(item.id)?.second
                ?: item.id.filter { it.isDigit() }.toIntOrNull()
                ?: item.title.hashCode()
            seanimeState.offlineRepo?.recordContinuity(
                mediaId = explicitMediaId,
                title = item.title,
                episodeNumber = epMatch,
                currentTimeSec = 18.0,
                durationSec = 100.0,
                streamOrPath = streamUrl,
                posterUrl = item.posterUrl,
                kind = if (streamUrl.startsWith("content:", true)) {
                    SeanimeContinuityKind.DIRECTSTREAM
                } else {
                    SeanimeContinuityKind.ONLINESTREAM
                }
            )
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

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            AeroDiscoverMinimalDrawer(
                activeTab = activeTab,
                selectedProvider = selectedProvider,
                aniListUsername = seanimeState.aniListUsername,
                localLibraryCount = seanimeState.localLibraryItems.size,
                continuityCount = seanimeState.continuityItems.size,
                playlistCount = seanimeState.playlists.size,
                autoRuleCount = seanimeState.offlineAutoRules.size,
                onSelectTab = { tab ->
                    activeTab = tab
                    scope.launch { drawerState.close() }
                },
                onSelectIndexer = { prov ->
                    selectedProvider = prov
                },
                onOpenOfflineSheet = { mode ->
                    activeOfflineSheetMode = mode
                    scope.launch { drawerState.close() }
                },
                onOpenMangaReader = {
                    scope.launch { drawerState.close() }
                    refreshServerMangaLibrary()
                    showMangaReaderDialog = true
                },
                onOpenCommandPalette = {
                    scope.launch { drawerState.close() }
                    showCommandPalette = true
                },
                onOpenTorrents = {
                    scope.launch { drawerState.close() }
                    onOpenTorrents()
                },
                onSwitchToPlayer = {
                    scope.launch { drawerState.close() }
                    onSwitchToLibrary()
                }
            )
        }
    ) {
        Scaffold(
            modifier = Modifier
                .fillMaxSize()
                .testTag("discover_screen_root"),
            containerColor = MaterialTheme.colorScheme.background,
            bottomBar = {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    DiscoverFloatingBottomDock(
                        selectedTab = activeTab,
                        watchlistCount = watchlistItems.size,
                        onSelectTab = { tab -> activeTab = tab }
                    )
                }
            }
        ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding())
        ) {
            when (activeTab) {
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
                        seanimeContinuityItems = seanimeState.continuityItems,
                        seanimeUpcomingEpisodes = seanimeState.upcomingEpisodes,
                        seanimeMissedSequels = seanimeState.missedSequels,
                        onResumeSeanimeContinuity = { cont, matched ->
                            val srv = seanimeState.activeSeanimeServer(connectedServers)
                            if (matched != null) {
                                openDetailSheet(matched)
                            } else if (srv != null && cont.filepath.isNotBlank()) {
                                val enc = java.net.URLEncoder.encode(cont.filepath, "UTF-8")
                                val streamUrl = "${srv.baseUrl.trimEnd('/')}/api/v1/mediastream/direct?path=$enc"
                                StreamHeaderRegistry.registerHeaders(streamUrl, SelfHostedServerClient.buildSeanimeHeaders(srv))
                                onPlayStream("Episode ${cont.episodeNumber}", streamUrl, null)
                            }
                        },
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
                            activeTab = DiscoverAppTab.EXPLORE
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
                            activeTab = DiscoverAppTab.EXPLORE
                        },
                        onOpenFullSchedule = { activeTab = DiscoverAppTab.SCHEDULE },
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
                        onOpenMenuDrawer = { scope.launch { drawerState.open() } },
                        onOpenCommandPalette = { showCommandPalette = true },
                        onOpenMangaReader = {
                            refreshServerMangaLibrary()
                            showMangaReaderDialog = true
                        },
                        onOpenSourcesTab = { activeTab = DiscoverAppTab.SOURCES },
                        onOpenExploreCategory = { cat ->
                            selectedCategory = cat
                            activeTab = DiscoverAppTab.EXPLORE
                        },
                        onOpenDetail = { openDetailSheet(it) },
                        onQuickPlay = { item ->
                            val stream = item.bestStreamUrl
                            val torrent = item.bestTorrentOrMagnet
                            when {
                                !stream.isNullOrBlank() -> playItemWithTracking(item, item.title, stream, item.subtitleTracks.firstOrNull()?.url)
                                !torrent.isNullOrBlank() -> onStreamTorrentSequential(item.title, torrent)
                                else -> openDetailSheet(item)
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
                                openDetailSheet(matchedItem)
                            } else {
                                searchQuery = slot.title
                                activeSearchQuery = slot.title
                                activeTab = DiscoverAppTab.EXPLORE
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
                        onLoadMore = { loadNextPage() }
                    )
                }

                DiscoverAppTab.WATCHLIST -> {
                    DiscoverWatchlistTabContent(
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
                        onDeleteSeanimeAutoRule = { rule ->
                            val srv = seanimeState.activeSeanimeServer(connectedServers)
                            if (srv != null) {
                                scope.launch {
                                    seanimeState.streamingService.deleteAutoDownloaderRule(srv, rule.id)
                                        .onSuccess { refreshSeanimeWorkspace() }
                                        .onFailure { err -> Toast.makeText(context, err.message ?: "Could not remove rule", Toast.LENGTH_SHORT).show() }
                                }
                            }
                        },
                        onSeanimeTorrentAction = { torrent, action ->
                            val srv = seanimeState.activeSeanimeServer(connectedServers)
                            if (srv != null) {
                                scope.launch {
                                    seanimeState.streamingService.performTorrentClientAction(srv, torrent.hash, action)
                                        .onSuccess { refreshSeanimeWorkspace() }
                                        .onFailure { err -> Toast.makeText(context, err.message ?: "Action failed", Toast.LENGTH_SHORT).show() }
                                }
                            }
                        },
                        seanimeState = seanimeState,
                        seanimeLiveState = seanimeLiveState,
                        onPlaySeanimeLibraryFile = { title, filePath ->
                            val srv = seanimeState.activeSeanimeServer(connectedServers)
                            if (srv != null) {
                                val enc = java.net.URLEncoder.encode(filePath, "UTF-8")
                                val streamUrl = "${srv.baseUrl.trimEnd('/')}/api/v1/mediastream/direct?path=$enc"
                                StreamHeaderRegistry.registerHeaders(streamUrl, SelfHostedServerClient.buildSeanimeHeaders(srv))
                                onPlayStream(title, streamUrl, null)
                            }
                        },
                        onPlaySeanimePlaylist = { playlist ->
                            val srv = seanimeState.activeSeanimeServer(connectedServers)
                            val queue = playlist.episodes.mapNotNull { ep ->
                                if (srv != null && ep.filePath.isNotBlank()) {
                                    val enc = java.net.URLEncoder.encode(ep.filePath, "UTF-8")
                                    val url = "${srv.baseUrl.trimEnd('/')}/api/v1/mediastream/direct?path=$enc"
                                    StreamHeaderRegistry.registerHeaders(url, SelfHostedServerClient.buildSeanimeHeaders(srv))
                                    "${ep.mediaTitle} - ${ep.displayTitle}" to url
                                } else null
                            }
                            if (queue.isNotEmpty()) {
                                onPlayStreamQueue(0, queue)
                            } else {
                                Toast.makeText(context, "Playlist has no directly playable episodes yet", Toast.LENGTH_SHORT).show()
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
                        onOpenMenuDrawer = { scope.launch { drawerState.open() } },
                        onOpenOfflineSheet = { activeOfflineSheetMode = it },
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
                            activeTab = DiscoverAppTab.HOME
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

    // Detail Bottom Sheet (Refs 5 & 6 + Unified OpenScreen Tracking & Sub/Dub)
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
        DiscoverDetailBottomSheet(
            item = detailItem,
            isEnriching = isFetchingDetail,
            isInWatchlist = isSaved,
            existingReview = existingRev,
            onDismiss = { selectedItemForSheet = null },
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
                selectedItemForSheet = null
                playItemWithTracking(detailItem, title, url, subUrl)
            },
            onStreamEpisodeQueue = { _, selectedEp, seasonEpisodes ->
                selectedItemForSheet = null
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
                searchQuery = relatedTitle
                activeSearchQuery = relatedTitle
                activeTab = DiscoverAppTab.EXPLORE
            },
            mediaGraph = activeMediaGraph,
            isLoadingMediaGraph = isLoadingMediaGraph,
            resolvedStreams = resolvedDetailStreams,
            isResolvingStreams = isResolvingDetailStreams,
            onRefreshResolvedStreams = { resolveStreamsForDetail(detailItem) },
            onPlayResolvedStream = { resolved ->
                selectedItemForSheet = null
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
                        selectedItemForSheet = null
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
                searchQuery = tag
                activeSearchQuery = tag
                activeTab = DiscoverAppTab.EXPLORE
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
                                Toast.makeText(context, "Saved ${status.label} (Ep $nextEp)", Toast.LENGTH_SHORT).show()
                                refreshConnectedServersHomeFeed()
                            }
                            .onFailure { err ->
                                Toast.makeText(context, err.message ?: "Progress sync failed", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            },
            seanimeOnlineProviders = seanimeState.detailOnlineProviders,
            seanimeOnlineEpisodes = seanimeState.detailOnlineEpisodes,
            seanimeTorrentResults = seanimeState.detailTorrentResults,
            seanimeFillerEpisodes = seanimeState.detailFillerEpisodes,
            isLoadingSeanimeDetailTools = seanimeState.isLoadingDetailTools,
            onLoadSeanimeOnlineEpisodes = { providerId, dubbed ->
                val srv = seanimeState.activeSeanimeServer(connectedServers)
                val explicitId = SelfHostedServerClient.extractSeanimeIds(detailItem.id)?.second
                    ?: Regex("anilist[_:](\\d+)").find(detailItem.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (srv != null && explicitId != null) {
                    seanimeState.loadOnlineEpisodes(srv, explicitId, providerId, dubbed)
                } else {
                    Toast.makeText(context, "Connect your anime server in Sources first", Toast.LENGTH_SHORT).show()
                }
            },
            onPlaySeanimeOnlineEpisode = { providerId, epNum, dubbed ->
                val srv = seanimeState.activeSeanimeServer(connectedServers)
                val explicitId = SelfHostedServerClient.extractSeanimeIds(detailItem.id)?.second
                    ?: Regex("anilist[_:](\\d+)").find(detailItem.id)?.groupValues?.getOrNull(1)?.toIntOrNull()
                if (srv != null && explicitId != null) {
                    scope.launch {
                        val activeProv = providerId.ifBlank { seanimeState.detailOnlineProviders.firstOrNull()?.id.orEmpty() }
                        seanimeState.streamingService.fetchOnlineStreamSources(srv, explicitId, epNum, activeProv, dubbed)
                            .onSuccess { sources ->
                                val first = sources.firstOrNull()
                                if (first != null) {
                                    if (first.headers.isNotEmpty()) {
                                        StreamHeaderRegistry.registerHeaders(first.url, first.headers)
                                    }
                                    selectedItemForSheet = null
                                    playItemWithTracking(
                                        item = detailItem,
                                        title = "${detailItem.title} • Ep $epNum",
                                        streamUrl = first.url,
                                        subtitleUrl = first.subtitles.firstOrNull()?.url,
                                        allowSelfHostedLan = true
                                    )
                                } else {
                                    Toast.makeText(context, "No online stream mirror available for Ep $epNum", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .onFailure { err ->
                                Toast.makeText(context, err.message ?: "Failed to load online stream", Toast.LENGTH_SHORT).show()
                            }
                    }
                }
            },
            onSearchSeanimeTorrents = { query, epNum ->
                val srv = seanimeState.activeSeanimeServer(connectedServers)
                if (srv != null) {
                    seanimeState.searchAndRankTorrents(srv, query, epNum)
                } else {
                    seanimeState.searchStandaloneMergedTorrents(
                        query = query,
                        category = detailItem.category,
                        customPlugins = customPlugins
                    )
                }
            },
            onStreamSeanimeTorrent = { cand ->
                val target = cand.magnetLink.ifBlank { cand.downloadUrl }
                if (target.isNotBlank()) {
                    selectedItemForSheet = null
                    onStreamTorrentSequential(cand.name, target)
                } else {
                    Toast.makeText(context, "Release has no magnet or download link", Toast.LENGTH_SHORT).show()
                }
            },
            onSmartPlayBestRelease = { query, _ ->
                seanimeState.playStandaloneBestRelease(
                    title = detailItem.title,
                    query = query,
                    category = detailItem.category,
                    customPlugins = customPlugins,
                    debridAccounts = debridAccounts,
                    cachedCloudTorrents = debridCloudTorrents,
                    onDirectDebridStream = { title, url ->
                        selectedItemForSheet = null
                        playItemWithTracking(detailItem, title, url, null)
                    },
                    onLocalTorrentStream = { title, magnetOrTorrent ->
                        selectedItemForSheet = null
                        onStreamTorrentSequential(title, magnetOrTorrent)
                    }
                )
            }
        )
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

    // Advanced Filter & Search History Modal Sheet
    if (showFilterSheet) {
        DiscoverFilterSortBottomSheet(
            currentFilter = advancedFilter,
            searchHistory = searchHistory,
            onApplyFilter = { advancedFilter = it },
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

    if (showCommandPalette) {
        AeroCommandPaletteSheet(
            catalogItems = loadedItems,
            serverLibraryItems = jfLibraryHomeItems,
            onDismiss = { showCommandPalette = false },
            onExecuteCommand = { action ->
                when (action) {
                    AeroQuickCommandAction.HOME -> activeTab = DiscoverAppTab.HOME
                    AeroQuickCommandAction.EXPLORE -> activeTab = DiscoverAppTab.EXPLORE
                    AeroQuickCommandAction.SCHEDULE -> activeTab = DiscoverAppTab.SCHEDULE
                    AeroQuickCommandAction.WATCHLIST -> activeTab = DiscoverAppTab.WATCHLIST
                    AeroQuickCommandAction.SOURCES -> activeTab = DiscoverAppTab.SOURCES
                    AeroQuickCommandAction.PLAYLISTS -> activeTab = DiscoverAppTab.SOURCES
                    AeroQuickCommandAction.MANGA -> {
                        refreshServerMangaLibrary()
                        showMangaReaderDialog = true
                    }
                    AeroQuickCommandAction.TORRENTS -> onOpenTorrents()
                    AeroQuickCommandAction.LIBRARY -> onSwitchToLibrary()
                }
            },
            onSearchCatalog = { q ->
                searchQuery = q
                activeSearchQuery = q
                activeTab = DiscoverAppTab.EXPLORE
            },
            onSelectItem = { openDetailSheet(it) },
            onStreamMagnet = { magnet -> onStreamTorrentSequential("Magnet Stream", magnet) }
        )
    }

    activeOfflineSheetMode?.let { sheetMode ->
        AeroOfflineWorkspaceSheet(
            mode = sheetMode,
            seanimeState = seanimeState,
            catalogItems = loadedItems + jfLibraryHomeItems,
            customPlugins = customPlugins,
            onDismiss = { activeOfflineSheetMode = null },
            onPickSafFolder = { safFolderScanLauncher.launch(null) },
            onPlayLocalFile = { title, uriStr ->
                activeOfflineSheetMode = null
                onPlayStream(title, uriStr, null)
            },
            onOpenMangaArchive = { uriStr ->
                activeOfflineSheetMode = null
                runCatching { android.net.Uri.parse(uriStr) }.getOrNull()?.let { uri ->
                    scope.launch {
                        LocalCbzReaderEngine.inspectLocalCbz(context, uri, uriStr.substringAfterLast('/'))
                            .onSuccess { (entry, parsedPages) ->
                                selectedMangaEntry = entry
                                mangaChapters = emptyList()
                                selectedMangaChapter = null
                                mangaPages = parsedPages
                                showMangaReaderDialog = true
                            }
                    }
                }
            },
            onPlayPlaylist = { pl ->
                val pairs = pl.episodes.mapNotNull { ep ->
                    ep.filePath.takeIf { it.isNotBlank() }?.let { ep.displayTitle to it }
                }
                if (pairs.isNotEmpty()) {
                    activeOfflineSheetMode = null
                    onPlayStreamQueue(0, pairs)
                } else {
                    Toast.makeText(context, "Playlist has no playable items yet", Toast.LENGTH_SHORT).show()
                }
            },
            onSearchTitle = { q ->
                activeOfflineSheetMode = null
                searchQuery = q
                activeSearchQuery = q
                activeTab = DiscoverAppTab.EXPLORE
            },
            onQueueTorrentDownload = { title, link ->
                onDownloadTorrent(title, link)
            }
        )
    }
}

/**
 * 1. HOME TAB (Tight, Gap-Free Layout Blending Ref 2, Ref 3, Ref 4 & Open-Source News/Events)
 */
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
    seanimeContinuityItems: List<SeanimeContinuityItem> = emptyList(),
    seanimeUpcomingEpisodes: List<SeanimeUpcomingEpisode> = emptyList(),
    seanimeMissedSequels: List<SeanimeMissedSequel> = emptyList(),
    onResumeSeanimeContinuity: (SeanimeContinuityItem, DiscoverItem?) -> Unit = { _, _ -> },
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
    onOpenMenuDrawer: () -> Unit = {},
    onOpenCommandPalette: () -> Unit = {},
    onOpenMangaReader: () -> Unit = {},
    onOpenSourcesTab: () -> Unit,
    onOpenExploreCategory: (DiscoverCategory) -> Unit,
    onOpenDetail: (DiscoverItem) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onResumeWatchProgress: (DiscoverWatchProgress) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit,
    onLoadMore: () -> Unit
) {
    val listState = rememberLazyListState()

    // Infinite scroll trigger when reaching within 2 items of the end
    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisibleIndex = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 3 && lastVisibleIndex >= totalItems - 2
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && !isLoading && !isLoadingMore && hasMorePages && selectedCategory != DiscoverCategory.NEWS_EVENTS) {
            onLoadMore()
        }
    }

    val heroItems = remember(allItems) {
        allItems.filter { it.backdropUrl != null || it.posterUrl != null }.take(6)
    }
    val topRankedHits = remember(allItems) {
        allItems.sortedByDescending { it.rating ?: 0f }.take(10)
    }
    val blenderItems = remember(allItems) {
        allItems.filter { it.category == DiscoverCategory.BLENDER_4K || it.providerId == DiscoverProviderId.BLENDER_OPEN }
    }
    val movieItems = remember(allItems) {
        allItems.filter { it.category == DiscoverCategory.MOVIES || it.category == DiscoverCategory.SCIFI_NOIR }
    }
    val seriesItems = remember(allItems) {
        allItems.filter { it.category == DiscoverCategory.WEB_SERIES }
    }
    val animeItems = remember(allItems) {
        allItems.filter { it.category == DiscoverCategory.ANIME || it.category == DiscoverCategory.INDIE_ANIMATION }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_feed_list"),
        contentPadding = PaddingValues(bottom = 86.dp)
    ) {
        // Clean, Uncongested Top Header & Dynamic Search Bar (Ref 3 + Ref 4)
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                                Color.Transparent
                            )
                        )
                    )
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Row 1: Minimal Menu Button + Clean Brand Title + Mode Switch Pill
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = onOpenMenuDrawer,
                        modifier = Modifier
                            .size(38.dp)
                            .testTag("discover_menu_drawer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Menu,
                            contentDescription = "Open Menu",
                            tint = MaterialTheme.colorScheme.onBackground
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Aero Discover",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 12.dp)
                    )

                    AeroModeSwitchPillBar(
                        isDiscoverModeActive = true,
                        onSelectPlayerMode = onSwitchToLibrary,
                        onSelectDiscoverMode = {},
                        modifier = Modifier.testTag("discover_switch_to_library")
                    )
                }

                // Row 2: Single Dynamic Inline Search Bar + 1 Clean Torrent Action Circle (Ref 3)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AeroDynamicSearchBar(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onSubmit = onSubmitSearch,
                        onClear = onClearSearch,
                        placeholder = "Movies, series, anime, news...",
                        inputTestTag = "discover_search_input",
                        modifier = Modifier.weight(1f)
                    )

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenCommandPalette)
                            .testTag("discover_open_command_palette")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Terminal,
                                contentDescription = "Quick Command",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenMangaReader)
                            .testTag("discover_open_manga_reader")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = "Manga Reader",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }

                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
                        modifier = Modifier
                            .size(42.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onOpenTorrents)
                            .testTag("discover_open_torrents")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Downloading,
                                contentDescription = "Downloads",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            }
        }

        // Category Filter Pills (Ref 3 & Ref 4: All | Movies | Web-Series | Anime | News | ...)
        item {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(DiscoverCategory.entries) { cat ->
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
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Dedicated Open-Source News & Airing Events Hub when "News" category pill is selected (Ref 4)
        if (selectedCategory == DiscoverCategory.NEWS_EVENTS) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Anime, Series & Movie News",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Latest airing updates, episode countdowns, and studio news",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(DiscoverNewsCategory.entries) { newsCat ->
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
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                }
            }

            items(newsArticles, key = { "news_full_${it.id}" }) { article ->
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
        } else if (isLoading && allItems.isEmpty()) {
            item {
                DiscoverFullSkeletonPlaceholder()
            }
        } else {
            // Single Cohesive Featured Hero Card with Overlapping Bottom "Watch Now" Pill CTA (Ref 4)
            val primaryHero = heroItems.firstOrNull()
            if (primaryHero != null && activeSearchQuery.isBlank()) {
                item {
                    AeroHeroWatchNowSpotlight(
                        title = primaryHero.title,
                        subtitle = listOfNotNull(
                            primaryHero.year?.toString(),
                            primaryHero.category.displayName,
                            primaryHero.durationLabel.takeIf { it.isNotBlank() }
                        ).joinToString(" • "),
                        posterOrBackdropUrl = primaryHero.posterUrl ?: primaryHero.backdropUrl,
                        ratingText = primaryHero.rating?.let { String.format(java.util.Locale.US, "%.1f", it) },
                        qualityBadge = primaryHero.bestSource?.qualityLabel,
                        isInWatchlist = watchlistKeys.contains(primaryHero.canonicalKey) || watchlistKeys.contains(primaryHero.id),
                        onWatchNow = { onQuickPlay(primaryHero) },
                        onOpenDetails = { onOpenDetail(primaryHero) },
                        onToggleWatchlist = { onToggleWatchlist(primaryHero) }
                    )
                }
            }

            // Clean, flat Provider Brand Strip (no misplaced mid-screen drawer handle)
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    Box(modifier = Modifier.padding(vertical = 8.dp)) {
                        DiscoverProviderBrandRow(
                            selectedProvider = selectedProvider,
                            onSelectProvider = onSelectProvider,
                            onOpenCustomSources = onOpenSourcesTab
                        )
                    }
                }
            }

            // Connected Media Server Discovery Section (integrated natively in Discover Home)
            if (connectedServers.any { it.enabled } && activeSearchQuery.isBlank() && selectedCategory == DiscoverCategory.ALL) {
                item {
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

            if (seanimeContinuityItems.isNotEmpty() && activeSearchQuery.isBlank()) {
                item {
                    AeroSeanimeContinuityStrip(
                        continuityItems = seanimeContinuityItems,
                        serverLibraryItems = jfLibraryHomeItems,
                        onResumeItem = onResumeSeanimeContinuity
                    )
                }
            }

            if (seanimeUpcomingEpisodes.isNotEmpty() && activeSearchQuery.isBlank()) {
                item {
                    AeroUpcomingEpisodesStrip(
                        upcomingEpisodes = seanimeUpcomingEpisodes,
                        onSelectTitle = onSelectMissingSeriesTitle
                    )
                }
            }

            if (seanimeMissedSequels.isNotEmpty() && activeSearchQuery.isBlank()) {
                item {
                    AeroMissedSequelsStrip(
                        sequels = seanimeMissedSequels,
                        onSelectTitle = onSelectMissingSeriesTitle
                    )
                }
            }

            // Continue Watching Carousel (Ref 5)
            if (watchProgressList.isNotEmpty() && activeSearchQuery.isBlank()) {
                item {
                    DiscoverContinueWatchingSection(
                        progressList = watchProgressList,
                        onResume = onResumeWatchProgress
                    )
                }
            }

            // Live Airing Schedule & Episode Countdowns Spotlight Strip (Phase 1)
            if (airingSlots.isNotEmpty() && activeSearchQuery.isBlank()) {
                item {
                    DiscoverAiringTodayStrip(
                        slots = airingSlots,
                        trackedKeys = trackedAiringKeys,
                        onToggleTrack = onToggleTrackAiringSlot,
                        onSearchSlotTitle = onSearchAiringTitle,
                        onOpenFullSchedule = onOpenFullSchedule
                    )
                }
            }

            // Live Open-Source Anime, Series & Movie News Spotlight Strip
            if (newsArticles.isNotEmpty() && activeSearchQuery.isBlank() && selectedCategory == DiscoverCategory.ALL) {
                item {
                    DiscoverNewsHorizontalStrip(
                        articles = newsArticles,
                        onSelectArticle = onSelectNewsArticle,
                        onSeeAllNews = { onSelectCategory(DiscoverCategory.NEWS_EVENTS) }
                    )
                }
            }

            // Top 10 Ranked Hits Carousel (Ref 5 "Animax" + Ref 2)
            if (topRankedHits.isNotEmpty() && activeSearchQuery.isBlank() && selectedCategory == DiscoverCategory.ALL) {
                item {
                    DiscoverCarouselSectionHeader(
                        title = "Top 10 Ranked Hits",
                        subtitle = "Highest rated across merged open catalogs",
                        onSeeAll = { onOpenExploreCategory(DiscoverCategory.ALL) }
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(topRankedHits, key = { _, it -> "rank_${it.canonicalKey}" }) { index, item ->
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

            // Categorized Carousels when viewing ALL without search query
            if (selectedCategory == DiscoverCategory.ALL && activeSearchQuery.isBlank()) {
                if (blenderItems.isNotEmpty()) {
                    item {
                        DiscoverHorizontalCarousel(
                            title = "Blender Studio 4K Open Movies",
                            subtitle = "High-bitrate 4K open animation with multi-language subtitles",
                            items = blenderItems,
                            watchlistKeys = watchlistKeys,
                            onSeeAll = { onOpenExploreCategory(DiscoverCategory.BLENDER_4K) },
                            onOpenDetail = onOpenDetail,
                            onQuickPlay = onQuickPlay,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    }
                }

                if (movieItems.isNotEmpty()) {
                    item {
                        DiscoverHorizontalCarousel(
                            title = "Movies & Open Cinema",
                            subtitle = "Trending & classic features with verified metadata & mirrors",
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
                    item {
                        DiscoverHorizontalCarousel(
                            title = "Web-Series & TV Shows",
                            subtitle = "Season & episode tracking via TVMaze / TMDB + server resolvers",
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
                    item {
                        DiscoverHorizontalCarousel(
                            title = "Top Airing & Popular Anime",
                            subtitle = "Live Jikan v4 catalog, AniList Sub/Dub status & open animation",
                            items = animeItems,
                            watchlistKeys = watchlistKeys,
                            onSeeAll = { onOpenExploreCategory(DiscoverCategory.ANIME) },
                            onOpenDetail = onOpenDetail,
                            onQuickPlay = onQuickPlay,
                            onToggleWatchlist = onToggleWatchlist
                        )
                    }
                }
            } else {
                // Filtered or Search Result 2-Column Grid inside Home
                item {
                    DiscoverCarouselSectionHeader(
                        title = if (activeSearchQuery.isNotBlank()) "Search Results for \"$activeSearchQuery\"" else selectedCategory.displayName,
                        subtitle = "${allItems.size} deduplicated titles ready to stream"
                    )
                }

                val chunked = allItems.chunked(2)
                items(chunked) { rowPair ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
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
                        if (rowPair.size == 1) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }

            // Dynamic Load-On-Demand Pagination Footer with Skeleton & Progress Loader
            item {
                DiscoverPaginationFooterLoader(
                    isLoadingMore = isLoadingMore,
                    hasMorePages = hasMorePages,
                    currentPage = currentPage,
                    onLoadMoreClick = onLoadMore
                )
            }
        }
    }
}

/**
 * 2. EXPLORE TAB (Infinite-Scroll Grid + Sort & Category Filters)
 */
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
    onLoadMore: () -> Unit
) {
    val sortMode = advancedFilter.sortMode
    val listState = rememberLazyListState()

    val shouldLoadMore by remember {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val totalItems = layoutInfo.totalItemsCount
            val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            totalItems > 3 && lastVisible >= totalItems - 2
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && !isLoading && !isLoadingMore && hasMorePages) {
            onLoadMore()
        }
    }

    val sortedItems = remember(allItems, advancedFilter) {
        val filtered = allItems.filter { item ->
            val maxRes = item.sources.maxOfOrNull { it.resolutionRank } ?: 0
            val passesRes = advancedFilter.minResolutionRank <= 0 || maxRes >= advancedFilter.minResolutionRank
            val passesDirect = !advancedFilter.directStreamOnly || !item.bestStreamUrl.isNullOrBlank()
            passesRes && passesDirect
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

    val hasActiveFilter = advancedFilter.minResolutionRank > 0 || advancedFilter.directStreamOnly

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_explore_list"),
        contentPadding = PaddingValues(bottom = 86.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(top = 10.dp, bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Explore",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    FilledTonalButton(
                        onClick = onOpenFilterSheet,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(36.dp)
                            .testTag("discover_open_filter_sheet")
                    ) {
                        Icon(Icons.Default.Tune, contentDescription = "Filters and Sort", modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (hasActiveFilter) "Filters • On" else "Filters",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                AeroDynamicSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onSubmit = onSubmitSearch,
                    onClear = onClearSearch,
                    placeholder = "Search title, director, anime, studio...",
                    inputTestTag = "discover_explore_search_input",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Clean borderless category pills
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(DiscoverCategory.entries) { cat ->
                    val isSelected = selectedCategory == cat
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onSelectCategory(cat) }
                    ) {
                        Text(
                            text = cat.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        // Integrated Genre Chips (Jikan Anime, TMDB/TVMaze Movies & Web-Series)
        if (availableGenres.isNotEmpty() && activeSearchQuery.isBlank()) {
            item {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedGenre == null,
                            onClick = { onSelectGenre(null) },
                            label = { Text("All Genres", fontSize = 11.sp) }
                        )
                    }
                    items(availableGenres, key = { "${it.id}_${it.name}" }) { genre ->
                        FilterChip(
                            selected = selectedGenre?.id == genre.id && selectedGenre.name == genre.name,
                            onClick = {
                                onSelectGenre(
                                    if (selectedGenre?.id == genre.id && selectedGenre.name == genre.name) null else genre
                                )
                            },
                            label = { Text(genre.name, fontSize = 11.sp) },
                            modifier = Modifier.testTag("discover_explore_genre_${genre.id}")
                        )
                    }
                }
            }
        }

        // Sort pills
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Sort:",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                listOf(
                    "TOP_RATED" to "Top Rated",
                    "QUALITY" to "Best Quality",
                    "NEWEST" to "Newest Year",
                    "SOURCES" to "Most Mirrors"
                ).forEach { (key, label) ->
                    val active = sortMode == key
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { onUpdateSortMode(key) }
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }

        if (isLoading && sortedItems.isEmpty()) {
            item {
                DiscoverFullSkeletonPlaceholder()
            }
        } else {
            val rows = sortedItems.chunked(2)
            items(rows) { pair ->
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

            item {
                DiscoverPaginationFooterLoader(
                    isLoadingMore = isLoadingMore,
                    hasMorePages = hasMorePages,
                    currentPage = 1,
                    onLoadMoreClick = onLoadMore
                )
            }
        }
    }
}

/**
 * 3. WATCHLIST & CONTINUE WATCHING TAB (Ref 4 "Favorite" + Ref 6 "Flick" Reviews + Backup/Restore)
 */
@Composable
private fun DiscoverWatchlistTabContent(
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
    var filterMode by remember { mutableStateOf("ALL") }
    var osStatusFilter by remember { mutableStateOf<OpenScreenWatchStatus?>(null) }
    var osTypeFilter by remember { mutableStateOf<OpenScreenMediaType?>(null) }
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_watchlist_tab_content"),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "My Watchlist & Progress",
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "${watchlistItems.size} saved titles • ${osWatchlist.size} tracked • ${watchProgressList.size} in progress",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        OutlinedButton(
                            onClick = onExportBackup,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Upload, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Export", style = MaterialTheme.typography.labelSmall)
                        }
                        OutlinedButton(
                            onClick = { showImportDialog = true },
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Import", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Ref 4 Filter pills: All Saved | Top Rated by You | Reviewed with Moods
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        "ALL" to "All Saved",
                        "TOP_RATED" to "Top Rated by You",
                        "REVIEWED" to "Mood Reviewed (${userReviews.size})"
                    ).forEach { (key, label) ->
                        val active = filterMode == key
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { filterMode = key }
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                }
            }
        }

        // Integrated 5-Status Episode Progress Tracker Deck (Watching / Plan to Watch / Completed / On Hold / Dropped)
        if (osWatchlist.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Status & Episode Progress Tracker",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = osTypeFilter == null,
                                onClick = { osTypeFilter = null },
                                label = { Text("All Types", fontSize = 11.sp) }
                            )
                        }
                        items(OpenScreenMediaType.entries) { mType ->
                            FilterChip(
                                selected = osTypeFilter == mType,
                                onClick = { osTypeFilter = if (osTypeFilter == mType) null else mType },
                                label = { Text(mType.displayName, fontSize = 11.sp) }
                            )
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = osStatusFilter == null,
                                onClick = { osStatusFilter = null },
                                label = { Text("All (${osWatchlist.size})", fontSize = 11.sp) }
                            )
                        }
                        items(OpenScreenWatchStatus.entries) { st ->
                            val count = osWatchlist.count { it.status == st && (osTypeFilter == null || it.mediaType == osTypeFilter) }
                            FilterChip(
                                selected = osStatusFilter == st,
                                onClick = { osStatusFilter = if (osStatusFilter == st) null else st },
                                label = { Text("${st.shortLabel} ($count)", fontSize = 11.sp) }
                            )
                        }
                    }
                }
            }

            items(filteredOsTracker, key = { "os_wl_${it.mediaType.key}_${it.id}" }) { osEntry ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onOpenOsWatchItemDetail(osEntry) }
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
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
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("-1", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    text = if (osEntry.totalEps != null) "${osEntry.progressEp}/${osEntry.totalEps} Ep" else "${osEntry.progressEp} Ep",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 4.dp)
                                )
                                FilledTonalButton(
                                    onClick = { onUpdateOsWatchProgress(osEntry, osEntry.progressEp + 1) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                    modifier = Modifier.height(30.dp)
                                ) {
                                    Text("+1 Ep", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                }
                                IconButton(
                                    onClick = { onRemoveOsWatchItem(osEntry) },
                                    modifier = Modifier.size(30.dp)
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

        // AniFin Anime-to-Jellyfin Naming & Organization Queue
        item {
            Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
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

        // Phase 4: Personal Watch Analytics Dashboard, Genre Radar, Milestones & Smart Offline Queue
        item {
            WatchStatsAndOfflineQueuePanel(
                summary = watchAnalyticsSummary,
                offlineSyncProgress = offlineSyncProgress,
                cachedItemCount = cachedItemCount,
                cachedSizeKb = cachedSizeKb,
                onRunOfflinePreCache = onRunOfflinePreCache
            )
        }

        // Room-backed Custom Collections & SAF Import/Export Controls
        item {
            CustomCollectionsSection(
                collections = customCollections,
                onCreateCollection = onCreateCollection,
                onDeleteCollection = onDeleteCollection,
                onImportLocalVideos = onImportLocalVideos,
                onExportSafBackup = onExportSafBackup,
                onImportSafBackup = onImportSafBackup
            )
        }

        // Room-Persisted Local SAF Videos & Personal Library Strip
        if (roomLibraryItems.isNotEmpty()) {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Personal & Local Library (${roomLibraryItems.size})",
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

        // Continue Watching Section
        if (watchProgressList.isNotEmpty()) {
            item {
                DiscoverContinueWatchingSection(
                    progressList = watchProgressList,
                    onResume = onResumeProgress
                )
            }
        }

        if (filteredList.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Default.FavoriteBorder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Your Watchlist is Empty",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Tap the heart icon or + My List on any movie, series, or anime to save it here.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            val rows = filteredList.chunked(2)
            items(rows) { pair ->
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
    onDeleteSeanimeAutoRule: (SeanimeAutoDownloaderRule) -> Unit = {},
    onSeanimeTorrentAction: (SeanimeTorrentItem, String) -> Unit = { _, _ -> },
    seanimeState: SeanimeDiscoverStateHolder? = null,
    seanimeLiveState: SeanimeLiveHubState = SeanimeLiveHubState(),
    onPlaySeanimeLibraryFile: (String, String) -> Unit = { _, _ -> },
    onPlaySeanimePlaylist: (SeanimePlaylist) -> Unit = {},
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
    onOpenMenuDrawer: () -> Unit = {},
    onOpenOfflineSheet: (DiscoverDrawerSheetMode) -> Unit = {},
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_sources_tab_content"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                IconButton(
                    onClick = onOpenMenuDrawer,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Menu, contentDescription = "Open Menu")
                }
                Text(
                    text = "Servers & Stream Sources",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Text(
                text = "Standalone Nyaa.si, Ext.to, AniList, Offline Scanner, Debrid & optional self-hosted servers.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item {
                    AssistChip(
                        onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.LOCAL_LIBRARY) },
                        label = { Text("Local Scanner") },
                        leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.ANILIST_SYNC) },
                        label = { Text("AniList Sync") },
                        leadingIcon = { Icon(Icons.Default.BarChart, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.PLAYLISTS_CONTINUITY) },
                        label = { Text("Playlists") },
                        leadingIcon = { Icon(Icons.Default.PlaylistPlay, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
                item {
                    AssistChip(
                        onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.AUTO_DOWNLOADER) },
                        label = { Text("Auto-Downloader") },
                        leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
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
            if (hasJellyfinServer) {
                Spacer(modifier = Modifier.height(14.dp))
                JellyfinActiveSessionsCard(
                    hasJellyfinServer = hasJellyfinServer,
                    sessions = jfActiveSessions,
                    isLoading = isLoadingJfSessions,
                    onRefreshSessions = onRefreshJfSessions
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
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
                onDeleteAutoRule = onDeleteSeanimeAutoRule,
                onTorrentAction = onSeanimeTorrentAction,
                onPickLocalAnimeFile = onPickLocalAnimeFile,
                onStageParsedAnimeInOrganizer = onStageParsedAnimeInOrganizer
            )
            if (hasSeanimeServer && seanimeState != null) {
                val activeSeanime = seanimeState.activeSeanimeServer(connectedServers)
                val scopeForActions = rememberCoroutineScope()
                val ctxForToast = LocalContext.current
                if (activeSeanime != null) {
                    Spacer(modifier = Modifier.height(14.dp))
                    AeroSeanimeLibraryExplorerCard(
                        scanSummaries = seanimeState.scanSummaries,
                        fileTreeRoot = seanimeState.fileTreeRoot,
                        liveHubState = seanimeLiveState,
                        onRefreshDiagnostics = { seanimeState.refreshAll(activeSeanime) },
                        onPlayLibraryPath = onPlaySeanimeLibraryFile
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    AeroSeanimePlaylistsAndStatsCard(
                        playlists = seanimeState.playlists,
                        stats = seanimeState.aniListStats,
                        onCreatePlaylist = { name ->
                            scopeForActions.launch {
                                seanimeState.apiService.createPlaylist(activeSeanime, name)
                                    .onSuccess { seanimeState.refreshAll(activeSeanime) }
                            }
                        },
                        onDeletePlaylist = { dbId ->
                            scopeForActions.launch {
                                seanimeState.apiService.deletePlaylist(activeSeanime, dbId)
                                    .onSuccess { seanimeState.refreshAll(activeSeanime) }
                            }
                        },
                        onPlayPlaylist = onPlaySeanimePlaylist
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    AeroAutoSelectAndAutomationCard(
                        autoItems = seanimeState.autoItems,
                        autoSelectProfile = seanimeState.autoSelectProfile,
                        onRunAutoDownloader = {
                            scopeForActions.launch {
                                seanimeState.streamingService.runAutoDownloader(activeSeanime)
                                    .onSuccess {
                                        android.widget.Toast.makeText(ctxForToast, "Checking for new episodes...", android.widget.Toast.LENGTH_SHORT).show()
                                        seanimeState.refreshAll(activeSeanime)
                                    }
                            }
                        },
                        onSaveAutoSelectProfile = { profile ->
                            scopeForActions.launch {
                                seanimeState.streamingService.saveAutoSelectProfile(activeSeanime, profile)
                                    .onSuccess { seanimeState.autoSelectProfile = profile }
                            }
                        }
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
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
            Spacer(modifier = Modifier.height(14.dp))
            AniFinOrganizerQueueCard(
                queueItems = aniFinQueue,
                onSyncWithLibrary = onSyncAniFinLibrary,
                onExportManifest = onExportAniFinManifest,
                onClearCompleted = onClearAniFinCompleted,
                onRemoveItem = onRemoveAniFinItem,
                onDownloadOrOpenSource = onDownloadAniFinItem
            )
            Spacer(modifier = Modifier.height(14.dp))
            JsonManifestAddonsCard(
                addons = jsonManifestAddons,
                isAdding = isAddingManifest,
                statusError = addManifestError,
                onAddManifest = onAddJsonManifest,
                onImportJsonRepositoryIndex = onImportJsonRepositoryIndex,
                onToggleAddonEnabled = onToggleJsonManifestEnabled,
                onRemoveAddon = onRemoveJsonManifest
            )
            Spacer(modifier = Modifier.height(18.dp))
            Text(
                text = "Catalog Sources",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Combined mode merges matching titles across sources and picks the best available quality.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(10.dp))
            FilledTonalButton(
                onClick = onOpenArchiveExplorer,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_archive_api_explorer_btn")
            ) {
                Icon(Icons.Default.TravelExplore, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Browse Internet Archive", fontWeight = FontWeight.Bold)
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        // Built-in Provider Health Cards
        items(DiscoverProviderId.entries) { prov ->
            val status = serverStatuses.find { it.providerId == prov }
            val isSelected = selectedProvider == prov
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isSelected) {
                    MaterialTheme.colorScheme.primaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerLow
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectProvider(prov) }
                    .testTag("discover_server_option_${prov.name}")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = prov.displayName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = prov.subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (status != null && status.resultCount > 0) {
                            Text(
                                text = "${status.resultCount} items • ${status.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    RadioButton(
                        selected = isSelected,
                        onClick = { onSelectProvider(prov) }
                    )
                }
            }
        }

        // Custom Torznab / RSS 2.0 Torrent Indexer Plug-in Manager
        item {
            Spacer(modifier = Modifier.height(18.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Extension,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Custom RSS Feeds",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Add a standard RSS or Torznab feed URL to include its releases in search and discovery.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            "TORZNAB_RSS" to "Torznab XML API",
                            "JSON_RSS_FEED" to "RSS 2.0 Feed"
                        ).forEach { (typeKey, typeLabel) ->
                            val selected = pluginType == typeKey
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f)
                                },
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { pluginType = typeKey }
                            ) {
                                Text(
                                    text = typeLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = pluginName,
                        onValueChange = { pluginName = it },
                        label = { Text("Indexer Display Name") },
                        placeholder = { Text("e.g. My Torznab Anime Indexer") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("discover_custom_plugin_name")
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = pluginUrl,
                        onValueChange = { pluginUrl = it },
                        label = { Text("Torznab or RSS 2.0 XML URL") },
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
                    Spacer(modifier = Modifier.height(12.dp))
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
                            .testTag("discover_add_custom_plugin_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Source", fontWeight = FontWeight.Bold)
                    }

                    if (customPlugins.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(12.dp))
                        HorizontalDivider()
                        Spacer(modifier = Modifier.height(8.dp))
                        customPlugins.forEach { plugin ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = plugin.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${plugin.pluginType} • ${plugin.endpointUrl}",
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

        // Smart Offline Metadata & Subtitle Cache Card + TMDB Status
        item {
            Spacer(modifier = Modifier.height(16.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Smart Offline Metadata & Subtitle Cache",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${cacheStats.first} items cached (${cacheStats.second / 1024} KB) • TMDB Key: ${if (tmdbActive) "Active" else "Using Keyless Jikan + TVMaze"}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = {
                                onClearOfflineCache {
                                    cacheStats = persistence.getOfflineCacheStats()
                                }
                            },
                            shape = RoundedCornerShape(50)
                        ) {
                            Text("Clear Cache", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
        }

        // Background Sync Diagnostics & Required Metadata Provider Attribution
        item {
            Spacer(modifier = Modifier.height(16.dp))
            SourceSyncHealthAndAttributionPanel(
                recentRuns = recentSyncRuns,
                isSyncingNow = isSyncingNow,
                onTriggerManualSync = onTriggerManualSync
            )
            Spacer(modifier = Modifier.height(110.dp))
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
            items(progressList, key = { it.canonicalKey }) { entry ->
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
            .padding(top = 8.dp, bottom = 3.dp),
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
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
    Column(modifier = Modifier.fillMaxWidth()) {
        DiscoverCarouselSectionHeader(
            title = title,
            subtitle = subtitle,
            onSeeAll = onSeeAll
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(items, key = { it.id }) { item ->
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
private fun DiscoverFullSkeletonPlaceholder() {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Hero skeleton with progress spinner
        DiscoverShimmerSkeleton(
            modifier = Modifier
                .fillMaxWidth()
                .height(290.dp)
                .clip(RoundedCornerShape(26.dp)),
            showLoader = true,
            label = "Loading open media catalog..."
        )

        // Carousel row skeletons
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            repeat(3) {
                DiscoverShimmerSkeleton(
                    modifier = Modifier
                        .weight(1f)
                        .height(195.dp)
                        .clip(RoundedCornerShape(18.dp)),
                    showLoader = false
                )
            }
        }
    }
}
