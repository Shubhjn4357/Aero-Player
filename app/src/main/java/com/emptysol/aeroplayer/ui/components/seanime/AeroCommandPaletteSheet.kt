package com.emptysol.aeroplayer.ui.components.seanime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.ui.components.DiscoverAsyncImage

/**
 * Native Android translation of Seanime's `Sea Command` quick command palette.
 * Lets users jump to any screen, run slash shortcuts, open magnet links, or filter titles in one tap.
 */
enum class AeroQuickCommandAction(
    val slashTrigger: String,
    val label: String,
    val subtitle: String,
    val icon: ImageVector
) {
    HOME("/home", "Home", "Return to featured discovery feed", Icons.Default.Home),
    EXPLORE("/explore", "Explore Catalog", "Browse all movies, series, and anime", Icons.Default.Explore),
    SCHEDULE("/schedule", "Airing Schedule", "Weekly episodes and countdowns", Icons.Default.CalendarMonth),
    WATCHLIST("/watchlist", "My List & Progress", "Saved titles, lists, and watch history", Icons.Default.Favorite),
    SOURCES("/sources", "Servers & Sources", "Media servers, streams, and preferences", Icons.Default.Dns),
    MANGA("/manga", "Manga Reader", "Read server manga or local comic archives", Icons.AutoMirrored.Filled.MenuBook),
    TORRENTS("/torrents", "Downloads & Torrents", "Open transfer queue and auto-downloads", Icons.Default.Downloading),
    LIBRARY("/library", "Local Player Library", "Switch to device video and audio files", Icons.Default.VideoLibrary),
    PLAYLISTS("/playlists", "Playlists & Stats", "Open anime playlists and watch statistics", Icons.AutoMirrored.Filled.QueueMusic)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AeroCommandPaletteSheet(
    catalogItems: List<DiscoverItem>,
    serverLibraryItems: List<DiscoverItem>,
    onDismiss: () -> Unit,
    onExecuteCommand: (AeroQuickCommandAction) -> Unit,
    onSearchCatalog: (String) -> Unit,
    onSelectItem: (DiscoverItem) -> Unit,
    onStreamMagnet: (String) -> Unit
) {
    var input by remember { mutableStateOf("") }
    val trimmed = input.trim()
    val isMagnet = trimmed.startsWith("magnet:?", ignoreCase = true)

    val matchingCommands = remember(trimmed) {
        val q = trimmed.lowercase()
        if (q.isBlank()) AeroQuickCommandAction.entries
        else AeroQuickCommandAction.entries.filter {
            it.slashTrigger.contains(q) || it.label.lowercase().contains(q.removePrefix("/"))
        }
    }

    val matchingTitles = remember(trimmed, catalogItems, serverLibraryItems) {
        val q = trimmed.removePrefix("/search ").trim().lowercase()
        if (q.length < 2 || isMagnet) emptyList()
        else (serverLibraryItems + catalogItems)
            .distinctBy { it.canonicalKey }
            .filter { it.title.lowercase().contains(q) }
            .take(8)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .testTag("aero_command_palette_sheet"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Quick Command",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Jump to a title, run a /command, or paste a magnet link",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text("Type /schedule, a title, or magnet:?xt=...") },
                leadingIcon = { Icon(Icons.Default.Terminal, contentDescription = null) },
                trailingIcon = {
                    if (input.isNotEmpty()) {
                        IconButton(onClick = { input = "" }) {
                            Icon(Icons.Default.Clear, contentDescription = "Clear")
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("aero_command_input")
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(
                    listOf(
                        "/schedule" to AeroQuickCommandAction.SCHEDULE,
                        "/manga" to AeroQuickCommandAction.MANGA,
                        "/playlists" to AeroQuickCommandAction.PLAYLISTS,
                        "/sources" to AeroQuickCommandAction.SOURCES,
                        "/library" to AeroQuickCommandAction.LIBRARY
                    )
                ) { (chipLabel, action) ->
                    AssistChip(
                        onClick = {
                            onDismiss()
                            onExecuteCommand(action)
                        },
                        label = { Text(chipLabel, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp)
            ) {
                if (isMagnet) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    onStreamMagnet(trimmed)
                                }
                                .testTag("aero_command_magnet_action")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Bolt, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Open Magnet Link", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer)
                                    Text(trimmed, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                if (trimmed.isNotBlank() && !trimmed.startsWith("/") && !isMagnet) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    onSearchCatalog(trimmed)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Text("Search \"$trimmed\" across all sources", fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }

                if (matchingTitles.isNotEmpty()) {
                    items(matchingTitles, key = { "cmd_item_${it.canonicalKey}" }) { item ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    onDismiss()
                                    onSelectItem(item)
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                DiscoverAsyncImage(
                                    imageUrl = item.posterUrl,
                                    title = item.title,
                                    categoryLabel = item.category.label,
                                    modifier = Modifier
                                        .size(width = 40.dp, height = 54.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = listOfNotNull(item.category.displayName, item.year?.toString()).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }

                items(matchingCommands, key = { it.name }) { cmd ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                onDismiss()
                                onExecuteCommand(cmd)
                            }
                            .testTag("aero_command_item_${cmd.name}")
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(cmd.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cmd.label, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.labelLarge)
                                Text(cmd.subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(cmd.slashTrigger, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }
        }
    }
}
