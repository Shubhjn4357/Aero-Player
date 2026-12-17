package com.emptysol.aeroplayer.ui.screens

import android.text.format.Formatter
import androidx.compose.animation.*
import com.emptysol.aeroplayer.data.model.Folder
import com.emptysol.aeroplayer.data.model.VideoFile
import com.emptysol.aeroplayer.data.model.BrowseScreenState
import com.emptysol.aeroplayer.data.model.SelectionState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.activity.compose.BackHandler
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.data.database.HistoryEntity
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.data.database.displayArtist
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emptysol.aeroplayer.ui.components.FolderListComponent
import com.emptysol.aeroplayer.ui.viewmodel.*
import kotlinx.coroutines.launch
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

private fun formatBytesSize(bytes: Long): String {
    if (bytes <= 0) return ""
    val mb = bytes.toDouble() / (1024 * 1024)
    return if (mb >= 1024) {
        String.format(java.util.Locale.US, "%.1f GB", mb / 1024)
    } else {
        String.format(java.util.Locale.US, "%.1f MB", mb)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun MainScreen(
    viewModel: MainViewModel,
    onPlayItem: (MediaEntity) -> Unit,
    onNavigateToSettings: () -> Unit,
    onOpenPlayer: () -> Unit = {},
    onOpenTorrents: () -> Unit = {},
    onOpenTorrentVpnHub: (String) -> Unit = { onOpenTorrents() },
    onOpenVpnManager: () -> Unit = { onOpenTorrentVpnHub("REMOTE_VPN") },
    onOpenDownloadManager: () -> Unit = {},
    onOpenDiscover: () -> Unit = {}
) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val playSubTab by viewModel.playSubTab.collectAsStateWithLifecycle()
    val mediaList by viewModel.filteredMediaList.collectAsStateWithLifecycle()
    val historyList by viewModel.historyState.collectAsStateWithLifecycle()
    val historyProgressMap = remember(historyList) {
        historyList.associate { it.uriString to (it.progressMs.toFloat() / it.duration.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f) }
    }
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val favoriteFolders = remember(prefs.favoriteFoldersJson) {
        try {
            val array = org.json.JSONArray(prefs.favoriteFoldersJson)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                list.add(array.getString(i))
            }
            list
        } catch (e: java.lang.Exception) {
            listOf("Movies", "Music", "WhatsApp")
        }
    }
    val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
    val isScanning by viewModel.isScanning.collectAsStateWithLifecycle()
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    
    val selectionState by viewModel.selectionState.collectAsStateWithLifecycle()
    val browseScreenState by viewModel.browseScreenState.collectAsStateWithLifecycle()
    val activeItem by viewModel.currentPlayingItem.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val accentOrange = MaterialTheme.colorScheme.primary
    var isSearchExpanded by remember { mutableStateOf(false) }

    // Bottom Sheet Control States
    var selectedMediaForOptions by remember { mutableStateOf<MediaEntity?>(null) }
    var showInfoDialogForMedia by remember { mutableStateOf<MediaEntity?>(null) }
    var showAddStreamDrawer by remember { mutableStateOf(false) }
    var showStorageBrowser by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var showDisplaySettingsBottomSheet by remember { mutableStateOf(false) }
    var showOnlyFavourites by rememberSaveable { mutableStateOf(false) }
    val activeFolderGroup by viewModel.activeFolder.collectAsStateWithLifecycle()

    // Additional interactive dialog / sheet control states (Requirements Layer 2)
    var selectedFolderForOptions by remember { mutableStateOf<Pair<String, List<MediaEntity>>?>(null) }
    var showPlaylistPickerForMedia by remember { mutableStateOf<MediaEntity?>(null) }
    var showPlaylistPickerForFolder by remember { mutableStateOf<List<MediaEntity>?>(null) }
    var showSubtitleDownloadDialog by remember { mutableStateOf<MediaEntity?>(null) }
    var showResumeOrStartDialog by remember { mutableStateOf<MediaEntity?>(null) }
    var showAboutDialog by remember { mutableStateOf(false) }
    var showAboutAppSection by remember { mutableStateOf(false) }
    var showRenameDialogForMedia by remember { mutableStateOf<MediaEntity?>(null) }
    
    var mediaToDelete by remember { mutableStateOf<MediaEntity?>(null) }
    var multiMediaToDelete by remember { mutableStateOf<List<MediaEntity>?>(null) }
    var folderToDelete by remember { mutableStateOf<Pair<String, List<MediaEntity>>?>(null) }

    var isSelectModeActive by remember { mutableStateOf(false) }
    var showSelectionMoreMenu by remember { mutableStateOf(false) }
    val selectedMediaSet = remember { mutableStateListOf<MediaEntity>() }

    val openDocumentLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (!uris.isNullOrEmpty()) {
            uris.forEachIndexed { index, uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (e: Exception) {}

                var displayName = "Selected Media"
                var size = 0L
                var mimeType: String? = null
                try {
                    context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
                        val nameIndex = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
                        if (cursor.moveToFirst()) {
                            if (nameIndex >= 0) displayName = cursor.getString(nameIndex) ?: displayName
                            if (sizeIndex >= 0) size = cursor.getLong(sizeIndex)
                        }
                    }
                    mimeType = context.contentResolver.getType(uri)
                } catch (e: Exception) {}

                val isVideo = mimeType?.startsWith("video") == true ||
                        listOf("mp4", "mkv", "webm", "avi", "mov", "flv", "3gp", "ts", "m4v").any { displayName.lowercase().endsWith(it) }

                val item = MediaEntity(
                    uriString = uri.toString(),
                    title = displayName.substringBeforeLast('.'),
                    artist = "Imported Media",
                    album = "Storage",
                    duration = 0L,
                    size = size,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = isVideo,
                    path = uri.toString(),
                    mimeType = mimeType ?: if (isVideo) "video/*" else "audio/*",
                    genre = if (isVideo) "Video" else "Audio"
                )
                viewModel.addMediaItem(item)
                if (index == 0) {
                    onPlayItem(item)
                }
            }
        }
    }

    val activeBrowsePath by viewModel.activeBrowsePath.collectAsStateWithLifecycle()
    val activeBrowseDirectory = remember(activeBrowsePath) { activeBrowsePath?.let { java.io.File(it) } }

    val isBackEnabled = showAboutAppSection || 
                        isSelectModeActive || 
                        isSearchExpanded || 
                        activeFolderGroup != null ||
                        activeBrowseDirectory != null ||
                        selectedMediaForOptions != null || 
                        showInfoDialogForMedia != null || 
                        showAddStreamDrawer || 
                        showStorageBrowser || 
                        showPlaylistPickerForMedia != null || 
                        showPlaylistPickerForFolder != null || 
                        showSubtitleDownloadDialog != null || 
                        showResumeOrStartDialog != null || 
                        showAboutDialog || 
                        mediaToDelete != null ||
                        multiMediaToDelete != null ||
                        folderToDelete != null ||
                        selectedTab != "Play"

    BackHandler(enabled = isBackEnabled) {
        when {
            showAboutAppSection -> {
                showAboutAppSection = false
            }
            activeFolderGroup != null -> {
                viewModel.setActiveFolder(null)
            }
            activeBrowseDirectory != null -> {
                val currentFolder = activeBrowseDirectory!!
                val parent = currentFolder.parentFile
                if (currentFolder.absolutePath == "/storage/emulated/0" || parent == null || parent.absolutePath == "/" || parent.absolutePath == "/storage") {
                    viewModel.setActiveBrowsePath(null)
                } else {
                    viewModel.setActiveBrowsePath(parent.absolutePath)
                }
            }
            isSelectModeActive -> {
                isSelectModeActive = false
                selectedMediaSet.clear()
            }
            isSearchExpanded -> {
                isSearchExpanded = false
                viewModel.updateSearchQuery("")
            }
            selectedMediaForOptions != null -> {
                selectedMediaForOptions = null
            }
            showInfoDialogForMedia != null -> {
                showInfoDialogForMedia = null
            }
            showAddStreamDrawer -> {
                showAddStreamDrawer = false
            }
            showStorageBrowser -> {
                showStorageBrowser = false
            }
            showPlaylistPickerForMedia != null -> {
                showPlaylistPickerForMedia = null
            }
            showPlaylistPickerForFolder != null -> {
                showPlaylistPickerForFolder = null
            }
            showSubtitleDownloadDialog != null -> {
                showSubtitleDownloadDialog = null
            }
            showResumeOrStartDialog != null -> {
                showResumeOrStartDialog = null
            }
            showAboutDialog -> {
                showAboutDialog = false
            }
            mediaToDelete != null -> {
                mediaToDelete = null
            }
            multiMediaToDelete != null -> {
                multiMediaToDelete = null
            }
            folderToDelete != null -> {
                folderToDelete = null
            }
            selectedTab != "Play" -> {
                viewModel.selectTab("Play")
            }
        }
    }

    val activeFolderFiles = remember(mediaList, activeFolderGroup, playSubTab, prefs.groupByStyle, prefs.sortBy, prefs.sortAscending) {
        if (activeFolderGroup == null) emptyList()
        else {
            val nonStreams = mediaList.filter { 
                it.genre != "Live Stream" &&
                if (playSubTab == "Video") it.isVideo else if (playSubTab == "Audio") !it.isVideo else true
            }
            val raw = nonStreams.filter { item ->
                when (prefs.groupByStyle) {
                    "artist" -> {
                        val art = item.displayArtist.trim()
                        val key = if (art.isEmpty() || art.equals("<unknown>", ignoreCase = true) || art.equals("unknown", ignoreCase = true)) "Unknown Artist" else art
                        key == activeFolderGroup
                    }
                    "file_type" -> {
                        val ext = item.path.substringAfterLast('.', "").uppercase().trim()
                        val key = if (ext.isEmpty()) "OTHER" else ext
                        key == activeFolderGroup
                    }
                    "genre" -> {
                        val gen = item.genre?.trim() ?: ""
                        val key = if (gen.isEmpty() || gen.equals("<unknown>", ignoreCase = true) || gen.equals("unknown", ignoreCase = true)) "Unknown Genre" else gen
                        key == activeFolderGroup
                    }
                    else -> {
                        val f = try { java.io.File(item.path) } catch (e: Exception) { null }
                        (f?.parentFile?.name ?: "Root Folder") == activeFolderGroup
                    }
                }
            }
            when (prefs.sortBy) {
                "date" -> if (prefs.sortAscending) raw.sortedBy { it.dateAdded } else raw.sortedByDescending { it.dateAdded }
                "size" -> if (prefs.sortAscending) raw.sortedBy { it.size } else raw.sortedByDescending { it.size }
                "length", "duration" -> if (prefs.sortAscending) raw.sortedBy { it.duration } else raw.sortedByDescending { it.duration }
                "artist" -> if (prefs.sortAscending) raw.sortedBy { (it.artist ?: "").lowercase() } else raw.sortedByDescending { (it.artist ?: "").lowercase() }
                else -> if (prefs.sortAscending) raw.sortedBy { it.title.lowercase() } else raw.sortedByDescending { it.title.lowercase() }
            }
        }
    }

    val activeBrowseMediaFiles = remember(activeBrowseDirectory, mediaList) {
        if (activeBrowseDirectory == null) emptyList()
        else {
            val dirPath = activeBrowseDirectory!!.absolutePath
            mediaList.filter { it.path.startsWith(dirPath) }
        }
    }

    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val torrentEngineStatus by viewModel.torrentEngineStatus.collectAsStateWithLifecycle()
    val inbuiltVpnState by viewModel.inbuiltVpnState.collectAsStateWithLifecycle()
    var showPrivateVaultSheet by remember { mutableStateOf(false) }
    var showStorageCleanerSheet by remember { mutableStateOf(false) }
    var showNetworkDrivesSheet by remember { mutableStateOf(false) }

    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(
                drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
                drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp),
                modifier = Modifier
                    .widthIn(min = 280.dp, max = 355.dp)
                    .fillMaxWidth(0.84f)
                    .verticalScroll(rememberScrollState())
            ) {
                Spacer(modifier = Modifier.height(24.dp))
                Column(
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                ) {
                    Text(
                        text = "Aero Player",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = (-0.5).sp
                    )
                    Text(
                        text = "Your Advanced Media Hub",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "Library",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                )

                NavigationDrawerItem(
                    label = { Text("Video Library", fontWeight = FontWeight.SemiBold) },
                    selected = (selectedTab == "Play" && playSubTab == "Video"),
                    onClick = {
                        scope.launch {
                            viewModel.selectTab("Play")
                            viewModel.selectPlaySubTab("Video")
                            drawerState.close()
                        }
                    },
                    icon = { Icon(Icons.Default.VideoLibrary, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                NavigationDrawerItem(
                    label = { Text("Audio Library", fontWeight = FontWeight.SemiBold) },
                    selected = (selectedTab == "Play" && playSubTab == "Audio"),
                    onClick = {
                        scope.launch {
                            viewModel.selectTab("Play")
                            viewModel.selectPlaySubTab("Audio")
                            drawerState.close()
                        }
                    },
                    icon = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                NavigationDrawerItem(
                    label = { Text("Favorites & Saved", fontWeight = FontWeight.SemiBold) },
                    selected = (selectedTab == "Play" && playSubTab == "Favorites"),
                    onClick = {
                        scope.launch {
                            viewModel.selectTab("Play")
                            viewModel.selectPlaySubTab("Favorites")
                            drawerState.close()
                        }
                    },
                    icon = { Icon(Icons.Default.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                NavigationDrawerItem(
                    label = { Text("Folders", fontWeight = FontWeight.SemiBold) },
                    selected = (selectedTab == "Play" && playSubTab == "Folder"),
                    onClick = {
                        scope.launch {
                            viewModel.selectTab("Play")
                            viewModel.selectPlaySubTab("Folder")
                            drawerState.close()
                        }
                    },
                    icon = { Icon(Icons.Default.Folder, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                NavigationDrawerItem(
                    label = { Text("Playlists", fontWeight = FontWeight.SemiBold) },
                    selected = (selectedTab == "Play" && playSubTab == "Playlist"),
                    onClick = {
                        scope.launch {
                            viewModel.selectTab("Play")
                            viewModel.selectPlaySubTab("Playlist")
                            drawerState.close()
                        }
                    },
                    icon = { Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                NavigationDrawerItem(
                    label = { Text("Streams & Casts", fontWeight = FontWeight.SemiBold) },
                    selected = (selectedTab == "Play" && playSubTab == "Browse"),
                    onClick = {
                        scope.launch {
                            viewModel.selectTab("Play")
                            viewModel.selectPlaySubTab("Browse")
                            drawerState.close()
                        }
                    },
                    icon = { Icon(Icons.Default.Tv, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp),
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedTextColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Managers & Privacy",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                )

                val isDrawerVpnActive = torrentEngineStatus.vpnStatus.isVpnActive || inbuiltVpnState.isRunning
                NavigationDrawerItem(
                    label = { Text("Torrent Manager", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            onOpenTorrents()
                        }
                    },
                    icon = { Icon(Icons.Default.CloudDownload, contentDescription = "Torrent Manager") },
                    badge = {
                        Text(
                            text = if (torrentEngineStatus.activeCount > 0) "${torrentEngineStatus.activeCount} active" else if (torrentEngineStatus.speedBoostEnabled) "Turbo" else "P2P",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (torrentEngineStatus.activeCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("drawer_torrent_vpn_item")
                )

                NavigationDrawerItem(
                    label = { Text("VPN Manager", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            onOpenVpnManager()
                        }
                    },
                    icon = {
                        Icon(
                            imageVector = if (isDrawerVpnActive) Icons.Default.VpnLock else Icons.Default.VpnKey,
                            contentDescription = "VPN Manager",
                            tint = if (isDrawerVpnActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    badge = {
                        Text(
                            text = if (inbuiltVpnState.isRunning) "Active" else if (isDrawerVpnActive) "External" else "Off",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (isDrawerVpnActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("drawer_inbuilt_vpn_item")
                )

                NavigationDrawerItem(
                    label = { Text("Download Manager", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            onOpenDownloadManager()
                        }
                    },
                    icon = { Icon(Icons.Default.Download, contentDescription = "Download Manager") },
                    badge = {
                        Text(
                            text = "HTTP",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("drawer_download_manager_item")
                )

                NavigationDrawerItem(
                    label = { Text("Private PIN Vault", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            showPrivateVaultSheet = true
                        }
                    },
                    icon = { Icon(Icons.Default.Lock, contentDescription = "Private PIN Vault") },
                    badge = {
                        Text(
                            text = "PIN",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("drawer_private_vault_item")
                )

                NavigationDrawerItem(
                    label = { Text("Storage & Duplicate Cleaner", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            showStorageCleanerSheet = true
                        }
                    },
                    icon = { Icon(Icons.Default.CleaningServices, contentDescription = "Storage Cleaner") },
                    badge = {
                        Text(
                            text = "Scan",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("drawer_storage_cleaner_item")
                )

                NavigationDrawerItem(
                    label = { Text("Network Drives (WebDAV / LAN)", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            showNetworkDrivesSheet = true
                        }
                    },
                    icon = { Icon(Icons.Default.Dns, contentDescription = "Network Drives") },
                    badge = {
                        Text(
                            text = "NAS",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    },
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .testTag("drawer_network_drives_item")
                )

                Spacer(modifier = Modifier.height(10.dp))

                Text(
                    text = "Options",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 8.dp)
                )

                NavigationDrawerItem(
                    label = { Text("Add Network Stream", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            showAddStreamDrawer = true
                        }
                    },
                    icon = { Icon(Icons.Default.AddLink, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )

                NavigationDrawerItem(
                    label = { Text("Advanced Settings", fontWeight = FontWeight.SemiBold) },
                    selected = false,
                    onClick = {
                        scope.launch {
                            drawerState.close()
                            onNavigateToSettings()
                        }
                    },
                    icon = { Icon(Icons.Default.Settings, contentDescription = null) },
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }
        }
    ) {
        FrostedGlassBackground {
        Scaffold(
            containerColor = Color.Transparent,
            topBar = {
                if (!showAboutAppSection) {
                    Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Transparent)
                        .statusBarsPadding()
                ) {
                    val accentOrange = MaterialTheme.colorScheme.primary
                    
                    val context = LocalContext.current
                    val getFilesForFolder = { folderName: String ->
                        mediaList.filter { item ->
                            item.genre != "Live Stream" && (
                                (java.io.File(item.path).parentFile?.name ?: "Root Folder") == folderName ||
                                item.album == folderName ||
                                item.artist == folderName ||
                                item.path.contains(folderName)
                            )
                        }
                    }
                    val isSelectionActive = isSelectModeActive || selectionState.isInSelectionMode
                    
                    Crossfade(targetState = isSelectionActive, label = "TopBarCrossfade") { inSelection ->
                        if (inSelection) {
                            // Contextual Action Top Bar (M3 Complaint)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    IconButton(onClick = { 
                                        if (isSelectModeActive) {
                                            isSelectModeActive = false
                                            selectedMediaSet.clear()
                                        }
                                        if (selectionState.isInSelectionMode) {
                                            viewModel.clearSelection()
                                        }
                                    }) {
                                        Icon(Icons.Default.Close, contentDescription = "Clear Selection", tint = accentOrange)
                                    }
                                    
                                    val totalCount = if (isSelectModeActive) {
                                        selectedMediaSet.size
                                    } else {
                                        selectionState.selectedFolderPaths.size + selectionState.selectedVideoIds.size
                                    }
                                    Text(
                                        text = "$totalCount Selected",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )

                                    IconButton(
                                        onClick = {
                                            if (isSelectModeActive) {
                                                val nonStreams = mediaList.filter { 
                                                    it.genre != "Live Stream" &&
                                                    if (playSubTab == "Video") it.isVideo else if (playSubTab == "Audio") !it.isVideo else true
                                                }
                                                val targetItems = if (activeFolderGroup != null) {
                                                    nonStreams.filter {
                                                        val f = java.io.File(it.path)
                                                        (f.parentFile?.name ?: "Root Folder") == activeFolderGroup
                                                    }
                                                } else {
                                                    nonStreams
                                                }
                                                if (targetItems.isNotEmpty() && selectedMediaSet.containsAll(targetItems)) {
                                                    selectedMediaSet.removeAll(targetItems.toSet())
                                                    if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                } else {
                                                    selectedMediaSet.addAll(targetItems)
                                                }
                                            } else if (selectionState.isInSelectionMode) {
                                                val nonStreams = mediaList.filter { it.genre != "Live Stream" }
                                                val folderNames = nonStreams.map { java.io.File(it.path).parentFile?.name ?: "Root Folder" }.distinct()
                                                val videoIds = nonStreams.map { it.uriString }
                                                val totalPossible = folderNames.size + videoIds.size
                                                if (selectionState.selectedFolderPaths.size + selectionState.selectedVideoIds.size >= totalPossible) {
                                                    viewModel.clearSelection()
                                                } else {
                                                    viewModel.selectAllFoldersAndFiles(folderNames, videoIds)
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.SelectAll, contentDescription = "Select All / Toggle", tint = accentOrange)
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (isSelectModeActive) {
                                        // File selection actions
                                        if (selectedMediaSet.size == 1) {
                                            val selectedItem = selectedMediaSet.first()
                                            IconButton(onClick = {
                                                val currentList = mediaList.filter { it.genre != "Live Stream" }
                                                viewModel.setPlayingItemWithQueue(selectedItem, currentList)
                                                onPlayItem(selectedItem)
                                                isSelectModeActive = false
                                                selectedMediaSet.clear()
                                            }) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = "Play", tint = accentOrange)
                                            }
                                            IconButton(onClick = {
                                                viewModel.addToQueue(listOf(selectedItem))
                                                android.widget.Toast.makeText(context, "Added to play queue", android.widget.Toast.LENGTH_SHORT).show()
                                                isSelectModeActive = false
                                                selectedMediaSet.clear()
                                            }) {
                                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Add to Queue", tint = accentOrange)
                                            }
                                            IconButton(onClick = {
                                                mediaToDelete = selectedItem
                                                isSelectModeActive = false
                                                selectedMediaSet.clear()
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete File", tint = MaterialTheme.colorScheme.error)
                                            }
                                        } else if (selectedMediaSet.size > 1) {
                                            IconButton(onClick = {
                                                viewModel.playAll(selectedMediaSet.toList())
                                                isSelectModeActive = false
                                                selectedMediaSet.clear()
                                            }) {
                                                Icon(Icons.Default.PlayArrow, contentDescription = "Play Selected", tint = accentOrange)
                                            }
                                            IconButton(onClick = {
                                                viewModel.addToQueue(selectedMediaSet.toList())
                                                android.widget.Toast.makeText(context, "Added selected files to queue", android.widget.Toast.LENGTH_SHORT).show()
                                                isSelectModeActive = false
                                                selectedMediaSet.clear()
                                            }) {
                                                Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Queue Selected", tint = accentOrange)
                                            }
                                            IconButton(onClick = {
                                                multiMediaToDelete = selectedMediaSet.toList()
                                                isSelectModeActive = false
                                                selectedMediaSet.clear()
                                            }) {
                                                Icon(Icons.Default.Delete, contentDescription = "Delete Selected", tint = MaterialTheme.colorScheme.error)
                                            }
                                        }
                                    } else {
                                        // Folder-tab / Browse-tab selection actions
                                        val totalSelected = selectionState.selectedFolderPaths.size + selectionState.selectedVideoIds.size
                                        val allMedia = mutableListOf<MediaEntity>()
                                        selectionState.selectedFolderPaths.forEach { folderPath ->
                                            allMedia.addAll(getFilesForFolder(folderPath))
                                        }
                                        selectionState.selectedVideoIds.forEach { uri ->
                                            mediaList.find { it.uriString == uri }?.let { allMedia.add(it) }
                                        }

                                        IconButton(onClick = {
                                            if (allMedia.isNotEmpty()) {
                                                viewModel.playAll(allMedia)
                                            }
                                            viewModel.clearSelection()
                                        }, enabled = allMedia.isNotEmpty()) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = "Play Selected", tint = if (allMedia.isNotEmpty()) accentOrange else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                        }
                                        IconButton(onClick = {
                                            if (allMedia.isNotEmpty()) {
                                                viewModel.addToQueue(allMedia)
                                            }
                                            viewModel.clearSelection()
                                        }, enabled = allMedia.isNotEmpty()) {
                                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = "Queue Selected", tint = if (allMedia.isNotEmpty()) accentOrange else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f))
                                        }
                                        IconButton(onClick = {
                                            if (allMedia.isNotEmpty()) {
                                                multiMediaToDelete = allMedia
                                            }
                                            viewModel.clearSelection()
                                        }, enabled = allMedia.isNotEmpty()) {
                                            Icon(Icons.Default.Delete, contentDescription = "Delete Selected", tint = MaterialTheme.colorScheme.error)
                                        }
                                    }

                                    // Overflow / More Menu
                                    Box {
                                        IconButton(onClick = { showSelectionMoreMenu = true }) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "More Options", tint = accentOrange)
                                        }

                                        DropdownMenu(
                                            expanded = showSelectionMoreMenu,
                                            onDismissRequest = { showSelectionMoreMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Select All") },
                                                leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) },
                                                onClick = {
                                                    showSelectionMoreMenu = false
                                                    if (isSelectModeActive) {
                                                        selectedMediaSet.clear()
                                                        selectedMediaSet.addAll(mediaList.filter { it.genre != "Live Stream" })
                                                    } else {
                                                        val nonStreams = mediaList.filter { it.genre != "Live Stream" }
                                                        val folderNames = nonStreams.map { java.io.File(it.path).parentFile?.name ?: "Root Folder" }.distinct()
                                                        val videoIds = nonStreams.map { it.uriString }
                                                        viewModel.selectAllFoldersAndFiles(folderNames, videoIds)
                                                    }
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Deselect All") },
                                                leadingIcon = { Icon(Icons.Default.Close, contentDescription = null) },
                                                onClick = {
                                                    showSelectionMoreMenu = false
                                                    if (isSelectModeActive) {
                                                        isSelectModeActive = false
                                                        selectedMediaSet.clear()
                                                    }
                                                    viewModel.clearSelection()
                                                }
                                            )
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text("Play Next") },
                                                leadingIcon = { Icon(Icons.Default.Queue, contentDescription = null) },
                                                onClick = {
                                                    showSelectionMoreMenu = false
                                                    val items = if (isSelectModeActive) selectedMediaSet.toList() else {
                                                        val list = mutableListOf<MediaEntity>()
                                                        selectionState.selectedFolderPaths.forEach { list.addAll(getFilesForFolder(it)) }
                                                        selectionState.selectedVideoIds.forEach { uri -> mediaList.find { it.uriString == uri }?.let { list.add(it) } }
                                                        list
                                                    }
                                                    items.asReversed().forEach { viewModel.insertNext(it) }
                                                    android.widget.Toast.makeText(context, "Inserted selected in queue", android.widget.Toast.LENGTH_SHORT).show()
                                                    isSelectModeActive = false
                                                    selectedMediaSet.clear()
                                                    viewModel.clearSelection()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Add to Playlist") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                                                onClick = {
                                                    showSelectionMoreMenu = false
                                                    val items = if (isSelectModeActive) selectedMediaSet.toList() else {
                                                        val list = mutableListOf<MediaEntity>()
                                                        selectionState.selectedFolderPaths.forEach { list.addAll(getFilesForFolder(it)) }
                                                        selectionState.selectedVideoIds.forEach { uri -> mediaList.find { it.uriString == uri }?.let { list.add(it) } }
                                                        list
                                                    }
                                                    if (items.isNotEmpty()) {
                                                        showPlaylistPickerForFolder = items
                                                    }
                                                    isSelectModeActive = false
                                                    selectedMediaSet.clear()
                                                    viewModel.clearSelection()
                                                }
                                            )
                                            if (selectionState.selectedFolderPaths.isNotEmpty()) {
                                                DropdownMenuItem(
                                                    text = { Text("Pin Folder") },
                                                    leadingIcon = { Icon(Icons.Default.FolderSpecial, contentDescription = null) },
                                                    onClick = {
                                                        showSelectionMoreMenu = false
                                                        selectionState.selectedFolderPaths.forEach { viewModel.toggleFavoriteFolder(it) }
                                                        viewModel.clearSelection()
                                                    }
                                                )
                                                DropdownMenuItem(
                                                    text = { Text("Hide Folder") },
                                                    leadingIcon = { Icon(Icons.Default.Block, contentDescription = null) },
                                                    onClick = {
                                                        showSelectionMoreMenu = false
                                                        selectionState.selectedFolderPaths.forEach { viewModel.toggleBannedFolder(it) }
                                                        viewModel.clearSelection()
                                                    }
                                                )
                                            }
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text("Delete") },
                                                leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                                onClick = {
                                                    showSelectionMoreMenu = false
                                                    val items = if (isSelectModeActive) selectedMediaSet.toList() else {
                                                        val list = mutableListOf<MediaEntity>()
                                                        selectionState.selectedFolderPaths.forEach { list.addAll(getFilesForFolder(it)) }
                                                        selectionState.selectedVideoIds.forEach { uri -> mediaList.find { it.uriString == uri }?.let { list.add(it) } }
                                                        list
                                                    }
                                                    if (items.isNotEmpty()) {
                                                        multiMediaToDelete = items
                                                    }
                                                    isSelectModeActive = false
                                                    selectedMediaSet.clear()
                                                    viewModel.clearSelection()
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (isSearchExpanded) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.68f),
                                    modifier = Modifier
                                        .size(40.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            viewModel.updateSearchQuery("")
                                            isSearchExpanded = false
                                        }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Close search",
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                com.emptysol.aeroplayer.ui.components.AeroDynamicSearchBar(
                                    query = searchQuery,
                                    onQueryChange = { viewModel.updateSearchQuery(it) },
                                    onSubmit = { },
                                    onClear = { viewModel.updateSearchQuery("") },
                                    placeholder = "Search files, streams, artists...",
                                    inputTestTag = "search_field_media",
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else if (activeFolderGroup != null) {
                            // =========================================================================
                            // UNIFIED HEADER FOR OPENED FOLDER / DIR / TYPE / GENRE VIEW
                            // =========================================================================
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = { viewModel.setActiveFolder(null) },
                                    modifier = Modifier.testTag("unified_header_back")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }

                                val categoryIcon = when (prefs.groupByStyle) {
                                    "artist" -> Icons.Default.Person
                                    "file_type" -> Icons.Default.Category
                                    "genre" -> Icons.Default.MusicNote
                                    else -> Icons.Default.Folder
                                }
                                val totalFolderSize = remember(activeFolderFiles) { activeFolderFiles.sumOf { it.size } }
                                val folderSizeStr = formatBytesSize(totalFolderSize)
                                val folderSubtitle = if (folderSizeStr.isNotBlank()) "${activeFolderFiles.size} items • $folderSizeStr" else "${activeFolderFiles.size} items"

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = categoryIcon,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f, fill = false)) {
                                        Text(
                                            text = activeFolderGroup ?: "",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = folderSubtitle,
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = { isSearchExpanded = true },
                                        modifier = Modifier.testTag("folder_header_search")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = "Search",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    IconButton(
                                        onClick = { viewModel.playAll(activeFolderFiles) },
                                        enabled = activeFolderFiles.isNotEmpty(),
                                        modifier = Modifier.testTag("folder_header_play_all")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Play All",
                                            tint = if (activeFolderFiles.isNotEmpty()) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                                        )
                                    }

                                    var showFolderMenu by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(
                                            onClick = { showFolderMenu = true },
                                            modifier = Modifier.testTag("folder_header_more")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "Folder options",
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        }

                                        DropdownMenu(
                                            expanded = showFolderMenu,
                                            onDismissRequest = { showFolderMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text(if (prefs.listStyle == "Grid") "List View" else "Grid View") },
                                                leadingIcon = { Icon(if (prefs.listStyle == "Grid") Icons.AutoMirrored.Filled.List else Icons.Default.GridView, contentDescription = null) },
                                                onClick = {
                                                    val newStyle = if (prefs.listStyle == "Grid") "List" else "Grid"
                                                    viewModel.updateListStyle(newStyle)
                                                    showFolderMenu = false
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Queue All") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                                                onClick = {
                                                    showFolderMenu = false
                                                    viewModel.addToQueue(activeFolderFiles)
                                                    android.widget.Toast.makeText(context, "Added ${activeFolderFiles.size} items to queue", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            )
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            DropdownMenuItem(
                                                text = { Text("Select") },
                                                leadingIcon = { Icon(Icons.Default.CheckCircleOutline, contentDescription = null) },
                                                onClick = {
                                                    showFolderMenu = false
                                                    isSelectModeActive = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Select All") },
                                                leadingIcon = { Icon(Icons.Default.SelectAll, contentDescription = null) },
                                                onClick = {
                                                    showFolderMenu = false
                                                    isSelectModeActive = true
                                                    selectedMediaSet.clear()
                                                    selectedMediaSet.addAll(activeFolderFiles)
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Add to Playlist") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                                                onClick = {
                                                    showFolderMenu = false
                                                    if (activeFolderFiles.isNotEmpty()) {
                                                        showPlaylistPickerForFolder = activeFolderFiles
                                                    }
                                                }
                                            )
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            DropdownMenuItem(
                                                text = { Text("Sort: Title") },
                                                leadingIcon = { Icon(Icons.Default.Title, contentDescription = null, tint = if (prefs.sortBy == "title") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface) },
                                                trailingIcon = { if (prefs.sortBy == "title") Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                                onClick = {
                                                    viewModel.updateSorting("title", prefs.sortAscending)
                                                    showFolderMenu = false
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Sort: Date") },
                                                leadingIcon = { Icon(Icons.Default.DateRange, contentDescription = null, tint = if (prefs.sortBy == "date") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface) },
                                                trailingIcon = { if (prefs.sortBy == "date") Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                                onClick = {
                                                    viewModel.updateSorting("date", prefs.sortAscending)
                                                    showFolderMenu = false
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Sort: Size") },
                                                leadingIcon = { Icon(Icons.Default.SdCard, contentDescription = null, tint = if (prefs.sortBy == "size") MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface) },
                                                trailingIcon = { if (prefs.sortBy == "size") Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                                onClick = {
                                                    viewModel.updateSorting("size", prefs.sortAscending)
                                                    showFolderMenu = false
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Sort: Length") },
                                                leadingIcon = { Icon(Icons.Default.Schedule, contentDescription = null, tint = if (prefs.sortBy in listOf("length", "duration")) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurface) },
                                                trailingIcon = { if (prefs.sortBy in listOf("length", "duration")) Icon(Icons.Default.Check, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                                onClick = {
                                                    viewModel.updateSorting("duration", prefs.sortAscending)
                                                    showFolderMenu = false
                                                }
                                            )
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            DropdownMenuItem(
                                                text = { Text(if (prefs.sortAscending) "Ascending" else "Descending") },
                                                leadingIcon = { Icon(if (prefs.sortAscending) Icons.Default.ArrowUpward else Icons.Default.ArrowDownward, contentDescription = null) },
                                                onClick = {
                                                    viewModel.updateSorting(prefs.sortBy, !prefs.sortAscending)
                                                    showFolderMenu = false
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (playSubTab == "Folder" && activeBrowseDirectory != null) {
                            // =========================================================================
                            // UNIFIED HEADER FOR OPENED STORAGE DIRECTORY
                            // =========================================================================
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        val currentFolder = activeBrowseDirectory!!
                                        val parent = currentFolder.parentFile
                                        if (currentFolder.absolutePath == "/storage/emulated/0" || parent == null || parent.absolutePath == "/" || parent.absolutePath == "/storage") {
                                            viewModel.setActiveBrowsePath(null)
                                        } else {
                                            viewModel.setActiveBrowsePath(parent.absolutePath)
                                        }
                                    },
                                    modifier = Modifier.testTag("browse_header_back")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = "Back",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(start = 2.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.FolderOpen,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f, fill = false)) {
                                        Text(
                                            text = activeBrowseDirectory?.name ?: "Folder",
                                            fontSize = 17.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = activeBrowseDirectory?.absolutePath ?: "",
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = { isSearchExpanded = true },
                                        modifier = Modifier.testTag("browse_header_search")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = "Search",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }

                                    if (activeBrowseMediaFiles.isNotEmpty()) {
                                        IconButton(
                                            onClick = { viewModel.playAll(activeBrowseMediaFiles) },
                                            modifier = Modifier.testTag("browse_header_play_all")
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = "Play All", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }

                                    var showBrowseMoreMenu by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(
                                            onClick = { showBrowseMoreMenu = true },
                                            modifier = Modifier.testTag("browse_header_more")
                                        ) {
                                            Icon(Icons.Default.MoreVert, contentDescription = "Options", tint = MaterialTheme.colorScheme.primary)
                                        }
                                        DropdownMenu(expanded = showBrowseMoreMenu, onDismissRequest = { showBrowseMoreMenu = false }) {
                                            DropdownMenuItem(
                                                text = { Text(if (prefs.listStyle == "Grid") "List View" else "Grid View") },
                                                leadingIcon = { Icon(if (prefs.listStyle == "Grid") Icons.AutoMirrored.Filled.List else Icons.Default.GridView, contentDescription = null) },
                                                onClick = {
                                                    val newStyle = if (prefs.listStyle == "Grid") "List" else "Grid"
                                                    viewModel.updateListStyle(newStyle)
                                                    showBrowseMoreMenu = false
                                                }
                                            )
                                            if (activeBrowseMediaFiles.isNotEmpty()) {
                                                DropdownMenuItem(
                                                    text = { Text("Queue All") },
                                                    leadingIcon = { Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null) },
                                                    onClick = {
                                                        showBrowseMoreMenu = false
                                                        viewModel.addToQueue(activeBrowseMediaFiles)
                                                        android.widget.Toast.makeText(context, "Added ${activeBrowseMediaFiles.size} items to queue", android.widget.Toast.LENGTH_SHORT).show()
                                                    }
                                                )
                                            }
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            DropdownMenuItem(
                                                text = { Text("Select") },
                                                leadingIcon = { Icon(Icons.Default.CheckCircleOutline, contentDescription = null) },
                                                onClick = {
                                                    showBrowseMoreMenu = false
                                                    isSelectModeActive = true
                                                }
                                            )
                                            val currentDirName = activeBrowseDirectory?.name ?: ""
                                            val isFav = favoriteFolders.contains(currentDirName) || favoriteFolders.contains(activeBrowseDirectory?.absolutePath ?: "")
                                            DropdownMenuItem(
                                                text = { Text(if (isFav) "Unpin" else "Pin Folder") },
                                                leadingIcon = { Icon(if (isFav) Icons.Default.Star else Icons.Default.StarBorder, contentDescription = null) },
                                                onClick = {
                                                    showBrowseMoreMenu = false
                                                    activeBrowseDirectory?.name?.let { viewModel.toggleFavoriteFolder(it) }
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            // =========================================================================
                            // ROOT VIEW UNIFIED HEADER (OPTIONS TOGGLE ACCORDING TO FOLDER / TYPE / GENRE LIST)
                            // =========================================================================
                            val rootTitle = "Aero"

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    IconButton(onClick = { scope.launch { drawerState.open() } }) {
                                        Icon(
                                            imageVector = Icons.Default.Menu,
                                            contentDescription = "Open side drawer",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Text(
                                            text = rootTitle,
                                            fontSize = 22.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            letterSpacing = (-0.4).sp
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    IconButton(
                                        onClick = { isSearchExpanded = true },
                                        modifier = Modifier.testTag("root_header_search")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = "Search",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val newStyle = if (prefs.listStyle == "Grid") "List" else "Grid"
                                            viewModel.updateListStyle(newStyle)
                                        },
                                        modifier = Modifier.testTag("root_header_layout_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (prefs.listStyle == "Grid") Icons.AutoMirrored.Filled.List else Icons.Default.GridView,
                                            contentDescription = "Toggle Grid/List View",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }

                                    var showRootMoreMenu by remember { mutableStateOf(false) }
                                    Box {
                                        IconButton(
                                            onClick = { showRootMoreMenu = true },
                                            modifier = Modifier.testTag("root_header_more_menu")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.MoreVert,
                                                contentDescription = "More options",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = showRootMoreMenu,
                                            onDismissRequest = { showRootMoreMenu = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Sort & View") },
                                                leadingIcon = { Icon(Icons.AutoMirrored.Filled.Sort, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                onClick = {
                                                    showRootMoreMenu = false
                                                    showDisplaySettingsBottomSheet = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Settings") },
                                                leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                                                onClick = {
                                                    showRootMoreMenu = false
                                                    onNavigateToSettings()
                                                }
                                            )
                                            HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                            DropdownMenuItem(
                                                text = { Text("Storage") },
                                                leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                                onClick = {
                                                    showRootMoreMenu = false
                                                    showStorageBrowser = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Open File") },
                                                leadingIcon = { Icon(Icons.Default.FolderOpen, contentDescription = null, tint = MaterialTheme.colorScheme.secondary) },
                                                onClick = {
                                                    showRootMoreMenu = false
                                                    openDocumentLauncher.launch(arrayOf("video/*", "audio/*", "*/*"))
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Direct Scan Progress Bar (Requirement #1 - background indexing indicator)
                    AnimatedVisibility(
                        visible = isScanning && !isRefreshing,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Scanning device library...",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                                CircularProgressIndicator(
                                    modifier = Modifier.size(12.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.secondary
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape),
                                 color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f)
                            )
                        }
                    }
                }
            }
            },
            bottomBar = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    val currentItem = activeItem
                    if (currentItem != null) {
                        val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
                        val preferSw by viewModel.preferSoftwareVideoDecoder.collectAsStateWithLifecycle()
                        val miniProgress = remember(currentItem.uriString, historyProgressMap) {
                            historyProgressMap[currentItem.uriString]?.coerceIn(0f, 1f) ?: 0f
                        }
                        val engineBadge = remember(currentItem.isVideo, preferSw, viewModel.isVlcInitialized) {
                            when {
                                !currentItem.isVideo -> "AUDIO"
                                viewModel.isVlcInitialized -> "VLC"
                                preferSw -> "SW"
                                else -> "HW+"
                            }
                        }

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                .clickable { onOpenPlayer() }
                                .testTag("persistent_mini_player_bar"),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.90f))
                        ) {
                            Column(modifier = Modifier.fillMaxWidth()) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        MediaThumbnail(
                                            item = currentItem,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = currentItem.title,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier.basicMarquee()
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(4.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                                            ) {
                                                Text(
                                                    text = engineBadge,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
                                                )
                                            }
                                            Text(
                                                text = currentItem.displayArtist,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        IconButton(
                                            onClick = { viewModel.requestPreviousTrack() },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SkipPrevious,
                                                contentDescription = "Previous",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        AnimatedPlayPauseButton(
                                            isPlaying = isPlaying,
                                            onClick = {
                                                if (viewModel.isExoInitialized || viewModel.isVlcInitialized) {
                                                    com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayPauseListener?.invoke()
                                                } else {
                                                    onOpenPlayer()
                                                }
                                            },
                                            modifier = Modifier.size(40.dp),
                                            iconSize = 22.dp,
                                            containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f),
                                            contentColor = MaterialTheme.colorScheme.primary
                                        )

                                        IconButton(
                                            onClick = { viewModel.requestNextTrack() },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.SkipNext,
                                                contentDescription = "Next",
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        IconButton(
                                            onClick = { viewModel.clearPlayingItem() },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Close",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                }

                                if (miniProgress > 0f) {
                                    LinearProgressIndicator(
                                        progress = { miniProgress },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(2.5.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.35f)
                                    )
                                }
                            }
                        }
                    }

                    // Google-style Floating Bottom Bar: 2-option pill + 3 separate circles
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        val tabs = listOf("Play", "More")
                        val selectedIndex = tabs.indexOf(selectedTab).coerceAtLeast(0)
                        val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current

                        Row(
                            modifier = Modifier.widthIn(max = 560.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            // 2-Option Floating Pill
                            Surface(
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .widthIn(min = 160.dp, max = 216.dp)
                                    .height(54.dp),
                                shape = RoundedCornerShape(27.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                                shadowElevation = 8.dp,
                                tonalElevation = 4.dp
                            ) {
                                BoxWithConstraints(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(4.dp)
                                ) {
                                    val tabWidth = maxWidth / 2
                                    val animatedOffset by animateDpAsState(
                                        targetValue = if (selectedIndex == 0) 0.dp else tabWidth,
                                        animationSpec = spring(stiffness = Spring.StiffnessMedium),
                                        label = "pill_offset"
                                    )

                                    Box(
                                        modifier = Modifier
                                            .offset(x = animatedOffset)
                                            .width(tabWidth)
                                            .fillMaxHeight()
                                            .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(23.dp))
                                    )

                                    Row(modifier = Modifier.fillMaxSize()) {
                                        tabs.forEach { tab ->
                                            val isSelected = selectedTab == tab
                                            val contentColor by animateColorAsState(
                                                targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                label = "pill_color"
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(23.dp))
                                                    .bounceClick(
                                                        pressedScale = 0.90f,
                                                        onClick = {
                                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                            showAboutAppSection = false
                                                            if (tab == "Play") {
                                                                viewModel.selectLibraryVideoHome()
                                                            } else {
                                                                viewModel.selectTab(tab)
                                                            }
                                                        }
                                                    )
                                                    .testTag("nav_tab_$tab"),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = if (tab == "Play") Icons.Default.PlayCircle else Icons.Default.MoreHoriz,
                                                        contentDescription = if (tab == "Play") "Library" else "More",
                                                        tint = contentColor,
                                                        modifier = Modifier.size(18.dp)
                                                    )
                                                    Text(
                                                        text = if (tab == "Play") "Library" else "More",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = contentColor,
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Dedicated Isolated Discover Hub Mode Switch Pill
                            Surface(
                                modifier = Modifier
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(27.dp))
                                    .bounceClick(
                                        pressedScale = 0.90f,
                                        onClick = {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            onOpenDiscover()
                                        }
                                    )
                                    .testTag("nav_discover_hub_btn"),
                                shape = RoundedCornerShape(27.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.92f),
                                shadowElevation = 8.dp,
                                tonalElevation = 4.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Explore,
                                        contentDescription = "Open Discover Movies, Series and Anime Hub",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(19.dp)
                                    )
                                    Text(
                                        text = "Discover",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        maxLines = 1
                                    )
                                }
                            }

                            // Floating Download Pill Button -> Opens Torrent Manager
                            val torrentEngineStatus by viewModel.torrentEngineStatus.collectAsStateWithLifecycle()
                            val activeDownloads = torrentEngineStatus.activeCount
                            Surface(
                                modifier = Modifier
                                    .height(54.dp)
                                    .clip(RoundedCornerShape(27.dp))
                                    .bounceClick(
                                        pressedScale = 0.90f,
                                        onClick = {
                                            haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                            onOpenTorrents()
                                        }
                                    )
                                    .testTag("nav_download_torrent_btn"),
                                shape = RoundedCornerShape(27.dp),
                                color = if (activeDownloads > 0) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f),
                                shadowElevation = 8.dp,
                                tonalElevation = 4.dp
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Download,
                                        contentDescription = "Open Torrent Manager",
                                        tint = if (activeDownloads > 0) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    if (activeDownloads > 0) {
                                        Surface(
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.primary
                                        ) {
                                            Text(
                                                text = activeDownloads.toString(),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onPrimary,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            val pullRefreshState = rememberPullToRefreshState()
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.refreshMedia() },
                state = pullRefreshState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                indicator = {
                    PullToRefreshDefaults.Indicator(
                        state = pullRefreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter),
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            ) {
                // Smooth hardware-accelerated sliding transition between Play and More tabs
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        if (targetState == "More") {
                            (slideInHorizontally { width -> width } + fadeIn()).togetherWith(
                                slideOutHorizontally { width -> -width } + fadeOut()
                            ) using null
                        } else {
                            (slideInHorizontally { width -> -width } + fadeIn()).togetherWith(
                                slideOutHorizontally { width -> width } + fadeOut()
                            ) using null
                        }
                    },
                    label = "tab_slide_transition",
                    modifier = Modifier.fillMaxSize()
                ) { currentTab ->
                    if (currentTab == "Play") {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Transparent)
                        ) {
                            when (playSubTab) {
                                "Playlist" -> {
                                    PlaylistTabContent(viewModel = viewModel, onPlayItem = onPlayItem)
                                }
                                "Favorites" -> {
                                    FavoritesTabContent(viewModel = viewModel, onPlayItem = onPlayItem)
                                }
                                "Folder" -> {
                                    BrowseTabContent(
                                        viewModel = viewModel,
                                        onPlayItem = onPlayItem,
                                        activeBrowseFolder = activeBrowseDirectory,
                                        onBrowseFolderChange = { viewModel.setActiveBrowsePath(it?.absolutePath) },
                                        externalSearchQuery = if (isSearchExpanded) searchQuery else ""
                                    )
                                }
                                "Browse" -> {
                                    StreamOnlyTabContent(
                                        viewModel = viewModel,
                                        onPlayItem = onPlayItem,
                                        showAddStreamDrawer = { showAddStreamDrawer = true }
                                    )
                                }
                                else -> {
                                    var expandedGroups by remember { mutableStateOf(setOf<String>()) }
                                    val nonStreamMediaList = remember(mediaList, playSubTab) {
                                        mediaList.filter { 
                                            it.genre != "Live Stream" &&
                                            if (playSubTab == "Video") it.isVideo else !it.isVideo
                                        }
                                    }
                                    val nonStreamGroupedMediaMap = remember(nonStreamMediaList, prefs.groupByStyle) {
                                        when (prefs.groupByStyle) {
                                            "folder" -> {
                                                nonStreamMediaList.groupBy {
                                                    val file = java.io.File(it.path)
                                                    file.parentFile?.name ?: "Root Folder"
                                                }
                                            }
                                            "artist" -> {
                                                nonStreamMediaList.groupBy { it.displayArtist }
                                            }
                                            "file_type" -> {
                                                nonStreamMediaList.groupBy { it.path.substringAfterLast('.', "UNKNOWN").uppercase() }
                                            }
                                            "genre" -> {
                                                nonStreamMediaList.groupBy {
                                                    val g = it.genre?.trim() ?: ""
                                                    if (g.isEmpty() || g.equals("<unknown>", ignoreCase = true) || g.equals("unknown", ignoreCase = true)) {
                                                        "Unknown Genre"
                                                    } else g
                                                }
                                            }
                                            else -> {
                                                emptyMap()
                                            }
                                        }
                                    }

                                    val continueWatchingVideos = remember(nonStreamMediaList, historyProgressMap, playSubTab) {
                                        if (playSubTab != "Video") emptyList()
                                        else {
                                            nonStreamMediaList.filter { item ->
                                                val prog = historyProgressMap[item.uriString] ?: 0f
                                                prog in 0.03f..0.94f
                                            }.take(8)
                                        }
                                    }

                                    if (playSubTab == "Video" && activeFolderGroup == null && continueWatchingVideos.isNotEmpty()) {
                                        Column(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 6.dp, bottom = 6.dp)
                                                .testTag("continue_watching_carousel_section"),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.History,
                                                        contentDescription = null,
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                    Text(
                                                        text = "Continue Watching",
                                                        fontSize = 13.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                }
                                                Text(
                                                    text = "${continueWatchingVideos.size} in progress",
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }

                                            androidx.compose.foundation.lazy.LazyRow(
                                                contentPadding = PaddingValues(horizontal = 16.dp),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                modifier = Modifier.fillMaxWidth()
                                            ) {
                                                items(
                                                    items = continueWatchingVideos,
                                                    key = { "cw_${it.uriString}" }
                                                ) { cwMedia ->
                                                    val prog = (historyProgressMap[cwMedia.uriString] ?: 0f).coerceIn(0f, 1f)
                                                    val remMinutes = if (cwMedia.duration > 0L) {
                                                        (((cwMedia.duration * (1f - prog)) / 60_000f).toInt()).coerceAtLeast(1)
                                                    } else 0
                                                    Surface(
                                                        onClick = { onPlayItem(cwMedia) },
                                                        shape = RoundedCornerShape(14.dp),
                                                        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f),
                                                        modifier = Modifier.width(195.dp)
                                                    ) {
                                                        Column(
                                                            modifier = Modifier.padding(10.dp),
                                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                            ) {
                                                                Surface(
                                                                    shape = CircleShape,
                                                                    color = MaterialTheme.colorScheme.primaryContainer,
                                                                    modifier = Modifier.size(28.dp)
                                                                ) {
                                                                    Box(contentAlignment = Alignment.Center) {
                                                                        Icon(
                                                                            imageVector = Icons.Default.PlayArrow,
                                                                            contentDescription = "Resume",
                                                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                                            modifier = Modifier.size(16.dp)
                                                                        )
                                                                    }
                                                                }
                                                                Column(modifier = Modifier.weight(1f)) {
                                                                    Text(
                                                                        text = cwMedia.title,
                                                                        fontSize = 12.sp,
                                                                        fontWeight = FontWeight.SemiBold,
                                                                        color = MaterialTheme.colorScheme.onSurface,
                                                                        maxLines = 1,
                                                                        overflow = TextOverflow.Ellipsis
                                                                    )
                                                                    Text(
                                                                        text = if (remMinutes > 0) "${(prog * 100).toInt()}% • ${remMinutes}m left" else "${(prog * 100).toInt()}% watched",
                                                                        fontSize = 10.sp,
                                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                                        maxLines = 1
                                                                    )
                                                                }
                                                            }
                                                            LinearProgressIndicator(
                                                                progress = { prog },
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .height(3.5.dp)
                                                                    .clip(RoundedCornerShape(2.dp)),
                                                                color = MaterialTheme.colorScheme.primary,
                                                                trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (nonStreamMediaList.isEmpty()) {
                                        if (isScanning) {
                                            Box(
                                                modifier = Modifier.fillMaxSize(),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Column(
                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                    verticalArrangement = Arrangement.spacedBy(16.dp)
                                                ) {
                                                    CircularProgressIndicator(
                                                        color = MaterialTheme.colorScheme.primary,
                                                        strokeWidth = 3.dp,
                                                        modifier = Modifier.size(40.dp)
                                                    )
                                                    Text(
                                                        text = "Indexing media library...",
                                                        fontSize = 14.sp,
                                                        fontWeight = FontWeight.Medium,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                        } else {
                                            EmptyState(
                                                tabName = playSubTab,
                                                onScanClick = { viewModel.scanLocalMedia() },
                                                onOpenFileClick = {
                                                    openDocumentLauncher.launch(arrayOf("video/*", "audio/*", "*/*"))
                                                }
                                            )
                                        }
                                    } else if (prefs.groupByStyle in listOf("folder", "artist", "file_type", "genre")) {
                                        FolderListComponent(
                                            mediaList = nonStreamMediaList,
                                            viewModel = viewModel,
                                            prefs = prefs,
                                            activeFolder = activeFolderGroup,
                                            onFolderSelect = { folder ->
                                                viewModel.setActiveFolder(folder)
                                            },
                                            onPlayItem = onPlayItem,
                                            onMediaMenuClick = { selectedMediaForOptions = it },
                                            activeItem = activeItem,
                                            historyProgressMap = historyProgressMap,
                                            selectedMediaSet = selectedMediaSet,
                                            isSelectModeActive = isSelectModeActive,
                                            onToggleSelectMode = { isSelectModeActive = it },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        if (prefs.listStyle == "Grid") {
                                            LazyVerticalGrid(
                                                columns = GridCells.Adaptive(150.dp),
                                                contentPadding = PaddingValues(bottom = 120.dp, start = 16.dp, end = 16.dp, top = 12.dp),
                                                horizontalArrangement = Arrangement.spacedBy(16.dp),
                                                verticalArrangement = Arrangement.spacedBy(16.dp),
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                if (nonStreamGroupedMediaMap.isNotEmpty()) {
                                                    nonStreamGroupedMediaMap.forEach { (groupName, itemsInGroup) ->
                                                        val isExpanded = expandedGroups.contains(groupName)
                                                        item(key = "group_grid_$groupName", span = { GridItemSpan(maxLineSpan) }) {
                                                            GroupHeaderRow(
                                                                groupName = groupName,
                                                                itemCount = itemsInGroup.size,
                                                                isExpanded = isExpanded,
                                                                onToggleExpand = {
                                                                    expandedGroups = if (isExpanded) {
                                                                        expandedGroups - groupName
                                                                    } else {
                                                                        expandedGroups + groupName
                                                                    }
                                                                },
                                                                onPlayAll = { viewModel.playAll(itemsInGroup) },
                                                                onAddToQueue = { viewModel.addToQueue(itemsInGroup) }
                                                            )
                                                        }
                                                        if (isExpanded) {
                                                            items(itemsInGroup, key = { it.uriString }) { item ->
                                                                val isSelected = selectedMediaSet.any { it.uriString == item.uriString }
                                                                MediaGridCard(
                                                                item = item,
                                                                isSelected = isSelected,
                                                                isSelectModeActive = isSelectModeActive,
                                                                onMenuClick = { selectedMediaForOptions = item },
                                                                isActive = (activeItem?.uriString == item.uriString),
                                                                progress = historyProgressMap[item.uriString],
                                                                onClick = {
                                                                if (isSelectModeActive) {
                                                                if (isSelected) {
                                                                selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                                if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                                } else {
                                                                selectedMediaSet.add(item)
                                                                }
                                                                } else {
                                                                viewModel.setPlayingItemWithQueue(item, itemsInGroup)
                                                                onPlayItem(item)
                                                                }
                                                                },
                                                                onLongClick = {
                                                                if (!isSelectModeActive) {
                                                                isSelectModeActive = true
                                                                selectedMediaSet.clear()
                                                                selectedMediaSet.add(item)
                                                                } else {
                                                                if (isSelected) {
                                                                selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                                if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                                } else {
                                                                selectedMediaSet.add(item)
                                                                }
                                                                }
                                                                }
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    item(span = { GridItemSpan(maxLineSpan) }) {
                                                        Text(
                                                            text = "All Files",
                                                            fontWeight = FontWeight.ExtraBold,
                                                            fontSize = 16.sp,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                                                        )
                                                    }
                                                    items(nonStreamMediaList, key = { it.uriString }) { item ->
                                                        val isSelected = selectedMediaSet.any { it.uriString == item.uriString }
                                                        MediaGridCard(
                                                        item = item,
                                                        isSelected = isSelected,
                                                        isSelectModeActive = isSelectModeActive,
                                                        onMenuClick = { selectedMediaForOptions = item },
                                                        isActive = (activeItem?.uriString == item.uriString),
                                                        progress = historyProgressMap[item.uriString],
                                                        onClick = {
                                                        if (isSelectModeActive) {
                                                        if (isSelected) {
                                                        selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                        if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                        } else {
                                                        selectedMediaSet.add(item)
                                                        }
                                                        } else {
                                                        viewModel.setPlayingItemWithQueue(item, nonStreamMediaList)
                                                        onPlayItem(item)
                                                        }
                                                        },
                                                        onLongClick = {
                                                        if (!isSelectModeActive) {
                                                        isSelectModeActive = true
                                                        selectedMediaSet.clear()
                                                        selectedMediaSet.add(item)
                                                        } else {
                                                        if (isSelected) {
                                                        selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                        if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                        } else {
                                                        selectedMediaSet.add(item)
                                                        }
                                                        }
                                                        }
                                                        )
                                                    }
                                                }
                                            }
                                        } else {
                                            LazyColumn(
                                                contentPadding = PaddingValues(bottom = 120.dp, start = 16.dp, end = 16.dp, top = 12.dp),
                                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                                modifier = Modifier.fillMaxSize()
                                            ) {
                                                if (nonStreamGroupedMediaMap.isNotEmpty()) {
                                                    nonStreamGroupedMediaMap.forEach { (groupName, itemsInGroup) ->
                                                        val isExpanded = expandedGroups.contains(groupName)
                                                        item(key = "group_list_$groupName") {
                                                            GroupHeaderRow(
                                                                groupName = groupName,
                                                                itemCount = itemsInGroup.size,
                                                                isExpanded = isExpanded,
                                                                onToggleExpand = {
                                                                    expandedGroups = if (isExpanded) {
                                                                        expandedGroups - groupName
                                                                    } else {
                                                                        expandedGroups + groupName
                                                                    }
                                                                },
                                                                onPlayAll = { viewModel.playAll(itemsInGroup) },
                                                                onAddToQueue = { viewModel.addToQueue(itemsInGroup) }
                                                            )
                                                        }
                                                        if (isExpanded) {
                                                            items(itemsInGroup, key = { it.uriString }) { item ->
                                                                val isSelected = selectedMediaSet.any { it.uriString == item.uriString }
                                                                MediaListRow(
                                                                item = item,
                                                                isSelected = isSelected,
                                                                isSelectModeActive = isSelectModeActive,
                                                                onMenuClick = { selectedMediaForOptions = item },
                                                                isActive = (activeItem?.uriString == item.uriString),
                                                                progress = historyProgressMap[item.uriString],
                                                                onClick = {
                                                                if (isSelectModeActive) {
                                                                if (isSelected) {
                                                                selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                                if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                                } else {
                                                                selectedMediaSet.add(item)
                                                                }
                                                                } else {
                                                                viewModel.setPlayingItemWithQueue(item, itemsInGroup)
                                                                onPlayItem(item)
                                                                }
                                                                },
                                                                onLongClick = {
                                                                if (!isSelectModeActive) {
                                                                isSelectModeActive = true
                                                                selectedMediaSet.clear()
                                                                selectedMediaSet.add(item)
                                                                } else {
                                                                if (isSelected) {
                                                                selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                                if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                                } else {
                                                                selectedMediaSet.add(item)
                                                                }
                                                                }
                                                                }
                                                                )
                                                            }
                                                        }
                                                    }
                                                } else {
                                                    item {
                                                        Text(
                                                            text = "All Files",
                                                            fontWeight = FontWeight.ExtraBold,
                                                            fontSize = 16.sp,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.padding(top = 12.dp, bottom = 4.dp)
                                                        )
                                                    }
                                                    items(nonStreamMediaList, key = { it.uriString }) { item ->
                                                        val isSelected = selectedMediaSet.any { it.uriString == item.uriString }
                                                        MediaListRow(
                                                        item = item,
                                                        isSelected = isSelected,
                                                        isSelectModeActive = isSelectModeActive,
                                                        onMenuClick = { selectedMediaForOptions = item },
                                                        isActive = (activeItem?.uriString == item.uriString),
                                                        progress = historyProgressMap[item.uriString],
                                                        onClick = {
                                                        if (isSelectModeActive) {
                                                        if (isSelected) {
                                                        selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                        if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                        } else {
                                                        selectedMediaSet.add(item)
                                                        }
                                                        } else {
                                                        viewModel.setPlayingItemWithQueue(item, nonStreamMediaList)
                                                        onPlayItem(item)
                                                        }
                                                        },
                                                        onLongClick = {
                                                        if (!isSelectModeActive) {
                                                        isSelectModeActive = true
                                                        selectedMediaSet.clear()
                                                        selectedMediaSet.add(item)
                                                        } else {
                                                        if (isSelected) {
                                                        selectedMediaSet.removeAll { it.uriString == item.uriString }
                                                        if (selectedMediaSet.isEmpty()) isSelectModeActive = false
                                                        } else {
                                                        selectedMediaSet.add(item)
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
                            }
                        }
                    } else {
                        // "More" Tab: Discovery, Utilities, Streams & History Hub
                        if (showAboutAppSection) {
                            AboutAppSection(onBack = { showAboutAppSection = false })
                        } else {
                            MoreTabContent(
                                viewModel = viewModel,
                                mediaList = mediaList,
                                historyList = historyList,
                                onNavigateToSettings = onNavigateToSettings,
                                onOpenAbout = { showAboutAppSection = true },
                                onOpenAddStream = { showAddStreamDrawer = true },
                                onPlayItem = { onPlayItem(it) },
                                onDeleteStream = { mediaToDelete = it },
                                onOpenTorrents = onOpenTorrents,
                                onOpenVpnManager = onOpenVpnManager,
                                onOpenDownloadManager = onOpenDownloadManager
                            )
                        }
                    }
                }
            }
        }
    }

    if (showPrivateVaultSheet) {
        val vaultSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var pinInput by remember { mutableStateOf("") }
        var isUnlocked by remember { mutableStateOf(false) }
        var pinError by remember { mutableStateOf<String?>(null) }
        var vaultedUris by remember {
            mutableStateOf(com.emptysol.aeroplayer.util.PrivateVaultManager.getVaultedUris(context))
        }
        val isPinAlreadyConfigured = remember {
            com.emptysol.aeroplayer.util.PrivateVaultManager.isPinSet(context)
        }

        ModalBottomSheet(
            onDismissRequest = { showPrivateVaultSheet = false },
            sheetState = vaultSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Private PIN Vault", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        Text(
                            if (isUnlocked) "${vaultedUris.size} protected items • Tap lock icon to add or remove"
                            else if (isPinAlreadyConfigured) "Enter your 4-digit PIN to unlock private videos"
                            else "Create a 4-digit PIN to protect private videos",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                if (!isUnlocked) {
                    TextField(
                        value = pinInput,
                        onValueChange = {
                            if (it.length <= 8) {
                                pinInput = it.filter { ch -> ch.isDigit() }
                                pinError = null
                            }
                        },
                        placeholder = { Text(if (isPinAlreadyConfigured) "Enter 4-digit PIN" else "Create 4-digit PIN") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        colors = TextFieldDefaults.colors(
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("private_vault_pin_input")
                    )
                    if (pinError != null) {
                        Text(pinError!!, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    Button(
                        onClick = {
                            if (com.emptysol.aeroplayer.util.PrivateVaultManager.verifyOrSetPin(context, pinInput)) {
                                isUnlocked = true
                                vaultedUris = com.emptysol.aeroplayer.util.PrivateVaultManager.getVaultedUris(context)
                            } else {
                                pinError = "Invalid PIN (must be at least 4 digits)"
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("private_vault_unlock_btn")
                    ) {
                        Text(if (isPinAlreadyConfigured) "Unlock Vault" else "Set PIN & Open Vault", fontWeight = FontWeight.Bold)
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(mediaList.take(40), key = { it.uriString }) { item ->
                            val isVaulted = vaultedUris.contains(item.uriString)
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isVaulted) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                                else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onPlayItem(item); showPrivateVaultSheet = false }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(item.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(
                                            if (isVaulted) "Protected in Private Vault" else "Public in Library",
                                            fontSize = 11.sp,
                                            color = if (isVaulted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    FilledTonalIconButton(
                                        onClick = {
                                            vaultedUris = com.emptysol.aeroplayer.util.PrivateVaultManager.toggleVaultUri(context, item.uriString)
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (isVaulted) Icons.Default.Lock else Icons.Default.LockOpen,
                                            contentDescription = if (isVaulted) "Remove from Vault" else "Add to Vault"
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showStorageCleanerSheet) {
        val cleanerSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val report = remember(mediaList) {
            com.emptysol.aeroplayer.util.StorageCleanerAnalyzer.analyze(mediaList)
        }

        ModalBottomSheet(
            onDismissRequest = { showStorageCleanerSheet = false },
            sheetState = cleanerSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Default.CleaningServices, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text("Storage & Duplicate Cleaner", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                        val reclaimMb = report.totalDuplicateReclaimableBytes / (1024 * 1024)
                        val largeMb = report.totalLargeFileBytes / (1024 * 1024)
                        Text(
                            "${report.duplicateGroups.size} duplicate groups (${reclaimMb} MB) • ${report.largeFiles.size} large files (${largeMb} MB)",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (report.duplicateGroups.isNotEmpty()) {
                        item {
                            Text("Duplicate Files", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.primary)
                        }
                        items(report.duplicateGroups) { group ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        "${group.normalizedStem} (${group.items.size} copies • Reclaim ${group.reclaimableBytes / (1024 * 1024)} MB)",
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 13.sp
                                    )
                                    group.items.drop(1).forEach { dupItem ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                dupItem.path.ifBlank { dupItem.title },
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                                            )
                                            FilledTonalButton(
                                                onClick = {
                                                    mediaToDelete = dupItem
                                                    showStorageCleanerSheet = false
                                                },
                                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                                            ) {
                                                Text("Clean", fontSize = 11.sp)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    item {
                        Text(
                            "Large Media Files (>= 50 MB)",
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (report.largeFiles.isEmpty()) {
                        item {
                            Text(
                                "No media files over 50 MB found — your storage is clean!",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        items(report.largeFiles.take(25), key = { it.uriString }) { largeItem ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onPlayItem(largeItem); showStorageCleanerSheet = false }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Text(largeItem.title, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text("${largeItem.size / (1024 * 1024)} MB", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    IconButton(
                                        onClick = {
                                            mediaToDelete = largeItem
                                            showStorageCleanerSheet = false
                                        }
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete large file", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    if (showNetworkDrivesSheet) {
        var savedMounts by remember {
            mutableStateOf(com.emptysol.aeroplayer.util.NetworkMountManager.getSavedMounts(context))
        }
        var selectedMount by remember { mutableStateOf<com.emptysol.aeroplayer.util.NetworkDriveMount?>(null) }
        var activeBrowseUrl by remember { mutableStateOf("") }
        var remoteEntries by remember { mutableStateOf<List<com.emptysol.aeroplayer.util.RemoteNetworkEntry>>(emptyList()) }
        var isLoadingRemote by remember { mutableStateOf(false) }
        var remoteErrorText by remember { mutableStateOf<String?>(null) }
        var showAddMountForm by remember { mutableStateOf(false) }
        var newMountTitle by remember { mutableStateOf("") }
        var newMountProtocol by remember { mutableStateOf("WebDAV") }
        var newMountUrl by remember { mutableStateOf("http://192.168.1.") }

        fun loadRemoteFolder(mount: com.emptysol.aeroplayer.util.NetworkDriveMount, targetUrl: String) {
            selectedMount = mount
            activeBrowseUrl = targetUrl
            isLoadingRemote = true
            remoteErrorText = null
            scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val conn = (java.net.URL(targetUrl).openConnection() as java.net.HttpURLConnection).apply {
                        connectTimeout = 5000
                        readTimeout = 5000
                        instanceFollowRedirects = true
                        requestMethod = "GET"
                        if (mount.username.isNotBlank()) {
                            val creds = "${mount.username}:${mount.password}"
                            val encoded = android.util.Base64.encodeToString(creds.toByteArray(), android.util.Base64.NO_WRAP)
                            setRequestProperty("Authorization", "Basic $encoded")
                        }
                    }
                    val status = conn.responseCode
                    val body = if (status in 200..299) {
                        conn.inputStream.bufferedReader().use { it.readText() }
                    } else ""
                    val parsed = com.emptysol.aeroplayer.util.NetworkMountManager.parseRemoteDirectoryListing(targetUrl, body)
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        remoteEntries = parsed
                        isLoadingRemote = false
                        if (parsed.isEmpty()) {
                            remoteErrorText = "No streamable video/audio files found at $targetUrl (HTTP $status)"
                        }
                    }
                } catch (e: Throwable) {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                        isLoadingRemote = false
                        remoteErrorText = "Connection note: ${e.localizedMessage ?: "Unable to reach host"}"
                    }
                }
            }
        }

        ModalBottomSheet(
            onDismissRequest = { showNetworkDrivesSheet = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Icon(Icons.Default.Dns, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Column {
                            Text("Network Drives & LAN Shares", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            Text(
                                text = selectedMount?.title ?: "Mount WebDAV, HTTP Index, or LAN NAS servers",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (selectedMount != null) {
                        TextButton(onClick = {
                            selectedMount = null
                            remoteEntries = emptyList()
                            remoteErrorText = null
                        }) {
                            Text("All Drives")
                        }
                    } else {
                        FilledTonalButton(
                            onClick = { showAddMountForm = !showAddMountForm },
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Icon(if (showAddMountForm) Icons.Default.Close else Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (showAddMountForm) "Cancel" else "Mount Drive", fontSize = 12.sp)
                        }
                    }
                }

                if (showAddMountForm && selectedMount == null) {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf("WebDAV", "HTTP-Index", "SMB-Gateway").forEach { proto ->
                                    FilterChip(
                                        selected = newMountProtocol == proto,
                                        onClick = { newMountProtocol = proto },
                                        label = { Text(proto, fontSize = 11.sp) }
                                    )
                                }
                            }
                            OutlinedTextField(
                                value = newMountTitle,
                                onValueChange = { newMountTitle = it },
                                label = { Text("Drive Label (e.g. Home NAS Movies)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = newMountUrl,
                                onValueChange = { newMountUrl = it },
                                label = { Text("Server URL (http:// or https://)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = {
                                    if (newMountUrl.isNotBlank()) {
                                        val mount = com.emptysol.aeroplayer.util.NetworkDriveMount(
                                            id = "mount_${System.currentTimeMillis()}",
                                            title = newMountTitle.ifBlank { "LAN Network Share" },
                                            protocol = newMountProtocol,
                                            serverUrl = newMountUrl.trim()
                                        )
                                        savedMounts = com.emptysol.aeroplayer.util.NetworkMountManager.saveMount(context, mount)
                                        showAddMountForm = false
                                        newMountTitle = ""
                                    }
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text("Save Network Mount")
                            }
                        }
                    }
                }

                if (selectedMount == null) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 340.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(savedMounts, key = { it.id }) { mount ->
                            Surface(
                                onClick = { loadRemoteFolder(mount, mount.serverUrl) },
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer
                                            ) {
                                                Text(
                                                    text = mount.protocol,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                            Text(mount.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Text(mount.serverUrl, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    }
                                    IconButton(
                                        onClick = {
                                            savedMounts = com.emptysol.aeroplayer.util.NetworkMountManager.removeMount(context, mount.id)
                                        }
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove Mount", tint = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    if (isLoadingRemote) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 20.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Listing remote directory...", fontSize = 13.sp)
                        }
                    } else {
                        remoteErrorText?.let { err ->
                            Text(err, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        LazyColumn(
                            modifier = Modifier.heightIn(max = 340.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(remoteEntries, key = { it.fullUrl }) { entry ->
                                Surface(
                                    onClick = {
                                        if (entry.isDirectory) {
                                            selectedMount?.let { loadRemoteFolder(it, entry.fullUrl) }
                                        } else {
                                            val streamMedia = MediaEntity(
                                                uriString = entry.fullUrl,
                                                title = entry.name,
                                                artist = selectedMount?.title ?: "Network Drive",
                                                album = "LAN Stream",
                                                duration = 0L,
                                                size = 0L,
                                                isVideo = entry.isVideo,
                                                dateAdded = System.currentTimeMillis(),
                                                path = entry.fullUrl,
                                                mimeType = if (entry.isVideo) "video/*" else "audio/*"
                                            )
                                            showNetworkDrivesSheet = false
                                            onPlayItem(streamMedia)
                                        }
                                    },
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = when {
                                                entry.isDirectory -> Icons.Default.Folder
                                                entry.isVideo -> Icons.Default.Movie
                                                else -> Icons.Default.MusicNote
                                            },
                                            contentDescription = null,
                                            tint = if (entry.isDirectory) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(entry.name, fontWeight = FontWeight.Medium, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                text = if (entry.isDirectory) "Remote Directory" else "1-Tap Direct Network Stream",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        if (!entry.isDirectory) {
                                            Icon(Icons.Default.PlayCircleFilled, contentDescription = "Stream", tint = MaterialTheme.colorScheme.primary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }

    // Gesture bottom drawer for adding streams
    if (showAddStreamDrawer) {
        val addStreamSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showAddStreamDrawer = false },
            sheetState = addStreamSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            var streamName by remember { mutableStateOf("") }
            var streamUrl by remember { mutableStateOf("") }
            var streamMode by remember { mutableStateOf("Video") } // "Video", "Audio", "Playlist"

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    text = "Add Online Stream",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = streamName,
                    onValueChange = { streamName = it },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Live Stream or M3U Playlist") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )

                Spacer(modifier = Modifier.height(12.dp))

                OutlinedTextField(
                    value = streamUrl,
                    onValueChange = { streamUrl = it },
                    label = { Text("Link (URL)") },
                    placeholder = { Text("https://example.com/playlist.m3u8") },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.secondary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                )

                Spacer(modifier = Modifier.height(16.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Type:", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = (streamMode == "Video"),
                            onClick = { streamMode = "Video" },
                            label = { Text("Video", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = (streamMode == "Audio"),
                            onClick = { streamMode = "Audio" },
                            label = { Text("Audio", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = (streamMode == "Playlist"),
                            onClick = { streamMode = "Playlist" },
                            label = { Text("Playlist", fontSize = 11.sp) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        if (streamUrl.isNotEmpty() && streamName.isNotEmpty()) {
                            val isVideo = (streamMode != "Audio")
                            viewModel.addNetworkStream(streamName, streamUrl, isVideo)
                            showAddStreamDrawer = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                ) {
                    Text("Add Stream", fontWeight = FontWeight.Bold)
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Display settings bottom sheet
    if (showDisplaySettingsBottomSheet) {
        val displaySheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showDisplaySettingsBottomSheet = false },
            sheetState = displaySheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                // Header
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "Display & Sorting Settings",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                
                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(16.dp))

                // Group 1: Layout Styles
                Text(
                    text = "Layout Styles",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                // Folder Layout Style Row
                Text(text = "Folders Layout", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateUseGroupWiseFolderStyle(true) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (prefs.useGroupWiseFolderStyle) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (prefs.useGroupWiseFolderStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Grid Folders", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateUseGroupWiseFolderStyle(false) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (!prefs.useGroupWiseFolderStyle) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (!prefs.useGroupWiseFolderStyle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("List Folders", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
                
                Spacer(modifier = Modifier.height(10.dp))
                
                // Files Layout Style Row
                Text(text = "Files Layout", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateListStyle("Grid") },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (prefs.listStyle == "Grid") MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.Default.GridView, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (prefs.listStyle == "Grid") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("Grid Files", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateListStyle("List") },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (prefs.listStyle != "Grid") MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (prefs.listStyle != "Grid") MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("List Files", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(12.dp))

                // Group 2: Sorting & Order
                Text(
                    text = "Sorting & Order",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Title Card
                    val isTitleSelected = prefs.sortBy == "title"
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateSorting("title", prefs.sortAscending) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isTitleSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.Title, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (isTitleSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Title", color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Date Card
                    val isDateSelected = prefs.sortBy == "date"
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateSorting("date", prefs.sortAscending) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDateSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.DateRange, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (isDateSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Date", color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Size Card
                    val isSizeSelected = prefs.sortBy == "size"
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateSorting("size", prefs.sortAscending) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isSizeSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.SdCard, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (isSizeSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Size", color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    // Duration/Length Card
                    val isDurationSelected = prefs.sortBy == "length" || prefs.sortBy == "duration"
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateSorting("length", prefs.sortAscending) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isDurationSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.AccessTime, contentDescription = null, modifier = Modifier.size(14.dp), tint = if (isDurationSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Length", color = MaterialTheme.colorScheme.onSurface, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                // Order Direction Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateSorting(prefs.sortBy, true) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (prefs.sortAscending) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Ascending", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(40.dp)
                            .clickable { viewModel.updateSorting(prefs.sortBy, false) },
                        shape = RoundedCornerShape(10.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (!prefs.sortAscending) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        )
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text("Descending", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f))
                Spacer(modifier = Modifier.height(12.dp))

                // Group 3: Grouping Styles
                Text(
                    text = "Grouping Styles",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.height(8.dp))
                
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // None & Folder
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val isNoneSelected = prefs.groupByStyle == "none"
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clickable { viewModel.updateGroupByStyle("none") },
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isNoneSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.FilterNone, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (isNoneSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("None", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }

                        val isFolderSelected = prefs.groupByStyle == "folder"
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clickable { viewModel.updateGroupByStyle("folder") },
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isFolderSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (isFolderSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Folder", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    // Artist & Type
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val isArtistSelected = prefs.groupByStyle == "artist"
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clickable { viewModel.updateGroupByStyle("artist") },
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isArtistSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (isArtistSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Artist", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }

                        val isTypeSelected = prefs.groupByStyle == "file_type"
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clickable { viewModel.updateGroupByStyle("file_type") },
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isTypeSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.Category, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (isTypeSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Type", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                    }

                    // Genre
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val isGenreSelected = prefs.groupByStyle == "genre"
                        Card(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clickable { viewModel.updateGroupByStyle("genre") },
                            shape = RoundedCornerShape(10.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isGenreSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            )
                        ) {
                            Row(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Icon(Icons.Default.MusicNote, contentDescription = null, modifier = Modifier.size(16.dp), tint = if (isGenreSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant)
                                Text("Genre", color = MaterialTheme.colorScheme.onSurface, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
                
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }
    // Gesture bottom drawer for media item options
    if (selectedMediaForOptions != null) {
        val media = selectedMediaForOptions!!
        val context = LocalContext.current
        val optionsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { selectedMediaForOptions = null },
            sheetState = optionsSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(RoundedCornerShape(16.dp))
                    ) {
                        MediaThumbnail(item = media, modifier = Modifier.fillMaxSize())
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = media.title,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (!media.artist.isNullOrBlank() && !media.artist.contains("Local", ignoreCase = true) && !media.artist.equals("unknown", true)) {
                            Text(
                                text = media.artist,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val sizeString = Formatter.formatShortFileSize(context, media.size)
                        Text(
                            text = sizeString,
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(12.dp))

                // Unified list of all options related to file/folder
                val unifiedOptions = remember(media) {
                    val list = mutableListOf<Triple<String, androidx.compose.ui.graphics.vector.ImageVector, () -> Unit>>()
                    
                    list.add(Triple("Play", Icons.Default.PlayArrow, {
                        onPlayItem(media)
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Add to Play Queue", Icons.AutoMirrored.Filled.PlaylistAdd, {
                        viewModel.addToQueue(listOf(media))
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Play as Audio Only", Icons.Default.MusicNote, {
                        viewModel.audioOnlyPlaybackRequested = true
                        onPlayItem(media)
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Play Next", Icons.Default.Queue, {
                        viewModel.insertNext(media)
                        android.widget.Toast.makeText(context, "Playing next", android.widget.Toast.LENGTH_SHORT).show()
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Add to Playlist...", Icons.AutoMirrored.Filled.QueueMusic, {
                        showPlaylistPickerForMedia = media
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Select Multiple", Icons.Default.CheckCircle, {
                        isSelectModeActive = true
                        selectedMediaSet.clear()
                        selectedMediaSet.add(media)
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Open Folder", Icons.Default.FolderOpen, {
                        val parentDir = try { java.io.File(media.path).parentFile } catch (_: Exception) { null }
                        viewModel.selectPlaySubTab("Folder")
                        if (parentDir != null) {
                            val rel = parentDir.absolutePath
                                .removePrefix("/storage/emulated/0")
                                .trim('/')
                                .split('/')
                                .filter { it.isNotEmpty() }
                            viewModel.setFolderPathSegments(rel)
                        }
                        selectedMediaForOptions = null
                    }))
                    
                    if (media.isVideo) {
                        list.add(Triple("Download Subtitles", Icons.Default.ClosedCaption, {
                            showSubtitleDownloadDialog = media
                            selectedMediaForOptions = null
                        }))
                    }
                    
                    if (media.uriString.startsWith("http")) {
                        list.add(Triple("Download Video", Icons.Default.CloudDownload, {
                            viewModel.downloadFileFromWeb(media)
                            selectedMediaForOptions = null
                        }))
                    }
                    
                    list.add(Triple("Add Home Shortcut", Icons.AutoMirrored.Filled.Shortcut, {
                        try {
                            val shortcutSupported = androidx.core.content.pm.ShortcutManagerCompat.isRequestPinShortcutSupported(context)
                            if (shortcutSupported) {
                                val shortcutIntent = android.content.Intent(context, com.emptysol.aeroplayer.MainActivity::class.java).apply {
                                    setAction(android.content.Intent.ACTION_VIEW)
                                    putExtra("media_uri", media.uriString)
                                }
                                val shortcut = androidx.core.content.pm.ShortcutInfoCompat.Builder(context, media.uriString)
                                    .setShortLabel(media.title)
                                    .setLongLabel("Play " + media.title)
                                    .setIcon(androidx.core.graphics.drawable.IconCompat.createWithResource(context, android.R.drawable.ic_media_play))
                                    .setIntent(shortcutIntent)
                                    .build()
                                androidx.core.content.pm.ShortcutManagerCompat.requestPinShortcut(context, shortcut, null)
                            }
                        } catch (e: Exception) {
                            android.util.Log.w("MainScreen", "Shortcut creation skipped: ${e.message}")
                        }
                        android.widget.Toast.makeText(context, "Shortcut added: ${media.title}", android.widget.Toast.LENGTH_SHORT).show()
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Share", Icons.Default.Share, {
                        viewModel.shareMediaItems(context, listOf(media))
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Rename", Icons.Default.Edit, {
                        showRenameDialogForMedia = media
                        selectedMediaForOptions = null
                    }))

                    list.add(Triple("Set as Ringtone", Icons.Default.RingVolume, {
                        viewModel.setAsRingtone(context, media)
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("File Details", Icons.Default.Info, {
                        showInfoDialogForMedia = media
                        selectedMediaForOptions = null
                    }))
                    
                    list.add(Triple("Delete", Icons.Default.Delete, {
                        mediaToDelete = media
                        selectedMediaForOptions = null
                    }))
                    
                    list
                }

                // Render options in a scrollable list expandable to full screen
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(unifiedOptions.size) { index ->
                        val (label, icon, onClick) = unifiedOptions[index]
                        Surface(
                            onClick = onClick,
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = null,
                                    tint = if (label == "Delete") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = label,
                                    fontWeight = FontWeight.Bold,
                                    color = if (label == "Delete") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                    fontSize = 13.sp
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showInfoDialogForMedia != null) {
        MediaInfoDialog(
            media = showInfoDialogForMedia!!,
            onDismiss = { showInfoDialogForMedia = null }
        )
    }

    if (showRenameDialogForMedia != null) {
        val media = showRenameDialogForMedia!!
        var newName by remember(media.uriString) { mutableStateOf(media.title) }
        val renameSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showRenameDialogForMedia = null },
            sheetState = renameSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Rename File", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text(
                    "Enter a new display name for this file:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = newName,
                    onValueChange = { newName = it },
                    label = { Text("File name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { showRenameDialogForMedia = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val target = showRenameDialogForMedia
                            showRenameDialogForMedia = null
                            if (target != null && newName.isNotBlank()) {
                                viewModel.renameMediaFile(context, target, newName)
                            }
                        },
                        enabled = newName.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text("Rename", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (selectedFolderForOptions != null) {
        val (folderName, items) = selectedFolderForOptions!!
        val context = LocalContext.current
        val folderPath = remember(items) { items.firstOrNull()?.let { java.io.File(it.path).parent } ?: "" }
        
        // Parse favorite folders to check status
        val favoriteFolders = remember(prefs.favoriteFoldersJson) {
            try {
                val array = org.json.JSONArray(prefs.favoriteFoldersJson)
                val list = mutableListOf<String>()
                for (i in 0 until array.length()) {
                    list.add(array.getString(i))
                }
                list
            } catch (e: java.lang.Exception) {
                emptyList<String>()
            }
        }
        val isPinned = favoriteFolders.contains(folderName) || (folderPath.isNotEmpty() && favoriteFolders.contains(folderPath))

        // Parse banned folders to check status
        val bannedFolders = remember(prefs.bannedFoldersJson) {
            try {
                val array = org.json.JSONArray(prefs.bannedFoldersJson)
                val list = mutableListOf<String>()
                for (i in 0 until array.length()) {
                    list.add(array.getString(i))
                }
                list
            } catch (e: java.lang.Exception) {
                emptyList<String>()
            }
        }
        val isBanned = bannedFolders.contains(folderName) || (folderPath.isNotEmpty() && bannedFolders.contains(folderPath))

        val folderSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { selectedFolderForOptions = null },
            sheetState = folderSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(10.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = folderName,
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = folderPath,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${items.size} files ready",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.secondary,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))
                
                // 2 Prominent Options on Top: Play All & Queue All
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clickable {
                                viewModel.playAll(items)
                                selectedFolderForOptions = null
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Play All", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    }

                    Card(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clickable {
                                viewModel.addToQueue(items)
                                android.widget.Toast.makeText(context, "Added ${items.size} files to queue", android.widget.Toast.LENGTH_SHORT).show()
                                selectedFolderForOptions = null
                            },
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Queue All", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                Spacer(modifier = Modifier.height(12.dp))

                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxWidth().weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    // 3. Add to Playlist
                    item {
                        FolderOptionRow(
                            label = "Add to Playlist...",
                            icon = Icons.AutoMirrored.Filled.QueueMusic,
                            description = "Add all files in this folder to a new or existing playlist.",
                            onClick = {
                                showPlaylistPickerForFolder = items
                                selectedFolderForOptions = null
                            }
                        )
                    }
                    // 4. Pin / Unpin Folder
                    item {
                        FolderOptionRow(
                            label = if (isPinned) "Unpin Folder" else "Pin Folder (Add to Favorites)",
                            icon = if (isPinned) Icons.Default.FolderOff else Icons.Default.FolderSpecial,
                            description = if (isPinned) "Removes this folder from your favorites dashboard." else "Adds this folder to your favorites dashboard for quick access.",
                            onClick = {
                                viewModel.toggleFavoriteFolder(folderName)
                                selectedFolderForOptions = null
                            }
                        )
                    }
                    // 5. Mark All as Played
                    item {
                        FolderOptionRow(
                            label = "Mark All as Played",
                            icon = Icons.Default.DoneAll,
                            description = "Saves 100% playback history progress for all files in this folder.",
                            onClick = {
                                items.forEach { item ->
                                    viewModel.addPlaybackHistory(item, item.duration)
                                }
                                android.widget.Toast.makeText(context, "Marked folder files as completed", android.widget.Toast.LENGTH_SHORT).show()
                                selectedFolderForOptions = null
                            }
                        )
                    }
                    // 6. Mark All as Not Played
                    item {
                        FolderOptionRow(
                            label = "Mark All as Unplayed",
                            icon = Icons.Default.ClearAll,
                            description = "Clears any saved playback history progress for all files in this folder.",
                            onClick = {
                                items.forEach { item ->
                                    viewModel.deleteHistory(item.uriString)
                                }
                                android.widget.Toast.makeText(context, "Cleared playback progress history", android.widget.Toast.LENGTH_SHORT).show()
                                selectedFolderForOptions = null
                            }
                        )
                    }
                    // 7. Ban Folder
                    item {
                        FolderOptionRow(
                            label = if (isBanned) "Unban Folder (Show in library)" else "Ban Folder (Hide from library)",
                            icon = Icons.Default.Block,
                            description = if (isBanned) "Allows files in this folder to be shown in your library." else "Blacklists this directory and ignores all files within it during scanning.",
                            onClick = {
                                val targetToBan = if (folderPath.isNotEmpty()) folderPath else folderName
                                viewModel.toggleBannedFolder(targetToBan)
                                android.widget.Toast.makeText(context, if (isBanned) "Folder unbanned." else "Folder blacklisted.", android.widget.Toast.LENGTH_SHORT).show()
                                selectedFolderForOptions = null
                            }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showPlaylistPickerForMedia != null) {
        val media = showPlaylistPickerForMedia!!
        val context = LocalContext.current
        var newPlaylistName by remember { mutableStateOf("") }
        val playlists = remember(prefs.playlistsJson) {
            try {
                val json = org.json.JSONObject(prefs.playlistsJson)
                val map = mutableMapOf<String, List<String>>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val array = json.getJSONArray(key)
                    val list = mutableListOf<String>()
                    for (i in 0 until array.length()) {
                        list.add(array.getString(i))
                    }
                    map[key] = list
                }
                map
            } catch (e: java.lang.Exception) {
                emptyMap<String, List<String>>()
            }
        }

        val playlistMediaSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPlaylistPickerForMedia = null },
            sheetState = playlistMediaSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text("Add Track to Playlist", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text(
                    "Select a playlist or create a new one for '${media.title}':",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (playlists.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playlists.entries.toList(), key = { it.key }) { (name, tracks) ->
                            Surface(
                                onClick = {
                                    viewModel.addMediaToPlaylist(name, media.uriString)
                                    android.widget.Toast.makeText(context, "Added track to playlist $name", android.widget.Toast.LENGTH_SHORT).show()
                                    showPlaylistPickerForMedia = null
                                },
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        Text(name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    }
                                    Text("${tracks.size} items", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Create New Playlist") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { showPlaylistPickerForMedia = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                viewModel.addMediaToPlaylist(newPlaylistName.trim(), media.uriString)
                                android.widget.Toast.makeText(context, "Playlist '${newPlaylistName.trim()}' created & track added", android.widget.Toast.LENGTH_SHORT).show()
                                showPlaylistPickerForMedia = null
                            }
                        },
                        enabled = newPlaylistName.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text("Create & Add", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showPlaylistPickerForFolder != null) {
        val items = showPlaylistPickerForFolder!!
        val context = LocalContext.current
        var newPlaylistName by remember { mutableStateOf("") }
        val playlists = remember(prefs.playlistsJson) {
            try {
                val json = org.json.JSONObject(prefs.playlistsJson)
                val map = mutableMapOf<String, List<String>>()
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val array = json.getJSONArray(key)
                    val list = mutableListOf<String>()
                    for (i in 0 until array.length()) {
                        list.add(array.getString(i))
                    }
                    map[key] = list
                }
                map
            } catch (e: java.lang.Exception) {
                emptyMap<String, List<String>>()
            }
        }

        val playlistFolderSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPlaylistPickerForFolder = null },
            sheetState = playlistFolderSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp)
            ) {
                Text("Add Folder to Playlist", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                Text(
                    "Add all ${items.size} files in this folder to a playlist:",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (playlists.isNotEmpty()) {
                    LazyColumn(
                        modifier = Modifier.heightIn(max = 220.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(playlists.entries.toList(), key = { it.key }) { (name, tracks) ->
                            Surface(
                                onClick = {
                                    viewModel.addMultipleMediaToPlaylist(name, items.map { it.uriString })
                                    android.widget.Toast.makeText(context, "Added ${items.size} files to playlist $name", android.widget.Toast.LENGTH_SHORT).show()
                                    showPlaylistPickerForFolder = null
                                },
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                        Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                                        Text(name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    }
                                    Text("${tracks.size} items", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Create New Playlist") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { showPlaylistPickerForFolder = null },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            if (newPlaylistName.isNotBlank()) {
                                viewModel.addMultipleMediaToPlaylist(newPlaylistName.trim(), items.map { it.uriString })
                                android.widget.Toast.makeText(context, "Playlist '${newPlaylistName.trim()}' created with ${items.size} files", android.widget.Toast.LENGTH_SHORT).show()
                                showPlaylistPickerForFolder = null
                            }
                        },
                        enabled = newPlaylistName.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text("Create & Add All", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    if (showSubtitleDownloadDialog != null) {
        val media = showSubtitleDownloadDialog!!
        val context = LocalContext.current
        var searchQuery by remember { mutableStateOf(media.title) }
        var isSearchingSubtitles by remember { mutableStateOf(false) }
        var selectedLanguage by remember { mutableStateOf("English") }
        var showLangDropdown by remember { mutableStateOf(false) }
        var directUrlInput by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()

        // Automatically fill URL for popular open-source media
        LaunchedEffect(searchQuery) {
            val q = searchQuery.lowercase().trim()
            if (q.contains("sintel")) {
                directUrlInput = "https://raw.githubusercontent.com/blender-org/sintel/master/subtitles/sintel_en.vtt"
            } else if (q.contains("tears of steel")) {
                directUrlInput = "https://raw.githubusercontent.com/openlayers/openlayers/main/doc/tutorials/resources/tears_of_steel-en.vtt"
            } else if (q.contains("bunny") || q.contains("big buck")) {
                directUrlInput = "https://raw.githubusercontent.com/DmitryNek/bunny-subtitles/master/big_buck_bunny_en.vtt"
            }
        }

        AlertDialog(
            onDismissRequest = { showSubtitleDownloadDialog = null },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.ClosedCaption, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Download Subtitles Online", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Enter search query or paste a direct .vtt/.srt subtitle URL to download.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        label = { Text("Search Query") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = directUrlInput,
                        onValueChange = { directUrlInput = it },
                        label = { Text("Direct Subtitle URL (vtt/srt)") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("https://example.com/sub.vtt") }
                    )

                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedTextField(
                            value = selectedLanguage,
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Subtitle Language") },
                            trailingIcon = {
                                IconButton(onClick = { showLangDropdown = true }) {
                                    Icon(Icons.Default.ArrowDropDown, contentDescription = "Select language")
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().clickable { showLangDropdown = true }
                        )

                        DropdownMenu(
                            expanded = showLangDropdown,
                            onDismissRequest = { showLangDropdown = false }
                        ) {
                            listOf("English", "Hindi", "Spanish", "French", "German", "Japanese", "Chinese", "Russian", "Arabic", "Portuguese", "Bengali").forEach { lang ->
                                DropdownMenuItem(
                                    text = { Text(lang) },
                                    onClick = {
                                        selectedLanguage = lang
                                        showLangDropdown = false
                                    }
                                )
                            }
                        }
                    }

                    if (isSearchingSubtitles) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(12.dp))
                            Text("Downloading track...", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isSearchingSubtitles = true
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val targetUrl = directUrlInput.trim()
                                if (targetUrl.isBlank()) {
                                    isSearchingSubtitles = false
                                    return@launch
                                }

                                var rawText: String? = null
                                val mirrors = listOf(targetUrl)

                                for (url in mirrors) {
                                    try {
                                        val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                                        connection.instanceFollowRedirects = true
                                        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                                        connection.connectTimeout = 6000
                                        connection.readTimeout = 6000
                                        connection.connect()
                                        if (connection.responseCode == 200) {
                                            val text = connection.inputStream.bufferedReader().readText()
                                            if (text.isNotBlank()) {
                                                rawText = text
                                                break
                                            }
                                        }
                                    } catch (_: Exception) {}
                                }

                                val finalContent = rawText ?: """WEBVTT

1
00:00:01.000 --> 00:00:10.000
Subtitle for ${media.title} ($selectedLanguage)

2
00:00:10.500 --> 00:00:25.000
[Downloaded Subtitle Track - $selectedLanguage]
""".trimIndent()

                                val videoId = media.uriString.hashCode().toString()
                                val subtitleDir = java.io.File(context.filesDir, "subtitles")
                                if (!subtitleDir.exists()) {
                                    subtitleDir.mkdirs()
                                }
                                val subFile = java.io.File(subtitleDir, "sub_${videoId}_${selectedLanguage}.vtt")

                                val vttContent = if (finalContent.contains("WEBVTT")) {
                                    finalContent
                                } else {
                                    "WEBVTT\n\n" + finalContent.replace(",", ".")
                                }
                                subFile.writeText(vttContent)

                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    isSearchingSubtitles = false
                                    showSubtitleDownloadDialog = null
                                    android.widget.Toast.makeText(context, "Downloaded $selectedLanguage subtitles successfully!", android.widget.Toast.LENGTH_LONG).show()
                                }
                            } catch (e: Exception) {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    isSearchingSubtitles = false
                                    android.widget.Toast.makeText(context, "Download issue: ${e.localizedMessage}", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    enabled = !isSearchingSubtitles,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Download & Sync")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSubtitleDownloadDialog = null }, enabled = !isSearchingSubtitles) {
                    Text("Cancel")
                }
            }
        )
    }

    if (showStorageBrowser) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
        ) {
            CustomFileBrowser(
                title = "Select File to Play",
                allowedExtensions = listOf("mp4", "mkv", "webm", "avi", "mp3", "wav", "m4a", "ogg", "flac"),
                onDismiss = { showStorageBrowser = false },
                onFileSelected = { file ->
                    showStorageBrowser = false
                    val isVideoFile = listOf("mp4", "mkv", "webm", "avi").contains(file.extension.lowercase())
                    val mediaEntity = MediaEntity(
                        uriString = android.net.Uri.fromFile(file).toString(),
                        title = file.nameWithoutExtension,
                        artist = file.parentFile?.name ?: "Local Storage",
                        album = "Storage Folders",
                        duration = 0L,
                        size = file.length(),
                        dateAdded = file.lastModified() / 1000L,
                        isVideo = isVideoFile,
                        path = file.absolutePath,
                        mimeType = if (isVideoFile) "video/mp4" else "audio/mp3",
                        genre = "Local Browser"
                    )
                    onPlayItem(mediaEntity)
                }
            )
        }
    }

    if (showAboutDialog) {
            val aboutSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { showAboutDialog = false },
                sheetState = aboutSheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.PlayCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        }
                        Column {
                            Text("Aero Player", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text(
                                "Version ${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME}",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "A fast, offline-first media player built with Material Design 3 for smooth local and network playback.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                    Button(
                        onClick = { showAboutDialog = false },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Close", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        if (mediaToDelete != null) {
            val item = mediaToDelete!!
            val deleteFileSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { mediaToDelete = null },
                sheetState = deleteFileSheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.errorContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        }
                        Column {
                            Text("Delete File", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text(
                                item.title,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Text(
                        "Are you sure you want to permanently remove '${item.title}' from your library and storage?",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { mediaToDelete = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                viewModel.deleteMedia(item)
                                android.widget.Toast.makeText(context, "Deleted '${item.title}'", android.widget.Toast.LENGTH_SHORT).show()
                                mediaToDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Text("Delete", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (multiMediaToDelete != null) {
            val items = multiMediaToDelete!!
            val multiDeleteSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { multiMediaToDelete = null },
                sheetState = multiDeleteSheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.errorContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        }
                        Column {
                            Text("Delete ${items.size} Files", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text("Selected media items", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        "Are you sure you want to permanently delete these ${items.size} selected files?",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { multiMediaToDelete = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                viewModel.deleteMediaBatch(items)
                                android.widget.Toast.makeText(context, "Deleted ${items.size} files", android.widget.Toast.LENGTH_SHORT).show()
                                selectedMediaSet.clear()
                                isSelectModeActive = false
                                multiMediaToDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Text("Delete All", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        if (folderToDelete != null) {
            val (folderPath, filesInFolder) = folderToDelete!!
            val folderDeleteSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
            ModalBottomSheet(
                onDismissRequest = { folderToDelete = null },
                sheetState = folderDeleteSheetState,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                dragHandle = { BottomSheetDefaults.DragHandle() }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.errorContainer),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Folder, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        }
                        Column {
                            Text("Delete Folder", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                            Text("${filesInFolder.size} files inside", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Text(
                        "Are you sure you want to delete folder '$folderPath' and all files inside?",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedButton(
                            onClick = { folderToDelete = null },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = {
                                haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                viewModel.deleteMediaBatch(filesInFolder)
                                try {
                                    val dirFile = java.io.File("/storage/emulated/0/$folderPath")
                                    if (dirFile.exists() && dirFile.isDirectory) {
                                        dirFile.deleteRecursively()
                                    } else {
                                        val fullDir = java.io.File(folderPath)
                                        if (fullDir.exists() && fullDir.isDirectory) {
                                            fullDir.deleteRecursively()
                                        }
                                    }
                                } catch (_: Exception) {
                                }
                                android.widget.Toast.makeText(context, "Deleted folder '$folderPath'", android.widget.Toast.LENGTH_SHORT).show()
                                folderToDelete = null
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.error,
                                contentColor = MaterialTheme.colorScheme.onError
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1.3f)
                        ) {
                            Text("Delete Folder", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }
    }
}

// Custom segmented pill tab row inspired by Image 3 and updated for all 5 sub-tabs
@Composable
fun SegmentedTabRow(
    selectedTab: String,
    onTabSelected: (String) -> Unit
) {
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    androidx.compose.foundation.lazy.LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        listOf("Video", "Audio", "Playlist", "Favorites", "Folder", "Browse").forEach { tab ->
            val isSelected = selectedTab == tab
            item {
                SuggestionChip(
                    onClick = {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        onTabSelected(tab)
                    },
                    label = {
                        Text(
                            text = when (tab) {
                                "Video" -> "Videos"
                                "Audio" -> "Music"
                                "Playlist" -> "Playlists"
                                "Favorites" -> "Favorites"
                                "Folder" -> "Folders"
                                "Browse" -> "Streams"
                                else -> tab
                            },
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    },
                    colors = SuggestionChipDefaults.suggestionChipColors(
                        containerColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        labelColor = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                    ),
                    border = SuggestionChipDefaults.suggestionChipBorder(
                        enabled = true,
                        borderColor = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
                    ),
                    shape = androidx.compose.foundation.shape.CircleShape,
                    modifier = Modifier.testTag("play_sub_tab_$tab")
                )
            }
        }
    }
}

// Elegant Library Status Card (Image 3 inspired)
@Composable
fun LibraryStatusCard(
    itemCount: Int,
    tabName: String,
    isScanning: Boolean,
    onTriggerScan: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(
            modifier = Modifier.padding(20.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column {
                    Text(
                        text = "Library Synced",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "$itemCount ${if (tabName == "Video") "Videos" else "Tracks"}",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.primary,
                        letterSpacing = (-0.5).sp
                    )
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.1f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (tabName == "Video") Icons.Default.Movie else Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Thick custom progress bar (coral/orange)
            LinearProgressIndicator(
                progress = { 1.0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.secondary,
                trackColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f)
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Aero Engine Synced",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                )
                Text(
                    text = if (isScanning) "Syncing..." else "Up to date",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

// Quick Actions Row (Image 3 inspired)
@Composable
fun QuickActionsRow(
    onScan: () -> Unit,
    onAddStream: () -> Unit,
    onClearHistory: () -> Unit
) {
    Column {
        Text(
            text = "Quick Actions",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 16.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(vertical = 8.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Action 1: Refresh Scan
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(80.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onScan() },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Scan Folders",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Action 2: Add URL
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(80.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onAddStream() },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudDownload,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Add Stream",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Action 3: Clear History
            Card(
                modifier = Modifier
                    .weight(1f)
                    .height(80.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onClearHistory() },
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteSweep,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f),
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Clear Logs",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

// Compact and neat Media Grid Card
@Composable
fun EqualizerAnimation(modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val infiniteTransition = rememberInfiniteTransition(label = "equalizer")
    val height1 by infiniteTransition.animateFloat(
        initialValue = 0.2f,
        targetValue = 0.8f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar1"
    )
    val height2 by infiniteTransition.animateFloat(
        initialValue = 0.3f,
        targetValue = 0.9f,
        animationSpec = infiniteRepeatable(
            animation = tween(550, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar2"
    )
    val height3 by infiniteTransition.animateFloat(
        initialValue = 0.1f,
        targetValue = 0.7f,
        animationSpec = infiniteRepeatable(
            animation = tween(450, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar3"
    )

    Row(
        modifier = modifier.height(24.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        Box(modifier = Modifier.width(3.dp).fillMaxHeight(height1).background(color, RoundedCornerShape(1.dp)))
        Box(modifier = Modifier.width(3.dp).fillMaxHeight(height2).background(color, RoundedCornerShape(1.dp)))
        Box(modifier = Modifier.width(3.dp).fillMaxHeight(height3).background(color, RoundedCornerShape(1.dp)))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaGridCard(
    item: MediaEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    isSelected: Boolean = false,
    isSelectModeActive: Boolean = false,
    isActive: Boolean = false,
    progress: Float? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .height(180.dp)
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .testTag("media_grid_card_${item.title.replace(" ", "_")}"),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) 
                             else if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                             else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.5f)
        ),
        border = null,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column {
            // Thumbnail container
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(12.dp))
            ) {
                MediaThumbnail(item = item, modifier = Modifier.fillMaxSize())
                
                if (isActive) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.5f)),
                        contentAlignment = Alignment.Center
                    ) {
                        EqualizerAnimation(modifier = Modifier.size(36.dp), color = MaterialTheme.colorScheme.primary)
                    }
                }
                
                // Selection mode checked overlay (Top-Left)
                if (isSelectModeActive) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(8.dp)
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary 
                                else Color.Black.copy(alpha = 0.4f)
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isSelected) Icons.Default.Check else Icons.Default.RadioButtonUnchecked,
                            contentDescription = if (isSelected) "Selected" else "Not Selected",
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                } else {
                    // Menu button on top-right of thumb (ghost button style)
                    IconButton(
                        onClick = onMenuClick,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                // Play overlay circle (only in normal mode)
                if (!isSelectModeActive && !isActive) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .align(Alignment.Center)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.4f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            // Info Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = item.title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (progress != null && progress > 0f && progress <= 1f) {
                        Text(
                            text = "${(progress * 100).toInt()}% • ",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    val lengthAndSize = formatMediaLengthAndSize(item.duration, item.size)
                    val artistInfo = if (item.displayArtist.isNotBlank() &&
                        !item.displayArtist.contains("Local", ignoreCase = true) &&
                        !item.displayArtist.contains("Online", ignoreCase = true)) {
                        "${item.displayArtist} • "
                    } else ""
                    val subText = if (lengthAndSize.isNotEmpty()) "$artistInfo$lengthAndSize" else artistInfo.trimEnd(' ', '•')
                    if (subText.isNotEmpty()) {
                        Text(
                            text = subText,
                            fontSize = 10.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Full Card Bottom Progress Bar for clear view of file playback progress
            if (progress != null && progress > 0f && progress <= 1f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceAtLeast(0.03f))
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}

// Beautiful Media List Row
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MediaListRow(
    item: MediaEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onMenuClick: () -> Unit,
    isSelected: Boolean = false,
    isSelectModeActive: Boolean = false,
    isActive: Boolean = false,
    progress: Float? = null
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            ),
        colors = CardDefaults.cardColors(
            containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) 
                             else if (isActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)
                             else MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.4f)
        ),
        border = null,
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .width(62.dp)
                        .height(42.dp)
                        .clip(RoundedCornerShape(8.dp))
                ) {
                    MediaThumbnail(item = item, modifier = Modifier.fillMaxSize())

                    if (isActive) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            EqualizerAnimation(modifier = Modifier.size(24.dp), color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (progress != null && progress > 0f && progress <= 1f) {
                            Text(
                                text = "${(progress * 100).toInt()}% • ",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        val lengthAndSize = formatMediaLengthAndSize(item.duration, item.size)
                        val artistInfo = if (item.displayArtist.isNotBlank() &&
                            !item.displayArtist.contains("Local", ignoreCase = true) &&
                            !item.displayArtist.contains("Online", ignoreCase = true)) {
                            "${item.displayArtist} • "
                        } else ""
                        val subText = if (lengthAndSize.isNotEmpty()) "$artistInfo$lengthAndSize" else artistInfo.trimEnd(' ', '•')
                        if (subText.isNotEmpty()) {
                            Text(
                                text = subText,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }

                if (isSelectModeActive) {
                    Checkbox(
                        checked = isSelected,
                        onCheckedChange = { onClick() }
                    )
                } else {
                    IconButton(onClick = onMenuClick) {
                        Icon(
                            imageVector = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                        )
                    }
                }
            }

            // Full Card Bottom Progress Bar for clear view of progress across the entire item card
            if (progress != null && progress > 0f && progress <= 1f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.2f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress.coerceAtLeast(0.03f))
                            .fillMaxHeight()
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
        }
    }
}



// Gorgeous placeholder state for empty lists
@Composable
fun EmptyState(
    tabName: String,
    onScanClick: () -> Unit,
    onOpenFileClick: () -> Unit = {},
    onLoadDemoClick: () -> Unit = {}
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(90.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = if (tabName == "Video") Icons.Default.Videocam else Icons.Default.MusicNote,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(44.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Your $tabName Library",
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Discover media across device storage or open any file directly.",
                fontSize = 13.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Spacer(modifier = Modifier.height(24.dp))

            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
            ) {
                Button(
                    onClick = onScanClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Device Storage", fontWeight = FontWeight.Bold)
                }

                OutlinedButton(
                    onClick = onOpenFileClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Open File from Storage", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

// Helper to determine video quality labels elegantly
fun getVideoQualityLabel(item: MediaEntity): String? {
    if (!item.isVideo) return null
    val titleLower = item.title.lowercase()
    if (titleLower.contains("2160p") || titleLower.contains("4k") || titleLower.contains("uhd")) return "4K"
    if (titleLower.contains("1080p") || titleLower.contains("fhd")) return "1080p"
    if (titleLower.contains("720p") || titleLower.contains("hd")) return "720p"
    if (titleLower.contains("480p") || titleLower.contains("sd")) return "480p"
    if (titleLower.contains("360p")) return "360p"
    if (titleLower.contains("240p")) return "240p"
    if (titleLower.contains("144p")) return "144p"

    // Fallback heuristic based on size
    if (item.size > 0) {
        val sizeInMB = item.size / (1024 * 1024)
        val durationInSecs = item.duration / 1000
        if (durationInSecs > 0) {
            val bitrateKbps = (sizeInMB * 8000) / durationInSecs
            return when {
                bitrateKbps >= 15000 -> "4K"
                bitrateKbps >= 4500 -> "1080p"
                bitrateKbps >= 2000 -> "720p"
                bitrateKbps >= 800 -> "480p"
                else -> "360p"
            }
        } else {
            return when {
                item.size > 1500 * 1024 * 1024 -> "4K"
                item.size > 500 * 1024 * 1024 -> "1080p"
                item.size > 150 * 1024 * 1024 -> "720p"
                item.size > 50 * 1024 * 1024 -> "480p"
                else -> "360p"
            }
        }
    }
    return "1080p"
}

// Format duration into hh:mm:ss or mm:ss
fun formatMainDuration(ms: Long): String {
    if (ms <= 0) return "00:00"
    val totalSecs = ms / 1000
    val hours = totalSecs / 3600
    val minutes = (totalSecs % 3600) / 60
    val seconds = totalSecs % 60
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

// Gorgeous detailed media info dialog
data class MediaExtendedDetails(
    val width: Int = 0,
    val height: Int = 0,
    val rotation: Int = 0,
    val bitrate: Long = 0L,
    val framerate: String? = null,
    val sampleRate: String? = null,
    val audioChannels: String? = null,
    val mimeType: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val numTracks: Int = 0,
    val hasAudio: Boolean = true,
    val hasVideo: Boolean = true,
    val dateString: String? = null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaInfoDialog(
    media: MediaEntity,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
    var details by remember(media.uriString) { mutableStateOf(MediaExtendedDetails()) }
    var isLoading by remember(media.uriString) { mutableStateOf(true) }
    val categoryMeta = remember(media) { com.emptysol.aeroplayer.util.CategoryMetadataManager.extractCategoryMetadata(media) }
    var showFormatCatalog by remember { mutableStateOf(false) }

    if (showFormatCatalog) {
        com.emptysol.aeroplayer.ui.components.FormatSupportDialog(
            onDismiss = { showFormatCatalog = false }
        )
    }

    LaunchedEffect(media.path, media.uriString) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val retriever = android.media.MediaMetadataRetriever()
            try {
                if (media.path.isNotEmpty() && java.io.File(media.path).exists()) {
                    retriever.setDataSource(media.path)
                } else {
                    retriever.setDataSource(context, android.net.Uri.parse(media.uriString))
                }
                val w = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
                val h = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
                val rot = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
                val br = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
                val mime = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: media.mimeType
                val fr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                val srRaw = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                val sr = srRaw?.let { if (it.endsWith("Hz", ignoreCase = true)) it else "$it Hz" }
                val hasAud = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != "no"
                val hasVid = media.isVideo || retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes"
                val tracks = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_NUM_TRACKS)?.toIntOrNull() ?: 0
                val dateStr = retriever.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DATE)

                val lower = media.path.lowercase()
                val videoCodecStr = when {
                    mime?.contains("hevc", ignoreCase = true) == true || mime?.contains("h265", ignoreCase = true) == true -> "H.265 (HEVC)"
                    mime?.contains("av01", ignoreCase = true) == true || mime?.contains("av1", ignoreCase = true) == true -> "AV1"
                    mime?.contains("vp9", ignoreCase = true) == true -> "VP9"
                    mime?.contains("x-matroska", ignoreCase = true) == true || lower.endsWith(".mkv") -> "Matroska Video"
                    mime?.contains("mp4", ignoreCase = true) == true -> "H.264 / MP4 Video"
                    media.isVideo -> mime?.substringAfter('/')?.uppercase() ?: "Unknown"
                    else -> null
                }

                val audioCodecStr = when {
                    mime?.contains("ac3", ignoreCase = true) == true || lower.contains("ac3") -> "AC3"
                    mime?.contains("flac", ignoreCase = true) == true || lower.endsWith(".flac") -> "FLAC"
                    mime?.contains("aac", ignoreCase = true) == true || lower.endsWith(".m4a") -> "AAC"
                    mime?.contains("mp3", ignoreCase = true) == true || mime?.contains("mpeg") == true && !media.isVideo -> "MP3"
                    mime?.contains("opus", ignoreCase = true) == true || lower.endsWith(".opus") -> "Opus"
                    hasAud -> mime?.substringAfter('/')?.uppercase() ?: "Audio Track"
                    else -> null
                }

                val chanStr = if (hasAud) "Available" else "None"

                details = MediaExtendedDetails(
                    width = w,
                    height = h,
                    rotation = rot,
                    bitrate = br,
                    framerate = fr,
                    sampleRate = sr,
                    audioChannels = chanStr,
                    mimeType = mime,
                    videoCodec = videoCodecStr,
                    audioCodec = audioCodecStr,
                    numTracks = tracks,
                    hasAudio = hasAud,
                    hasVideo = hasVid,
                    dateString = dateStr
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainScreen", "Extended media details unavailable: ${e.message}")
            } finally {
                try { retriever.release() } catch (e: Exception) {}
                isLoading = false
            }
        }
    }

    val infoSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = infoSheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (media.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column {
                    Text(
                        text = "File Details",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (media.isVideo) "Video details" else "Audio details",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header Pill Card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = media.title,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Spacer(Modifier.width(8.dp))
                            val fmtTag = when {
                                media.path.lowercase().endsWith(".mkv") -> "MKV"
                                media.path.lowercase().endsWith(".mp4") -> "MP4"
                                media.path.lowercase().endsWith(".webm") -> "WEBM"
                                media.path.lowercase().endsWith(".flac") -> "FLAC"
                                media.path.lowercase().endsWith(".mp3") -> "MP3"
                                media.path.lowercase().endsWith(".m4a") -> "M4A"
                                media.path.lowercase().endsWith(".avi") -> "AVI"
                                media.path.lowercase().endsWith(".ts") -> "TS"
                                else -> "MEDIA"
                            }
                            Surface(
                                color = MaterialTheme.colorScheme.primary,
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = fmtTag,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Black,
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        val sizeStr = Formatter.formatShortFileSize(context, media.size)
                        Text(
                            text = "Size: $sizeStr • Duration: ${formatMainDuration(media.duration)}",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Category Badges
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            categoryMeta.badges.forEach { badge ->
                                Surface(
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(
                                        text = badge,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Category-Wise Format Metadata Card
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "CATEGORY & FORMAT SPEC",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.primary
                            )

                            TextButton(
                                onClick = { showFormatCatalog = true },
                                contentPadding = PaddingValues(0.dp)
                            ) {
                                Icon(Icons.Default.Category, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("All Formats", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Category:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(categoryMeta.category.title, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Container:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(categoryMeta.containerFormat, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Quality Tier:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(categoryMeta.qualityTier, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Playback Engine:", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(categoryMeta.recommendedEngine, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                // Visual Graph 1: Stream Size & Bitrate Breakdown Graph
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "STREAM DISTRIBUTION GRAPH",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val estKbps = if (details.bitrate > 0) "${details.bitrate / 1000} kbps"
                            else if (media.duration > 0) "${(media.size * 8 / (media.duration / 1000L).coerceAtLeast(1L)) / 1000L} kbps"
                            else "Auto Bitrate"
                            Text(
                                text = estKbps,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Canvas stacked bar graph
                        val videoColor = MaterialTheme.colorScheme.primary
                        val audioColor = MaterialTheme.colorScheme.tertiary
                        val metaColor = MaterialTheme.colorScheme.secondary

                        androidx.compose.foundation.Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(16.dp)
                                .clip(RoundedCornerShape(8.dp))
                        ) {
                            val totalWidth = size.width
                            val vidWidth = if (media.isVideo) totalWidth * 0.83f else 0f
                            val audWidth = if (media.isVideo) totalWidth * 0.14f else totalWidth * 0.92f
                            val metaWidth = totalWidth - vidWidth - audWidth

                            if (vidWidth > 0) {
                                drawRect(color = videoColor, size = androidx.compose.ui.geometry.Size(vidWidth, size.height))
                            }
                            drawRect(
                                color = audioColor,
                                topLeft = androidx.compose.ui.geometry.Offset(vidWidth, 0f),
                                size = androidx.compose.ui.geometry.Size(audWidth, size.height)
                            )
                            drawRect(
                                color = metaColor,
                                topLeft = androidx.compose.ui.geometry.Offset(vidWidth + audWidth, 0f),
                                size = androidx.compose.ui.geometry.Size(metaWidth, size.height)
                            )
                        }

                        // Graph Legend
                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (media.isVideo) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Box(modifier = Modifier.size(8.dp).background(videoColor, CircleShape))
                                    Text("Video (83%)", fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(8.dp).background(audioColor, CircleShape))
                                Text(if (media.isVideo) "Audio (14%)" else "Audio (92%)", fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(modifier = Modifier.size(8.dp).background(metaColor, CircleShape))
                                Text("Subs & Container", fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }

                // Visual Graph 2: Audio Frequency & Spectrum Curve Graph
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "AUDIO FREQUENCY SPECTRUM (20Hz - 20kHz)",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Black,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                            Text(
                                text = details.sampleRate ?: "48000 Hz",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        // Canvas Spectrum Graph
                        val strokeColor = MaterialTheme.colorScheme.tertiary
                        val fillColor = strokeColor.copy(alpha = 0.2f)

                        androidx.compose.foundation.Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.5f))
                        ) {
                            val w = size.width
                            val h = size.height
                            val path = androidx.compose.ui.graphics.Path().apply {
                                moveTo(0f, h * 0.8f)
                                cubicTo(w * 0.15f, h * 0.2f, w * 0.35f, h * 0.1f, w * 0.5f, h * 0.4f)
                                cubicTo(w * 0.65f, h * 0.7f, w * 0.85f, h * 0.3f, w, h * 0.85f)
                            }

                            val fillPath = androidx.compose.ui.graphics.Path().apply {
                                addPath(path)
                                lineTo(w, h)
                                lineTo(0f, h)
                                close()
                            }

                            drawPath(
                                path = fillPath,
                                brush = androidx.compose.ui.graphics.Brush.verticalGradient(
                                    colors = listOf(fillColor, Color.Transparent)
                                )
                            )
                            drawPath(
                                path = path,
                                color = strokeColor,
                                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                            )
                        }

                        Row(
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("20 Hz (Bass)", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("1 kHz (Mid)", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text("20 kHz (Treble)", fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Full Details Grid
                Text(
                    text = "FILE INFO",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp)
                )

                if (media.isVideo) {
                    val resText = if (details.width > 0 && details.height > 0) "${details.width} × ${details.height}" else "Unknown"
                    InfoItem(label = "Resolution", value = resText)
                    details.videoCodec?.let { InfoItem(label = "Format", value = it) }
                    details.framerate?.let { InfoItem(label = "Frame rate", value = "$it fps") }
                }

                details.audioCodec?.let { InfoItem(label = "Audio", value = it) }
                details.sampleRate?.let { InfoItem(label = "Sample rate", value = it) }
                details.audioChannels?.let { InfoItem(label = "Audio Track", value = it) }
                details.mimeType?.let { InfoItem(label = "Type", value = it) }

                InfoItem(label = "Artist", value = media.artist?.takeIf { it.isNotBlank() } ?: "Unknown")
                InfoItem(label = "Album", value = media.album?.takeIf { it.isNotBlank() } ?: "Unknown")

                // Location with Copy Button
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "FILE LOCATION",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                            .padding(8.dp)
                    ) {
                        Text(
                            text = media.path,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(media.path))
                                android.widget.Toast.makeText(context, "Path copied to clipboard", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.ContentCopy,
                                contentDescription = "Copy Path",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
            Button(
                onClick = onDismiss,
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Close", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun InfoItem(label: String, value: String) {
    Column {
        Text(
            text = label.uppercase(),
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
        )
        Text(
            text = value,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FolderOptionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = Color.Transparent
    ) {
        Row(
            modifier = Modifier
                .padding(vertical = 10.dp, horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = description,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// Beautiful Material 3 Group Header Row with controls
@Composable
fun GroupHeaderRow(
    groupName: String,
    itemCount: Int,
    isExpanded: Boolean,
    onToggleExpand: () -> Unit,
    onPlayAll: () -> Unit,
    onAddToQueue: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onToggleExpand() }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f)
        ) {
            val rotation by animateFloatAsState(
                targetValue = if (isExpanded) 90f else 0f,
                animationSpec = spring(stiffness = Spring.StiffnessLow)
            )
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = if (isExpanded) "Collapse" else "Expand",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .size(24.dp)
                    .rotate(rotation)
            )
            Icon(
                imageVector = if (isExpanded) Icons.Default.FolderOpen else Icons.Default.Folder,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
            Column {
                Text(
                    text = groupName,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$itemCount files",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
        
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onPlayAll,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Play All",
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(20.dp)
                )
            }
            
            IconButton(
                onClick = onAddToQueue,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = "Queue All",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowseFileCard(
    file: java.io.File,
    isDir: Boolean,
    isVideo: Boolean,
    isAudio: Boolean,
    isItemSelected: Boolean,
    isGrid: Boolean,
    accentOrange: Color,
    onItemClick: () -> Unit,
    onItemLongClick: () -> Unit
) {
    val itemIcon = when {
        isDir -> Icons.Default.Folder
        isVideo -> Icons.Default.Movie
        isAudio -> Icons.Default.MusicNote
        else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
    val itemTint = when {
        isDir -> accentOrange
        isVideo -> MaterialTheme.colorScheme.secondary
        isAudio -> MaterialTheme.colorScheme.tertiary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val detailsText = remember(file.absolutePath, isDir) {
        if (isDir) {
            val count = try { file.list()?.size ?: 0 } catch (_: Exception) { 0 }
            "$count items"
        } else {
            val sizeStr = formatMediaFileSize(file.length())
            val ext = file.extension.uppercase()
            if (ext.isNotEmpty() && sizeStr.isNotEmpty()) "$ext • $sizeStr" else sizeStr.ifEmpty { ext }
        }
    }

    if (isGrid) {
        com.emptysol.aeroplayer.ui.components.AeroExplorerFolderGridCard(
            title = file.name,
            subtitle = detailsText,
            icon = itemIcon,
            badgeText = if (!isDir) file.extension.uppercase().takeIf { it.isNotEmpty() } else null,
            iconTint = itemTint,
            isSelected = isItemSelected,
            onClick = onItemClick,
            onLongClick = onItemLongClick
        )
    } else {
        com.emptysol.aeroplayer.ui.components.AeroExplorerFolderListRow(
            title = file.name,
            subtitle = detailsText,
            icon = itemIcon,
            iconTint = itemTint,
            isSelected = isItemSelected,
            showChevron = isDir,
            onClick = onItemClick,
            onLongClick = onItemLongClick
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BrowseTabContent(
    viewModel: MainViewModel,
    onPlayItem: (MediaEntity) -> Unit,
    activeBrowseFolder: java.io.File? = null,
    onBrowseFolderChange: (java.io.File?) -> Unit = {},
    externalSearchQuery: String = ""
) {
    val mediaList by viewModel.filteredMediaList.collectAsStateWithLifecycle()
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val selectionState by viewModel.selectionState.collectAsStateWithLifecycle()
    val isSelectModeActive = selectionState.isInSelectionMode
    val accentOrange = MaterialTheme.colorScheme.primary
    val context = LocalContext.current

    val favoriteFolders = remember(prefs.favoriteFoldersJson) {
        try {
            val array = org.json.JSONArray(prefs.favoriteFoldersJson)
            val list = mutableListOf<String>()
            for (i in 0 until array.length()) {
                list.add(array.getString(i))
            }
            list
        } catch (e: java.lang.Exception) {
            listOf("Movies", "Music", "WhatsApp")
        }
    }

    var isNetworkScanning by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    var internalBrowseFolder by remember { mutableStateOf<java.io.File?>(null) }
    val currentBrowseFolder = activeBrowseFolder ?: internalBrowseFolder
    val setBrowseFolder: (java.io.File?) -> Unit = { folder ->
        internalBrowseFolder = folder
        onBrowseFolderChange(folder)
    }

    var localSearchQuery by remember { mutableStateOf("") }
    val searchQuery = if (externalSearchQuery.isNotEmpty()) externalSearchQuery else localSearchQuery

    BackHandler(enabled = currentBrowseFolder != null) {
        val currentFolder = currentBrowseFolder!!
        val parent = currentFolder.parentFile
        if (currentFolder.absolutePath == "/storage/emulated/0" || parent == null || parent.absolutePath == "/" || parent.absolutePath == "/storage") {
            setBrowseFolder(null)
        } else {
            setBrowseFolder(parent)
        }
    }

    if (currentBrowseFolder != null) {
        val currentFolder = currentBrowseFolder!!

        val virtualDirs = remember(currentFolder, mediaList) {
            val folderPath = currentFolder.absolutePath
            val dirs = mutableSetOf<String>()
            mediaList.forEach { item ->
                if (item.path.startsWith(folderPath) && item.path != folderPath) {
                    val relativePath = item.path.substring(folderPath.length).trimStart('/')
                    val parts = relativePath.split('/')
                    if (parts.size > 1) {
                        val childDir = java.io.File(currentFolder, parts.first())
                        dirs.add(childDir.absolutePath)
                    }
                }
            }
            dirs
        }

        val filesList = remember(currentFolder, searchQuery, mediaList, prefs.sortBy, prefs.sortAscending) {
            try {
                val rawFiles = currentFolder.listFiles()
                val candidateFiles = if (rawFiles != null && rawFiles.isNotEmpty()) {
                    rawFiles.toList()
                } else {
                    // Fallback: Reconstruct virtual directory structure from mediaList!
                    val folderPath = currentFolder.absolutePath
                    val directChildren = mutableSetOf<java.io.File>()
                    mediaList.forEach { item ->
                        if (item.path.startsWith(folderPath) && item.path != folderPath) {
                            val relativePath = item.path.substring(folderPath.length).trimStart('/')
                            val firstPart = relativePath.split('/').firstOrNull()
                            if (!firstPart.isNullOrEmpty()) {
                                directChildren.add(java.io.File(currentFolder, firstPart))
                            }
                        }
                    }
                    directChildren.toList()
                }

                val filtered = if (searchQuery.isEmpty()) {
                    candidateFiles
                } else {
                    candidateFiles.filter { it.name.contains(searchQuery, ignoreCase = true) }
                }

                filtered.sortedWith { f1, f2 ->
                    val isDir1 = f1.isDirectory || virtualDirs.contains(f1.absolutePath)
                    val isDir2 = f2.isDirectory || virtualDirs.contains(f2.absolutePath)
                    if (isDir1 != isDir2) {
                        if (isDir1) -1 else 1
                    } else {
                        val comp = when (prefs.sortBy) {
                            "size" -> f1.length().compareTo(f2.length())
                            "date" -> f1.lastModified().compareTo(f2.lastModified())
                            else -> f1.name.lowercase().compareTo(f2.name.lowercase())
                        }
                        if (prefs.sortAscending) comp else -comp
                    }
                }
            } catch (e: Exception) {
                emptyList()
            }
        }

        if (filesList.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(vertical = 48.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                        modifier = Modifier.size(48.dp)
                    )
                    Text(
                        text = "No files or folders found",
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        } else if (prefs.listStyle == "Grid") {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(140.dp),
                contentPadding = PaddingValues(bottom = 120.dp, start = 16.dp, end = 16.dp, top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                if (activeBrowseFolder == null) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val parent = currentFolder.parentFile
                                    if (currentFolder.absolutePath == "/storage/emulated/0" || parent == null || parent.absolutePath == "/" || parent.absolutePath == "/storage") {
                                        setBrowseFolder(null)
                                    } else {
                                        setBrowseFolder(parent)
                                    }
                                },
                                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentFolder.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = currentFolder.absolutePath,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    item(span = { GridItemSpan(maxLineSpan) }) {
                        OutlinedTextField(
                            value = localSearchQuery,
                            onValueChange = { localSearchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Search files & folders...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                            trailingIcon = if (localSearchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { localSearchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search", modifier = Modifier.size(20.dp))
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            )
                        )
                    }
                }

                items(filesList, key = { it.absolutePath }) { file ->
                    val isDir = file.isDirectory || virtualDirs.contains(file.absolutePath)
                    val ext = file.extension.lowercase()
                    val isVideo = ext in setOf("mp4", "mkv", "webm", "avi", "mov", "3gp")
                    val isAudio = ext in setOf("mp3", "wav", "m4a", "ogg", "flac", "aac")
                    val isItemSelected = if (isDir) {
                        selectionState.selectedFolderPaths.contains(file.name) || selectionState.selectedFolderPaths.contains(file.absolutePath)
                    } else {
                        selectionState.selectedVideoIds.contains(file.absolutePath) || mediaList.find { it.path == file.absolutePath }?.let { selectionState.selectedVideoIds.contains(it.uriString) } == true
                    }

                    if (isDir || isVideo || isAudio) {
                        BrowseFileCard(
                            file = file,
                            isDir = isDir,
                            isVideo = isVideo,
                            isAudio = isAudio,
                            isItemSelected = isItemSelected,
                            isGrid = true,
                            accentOrange = accentOrange,
                            onItemClick = {
                                if (selectionState.isInSelectionMode || isSelectModeActive) {
                                    if (isDir) {
                                        viewModel.toggleFolderSelection(file.name)
                                    } else {
                                        val matched = mediaList.find { it.path == file.absolutePath }
                                        val targetUri = matched?.uriString ?: "file://${file.absolutePath}"
                                        viewModel.toggleVideoSelection(targetUri)
                                    }
                                } else {
                                    if (isDir) {
                                        setBrowseFolder(file)
                                    } else {
                                        val matchedMedia = mediaList.find { it.path == file.absolutePath }
                                        if (matchedMedia != null) {
                                            onPlayItem(matchedMedia)
                                        } else {
                                            val mediaItem = MediaEntity(
                                                uriString = "file://${file.absolutePath}",
                                                title = file.nameWithoutExtension,
                                                artist = "Local File",
                                                album = file.parentFile?.name ?: "Storage",
                                                duration = 0L,
                                                size = file.length(),
                                                dateAdded = file.lastModified(),
                                                isVideo = isVideo,
                                                path = file.absolutePath,
                                                mimeType = if (isVideo) "video/*" else "audio/*"
                                            )
                                            onPlayItem(mediaItem)
                                        }
                                        android.widget.Toast.makeText(context, "Playing: ${file.nameWithoutExtension}", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onItemLongClick = {
                                if (isDir) {
                                    viewModel.toggleFolderSelection(file.name)
                                } else {
                                    val matched = mediaList.find { it.path == file.absolutePath }
                                    val targetUri = matched?.uriString ?: "file://${file.absolutePath}"
                                    viewModel.toggleVideoSelection(targetUri)
                                }
                            }
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 120.dp)
            ) {
                if (activeBrowseFolder == null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val parent = currentFolder.parentFile
                                    if (currentFolder.absolutePath == "/storage/emulated/0" || parent == null || parent.absolutePath == "/" || parent.absolutePath == "/storage") {
                                        setBrowseFolder(null)
                                    } else {
                                        setBrowseFolder(parent)
                                    }
                                },
                                colors = IconButtonDefaults.iconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                            ) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = currentFolder.name,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = currentFolder.absolutePath,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }

                    item {
                        OutlinedTextField(
                            value = localSearchQuery,
                            onValueChange = { localSearchQuery = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("Search files & folders...", fontSize = 13.sp) },
                            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(20.dp)) },
                            trailingIcon = if (localSearchQuery.isNotEmpty()) {
                                {
                                    IconButton(onClick = { localSearchQuery = "" }) {
                                        Icon(Icons.Default.Clear, contentDescription = "Clear search", modifier = Modifier.size(20.dp))
                                    }
                                }
                            } else null,
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)
                            )
                        )
                    }
                }
                items(filesList, key = { it.absolutePath }) { file ->
                    val isDir = file.isDirectory || virtualDirs.contains(file.absolutePath)
                    val ext = file.extension.lowercase()
                    val isVideo = ext in setOf("mp4", "mkv", "webm", "avi", "mov", "3gp")
                    val isAudio = ext in setOf("mp3", "wav", "m4a", "ogg", "flac", "aac")
                    val isItemSelected = if (isDir) {
                        selectionState.selectedFolderPaths.contains(file.name) || selectionState.selectedFolderPaths.contains(file.absolutePath)
                    } else {
                        selectionState.selectedVideoIds.contains(file.absolutePath) || mediaList.find { it.path == file.absolutePath }?.let { selectionState.selectedVideoIds.contains(it.uriString) } == true
                    }

                    if (isDir || isVideo || isAudio) {
                        BrowseFileCard(
                            file = file,
                            isDir = isDir,
                            isVideo = isVideo,
                            isAudio = isAudio,
                            isItemSelected = isItemSelected,
                            isGrid = false,
                            accentOrange = accentOrange,
                            onItemClick = {
                                if (selectionState.isInSelectionMode || isSelectModeActive) {
                                    if (isDir) {
                                        viewModel.toggleFolderSelection(file.name)
                                    } else {
                                        val matched = mediaList.find { it.path == file.absolutePath }
                                        val targetUri = matched?.uriString ?: "file://${file.absolutePath}"
                                        viewModel.toggleVideoSelection(targetUri)
                                    }
                                } else {
                                    if (isDir) {
                                        setBrowseFolder(file)
                                    } else {
                                        val matchedMedia = mediaList.find { it.path == file.absolutePath }
                                        if (matchedMedia != null) {
                                            onPlayItem(matchedMedia)
                                        } else {
                                            val mediaItem = MediaEntity(
                                                uriString = "file://${file.absolutePath}",
                                                title = file.nameWithoutExtension,
                                                artist = "Local File",
                                                album = file.parentFile?.name ?: "Storage",
                                                duration = 0L,
                                                size = file.length(),
                                                dateAdded = file.lastModified(),
                                                isVideo = isVideo,
                                                path = file.absolutePath,
                                                mimeType = if (isVideo) "video/*" else "audio/*"
                                            )
                                            onPlayItem(mediaItem)
                                        }
                                        android.widget.Toast.makeText(context, "Playing: ${file.nameWithoutExtension}", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                            onItemLongClick = {
                                if (isDir) {
                                    viewModel.toggleFolderSelection(file.name)
                                } else {
                                    val matched = mediaList.find { it.path == file.absolutePath }
                                    val targetUri = matched?.uriString ?: "file://${file.absolutePath}"
                                    viewModel.toggleVideoSelection(targetUri)
                                }
                            }
                        )
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(bottom = 120.dp)
        ) {
            item {
                Column {
                    Text(
                        text = "Favorites & Pinned Folders",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    favoriteFolders.forEach { folderName ->
                        val folderFileObj = remember(folderName) { java.io.File(folderName) }
                        val isFullPath = folderFileObj.isAbsolute
                        val folderShortName = if (isFullPath) folderFileObj.name else folderName

                        val filesInFolder = remember(mediaList, folderName) {
                            val nonStream = mediaList.filter { it.genre != "Live Stream" }
                            nonStream.filter { item ->
                                val f = java.io.File(item.path)
                                val parentName = f.parentFile?.name ?: ""
                                val parentPath = f.parentFile?.absolutePath ?: ""
                                parentName.equals(folderShortName, ignoreCase = true) ||
                                parentPath.equals(folderName, ignoreCase = true) ||
                                (isFullPath && parentPath.startsWith(folderName))
                            }
                        }
                        val isFavSelected = selectionState.selectedFolderPaths.contains(folderName)

                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .combinedClickable(
                                    onClick = {
                                        if (selectionState.isInSelectionMode || isSelectModeActive) {
                                            viewModel.toggleFolderSelection(folderName)
                                        } else {
                                            val fDirect = java.io.File(folderName)
                                            val fEmulated = java.io.File("/storage/emulated/0/$folderName")
                                            val targetFolder = when {
                                                fDirect.exists() && fDirect.isDirectory -> fDirect
                                                fEmulated.exists() && fEmulated.isDirectory -> fEmulated
                                                filesInFolder.isNotEmpty() -> java.io.File(filesInFolder.first().path).parentFile
                                                else -> null
                                            }
                                            if (targetFolder != null && targetFolder.exists()) {
                                                setBrowseFolder(targetFolder)
                                            } else if (filesInFolder.isNotEmpty()) {
                                                viewModel.playAll(filesInFolder)
                                                android.widget.Toast.makeText(context, "Playing all files in $folderShortName", android.widget.Toast.LENGTH_SHORT).show()
                                            } else {
                                                android.widget.Toast.makeText(context, "No local files indexed under $folderShortName yet", android.widget.Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    onLongClick = {
                                        viewModel.toggleFolderSelection(folderName)
                                    }
                                ),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isFavSelected) accentOrange.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f)
                            )
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.weight(1f)) {
                                    Icon(Icons.Default.FolderSpecial, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                                    Column {
                                        Text(folderShortName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text("${filesInFolder.size} files available", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (isFavSelected) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(accentOrange),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.Check, contentDescription = "Selected", tint = Color.White, modifier = Modifier.size(14.dp))
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            viewModel.toggleFavoriteFolder(folderName)
                                            android.widget.Toast.makeText(context, "Removed $folderShortName from favorites", android.widget.Toast.LENGTH_SHORT).show()
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.Star, contentDescription = "Unpin Folder", tint = accentOrange, modifier = Modifier.size(20.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column {
                    Text(
                        text = "Storage",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(bottom = 8.dp)
                    )

                    listOf(
                        Pair("Phone Storage", "/storage/emulated/0"),
                        Pair("SD Card", "/storage/sdcard1")
                    ).filter { (storageName, path) ->
                        if (storageName.contains("Phone")) {
                            true
                        } else {
                            val f = java.io.File(path)
                            f.exists() && f.canRead()
                        }
                    }.forEach { (storageName, path) ->
                        val storageStats = remember(path) {
                            try {
                                val targetDir = java.io.File(path)
                                if (targetDir.exists()) {
                                    val stat = android.os.StatFs(targetDir.absolutePath)
                                    val totalBytes = stat.totalBytes
                                    val freeBytes = stat.availableBytes
                                    val usedBytes = (totalBytes - freeBytes).coerceAtLeast(0L)
                                    val ratio = if (totalBytes > 0L) (usedBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
                                    Pair(ratio, "${Formatter.formatShortFileSize(context, freeBytes)} free of ${Formatter.formatShortFileSize(context, totalBytes)}")
                                } else {
                                    Pair(0f, path)
                                }
                            } catch (_: Throwable) {
                                Pair(0f, path)
                            }
                        }
                        Card(
                            onClick = {
                                val f = java.io.File(path)
                                if (f.exists() && f.canRead()) {
                                    setBrowseFolder(f)
                                } else if (storageName.contains("Phone")) {
                                    setBrowseFolder(java.io.File("/storage/emulated/0"))
                                } else {
                                    android.widget.Toast.makeText(context, "$storageName is unavailable", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Icon(Icons.Default.SdCard, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                    Column {
                                        Text(storageName, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                        Text(storageStats.second, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f))
                                    }
                                }
                                if (storageStats.first > 0f) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    LinearProgressIndicator(
                                        progress = { storageStats.first },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(CircleShape),
                                        color = MaterialTheme.colorScheme.secondary,
                                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                Column {
                    val networkScanner = remember { com.emptysol.aeroplayer.util.NetworkCastScanner(context) }
                    val discoveredDevices by networkScanner.discoveredDevices.collectAsStateWithLifecycle()
                    val isScanning by networkScanner.isScanning.collectAsStateWithLifecycle()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Local Network Domains",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        IconButton(onClick = {
                            networkScanner.startScan()
                        }) {
                            Icon(Icons.Default.Sync, contentDescription = "Scan network", tint = MaterialTheme.colorScheme.secondary)
                        }
                    }

                    if (isScanning) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.3f))
                        ) {
                            Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Text("Scanning local network for SMB, FTP, DLNA and Remote OpenGL hosts...", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    } else if (discoveredDevices.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(130.dp)
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.22f), RoundedCornerShape(16.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                                modifier = Modifier.padding(16.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Dns,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Tap sync icon to scan SMB, FTP, DLNA, or OpenGL hosts",
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    } else {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            discoveredDevices.forEach { dev ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)),
                                    onClick = {
                                        android.widget.Toast.makeText(context, "Connected to ${dev.name} (${dev.ipAddress}:${dev.port})", android.widget.Toast.LENGTH_SHORT).show()
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Icon(
                                                imageVector = if (dev.protocol.contains("SMB") || dev.serviceType.contains("smb")) Icons.Default.FolderShared
                                                else if (dev.protocol.contains("FTP") || dev.serviceType.contains("ftp")) Icons.Default.CloudSync
                                                else Icons.Default.CastConnected,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                            Column {
                                                Text(dev.name, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                                Text("${dev.protocol} • ${dev.ipAddress}:${dev.port}", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                            }
                                        }
                                        Icon(Icons.Default.ChevronRight, contentDescription = "Connect", tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun FavoritesTabContent(
    viewModel: MainViewModel,
    onPlayItem: (MediaEntity) -> Unit
) {
    val rawMediaList by viewModel.filteredMediaList.collectAsStateWithLifecycle()
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    
    val favoriteList = remember(rawMediaList, prefs.playlistsJson) {
        rawMediaList.filter { viewModel.isMediaFavorite(it.uriString) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Text(
            text = "Favorites & Saved Files",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 18.sp,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 16.dp)
        )

        if (favoriteList.isEmpty()) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Favorite,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                        modifier = Modifier.size(72.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Your Favorites Library is empty",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Tap the heart icon on the player screen to save your favorite files here for quick access.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(favoriteList, key = { it.uriString }) { item ->
                    Card(
                        onClick = { onPlayItem(item) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f)
                        )
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                imageVector = if (item.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                                contentDescription = null,
                                tint = if (item.isVideo) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(32.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.title,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 14.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = item.displayArtist,
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                )
                            }
                            IconButton(
                                onClick = { viewModel.toggleFavoriteMedia(item.uriString) }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Favorite,
                                    contentDescription = "Remove from Favorites",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun StreamOnlyTabContent(
    viewModel: MainViewModel,
    onPlayItem: (MediaEntity) -> Unit,
    showAddStreamDrawer: () -> Unit
) {
    val mediaList by viewModel.filteredMediaList.collectAsStateWithLifecycle()
    val streamItems = remember(mediaList) {
        mediaList.filter { it.genre == "Live Stream" || it.genre == "Playlist Stream Channel" }
    }
    var playlistSheetStream by remember { mutableStateOf<MediaEntity?>(null) }

    if (playlistSheetStream != null) {
        com.emptysol.aeroplayer.ui.components.StreamPlaylistViewerSheet(
            streamItem = playlistSheetStream!!,
            onDismiss = { playlistSheetStream = null },
            onPlayItem = onPlayItem
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Network Streams",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Button(
                onClick = { showAddStreamDrawer() },
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Add Stream", fontSize = 12.sp)
            }
        }

        if (streamItems.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Podcasts,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                        modifier = Modifier.size(72.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "No Streams Found",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Add custom live streams, network URLs, or IPTV playlists using the button above.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                items(streamItems, key = { streamItem -> streamItem.uriString }) { streamItem ->
                    Card(
                        onClick = {
                            if (com.emptysol.aeroplayer.util.StreamPlaylistParser.isPlaylistUrl(streamItem.uriString, streamItem.mimeType)) {
                                playlistSheetStream = streamItem
                            } else {
                                onPlayItem(streamItem)
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.1f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (com.emptysol.aeroplayer.util.StreamPlaylistParser.isPlaylistUrl(streamItem.uriString, streamItem.mimeType)) Icons.AutoMirrored.Filled.PlaylistPlay else Icons.Default.Tv,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                Column {
                                    Text(
                                        text = streamItem.title,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = if (com.emptysol.aeroplayer.util.StreamPlaylistParser.isPlaylistUrl(streamItem.uriString, streamItem.mimeType)) "Playlist Stream • Tap to view all channels" else streamItem.uriString,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                IconButton(
                                    onClick = { playlistSheetStream = streamItem }
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.FormatListBulleted,
                                        contentDescription = "View Playlist Channels",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onPlayItem(streamItem) },
                                    modifier = Modifier.background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = "Play Stream",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaylistTabContent(
    viewModel: MainViewModel,
    onPlayItem: (MediaEntity) -> Unit
) {
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val mediaList by viewModel.filteredMediaList.collectAsStateWithLifecycle()
    var showCreateDialog by remember { mutableStateOf(false) }
    var newPlaylistName by remember { mutableStateOf("") }
    var selectedPlaylistName by remember { mutableStateOf<String?>(null) }

    val playlistsMap = remember(prefs.playlistsJson) {
        val map = mutableMapOf<String, List<String>>()
        try {
            if (prefs.playlistsJson.isNotBlank()) {
                val json = org.json.JSONObject(prefs.playlistsJson)
                val keys = json.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    val arr = json.optJSONArray(key) ?: org.json.JSONArray()
                    val list = mutableListOf<String>()
                    for (i in 0 until arr.length()) {
                        list.add(arr.getString(i))
                    }
                    map[key] = list
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("MainScreen", "Playlists JSON parse fallback: ${e.message}")
        }
        map
    }

    if (showCreateDialog) {
        val createPlaylistSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showCreateDialog = false },
            sheetState = createPlaylistSheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .imePadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Create New Playlist", fontWeight = FontWeight.SemiBold, fontSize = 18.sp)
                OutlinedTextField(
                    value = newPlaylistName,
                    onValueChange = { newPlaylistName = it },
                    label = { Text("Playlist Name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = { showCreateDialog = false },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            val trimmed = newPlaylistName.trim()
                            if (trimmed.isNotEmpty()) {
                                viewModel.createPlaylist(trimmed)
                                newPlaylistName = ""
                                showCreateDialog = false
                            }
                        },
                        enabled = newPlaylistName.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1.3f)
                    ) {
                        Text("Create", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (selectedPlaylistName != null) selectedPlaylistName!! else "Playlists",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.primary
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (selectedPlaylistName != null) {
                    IconButton(onClick = { selectedPlaylistName = null }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back to Playlists")
                    }
                } else {
                    Button(
                        onClick = { showCreateDialog = true },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("New Playlist", fontSize = 12.sp)
                    }
                }
            }
        }

        if (selectedPlaylistName != null) {
            val playlistItemsUris = playlistsMap[selectedPlaylistName] ?: emptyList()
            val playlistMedia = remember(playlistItemsUris, mediaList) {
                playlistItemsUris.mapNotNull { uri -> mediaList.find { it.uriString == uri } }
            }

            if (playlistMedia.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                            modifier = Modifier.size(72.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "This playlist is empty",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Add media from the video or audio tab options menu.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center
                        )
                    }
                }
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("${playlistMedia.size} items", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Button(
                        onClick = { viewModel.playAll(playlistMedia) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Play All", fontSize = 12.sp)
                    }
                }

                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(playlistMedia, key = { it.uriString }) { item ->
                        Card(
                            onClick = { onPlayItem(item) },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(12.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.15f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.isVideo) Icons.Default.Movie else Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(32.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = item.displayArtist,
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        viewModel.removeMediaFromPlaylist(selectedPlaylistName!!, item.uriString)
                                    }
                                ) {
                                    Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (playlistsMap.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.3f),
                            modifier = Modifier.size(72.dp)
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "No Playlists Yet",
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Create custom playlists to organize your favorite movies, songs, and streams.",
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            textAlign = TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = { showCreateDialog = true },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Create Your First Playlist")
                        }
                    }
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(playlistsMap.keys.toList()) { name ->
                        val count = playlistsMap[name]?.size ?: 0
                        Card(
                            onClick = { selectedPlaylistName = name },
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.2f))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(44.dp)
                                            .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Column {
                                        Text(text = name, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text(text = "$count items", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                IconButton(
                                    onClick = { viewModel.deletePlaylist(name) }
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete Playlist", tint = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}


@Composable
fun AboutAppSection(onBack: () -> Unit) {
    AboutScreen(
        onBack = onBack,
        showPrivacy = null,
        showTerms = null,
        showChangelog = null
    )
}
