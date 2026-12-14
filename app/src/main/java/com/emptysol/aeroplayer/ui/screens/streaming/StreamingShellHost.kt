package com.emptysol.aeroplayer.ui.screens.streaming

import android.os.Handler
import android.os.Looper
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverStreamSource
import com.emptysol.aeroplayer.resolver.seanime.MergedTorrentRelease
import com.emptysol.aeroplayer.ui.navigation.AeroStreamingBottomNav
import com.emptysol.aeroplayer.ui.navigation.AeroStreamingNavRail
import com.emptysol.aeroplayer.ui.navigation.AppPrimarySection
import com.emptysol.aeroplayer.ui.screens.DiscoverScreen
import com.emptysol.aeroplayer.ui.screens.MainScreen
import com.emptysol.aeroplayer.ui.screens.SettingsScreen
import com.emptysol.aeroplayer.ui.viewmodel.*
import kotlinx.coroutines.launch

/**
 * Unified 6-section streaming application shell coordinating Home, Discover, Search,
 * My Library, Downloads, Settings, adaptive bottom nav / tablet rail, and shared Details overlay.
 */
@Composable
fun StreamingShellHost(
    mainViewModel: MainViewModel,
    hubViewModel: StreamingHubViewModel,
    initialSection: AppPrimarySection = AppPrimarySection.HOME,
    onOpenPlayer: () -> Unit,
    onOpenTorrents: () -> Unit,
    onOpenVpnManager: () -> Unit,
    onOpenDownloadManager: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentSection by rememberSaveable { mutableStateOf(initialSection) }
    var discoverCategoryHint by remember { mutableStateOf<DiscoverCategory?>(null) }
    var showLegacyDeviceBrowser by rememberSaveable { mutableStateOf(false) }

    val homeState by hubViewModel.homeState.collectAsStateWithLifecycle()
    val searchState by hubViewModel.searchState.collectAsStateWithLifecycle()
    val libraryItems by hubViewModel.libraryItems.collectAsStateWithLifecycle()
    val watchlistIds by hubViewModel.watchlistIds.collectAsStateWithLifecycle()
    val searchHistory by hubViewModel.searchHistory.collectAsStateWithLifecycle()
    val continuityItems by hubViewModel.continuityItems.collectAsStateWithLifecycle()
    val selectedDetail by hubViewModel.selectedDetailItem.collectAsStateWithLifecycle()
    val isDetailLoading by hubViewModel.isDetailLoading.collectAsStateWithLifecycle()
    val detailReleases by hubViewModel.detailReleases.collectAsStateWithLifecycle()
    val similarItems by hubViewModel.similarItems.collectAsStateWithLifecycle()

    val localMedia by mainViewModel.mediaList.collectAsStateWithLifecycle()
    val historyList by mainViewModel.historyList.collectAsStateWithLifecycle()
    val torrentStatus by mainViewModel.torrentEngineStatus.collectAsStateWithLifecycle()
    val hiddenUris by hubViewModel.hiddenLocalUris.collectAsStateWithLifecycle()
    val watchedEpisodeKeys by hubViewModel.watchedEpisodeKeys.collectAsStateWithLifecycle()
    val episodeProgressMap by hubViewModel.episodeProgressMap.collectAsStateWithLifecycle()

    val mediaByUri = remember(localMedia) { localMedia.associateBy { it.uriString } }
    val continueWatching = remember(historyList, mediaByUri, continuityItems) {
        buildUnifiedContinueWatching(historyList, mediaByUri, continuityItems)
    }

    fun playStreamUrl(title: String, streamUrl: String, subtitleUrl: String? = null) {
        val isHls = streamUrl.contains(".m3u8", ignoreCase = true)
        val media = MediaEntity(
            uriString = streamUrl,
            title = title,
            artist = "Aero Discover",
            album = "Stream",
            duration = 0L,
            size = 0L,
            dateAdded = System.currentTimeMillis() / 1000L,
            isVideo = true,
            path = streamUrl,
            mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
            genre = "Discover"
        )
        if (!subtitleUrl.isNullOrBlank()) {
            mainViewModel.updatePerVideoSubtitle(
                uriString = streamUrl,
                subtitleGroupIndex = -1,
                subtitleTrackIndex = -1,
                isDisabled = false,
                externalSubtitleUri = subtitleUrl,
                subtitleTrackName = "External Subtitles"
            )
        }
        mainViewModel.setPlayingItem(media)
        onOpenPlayer()
    }

    fun streamTorrentInput(title: String, magnetOrTorrent: String) {
        mainViewModel.addTorrentFromInput(magnetOrTorrent) { res ->
            Handler(Looper.getMainLooper()).post {
                res.onSuccess { task ->
                    mainViewModel.setTorrentSequential(task.infoHash, true)
                    Toast.makeText(context, "Streaming P2P: $title", Toast.LENGTH_SHORT).show()
                    onOpenTorrents()
                }.onFailure { err ->
                    Toast.makeText(context, err.message ?: "Unable to stream torrent", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun downloadReleaseOrUrl(title: String, url: String, isTorrent: Boolean) {
        if (isTorrent) {
            mainViewModel.addTorrentFromInput(url) { res ->
                Handler(Looper.getMainLooper()).post {
                    val msg = if (res.isSuccess) "Added to Torrent Queue: $title" else res.exceptionOrNull()?.message ?: "Torrent error"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            mainViewModel.downloadFileFromWeb(context, url)
            Toast.makeText(context, "Started direct download: $title", Toast.LENGTH_SHORT).show()
        }
    }

    fun playDiscoverItemOrOpenDetails(item: DiscoverItem) {
        val streamUrl = item.bestStreamUrl
        if (!streamUrl.isNullOrBlank()) {
            scope.launch {
                runCatching {
                    hubViewModel.personalLibraryRepo.saveWatchProgressCheckpoint(
                        media = item.toDomainMediaItem(),
                        positionMs = 1L,
                        durationMs = 0L,
                        sourceUri = streamUrl
                    )
                }
            }
            playStreamUrl(item.title, streamUrl, item.subtitleTracks.firstOrNull()?.url)
        } else {
            hubViewModel.openDetails(item)
        }
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .testTag("streaming_shell_host")
    ) {
        val useNavRail = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (useNavRail) {
                AeroStreamingNavRail(
                    currentSection = currentSection,
                    activeDownloadCount = torrentStatus.activeCount,
                    onSelectSection = {
                        showLegacyDeviceBrowser = false
                        currentSection = it
                    }
                )
            }

            Scaffold(
                modifier = Modifier.weight(1f),
                bottomBar = {
                    if (!useNavRail) {
                        AeroStreamingBottomNav(
                            currentSection = currentSection,
                            activeDownloadCount = torrentStatus.activeCount,
                            onSelectSection = {
                                showLegacyDeviceBrowser = false
                                currentSection = it
                            }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = if (useNavRail) 0.dp else innerPadding.calculateBottomPadding().coerceAtLeast(0.dp) * 0f)
                ) {
                    when (currentSection) {
                        AppPrimarySection.HOME -> {
                            StreamingHomeScreen(
                                homeState = homeState,
                                continueWatching = continueWatching,
                                watchlistIds = watchlistIds,
                                onPlayHero = ::playDiscoverItemOrOpenDetails,
                                onOpenDetails = { hubViewModel.openDetails(it) },
                                onToggleWatchlist = { hubViewModel.toggleWatchlist(it) },
                                onResumeContinueWatching = { entry ->
                                    if (entry.mediaEntity != null) {
                                        mainViewModel.setPlayingItem(entry.mediaEntity)
                                        onOpenPlayer()
                                    } else if (entry.discoverItem != null) {
                                        playDiscoverItemOrOpenDetails(entry.discoverItem)
                                    }
                                },
                                onRemoveContinueWatching = { entry ->
                                    entry.mediaEntity?.let { mainViewModel.deletePlaybackHistoryItem(it.uriString) }
                                    entry.continuityMediaId?.let { hubViewModel.removeContinuity(it) }
                                },
                                onSeeAllCategory = { cat ->
                                    discoverCategoryHint = cat
                                    currentSection = AppPrimarySection.DISCOVER
                                },
                                onOpenLocalLibrary = { currentSection = AppPrimarySection.MY_LIBRARY },
                                onRetry = { hubViewModel.refreshHomeFeed(forceRefresh = true) }
                            )
                        }

                        AppPrimarySection.DISCOVER -> {
                            DiscoverScreen(
                                onSwitchToLibrary = { currentSection = AppPrimarySection.MY_LIBRARY },
                                onOpenTorrents = onOpenTorrents,
                                onPlayStream = { title, url, sub -> playStreamUrl(title, url, sub) },
                                onPlayStreamQueue = { idx, eps ->
                                    val nowSec = System.currentTimeMillis() / 1000L
                                    val queue = eps.mapIndexed { i, (t, u) ->
                                        MediaEntity(u, t, "Aero Discover", "Series Queue", 0L, 0L, nowSec + i, true, u, if (u.contains(".m3u8", true)) "application/x-mpegURL" else "video/mp4")
                                    }
                                    if (queue.isNotEmpty()) {
                                        mainViewModel.setPlayingItemWithQueue(queue[idx.coerceIn(0, queue.lastIndex)], queue, idx.coerceIn(0, queue.lastIndex))
                                        onOpenPlayer()
                                    }
                                },
                                onStreamTorrentSequential = ::streamTorrentInput,
                                onDownloadDirect = { t, u -> downloadReleaseOrUrl(t, u, isTorrent = false) },
                                onDownloadTorrent = { t, u -> downloadReleaseOrUrl(t, u, isTorrent = true) },
                                showBottomDock = false,
                                initialCategory = discoverCategoryHint
                            )
                        }

                        AppPrimarySection.SEARCH -> {
                            StreamingSearchScreen(
                                searchState = searchState,
                                searchHistory = searchHistory,
                                catalogPool = homeState.allItems,
                                onQueryChange = hubViewModel::updateSearchQuery,
                                onSubmitQuery = { hubViewModel.submitSearch(it) },
                                onApplyFilter = hubViewModel::updateSearchFilter,
                                onClearHistory = hubViewModel::clearSearchHistory,
                                onOpenDetails = { hubViewModel.openDetails(it) },
                                onStreamRelease = { rel: MergedTorrentRelease -> streamTorrentInput(rel.parsedTitle, rel.mergedMagnetUri) },
                                onDownloadRelease = { rel: MergedTorrentRelease -> downloadReleaseOrUrl(rel.parsedTitle, rel.mergedMagnetUri, isTorrent = true) }
                            )
                        }

                        AppPrimarySection.MY_LIBRARY -> {
                            if (showLegacyDeviceBrowser) {
                                MainScreen(
                                    viewModel = mainViewModel,
                                    onPlayItem = { item ->
                                        mainViewModel.setPlayingItem(item)
                                        onOpenPlayer()
                                    },
                                    onNavigateToSettings = { currentSection = AppPrimarySection.SETTINGS },
                                    onOpenPlayer = onOpenPlayer,
                                    onOpenTorrents = onOpenTorrents,
                                    onOpenTorrentVpnHub = { currentSection = AppPrimarySection.DOWNLOADS },
                                    onOpenVpnManager = onOpenVpnManager,
                                    onOpenDownloadManager = onOpenDownloadManager,
                                    onOpenDiscover = { currentSection = AppPrimarySection.DISCOVER }
                                )
                            } else {
                                StreamingLibraryScreen(
                                    libraryEntries = libraryItems,
                                    localMedia = localMedia,
                                    historyList = historyList,
                                    hiddenMediaUris = hiddenUris,
                                    onOpenDiscoverDetails = { hubViewModel.openDetails(it) },
                                    onPlayLocalMedia = { media ->
                                        mainViewModel.setPlayingItem(media)
                                        onOpenPlayer()
                                    },
                                    onHideLocalUris = { uris ->
                                        hubViewModel.hideLocalUris(uris)
                                    },
                                    onRemoveLibraryIds = { ids ->
                                        ids.forEach { hubViewModel.removeFromPersonalLibrary(it) }
                                    },
                                    onOpenLocalBrowser = { showLegacyDeviceBrowser = true }
                                )
                            }
                        }

                        AppPrimarySection.DOWNLOADS -> {
                            StreamingDownloadsScreen(
                                viewModel = mainViewModel,
                                onPlayMedia = { media ->
                                    mainViewModel.setPlayingItem(media)
                                    onOpenPlayer()
                                },
                                onOpenFolderInApp = { folderPath ->
                                    mainViewModel.openFolderInBrowser(folderPath)
                                    showLegacyDeviceBrowser = true
                                    currentSection = AppPrimarySection.MY_LIBRARY
                                },
                                onOpenVpnManager = onOpenVpnManager
                            )
                        }

                        AppPrimarySection.SETTINGS -> {
                            SettingsScreen(
                                viewModel = mainViewModel,
                                onBack = { currentSection = AppPrimarySection.HOME },
                                onOpenTorrents = onOpenTorrents,
                                onOpenVpnManager = onOpenVpnManager,
                                onOpenDownloadManager = onOpenDownloadManager,
                                onSwitchAppMode = { mode ->
                                    mainViewModel.updateLastActiveAppMode(mode)
                                    currentSection = if (mode == "DISCOVER") AppPrimarySection.DISCOVER else AppPrimarySection.HOME
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    selectedDetail?.let { detailItem ->
        StreamingDetailsSheet(
            item = detailItem,
            isLoadingDetail = isDetailLoading,
            isInWatchlist = detailItem.id in watchlistIds,
            watchedEpisodeKeys = watchedEpisodeKeys,
            episodeProgressMap = episodeProgressMap,
            mergedReleases = detailReleases,
            similarItems = similarItems,
            onDismiss = { hubViewModel.closeDetails() },
            onToggleWatchlist = { hubViewModel.toggleWatchlist(detailItem) },
            onPlayPrimary = { playDiscoverItemOrOpenDetails(detailItem) },
            onPlayEpisode = { sIdx, eIdx ->
                val season = detailItem.seasons.getOrNull(sIdx)
                val episodes = season?.episodes.orEmpty()
                val queuePairs = episodes.mapNotNull { ep ->
                    ep.streamUrl?.takeIf { it.isNotBlank() }?.let { "${detailItem.title} - E${ep.episodeNumber} ${ep.title}" to it }
                }
                if (queuePairs.isNotEmpty()) {
                    val nowSec = System.currentTimeMillis() / 1000L
                    val mediaQueue = queuePairs.mapIndexed { idx, (epTitle, epUrl) ->
                        MediaEntity(epUrl, epTitle, "Aero Discover", detailItem.title, 0L, 0L, nowSec + idx, true, epUrl, "video/mp4")
                    }
                    val safeIdx = eIdx.coerceIn(0, mediaQueue.lastIndex)
                    mainViewModel.setPlayingItemWithQueue(mediaQueue[safeIdx], mediaQueue, safeIdx)
                    hubViewModel.closeDetails()
                    onOpenPlayer()
                } else {
                    episodes.getOrNull(eIdx)?.torrentOrMagnetUrl?.let { mag ->
                        streamTorrentInput("${detailItem.title} E${episodes[eIdx].episodeNumber}", mag)
                    }
                }
            },
            onDownloadEpisode = { ep ->
                val direct = ep.directDownloadUrl
                val tor = ep.torrentOrMagnetUrl
                when {
                    !direct.isNullOrBlank() -> downloadReleaseOrUrl("${detailItem.title} E${ep.episodeNumber}", direct, false)
                    !tor.isNullOrBlank() -> downloadReleaseOrUrl("${detailItem.title} E${ep.episodeNumber}", tor, true)
                }
            },
            onPlaySource = { src: DiscoverStreamSource ->
                when {
                    !src.streamUrl.isNullOrBlank() -> playStreamUrl(detailItem.title, src.streamUrl, src.subtitles.firstOrNull()?.url)
                    !src.torrentOrMagnetUrl.isNullOrBlank() -> streamTorrentInput(detailItem.title, src.torrentOrMagnetUrl)
                }
            },
            onDownloadSource = { src: DiscoverStreamSource ->
                when {
                    !src.directDownloadUrl.isNullOrBlank() -> downloadReleaseOrUrl(detailItem.title, src.directDownloadUrl, false)
                    !src.torrentOrMagnetUrl.isNullOrBlank() -> downloadReleaseOrUrl(detailItem.title, src.torrentOrMagnetUrl, true)
                }
            },
            onStreamRelease = { rel -> streamTorrentInput(rel.parsedTitle, rel.mergedMagnetUri) },
            onDownloadRelease = { rel -> downloadReleaseOrUrl(rel.parsedTitle, rel.mergedMagnetUri, true) },
            onSelectSimilar = { sim -> hubViewModel.openDetails(sim) }
        )
    }
}
