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
import com.emptysol.aeroplayer.ui.components.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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

    // Load Media Graph (franchise relations, cast & studio credits) when detail sheet opens
    LaunchedEffect(selectedItemForSheet?.id) {
        val current = selectedItemForSheet
        if (current == null) {
            activeMediaGraph = null
            isLoadingMediaGraph = false
        } else {
            activeMediaGraph = null
            isLoadingMediaGraph = true
            activeMediaGraph = runCatching {
                mediaGraphRepo.loadGraphForItem(current, loadedItems)
            }.getOrNull()
            isLoadingMediaGraph = false
        }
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
    LaunchedEffect(selectedCategory, selectedProvider, activeSearchQuery, customPlugins) {
        isLoading = true
        errorMessage = null
        currentPage = 1
        hasMorePages = true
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

    // Load-on-demand pagination function
    fun loadNextPage() {
        if (isLoading || isLoadingMore || !hasMorePages) return
        val nextPage = currentPage + 1
        isLoadingMore = true
        scope.launch {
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
            isLoadingMore = false
        }
    }

    fun openDetailSheet(item: DiscoverItem) {
        selectedItemForSheet = item
        isFetchingDetail = true
        scope.launch {
            val enriched = repository.enrichItemDetails(item)
            persistence.cacheItemMetadataOffline(enriched)
            if (selectedItemForSheet?.canonicalKey == item.canonicalKey || selectedItemForSheet?.id == item.id) {
                selectedItemForSheet = enriched
            }
            isFetchingDetail = false
        }
    }

    fun playItemWithTracking(item: DiscoverItem, title: String, streamUrl: String, subtitleUrl: String?) {
        val policy = PlaybackSourcePolicy.validatePlaybackUri(streamUrl)
        if (!policy.allowed) {
            Toast.makeText(context, policy.reason ?: "Blocked unsafe media source", Toast.LENGTH_SHORT).show()
            return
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
                    DiscoverHomeTabContent(
                        allItems = loadedItems,
                        newsArticles = newsArticles,
                        airingSlots = airingSlots,
                        trackedAiringKeys = trackedAiringKeys,
                        selectedNewsSubCategory = selectedNewsSubCategory,
                        watchProgressList = watchProgressList,
                        watchlistKeys = watchlistKeys,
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
                    DiscoverExploreTabContent(
                        allItems = loadedItems,
                        watchlistKeys = watchlistKeys,
                        selectedCategory = selectedCategory,
                        selectedProvider = selectedProvider,
                        advancedFilter = advancedFilter,
                        searchQuery = searchQuery,
                        activeSearchQuery = activeSearchQuery,
                        isLoading = isLoading,
                        isLoadingMore = isLoadingMore,
                        hasMorePages = hasMorePages,
                        onSelectCategory = { selectedCategory = it },
                        onSelectProvider = { selectedProvider = it },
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
                        watchProgressList = watchProgressList,
                        userReviews = userReviews,
                        customCollections = customCollections,
                        roomLibraryItems = roomLibraryItems,
                        allLoadedItems = loadedItems,
                        watchAnalyticsSummary = watchAnalyticsSummary,
                        offlineSyncProgress = offlineSyncProgress,
                        cachedItemCount = offlineCacheStats.first,
                        cachedSizeKb = offlineCacheStats.second / 1024L,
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

    // Detail Bottom Sheet (Refs 5 & 6)
    selectedItemForSheet?.let { detailItem ->
        val isSaved = watchlistKeys.contains(detailItem.id) || watchlistKeys.contains(detailItem.canonicalKey)
        val existingRev = userReviews[detailItem.id] ?: userReviews[detailItem.canonicalKey]
        DiscoverDetailBottomSheet(
            item = detailItem,
            isEnriching = isFetchingDetail,
            isInWatchlist = isSaved,
            existingReview = existingRev,
            onDismiss = { selectedItemForSheet = null },
            onToggleWatchlist = {
                scope.launch { persistence.toggleWatchlist(detailItem) }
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
                val playableEpisodes = seasonEpisodes.filter { !it.streamUrl.isNullOrBlank() }
                val queuePairs = playableEpisodes.map { ep ->
                    "${detailItem.title} - S${ep.seasonNumber}E${ep.episodeNumber} ${ep.title}" to ep.streamUrl.orEmpty()
                }
                val selectedIdx = playableEpisodes.indexOfFirst {
                    it.episodeNumber == selectedEp.episodeNumber && it.title == selectedEp.title
                }.coerceAtLeast(0)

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
                    onPlayStream("${detailItem.title} - ${selectedEp.title}", selectedEp.streamUrl, null)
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
            }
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
                // Row 1: Clean Brand Title + Sleek Mode Switch Pill (Zero Clutter)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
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
                            .clickable(onClick = onOpenTorrents)
                            .testTag("discover_open_torrents")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Downloading,
                                contentDescription = "Torrent Swarm Engine",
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
                        text = "Open-Source Anime, Series & Movie News",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Live simulcast countdowns, airing schedules & studio updates from AniList GraphQL, Jikan v4, TVMaze & Blender Studio RSS",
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
                            title = "Public-Domain Feature Films & Sci-Fi Noir",
                            subtitle = "Restored classics with direct HTTP & Swarm Torrent mirrors",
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
                            title = "Web-Series & Multi-Episode Packs",
                            subtitle = "Complete Season → Episode trees with in-player queue",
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
                            title = "Open Anime & Indie Animation",
                            subtitle = "Enriched with Jikan / MyAnimeList metadata & screenshots",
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
    advancedFilter: DiscoverAdvancedFilterState,
    searchQuery: String,
    activeSearchQuery: String,
    isLoading: Boolean,
    isLoadingMore: Boolean,
    hasMorePages: Boolean,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onSelectProvider: (DiscoverProviderId) -> Unit,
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
    watchProgressList: List<DiscoverWatchProgress>,
    userReviews: Map<String, DiscoverUserReview>,
    customCollections: List<CustomCollectionWithCount>,
    roomLibraryItems: List<LibraryItemWithMedia>,
    allLoadedItems: List<DiscoverItem>,
    watchAnalyticsSummary: WatchAnalyticsSummary,
    offlineSyncProgress: OfflineSyncQueueProgress,
    cachedItemCount: Int,
    cachedSizeKb: Long,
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
    var showImportDialog by remember { mutableStateOf(false) }
    var importJsonInput by remember { mutableStateOf("") }

    val watchlistKeys = remember(watchlistItems) { watchlistItems.map { it.canonicalKey }.toSet() }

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
                            text = "${watchlistItems.size} saved titles • ${watchProgressList.size} in progress",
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

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_sources_tab_content"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        item {
            Text(
                text = "Open Providers & Custom Indexers",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Auto-Combine deduplicates identical titles across all servers and picks the highest bitrate stream or swarm torrent.",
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
                Text("Explore Authorized Internet Archive API", fontWeight = FontWeight.Bold)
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
                            text = "Custom Torznab & RSS 2.0 Torrent Feeds",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Connect any standard Torznab XML or RSS 2.0 torrent feed URL. Magnets, .torrent links, seeders, and sizes are automatically parsed, deduplicated, ranked, and enriched with Jikan/TVMaze/TMDB posters.",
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
                        Text("Add & Auto-Combine Feed", fontWeight = FontWeight.Bold)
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
