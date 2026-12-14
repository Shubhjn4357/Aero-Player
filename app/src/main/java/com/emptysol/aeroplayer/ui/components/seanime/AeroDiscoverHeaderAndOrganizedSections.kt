package com.emptysol.aeroplayer.ui.components.seanime

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.seanime.MergedTorrentRelease
import com.emptysol.aeroplayer.ui.components.AeroDynamicSearchBar
import com.emptysol.aeroplayer.ui.components.AeroModeSwitchPillBar
import com.emptysol.aeroplayer.ui.components.DiscoverAppTab
import com.emptysol.aeroplayer.ui.components.DiscoverRankedPosterCard

val CORE_DISCOVER_CATEGORIES = listOf(
    DiscoverCategory.ALL,
    DiscoverCategory.ANIME,
    DiscoverCategory.MANGA,
    DiscoverCategory.WEB_SERIES,
    DiscoverCategory.MOVIES,
    DiscoverCategory.NEWS_EVENTS
)

/**
 * Clean unified top bar shared across all Discover tabs (Home, Explore, Schedule, Watchlist, Sources)
 * so drawer navigation, search, and mode switching stay consistent and unclustered.
 */
@Composable
fun AeroDiscoverUnifiedTopBar(
    activeTab: DiscoverAppTab,
    aniListUsername: String,
    isSearchVisible: Boolean,
    searchQuery: String,
    onOpenMenuDrawer: () -> Unit,
    onToggleSearch: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSubmitSearch: () -> Unit,
    onClearSearch: () -> Unit,
    onSwitchToLibrary: () -> Unit
) {
    val tabTitle = when (activeTab) {
        DiscoverAppTab.HOME -> "Aero Discover"
        DiscoverAppTab.EXPLORE -> "Explore"
        DiscoverAppTab.SCHEDULE -> "Schedule"
        DiscoverAppTab.WATCHLIST -> "Library"
        DiscoverAppTab.SOURCES -> "Sources"
    }

    Surface(
        color = MaterialTheme.colorScheme.background,
        tonalElevation = 1.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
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

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = tabTitle,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (aniListUsername.isNotBlank()) {
                        Text(
                            text = "AniList • $aniListUsername",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1
                        )
                    }
                }

                IconButton(
                    onClick = onToggleSearch,
                    modifier = Modifier
                        .size(38.dp)
                        .testTag("discover_toggle_search_btn")
                ) {
                    Icon(
                        imageVector = if (isSearchVisible) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onBackground
                    )
                }

                AeroModeSwitchPillBar(
                    isDiscoverModeActive = true,
                    onSelectPlayerMode = onSwitchToLibrary,
                    onSelectDiscoverMode = {},
                    modifier = Modifier.testTag("discover_switch_to_library")
                )
            }

            AnimatedVisibility(visible = isSearchVisible) {
                AeroDynamicSearchBar(
                    query = searchQuery,
                    onQueryChange = onSearchQueryChange,
                    onSubmit = onSubmitSearch,
                    onClear = onClearSearch,
                    placeholder = "Search anime, manga, web-series, movies...",
                    inputTestTag = "discover_search_input",
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Categorized search results separating Anime, Manga, Web-Series, Movies,
 * and deduplicated direct releases from Nyaa.si & Ext.to instead of raw mixed rows.
 */
@Composable
fun AeroOrganizedSearchSections(
    query: String,
    items: List<DiscoverItem>,
    mergedReleases: List<MergedTorrentRelease>,
    watchlistKeys: Set<String>,
    onOpenDetail: (DiscoverItem) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit,
    onStreamRelease: (MergedTorrentRelease) -> Unit,
    onDownloadRelease: (MergedTorrentRelease) -> Unit
) {
    val animeHits = items.filter { it.category == DiscoverCategory.ANIME || it.isAnime }
    val mangaHits = items.filter { it.category == DiscoverCategory.MANGA }
    val seriesHits = items.filter { it.category == DiscoverCategory.WEB_SERIES || (it.isSeries && !it.isAnime) }
    val movieHits = items.filter {
        it.category in setOf(DiscoverCategory.MOVIES, DiscoverCategory.BLENDER_4K, DiscoverCategory.SCIFI_NOIR) &&
            !it.isSeries && !it.isAnime
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_organized_search_sections"),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Results for \"$query\"",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        CategorizedSearchShelf("Anime", animeHits, watchlistKeys, onOpenDetail, onQuickPlay, onToggleWatchlist)
        CategorizedSearchShelf("Manga", mangaHits, watchlistKeys, onOpenDetail, onQuickPlay, onToggleWatchlist)
        CategorizedSearchShelf("Web-Series", seriesHits, watchlistKeys, onOpenDetail, onQuickPlay, onToggleWatchlist)
        CategorizedSearchShelf("Movies", movieHits, watchlistKeys, onOpenDetail, onQuickPlay, onToggleWatchlist)

        if (mergedReleases.isNotEmpty()) {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Direct Indexer Releases (Nyaa.si / Ext.to)",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary
                )
                mergedReleases.take(8).forEach { rel ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rel.parsedTitle.ifBlank { rel.title },
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(
                                        rel.sources.joinToString(" + "),
                                        rel.resolution.takeIf { it.isNotBlank() },
                                        rel.formattedSize.takeIf { it.isNotBlank() },
                                        "${rel.bestSeeders} seeds"
                                    ).joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onStreamRelease(rel) }) {
                                Icon(Icons.Default.PlayCircle, contentDescription = "Stream release", tint = MaterialTheme.colorScheme.primary)
                            }
                            IconButton(onClick = { onDownloadRelease(rel) }) {
                                Icon(Icons.Default.Download, contentDescription = "Download release")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategorizedSearchShelf(
    title: String,
    list: List<DiscoverItem>,
    watchlistKeys: Set<String>,
    onOpenDetail: (DiscoverItem) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit
) {
    if (list.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            Text("${list.size}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(list.take(15), key = { "srch_${title}_${it.canonicalKey}_${it.id}" }) { item ->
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
