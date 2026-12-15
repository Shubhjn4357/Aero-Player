package com.emptysol.aeroplayer.ui.screens

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emptysol.aeroplayer.data.database.HistoryEntity
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.ui.viewmodel.MainViewModel
import com.emptysol.aeroplayer.ui.viewmodel.toggleBannedFolder

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreTabContent(
    viewModel: MainViewModel,
    mediaList: List<MediaEntity>,
    historyList: List<HistoryEntity>,
    onNavigateToSettings: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenAddStream: () -> Unit,
    onPlayItem: (MediaEntity) -> Unit,
    onDeleteStream: (MediaEntity) -> Unit,
    onOpenTorrents: () -> Unit = {},
    onOpenVpnManager: () -> Unit = {},
    onOpenDownloadManager: () -> Unit = {}
) {
    var showEqDialog by remember { mutableStateOf(false) }
    var showFormatSupportDialog by remember { mutableStateOf(false) }
    var activePlaylistStream by remember { mutableStateOf<MediaEntity?>(null) }

    if (showFormatSupportDialog) {
        com.emptysol.aeroplayer.ui.components.FormatSupportDialog(
            onDismiss = { showFormatSupportDialog = false }
        )
    }

    if (activePlaylistStream != null) {
        com.emptysol.aeroplayer.ui.components.StreamPlaylistViewerSheet(
            streamItem = activePlaylistStream!!,
            onDismiss = { activePlaylistStream = null },
            onPlayItem = onPlayItem
        )
    }

    val currentEqPreset by viewModel.currentEqualizerPreset.collectAsStateWithLifecycle()
    val isEqEnabled by viewModel.equalizerEnabled.collectAsStateWithLifecycle()
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val torrents by viewModel.torrentsFlow.collectAsStateWithLifecycle()
    val engineStatus by viewModel.torrentEngineStatus.collectAsStateWithLifecycle()
    val inbuiltVpnState by viewModel.inbuiltVpnState.collectAsStateWithLifecycle()
    val context = LocalContext.current

    val bannedFolders = remember(prefs.bannedFoldersJson) {
        try {
            val array = org.json.JSONArray(prefs.bannedFoldersJson)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                list.add(array.getString(i))
            }
            list
        } catch (_: Exception) {
            emptyList()
        }
    }

    val streamItems = remember(mediaList) {
        mediaList.filter { it.genre == "Live Stream" || it.genre == "Playlist Stream Channel" }
    }
    val recentHistory = remember(historyList) { historyList.take(6) }
    val isVpnActive = engineStatus.vpnStatus.isVpnActive || inbuiltVpnState.isRunning

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item(key = "quick_tools") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Quick Tools",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    UtilityCard(
                        modifier = Modifier.weight(1f),
                        title = "Settings",
                        subtitle = "Themes, video & audio",
                        icon = Icons.Default.Settings,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onNavigateToSettings,
                        testTag = "quick_tool_settings"
                    )

                    UtilityCard(
                        modifier = Modifier.weight(1f),
                        title = "Equalizer",
                        subtitle = "Preset: $currentEqPreset",
                        icon = Icons.Default.GraphicEq,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        onClick = { showEqDialog = true },
                        testTag = "quick_tool_equalizer"
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    UtilityCard(
                        modifier = Modifier.weight(1f),
                        title = "Play Link",
                        subtitle = "Web video & radio streams",
                        icon = Icons.Default.Podcasts,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenAddStream,
                        testTag = "quick_tool_add_stream"
                    )

                    UtilityCard(
                        modifier = Modifier.weight(1f),
                        title = "Supported Formats",
                        subtitle = "Video, audio & subtitles",
                        icon = Icons.Default.Category,
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = { showFormatSupportDialog = true },
                        testTag = "quick_tool_format_support"
                    )
                }
            }
        }

        item(key = "dedicated_managers") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Dedicated Managers",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                com.emptysol.aeroplayer.ui.components.AeroUtilityCard(
                    modifier = Modifier.fillMaxWidth(),
                    title = "Torrent Manager",
                    subtitle = if (engineStatus.activeCount > 0) {
                        "↓ ${engineStatus.totalDownloadBps / 1024} KB/s • ${engineStatus.activeCount} active • ${if (engineStatus.speedBoostEnabled) "Turbo ON" else "Standard"}"
                    } else {
                        "P2P downloads, RSS & Scheduler"
                    },
                    icon = Icons.Default.CloudDownload,
                    accentColor = MaterialTheme.colorScheme.primary,
                    badgeText = if (torrents.isNotEmpty()) "${torrents.size} tasks" else if (engineStatus.speedBoostEnabled) "Turbo" else null,
                    onClick = onOpenTorrents,
                    testTag = "quick_tool_torrents"
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    UtilityCard(
                        modifier = Modifier.weight(1f),
                        title = "VPN Manager",
                        subtitle = if (inbuiltVpnState.isRunning) {
                            "Active • ${inbuiltVpnState.activeProfileName}"
                        } else if (isVpnActive) {
                            "External VPN Active"
                        } else {
                            "Inbuilt DNS VPN & Kill-Switch"
                        },
                        icon = if (isVpnActive) Icons.Default.VpnLock else Icons.Default.VpnKey,
                        accentColor = MaterialTheme.colorScheme.secondary,
                        onClick = onOpenVpnManager,
                        testTag = "quick_tool_vpn_manager"
                    )

                    UtilityCard(
                        modifier = Modifier.weight(1f),
                        title = "Download Manager",
                        subtitle = "Direct HTTP/HTTPS files",
                        icon = Icons.Default.Download,
                        accentColor = MaterialTheme.colorScheme.tertiary,
                        onClick = onOpenDownloadManager,
                        testTag = "quick_tool_download_manager"
                    )
                }
            }
        }

        item(key = "saved_streams") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Podcasts,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Saved Streams",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }

                    IconButton(
                        onClick = onOpenAddStream,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape)
                            .testTag("add_stream_plus_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add Stream",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                if (streamItems.isEmpty()) {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .clickable { onOpenAddStream() },
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.AddCircleOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Add a live stream or radio link",
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    "Play direct HTTP, M3U8, or playlist URLs",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                } else {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(streamItems, key = { it.uriString }) { streamItem ->
                            Card(
                                modifier = Modifier
                                    .width(170.dp)
                                    .height(112.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable {
                                        if (com.emptysol.aeroplayer.util.StreamPlaylistParser.isPlaylistUrl(streamItem.uriString, streamItem.mimeType)) {
                                            activePlaylistStream = streamItem
                                        } else {
                                            onPlayItem(streamItem)
                                        }
                                    },
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primaryContainer,
                                            modifier = Modifier.size(28.dp)
                                        ) {
                                            Box(contentAlignment = Alignment.Center) {
                                                Icon(
                                                    imageVector = if (streamItem.isVideo) Icons.Default.Videocam else Icons.Default.AudioFile,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }

                                        IconButton(
                                            onClick = { onDeleteStream(streamItem) },
                                            modifier = Modifier.size(24.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Delete,
                                                contentDescription = "Delete Stream",
                                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.8f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }

                                    Column {
                                        Text(
                                            text = streamItem.title,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = streamItem.uriString,
                                            fontSize = 10.sp,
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
        }

        if (bannedFolders.isNotEmpty()) {
            item(key = "hidden_folders_header") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Block,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Hidden Folders",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            items(bannedFolders, key = { "banned_$it" }) { folderName ->
                val isFullPath = folderName.startsWith("/")
                val displayName = if (isFullPath) java.io.File(folderName).name else folderName
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.25f)
                    )
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.FolderOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(24.dp)
                            )
                            Column {
                                Text(
                                    text = displayName,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer
                                )
                                Text(
                                    text = if (isFullPath) folderName else "/storage/emulated/0/$folderName",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.7f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Button(
                            onClick = {
                                viewModel.toggleBannedFolder(folderName)
                                android.widget.Toast.makeText(context, "Unhid $displayName", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Show", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }

        item(key = "recent_plays_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Restore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Recent Plays",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (historyList.isNotEmpty()) {
                    TextButton(
                        onClick = { viewModel.clearHistory() },
                        modifier = Modifier.testTag("clear_history_btn")
                    ) {
                        Text(
                            "Clear All",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }

        if (recentHistory.isEmpty()) {
            item(key = "recent_plays_empty") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.HistoryToggleOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                        Text(
                            "No recent playback sessions yet",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(recentHistory, key = { "more_hist_${it.uriString}" }) { history ->
                val media = remember(history) {
                    MediaEntity(
                        uriString = history.uriString,
                        title = history.title,
                        artist = "Unknown",
                        album = "History",
                        duration = history.duration,
                        size = 0,
                        dateAdded = history.lastPlayedTime,
                        isVideo = history.isVideo,
                        path = history.uriString,
                        mimeType = null
                    )
                }

                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onPlayItem(media) },
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (history.isVideo) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (history.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = if (history.isVideo) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = history.title,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )

                            val progressFraction = if (history.duration > 0) {
                                (history.progressMs.toFloat() / history.duration.toFloat()).coerceIn(0f, 1f)
                            } else 0f

                            LinearProgressIndicator(
                                progress = { progressFraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                            )
                        }

                        IconButton(
                            onClick = { viewModel.deleteHistory(history.uriString) },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Delete",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        item(key = "more_bottom_spacer") {
            Spacer(modifier = Modifier.height(72.dp))
        }
    }

    // Equalizer Quick Sheet
    if (showEqDialog) {
        val presets = MainViewModel.EQUALIZER_PRESETS
        val eqSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

        ModalBottomSheet(
            onDismissRequest = { showEqDialog = false },
            sheetState = eqSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text("Equalizer", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.setEqualizerEnabled(!isEqEnabled) }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Turn On Equalizer", fontWeight = FontWeight.Medium, fontSize = 14.sp)
                        Switch(
                            checked = isEqEnabled,
                            onCheckedChange = { viewModel.setEqualizerEnabled(it) }
                        )
                    }
                }

                Text("Presets", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.chunked(2).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                val isSelected = currentEqPreset == preset
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { viewModel.applyPreset(preset) },
                                    label = {
                                        Text(
                                            preset,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                        )
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }

                Button(
                    onClick = { showEqDialog = false },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Done", fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

@Composable
private fun UtilityCard(
    modifier: Modifier = Modifier,
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Card(
        modifier = modifier
            .height(96.dp)
            .clip(RoundedCornerShape(20.dp))
            .clickable { onClick() }
            .testTag(testTag),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f)
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = accentColor.copy(alpha = 0.18f),
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accentColor,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                Icon(
                    imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.size(18.dp)
                )
            }

            Column {
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = subtitle,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun DiagnosticRow(key: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = key,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
    }
}
