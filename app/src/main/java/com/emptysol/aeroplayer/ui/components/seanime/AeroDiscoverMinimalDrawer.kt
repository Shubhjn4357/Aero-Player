package com.emptysol.aeroplayer.ui.components.seanime

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.LibraryBooks
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.DiscoverProviderId
import com.emptysol.aeroplayer.ui.components.DiscoverAppTab

enum class DiscoverDrawerSheetMode {
    LOCAL_LIBRARY,
    PLAYLISTS_CONTINUITY,
    ANILIST_SYNC,
    AUTO_DOWNLOADER
}

/**
 * Minimal Material 3 Navigation Drawer for Aero Discover.
 * Organizes Browse, Indexers (Nyaa.si / Ext.to), Offline Library, Continuity,
 * Direct AniList Sync, Auto-Downloader, Debrid/Manga, and Player actions cleanly.
 */
@Composable
fun AeroDiscoverMinimalDrawer(
    activeTab: DiscoverAppTab,
    selectedProvider: DiscoverProviderId,
    aniListUsername: String,
    localLibraryCount: Int,
    continuityCount: Int,
    playlistCount: Int,
    autoRuleCount: Int,
    onSelectTab: (DiscoverAppTab) -> Unit,
    onSelectIndexer: (DiscoverProviderId) -> Unit,
    onOpenOfflineSheet: (DiscoverDrawerSheetMode) -> Unit,
    onOpenMangaReader: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenTorrents: () -> Unit,
    onSwitchToPlayer: () -> Unit
) {
    ModalDrawerSheet(
        modifier = Modifier
            .width(296.dp)
            .testTag("aero_discover_menu_drawer"),
        drawerContainerColor = MaterialTheme.colorScheme.surface,
        drawerShape = RoundedCornerShape(topEnd = 24.dp, bottomEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.Explore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Aero Discover",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (aniListUsername.isNotBlank()) "AniList: $aniListUsername"
                            else "Offline Library & Streams",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )

            DrawerSectionHeader("BROWSE")
            NavigationDrawerItem(
                label = { Text("Home") },
                icon = { Icon(Icons.Default.Home, contentDescription = null) },
                selected = activeTab == DiscoverAppTab.HOME,
                onClick = { onSelectTab(DiscoverAppTab.HOME) },
                modifier = Modifier.testTag("drawer_nav_home")
            )
            NavigationDrawerItem(
                label = { Text("Explore Catalog") },
                icon = { Icon(Icons.Default.GridView, contentDescription = null) },
                selected = activeTab == DiscoverAppTab.EXPLORE &&
                    selectedProvider != DiscoverProviderId.NYAA_SI &&
                    selectedProvider != DiscoverProviderId.EXT_TO,
                onClick = {
                    onSelectIndexer(DiscoverProviderId.ALL_SOURCES)
                    onSelectTab(DiscoverAppTab.EXPLORE)
                }
            )
            NavigationDrawerItem(
                label = { Text("Nyaa.si Anime & Manga") },
                icon = { Icon(Icons.Default.TravelExplore, contentDescription = null) },
                selected = activeTab == DiscoverAppTab.EXPLORE && selectedProvider == DiscoverProviderId.NYAA_SI,
                onClick = {
                    onSelectIndexer(DiscoverProviderId.NYAA_SI)
                    onSelectTab(DiscoverAppTab.EXPLORE)
                },
                modifier = Modifier.testTag("drawer_nav_nyaa")
            )
            NavigationDrawerItem(
                label = { Text("Ext.to & Mirror Index") },
                icon = { Icon(Icons.Default.Public, contentDescription = null) },
                selected = activeTab == DiscoverAppTab.EXPLORE && selectedProvider == DiscoverProviderId.EXT_TO,
                onClick = {
                    onSelectIndexer(DiscoverProviderId.EXT_TO)
                    onSelectTab(DiscoverAppTab.EXPLORE)
                },
                modifier = Modifier.testTag("drawer_nav_ext_to")
            )
            NavigationDrawerItem(
                label = { Text("Air Schedule") },
                icon = { Icon(Icons.Default.CalendarMonth, contentDescription = null) },
                selected = activeTab == DiscoverAppTab.SCHEDULE,
                onClick = { onSelectTab(DiscoverAppTab.SCHEDULE) }
            )
            NavigationDrawerItem(
                label = { Text("Watchlist") },
                icon = { Icon(Icons.Default.Bookmark, contentDescription = null) },
                selected = activeTab == DiscoverAppTab.WATCHLIST,
                onClick = { onSelectTab(DiscoverAppTab.WATCHLIST) }
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )

            DrawerSectionHeader("OFFLINE LIBRARY & SYNC")
            NavigationDrawerItem(
                label = { Text("Local Folder Scanner") },
                icon = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                badge = {
                    if (localLibraryCount > 0) {
                        Text("$localLibraryCount", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                },
                selected = false,
                onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.LOCAL_LIBRARY) },
                modifier = Modifier.testTag("drawer_nav_local_scanner")
            )
            NavigationDrawerItem(
                label = { Text("Continuity & Playlists") },
                icon = { Icon(Icons.AutoMirrored.Filled.LibraryBooks, contentDescription = null) },
                badge = {
                    val total = continuityCount + playlistCount
                    if (total > 0) {
                        Text("$total", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                },
                selected = false,
                onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.PLAYLISTS_CONTINUITY) },
                modifier = Modifier.testTag("drawer_nav_playlists")
            )
            NavigationDrawerItem(
                label = { Text("AniList Sync & Stats") },
                icon = { Icon(Icons.Default.BarChart, contentDescription = null) },
                selected = false,
                onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.ANILIST_SYNC) },
                modifier = Modifier.testTag("drawer_nav_anilist")
            )
            NavigationDrawerItem(
                label = { Text("Auto-Download & Quality") },
                icon = { Icon(Icons.Default.AutoAwesome, contentDescription = null) },
                badge = {
                    if (autoRuleCount > 0) {
                        Text("$autoRuleCount", fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                },
                selected = false,
                onClick = { onOpenOfflineSheet(DiscoverDrawerSheetMode.AUTO_DOWNLOADER) },
                modifier = Modifier.testTag("drawer_nav_autoselect")
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            )

            DrawerSectionHeader("TOOLS & PLAYER")
            NavigationDrawerItem(
                label = { Text("Debrid, Servers & Feeds") },
                icon = { Icon(Icons.Default.Dns, contentDescription = null) },
                selected = activeTab == DiscoverAppTab.SOURCES,
                onClick = { onSelectTab(DiscoverAppTab.SOURCES) }
            )
            NavigationDrawerItem(
                label = { Text("Manga Reader") },
                icon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
                selected = false,
                onClick = onOpenMangaReader
            )
            NavigationDrawerItem(
                label = { Text("Quick Search Palette") },
                icon = { Icon(Icons.Default.Terminal, contentDescription = null) },
                selected = false,
                onClick = onOpenCommandPalette
            )
            NavigationDrawerItem(
                label = { Text("Torrent Downloads") },
                icon = { Icon(Icons.Default.Download, contentDescription = null) },
                selected = false,
                onClick = onOpenTorrents
            )
            NavigationDrawerItem(
                label = { Text("Back to Media Player") },
                icon = { Icon(Icons.Default.PlayCircleOutline, contentDescription = null) },
                selected = false,
                onClick = onSwitchToPlayer
            )
        }
    }
}

@Composable
private fun DrawerSectionHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
    )
}
