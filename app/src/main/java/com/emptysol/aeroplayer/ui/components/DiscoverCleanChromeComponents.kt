package com.emptysol.aeroplayer.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Downloading
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FilterList
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Hub
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverProviderId
import com.emptysol.aeroplayer.openscreen.OpenScreenGenre
import com.emptysol.aeroplayer.ui.screens.DiscoverAdvancedFilterState

/**
 * Calm, spacious single-row top bar shared across every Discover tab.
 * Keeps primary navigation inside the Menu Drawer (left) and contextual actions (Search / Filter / Trailing) clean on the right.
 */
@Composable
fun DiscoverCleanTopBar(
    title: String,
    subtitle: String? = null,
    onOpenMenuDrawer: () -> Unit,
    showSearchButton: Boolean = false,
    isSearchOpen: Boolean = false,
    onToggleSearch: (() -> Unit)? = null,
    showFilterButton: Boolean = false,
    activeFilterCount: Int = 0,
    onOpenFilterSheet: (() -> Unit)? = null,
    trailingContent: (@Composable () -> Unit)? = null,
    searchQuery: String = "",
    onSearchQueryChange: ((String) -> Unit)? = null,
    onSubmitSearch: (() -> Unit)? = null,
    onClearSearch: (() -> Unit)? = null,
    searchPlaceholder: String = "Search movies, series, anime...",
    searchInputTestTag: String = "discover_search_input",
    isSearchLoading: Boolean = false,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onOpenMenuDrawer,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("discover_menu_drawer_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Menu,
                    contentDescription = "Open Discover Menu",
                    tint = MaterialTheme.colorScheme.onBackground
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 4.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (showSearchButton && onToggleSearch != null) {
                IconButton(
                    onClick = onToggleSearch,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("discover_toggle_search_btn")
                ) {
                    Icon(
                        imageVector = if (isSearchOpen) Icons.Default.Close else Icons.Default.Search,
                        contentDescription = if (isSearchOpen) "Close Search" else "Search",
                        tint = if (isSearchOpen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                    )
                }
            }

            if (showFilterButton && onOpenFilterSheet != null) {
                IconButton(
                    onClick = onOpenFilterSheet,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("discover_open_filter_sheet")
                ) {
                    BadgedBox(
                        badge = {
                            if (activeFilterCount > 0) {
                                Badge(
                                    containerColor = MaterialTheme.colorScheme.primary,
                                    contentColor = MaterialTheme.colorScheme.onPrimary
                                ) {
                                    Text(
                                        text = activeFilterCount.toString(),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Filters and Sort",
                            tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                        )
                    }
                }
            }

            if (trailingContent != null) {
                trailingContent()
            }
        }

        AnimatedVisibility(
            visible = isSearchOpen && onSearchQueryChange != null && onSubmitSearch != null && onClearSearch != null,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            if (onSearchQueryChange != null && onSubmitSearch != null && onClearSearch != null) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    AeroDynamicSearchBar(
                        query = searchQuery,
                        onQueryChange = onSearchQueryChange,
                        onSubmit = onSubmitSearch,
                        onClear = onClearSearch,
                        placeholder = searchPlaceholder,
                        inputTestTag = searchInputTestTag,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp)
                    )
                    if (isSearchLoading) {
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp)
                                .height(2.dp)
                                .clip(RoundedCornerShape(50))
                                .testTag("discover_search_progress_bar"),
                            color = MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable slide-out Navigation & Tools Menu Drawer for all Discover screens.
 * Houses secondary categories, pages, Manga Reader, Torrents, Archive Explorer, and Player Library switcher
 * so individual screens stay clean and uncluttered.
 */
@Composable
fun DiscoverNavigationDrawerSheet(
    selectedTab: DiscoverAppTab,
    selectedCategory: DiscoverCategory,
    watchlistCount: Int,
    connectedServerCount: Int,
    activePlayerTitle: String?,
    onSelectTab: (DiscoverAppTab) -> Unit,
    onSelectCategory: (DiscoverCategory) -> Unit,
    onOpenFilters: () -> Unit,
    onOpenMangaReader: () -> Unit,
    onOpenTorrents: () -> Unit,
    onOpenArchiveExplorer: () -> Unit,
    onSwitchToLibrary: () -> Unit,
    onResumeActivePlayer: () -> Unit,
    onCloseDrawer: () -> Unit
) {
    val scrollState = rememberScrollState()

    ModalDrawerSheet(
        modifier = Modifier
            .width(304.dp)
            .testTag("discover_navigation_drawer_sheet"),
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .verticalScroll(scrollState)
                .padding(horizontal = 12.dp, vertical = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            // Clean Drawer Header
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Aero Discover",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Browse, filter, and switch spaces effortlessly",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Quick Mode Switch Card: Local Player & Resume
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable {
                        onCloseDrawer()
                        onSwitchToLibrary()
                    }
                    .testTag("discover_drawer_switch_to_library")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Local Player Library",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Switch to offline device videos",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!activePlayerTitle.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .clickable {
                            onCloseDrawer()
                            onResumeActivePlayer()
                        }
                        .testTag("discover_drawer_resume_player")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircleFilled,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Resume: $activePlayerTitle",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            DrawerSectionHeader("Browse")

            val navItems = listOf(
                Triple(DiscoverAppTab.HOME, "Home", Icons.Default.Home),
                Triple(DiscoverAppTab.EXPLORE, "Explore Catalog", Icons.Default.Explore),
                Triple(DiscoverAppTab.SCHEDULE, "Airing Schedule", Icons.Default.CalendarMonth),
                Triple(DiscoverAppTab.WATCHLIST, "Watchlist & Lists", Icons.Default.Bookmark),
                Triple(DiscoverAppTab.SOURCES, "Sources & Servers", Icons.Default.Hub)
            )
            navItems.forEach { (tab, label, icon) ->
                val badgeText = when {
                    tab == DiscoverAppTab.WATCHLIST && watchlistCount > 0 -> watchlistCount.toString()
                    tab == DiscoverAppTab.SOURCES && connectedServerCount > 0 -> "$connectedServerCount"
                    else -> null
                }
                NavigationDrawerItem(
                    icon = { Icon(icon, contentDescription = null) },
                    label = { Text(label, fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium) },
                    badge = badgeText?.let { { Text(it, style = MaterialTheme.typography.labelSmall) } },
                    selected = selectedTab == tab,
                    onClick = {
                        onCloseDrawer()
                        onSelectTab(tab)
                    },
                    modifier = Modifier
                        .padding(NavigationDrawerItemDefaults.ItemPadding)
                        .testTag("drawer_nav_${tab.name}")
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            DrawerSectionHeader("Categories")

            DiscoverCategory.entries.forEach { cat ->
                val active = selectedCategory == cat && (selectedTab == DiscoverAppTab.HOME || selectedTab == DiscoverAppTab.EXPLORE)
                NavigationDrawerItem(
                    icon = {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                                )
                        )
                    },
                    label = {
                        Text(
                            text = cat.displayName,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal
                        )
                    },
                    selected = active,
                    onClick = {
                        onCloseDrawer()
                        onSelectCategory(cat)
                    },
                    modifier = Modifier
                        .padding(NavigationDrawerItemDefaults.ItemPadding)
                        .testTag("drawer_cat_${cat.name}")
                )
            }

            HorizontalDivider(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
            DrawerSectionHeader("Tools")

            DrawerToolRow(
                icon = Icons.Default.Tune,
                label = "Filters & Sort",
                testTag = "drawer_tool_filters",
                onClick = {
                    onCloseDrawer()
                    onOpenFilters()
                }
            )
            DrawerToolRow(
                icon = Icons.AutoMirrored.Filled.MenuBook,
                label = "Aero Manga Reader",
                testTag = "discover_open_manga_reader",
                onClick = {
                    onCloseDrawer()
                    onOpenMangaReader()
                }
            )
            DrawerToolRow(
                icon = Icons.Default.Downloading,
                label = "Torrents & P2P Queue",
                testTag = "discover_open_torrents",
                onClick = {
                    onCloseDrawer()
                    onOpenTorrents()
                }
            )
            DrawerToolRow(
                icon = Icons.Default.Public,
                label = "Open Archive Explorer",
                testTag = "drawer_tool_archive_explorer",
                onClick = {
                    onCloseDrawer()
                    onOpenArchiveExplorer()
                }
            )
        }
    }
}

@Composable
private fun DrawerSectionHeader(title: String) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Bold,
        letterSpacing = 0.8.sp,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
    )
}

@Composable
private fun DrawerToolRow(
    icon: ImageVector,
    label: String,
    testTag: String,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        icon = { Icon(icon, contentDescription = null) },
        label = { Text(label, fontWeight = FontWeight.Medium) },
        selected = false,
        onClick = onClick,
        modifier = Modifier
            .padding(NavigationDrawerItemDefaults.ItemPadding)
            .testTag(testTag)
    )
}

/**
 * Compact active-filter summary strip.
 * Renders NOTHING when no filters are applied so browsing screens stay 100% clean.
 */
@Composable
fun DiscoverActiveFilterStrip(
    selectedCategory: DiscoverCategory,
    selectedProvider: DiscoverProviderId,
    selectedGenre: OpenScreenGenre?,
    advancedFilter: DiscoverAdvancedFilterState,
    activeSearchQuery: String,
    onClearCategory: () -> Unit,
    onClearProvider: () -> Unit,
    onClearGenre: () -> Unit,
    onClearSortAndQuality: () -> Unit,
    onClearSearch: () -> Unit,
    onClearAll: () -> Unit,
    modifier: Modifier = Modifier
) {
    val chips = buildList {
        if (activeSearchQuery.isNotBlank()) add("“$activeSearchQuery”" to onClearSearch)
        if (selectedCategory != DiscoverCategory.ALL) add(selectedCategory.displayName to onClearCategory)
        if (selectedGenre != null) add(selectedGenre.name to onClearGenre)
        if (selectedProvider != DiscoverProviderId.ALL_SOURCES) add(selectedProvider.displayName to onClearProvider)
        if (advancedFilter.sortMode != "TOP_RATED") {
            val sortLabel = when (advancedFilter.sortMode) {
                "QUALITY" -> "Best Quality"
                "NEWEST" -> "Newest"
                "SOURCES" -> "Most Mirrors"
                else -> advancedFilter.sortMode
            }
            add("Sort: $sortLabel" to onClearSortAndQuality)
        }
        if (advancedFilter.minResolutionRank > 0 || advancedFilter.directStreamOnly) {
            val qLabel = buildString {
                if (advancedFilter.minResolutionRank >= 4) append("4K")
                else if (advancedFilter.minResolutionRank == 3) append("1080p+")
                else if (advancedFilter.minResolutionRank == 2) append("720p+")
                if (advancedFilter.directStreamOnly) {
                    if (isNotEmpty()) append(" • ")
                    append("Direct Only")
                }
            }
            add(qLabel to onClearSortAndQuality)
        }
    }

    if (chips.isEmpty()) return

    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .testTag("discover_active_filter_strip"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        items(chips, key = { it.first }) { (label, onRemove) ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.secondaryContainer,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onRemove)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Remove $label",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        if (chips.size > 1) {
            item(key = "clear_all_filters") {
                TextButton(
                    onClick = onClearAll,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "Clear all",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Reusable all-in-one Filter & Sort Bottom Sheet replacing stacked inline chip rows.
 * Lets users configure Category, Sort, Genre, Source Provider, Quality, and Recent Searches in one calm modal.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun DiscoverUnifiedFilterSheet(
    selectedCategory: DiscoverCategory,
    selectedProvider: DiscoverProviderId,
    availableGenres: List<OpenScreenGenre>,
    selectedGenre: OpenScreenGenre?,
    currentFilter: DiscoverAdvancedFilterState,
    searchHistory: List<String>,
    onApplyAll: (
        category: DiscoverCategory,
        provider: DiscoverProviderId,
        genre: OpenScreenGenre?,
        filter: DiscoverAdvancedFilterState
    ) -> Unit,
    onSelectHistoryQuery: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var draftCategory by remember(selectedCategory) { mutableStateOf(selectedCategory) }
    var draftProvider by remember(selectedProvider) { mutableStateOf(selectedProvider) }
    var draftGenre by remember(selectedGenre) { mutableStateOf(selectedGenre) }
    var draftSort by remember(currentFilter) { mutableStateOf(currentFilter.sortMode) }
    var draftMinRes by remember(currentFilter) { mutableStateOf(currentFilter.minResolutionRank) }
    var draftDirectOnly by remember(currentFilter) { mutableStateOf(currentFilter.directStreamOnly) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 16.dp)
                .testTag("discover_unified_filter_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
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
                        imageVector = Icons.Default.FilterList,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "Filter & Sort",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close Filters")
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Category
                FilterSectionBlock("Category") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiscoverCategory.entries.filter { it != DiscoverCategory.NEWS_EVENTS }.forEach { cat ->
                            FilterChip(
                                selected = draftCategory == cat,
                                onClick = {
                                    draftCategory = cat
                                    if (cat != selectedCategory) draftGenre = null
                                },
                                label = { Text(cat.displayName) }
                            )
                        }
                    }
                }

                // 2. Sort Order
                FilterSectionBlock("Sort By") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "TOP_RATED" to "Top Rated",
                            "QUALITY" to "Best Quality",
                            "NEWEST" to "Newest",
                            "SOURCES" to "Most Mirrors"
                        ).forEach { (key, label) ->
                            FilterChip(
                                selected = draftSort == key,
                                onClick = { draftSort = key },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                // 3. Genre (when available)
                if (availableGenres.isNotEmpty()) {
                    FilterSectionBlock("Genre") {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            item(key = "sheet_all_genres") {
                                FilterChip(
                                    selected = draftGenre == null,
                                    onClick = { draftGenre = null },
                                    label = { Text("All Genres") }
                                )
                            }
                            items(
                                availableGenres.distinctBy { "${it.id}_${it.name}" },
                                key = { "sheet_genre_${it.id}_${it.name}" }
                            ) { genre ->
                                val isSelected = draftGenre?.id == genre.id && draftGenre?.name == genre.name
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { draftGenre = if (isSelected) null else genre },
                                    label = { Text(genre.name) }
                                )
                            }
                        }
                    }
                }

                // 4. Source Provider
                FilterSectionBlock("Catalog Source") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DiscoverProviderId.entries.forEach { prov ->
                            FilterChip(
                                selected = draftProvider == prov,
                                onClick = { draftProvider = prov },
                                label = { Text(prov.displayName) }
                            )
                        }
                    }
                }

                // 5. Quality & Playback
                FilterSectionBlock("Minimum Quality") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(0 to "Any", 2 to "720p+", 3 to "1080p+", 4 to "4K").forEach { (rank, label) ->
                            FilterChip(
                                selected = draftMinRes == rank,
                                onClick = { draftMinRes = rank },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Direct Streams Only",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Hide items that require torrent or server lookup",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = draftDirectOnly,
                        onCheckedChange = { draftDirectOnly = it }
                    )
                }

                // 6. Recent Searches (if any)
                if (searchHistory.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Recent Searches",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            TextButton(onClick = onClearHistory) {
                                Text("Clear", style = MaterialTheme.typography.labelSmall)
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(searchHistory.take(8), key = { it }) { query ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        onSelectHistoryQuery(query)
                                        onDismiss()
                                    },
                                    label = { Text(query) }
                                )
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onApplyAll(
                            DiscoverCategory.ALL,
                            DiscoverProviderId.ALL_SOURCES,
                            null,
                            DiscoverAdvancedFilterState()
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("filter_sheet_reset_btn")
                ) {
                    Text("Reset")
                }
                Button(
                    onClick = {
                        onApplyAll(
                            draftCategory,
                            draftProvider,
                            draftGenre,
                            DiscoverAdvancedFilterState(
                                sortMode = draftSort,
                                minResolutionRank = draftMinRes,
                                directStreamOnly = draftDirectOnly
                            )
                        )
                        onDismiss()
                    },
                    modifier = Modifier
                        .weight(1.4f)
                        .height(48.dp)
                        .testTag("filter_sheet_apply_btn")
                ) {
                    Text("Apply", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun FilterSectionBlock(
    title: String,
    content: @Composable () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        content()
    }
}

/**
 * Reusable spacious pill segmented switcher (e.g., Watchlist: Saved / Tracking / Library & Tools).
 */
@Composable
fun DiscoverCleanSegmentedRow(
    options: List<Pair<String, String>>,
    selectedKey: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            options.forEach { (key, label) ->
                val active = key == selectedKey
                Surface(
                    shape = RoundedCornerShape(50),
                    color = if (active) MaterialTheme.colorScheme.primary else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onSelect(key) }
                        .testTag("discover_segment_$key")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
