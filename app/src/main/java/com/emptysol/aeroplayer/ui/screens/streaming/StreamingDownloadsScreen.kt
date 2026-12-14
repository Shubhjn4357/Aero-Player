package com.emptysol.aeroplayer.ui.screens.streaming

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.ui.screens.DownloadManagerScreen
import com.emptysol.aeroplayer.ui.screens.TorrentManagerScreen
import com.emptysol.aeroplayer.ui.theme.AeroTheme
import com.emptysol.aeroplayer.ui.viewmodel.MainViewModel

enum class DownloadsHubTab(val label: String) {
    DIRECT("Direct Downloads"),
    TORRENTS("P2P Torrents & RSS")
}

/**
 * Unified Downloads primary destination merging native HTTP DownloadManager
 * and P2P Torrents / RSS Auto-Downloader into a single clean flow.
 */
@Composable
fun StreamingDownloadsScreen(
    viewModel: MainViewModel,
    initialTab: DownloadsHubTab = DownloadsHubTab.DIRECT,
    onPlayMedia: (MediaEntity) -> Unit,
    onOpenFolderInApp: (String) -> Unit,
    onOpenVpnManager: () -> Unit,
    modifier: Modifier = Modifier
) {
    var activeTab by rememberSaveable(initialTab) { mutableStateOf(initialTab) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .testTag("streaming_downloads_screen")
    ) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.xs)
        ) {
            DownloadsHubTab.entries.forEachIndexed { index, tab ->
                SegmentedButton(
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                    shape = SegmentedButtonDefaults.itemShape(index, DownloadsHubTab.entries.size),
                    modifier = Modifier.testTag("downloads_tab_${tab.name}")
                ) {
                    Text(tab.label, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when (activeTab) {
                DownloadsHubTab.DIRECT -> {
                    DownloadManagerScreen(
                        viewModel = viewModel,
                        onBack = { activeTab = DownloadsHubTab.TORRENTS },
                        onPlayMedia = onPlayMedia,
                        onOpenFolderInApp = onOpenFolderInApp,
                        onOpenTorrentManager = { activeTab = DownloadsHubTab.TORRENTS },
                        onOpenVpnManager = onOpenVpnManager
                    )
                }

                DownloadsHubTab.TORRENTS -> {
                    TorrentManagerScreen(
                        viewModel = viewModel,
                        onBack = { activeTab = DownloadsHubTab.DIRECT },
                        onPlayMedia = onPlayMedia,
                        onOpenFolderInApp = onOpenFolderInApp,
                        onOpenVpnManager = onOpenVpnManager,
                        onOpenDownloadManager = { activeTab = DownloadsHubTab.DIRECT }
                    )
                }
            }
        }
    }
}
