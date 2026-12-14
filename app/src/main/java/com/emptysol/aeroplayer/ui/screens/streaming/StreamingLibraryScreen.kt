package com.emptysol.aeroplayer.ui.screens.streaming

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.data.database.HistoryEntity
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.data.database.catalogue.LibraryItemWithMedia
import com.emptysol.aeroplayer.data.library.WatchStatus
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.resolver.seanime.SeanimeTitleNormalizer
import com.emptysol.aeroplayer.ui.components.media.*
import com.emptysol.aeroplayer.ui.theme.AeroTheme
import com.emptysol.aeroplayer.ui.viewmodel.toDiscoverItem

enum class LibrarySegment(val label: String) {
    ALL("All"),
    MOVIES("Movies"),
    TV_SHOWS("TV Shows"),
    ANIME("Anime"),
    RECENTLY_ADDED("Recently Added"),
    RECENTLY_PLAYED("Recently Played"),
    WATCHLIST("Watchlist"),
    COMPLETED("Completed"),
    DOWNLOADS("Local Files")
}

private data class UnifiedLibraryItem(
    val id: String,
    val canonicalKey: String,
    val title: String,
    val posterUrl: String?,
    val categoryLabel: String,
    val mediaTypeTag: String,
    val year: Int?,
    val rating: Float?,
    val genres: List<String>,
    val statusLabel: String,
    val addedOrUpdatedMs: Long,
    val isLocalFile: Boolean,
    val discoverItem: DiscoverItem? = null,
    val mediaEntity: MediaEntity? = null
)

/**
 * Personal Media Library combining local media, Watchlist, Watching/Completed collections,
 * Grid/List toggle, multi-sort, multi-filter, library search, duplicate detection, and multi-select actions.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun StreamingLibraryScreen(
    libraryEntries: List<LibraryItemWithMedia>,
    localMedia: List<MediaEntity>,
    historyList: List<HistoryEntity>,
    hiddenMediaUris: Set<String>,
    onOpenDiscoverDetails: (DiscoverItem) -> Unit,
    onPlayLocalMedia: (MediaEntity) -> Unit,
    onHideLocalUris: (Set<String>) -> Unit,
    onRemoveLibraryIds: (Set<String>) -> Unit,
    onOpenLocalBrowser: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSegment by rememberSaveable { mutableStateOf(LibrarySegment.ALL) }
    var isGridView by rememberSaveable { mutableStateOf(true) }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var filterCriteria by remember { mutableStateOf(MediaFilterCriteria(sortBy = "Date Added")) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var isSelectMode by remember { mutableStateOf(false) }
    val selectedIds = remember { mutableStateListOf<String>() }

    val unifiedItems = remember(libraryEntries, localMedia, historyList, hiddenMediaUris) {
        val out = mutableListOf<UnifiedLibraryItem>()
        libraryEntries.forEach { entry ->
            val dItem = entry.toDiscoverItem()
            out += UnifiedLibraryItem(
                id = "cat_${entry.media.id}",
                canonicalKey = SeanimeTitleNormalizer.normalize(entry.media.title).denoisedTitle,
                title = entry.media.title,
                posterUrl = entry.media.posterUrl,
                categoryLabel = dItem.category.label,
                mediaTypeTag = entry.media.mediaType,
                year = entry.media.year,
                rating = entry.media.rating,
                genres = dItem.genres,
                statusLabel = entry.libraryEntry.watchStatus,
                addedOrUpdatedMs = entry.libraryEntry.updatedAtMs,
                isLocalFile = false,
                discoverItem = dItem
            )
        }
        val historyTimeByUri = historyList.associate { it.uriString to it.lastPlayedTime }
        localMedia.filter { it.isVideo && it.uriString !in hiddenMediaUris }.forEach { media ->
            out += UnifiedLibraryItem(
                id = "loc_${media.uriString}",
                canonicalKey = SeanimeTitleNormalizer.normalize(media.title).denoisedTitle,
                title = media.title,
                posterUrl = media.uriString,
                categoryLabel = "Local File",
                mediaTypeTag = if (media.genre?.contains("Anime", true) == true) MediaType.ANIME.name else MediaType.MOVIE.name,
                year = null,
                rating = null,
                genres = listOfNotNull(media.genre?.takeIf { it.isNotBlank() }),
                statusLabel = if (historyTimeByUri.containsKey(media.uriString)) WatchStatus.WATCHING.name else "LOCAL",
                addedOrUpdatedMs = historyTimeByUri[media.uriString] ?: (media.dateAdded * 1000L),
                isLocalFile = true,
                mediaEntity = media
            )
        }
        out
    }

    val duplicateKeys = remember(unifiedItems) {
        unifiedItems.groupBy { it.canonicalKey }
            .filter { (key, list) -> key.isNotBlank() && list.size > 1 }
            .keys
    }

    val visibleItems = remember(unifiedItems, selectedSegment, searchQuery, filterCriteria, historyList) {
        val historyUris = historyList.map { it.uriString }.toSet()
        unifiedItems
            .filter { item ->
                val segmentOk = when (selectedSegment) {
                    LibrarySegment.ALL -> true
                    LibrarySegment.MOVIES -> item.mediaTypeTag == MediaType.MOVIE.name
                    LibrarySegment.TV_SHOWS -> item.mediaTypeTag == MediaType.TV_SERIES.name
                    LibrarySegment.ANIME -> item.mediaTypeTag == MediaType.ANIME.name
                    LibrarySegment.RECENTLY_ADDED -> true
                    LibrarySegment.RECENTLY_PLAYED -> item.mediaEntity?.uriString in historyUris || item.statusLabel == WatchStatus.WATCHING.name
                    LibrarySegment.WATCHLIST -> item.discoverItem != null
                    LibrarySegment.COMPLETED -> item.statusLabel == WatchStatus.COMPLETED.name
                    LibrarySegment.DOWNLOADS -> item.isLocalFile
                }
                val queryOk = searchQuery.isBlank() || item.title.contains(searchQuery, true)
                val genreOk = filterCriteria.genre.equals("All", true) || item.genres.any { it.equals(filterCriteria.genre, true) }
                val statusOk = filterCriteria.status.equals("All", true) || item.statusLabel.equals(filterCriteria.status, true)
                segmentOk && queryOk && genreOk && statusOk
            }
            .let { list ->
                when (filterCriteria.sortBy) {
                    "Title" -> list.sortedBy { it.title.lowercase() }
                    "Year" -> list.sortedByDescending { it.year ?: 0 }
                    "Rating" -> list.sortedByDescending { it.rating ?: 0f }
                    else -> list.sortedByDescending { it.addedOrUpdatedMs }
                }
            }
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("streaming_library_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isSelectMode) "${selectedIds.size} Selected" else "My Library",
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier.weight(1f)
                )
                if (isSelectMode) {
                    IconButton(onClick = {
                        val locUris = visibleItems.filter { it.id in selectedIds && it.mediaEntity != null }
                            .mapNotNull { it.mediaEntity?.uriString }.toSet()
                        val catIds = visibleItems.filter { it.id in selectedIds && it.discoverItem != null }
                            .mapNotNull { it.discoverItem?.id }.toSet()
                        if (locUris.isNotEmpty()) onHideLocalUris(locUris)
                        if (catIds.isNotEmpty()) onRemoveLibraryIds(catIds)
                        selectedIds.clear()
                        isSelectMode = false
                    }) {
                        Icon(Icons.Default.DeleteOutline, contentDescription = "Remove selected items")
                    }
                    IconButton(onClick = {
                        selectedIds.clear()
                        isSelectMode = false
                    }) {
                        Icon(Icons.Default.Close, contentDescription = "Exit multi-select")
                    }
                } else {
                    IconButton(
                        onClick = { isGridView = !isGridView },
                        modifier = Modifier.testTag("library_layout_toggle_btn")
                    ) {
                        Icon(
                            imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.GridView,
                            contentDescription = if (isGridView) "Switch to list layout" else "Switch to grid layout"
                        )
                    }
                    IconButton(onClick = onOpenLocalBrowser) {
                        Icon(Icons.Default.FolderOpen, contentDescription = "Browse device folders")
                    }
                }
            }

            AeroStreamingSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                onSubmit = {},
                onClear = { searchQuery = "" },
                onOpenFilters = { showFilterSheet = true },
                placeholder = "Search in My Library...",
                modifier = Modifier.padding(horizontal = AeroTheme.spacing.md)
            )

            LazyRow(
                contentPadding = PaddingValues(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
            ) {
                items(LibrarySegment.entries, key = { it.name }) { seg ->
                    FilterChip(
                        selected = selectedSegment == seg,
                        onClick = { selectedSegment = seg },
                        label = { Text(seg.label, style = MaterialTheme.typography.labelMedium) },
                        modifier = Modifier.testTag("library_seg_${seg.name}")
                    )
                }
            }

            if (duplicateKeys.isNotEmpty()) {
                Surface(
                    shape = RoundedCornerShape(AeroTheme.radius.sm),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.xxs)
                ) {
                    Text(
                        text = "${duplicateKeys.size} matching title(s) unified across local files & watchlist",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = AeroTheme.spacing.sm, vertical = AeroTheme.spacing.xs)
                    )
                }
            }

            if (visibleItems.isEmpty()) {
                EmptyState(
                    icon = Icons.Default.VideoLibrary,
                    title = "No media in ${selectedSegment.label}",
                    message = "Add titles to your Watchlist or scan your device folders to build your library.",
                    actionLabel = "Browse Folders",
                    onActionClick = onOpenLocalBrowser,
                    modifier = Modifier.weight(1f)
                )
            } else if (isGridView) {
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = 132.dp),
                    contentPadding = PaddingValues(start = AeroTheme.spacing.md, end = AeroTheme.spacing.md, top = AeroTheme.spacing.xs, bottom = 104.dp),
                    horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm),
                    verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.md),
                    modifier = Modifier.weight(1f).testTag("library_grid_view")
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        val isSelected = item.id in selectedIds
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(AeroTheme.radius.md))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectMode) {
                                            if (isSelected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                        } else {
                                            item.discoverItem?.let(onOpenDiscoverDetails)
                                                ?: item.mediaEntity?.let(onPlayLocalMedia)
                                        }
                                    },
                                    onLongClick = {
                                        isSelectMode = true
                                        if (!isSelected) selectedIds.add(item.id)
                                    }
                                )
                        ) {
                            MediaPoster(
                                title = item.title,
                                posterUrl = item.posterUrl,
                                categoryLabel = item.categoryLabel,
                                subtitle = if (item.canonicalKey in duplicateKeys) "${item.categoryLabel} • Duplicate match" else item.categoryLabel,
                                qualityBadge = if (isSelected) "SELECTED" else null,
                                width = 160.dp,
                                onClick = {
                                    if (isSelectMode) {
                                        if (isSelected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                    } else {
                                        item.discoverItem?.let(onOpenDiscoverDetails)
                                            ?: item.mediaEntity?.let(onPlayLocalMedia)
                                    }
                                }
                            )
                        }
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(start = AeroTheme.spacing.md, end = AeroTheme.spacing.md, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs),
                    modifier = Modifier.weight(1f).testTag("library_list_view")
                ) {
                    items(visibleItems, key = { it.id }) { item ->
                        val isSelected = item.id in selectedIds
                        Surface(
                            shape = RoundedCornerShape(AeroTheme.radius.md),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(AeroTheme.radius.md))
                                .combinedClickable(
                                    onClick = {
                                        if (isSelectMode) {
                                            if (isSelected) selectedIds.remove(item.id) else selectedIds.add(item.id)
                                        } else {
                                            item.discoverItem?.let(onOpenDiscoverDetails)
                                                ?: item.mediaEntity?.let(onPlayLocalMedia)
                                        }
                                    },
                                    onLongClick = {
                                        isSelectMode = true
                                        if (!isSelected) selectedIds.add(item.id)
                                    }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(AeroTheme.spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = listOfNotNull(item.categoryLabel, item.year?.toString(), item.statusLabel).joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isSelectMode) {
                                    Checkbox(checked = isSelected, onCheckedChange = {
                                        if (it) selectedIds.add(item.id) else selectedIds.remove(item.id)
                                    })
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        MediaFilterSheet(
            criteria = filterCriteria,
            availableGenres = unifiedItems.flatMap { it.genres }.distinct().sorted(),
            availableLanguages = listOf("English", "Japanese", "Hindi"),
            availableQualities = listOf("4K", "1080p", "720p"),
            availableStatuses = listOf("PLAN_TO_WATCH", "WATCHING", "COMPLETED", "LOCAL"),
            sortOptions = listOf("Date Added", "Title", "Year", "Rating"),
            onApply = { filterCriteria = it },
            onDismiss = { showFilterSheet = false }
        )
    }
}
