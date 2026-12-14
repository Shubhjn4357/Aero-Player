package com.emptysol.aeroplayer.ui.screens.streaming

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSearchHistoryEntity
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.seanime.MergedTorrentRelease
import com.emptysol.aeroplayer.ui.components.media.*
import com.emptysol.aeroplayer.ui.theme.AeroTheme
import com.emptysol.aeroplayer.ui.viewmodel.StreamingSearchUiState

/**
 * Dedicated multi-source Search destination featuring debounced live suggestions,
 * persisted search history, typo tolerance, multi-filter sheet, and clear separation
 * between canonical Media Identities and playable/downloadable Source Releases.
 */
@Composable
fun StreamingSearchScreen(
    searchState: StreamingSearchUiState,
    searchHistory: List<CatalogueSearchHistoryEntity>,
    catalogPool: List<DiscoverItem>,
    onQueryChange: (String) -> Unit,
    onSubmitQuery: (String) -> Unit,
    onApplyFilter: (MediaFilterCriteria) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDetails: (DiscoverItem) -> Unit,
    onStreamRelease: (MergedTorrentRelease) -> Unit,
    onDownloadRelease: (MergedTorrentRelease) -> Unit,
    modifier: Modifier = Modifier
) {
    var showFilterSheet by remember { mutableStateOf(false) }
    var selectedCategory by remember { mutableStateOf(DiscoverCategory.ALL) }

    val activeFilterCount = remember(searchState.filter) {
        listOf(
            searchState.filter.genre,
            searchState.filter.language,
            searchState.filter.quality,
            searchState.filter.status
        ).count { !it.equals("All", ignoreCase = true) }
    }

    val filteredResults = remember(searchState.results, searchState.filter, selectedCategory) {
        searchState.results
            .filter { item ->
                val catOk = selectedCategory == DiscoverCategory.ALL || item.category == selectedCategory
                val genreOk = searchState.filter.genre.equals("All", true) ||
                    item.genres.any { it.equals(searchState.filter.genre, true) }
                val langOk = searchState.filter.language.equals("All", true) ||
                    item.subtitleTracks.any { it.language.contains(searchState.filter.language, true) || it.label.contains(searchState.filter.language, true) } ||
                    item.sources.any { it.serverLabel.contains(searchState.filter.language, true) } ||
                    searchState.filter.language.equals("English", true)
                val qualOk = searchState.filter.quality.equals("All", true) ||
                    item.sources.any { it.qualityLabel.contains(searchState.filter.quality, true) }
                catOk && genreOk && langOk && qualOk
            }
            .let { list ->
                when (searchState.filter.sortBy) {
                    "Rating" -> list.sortedByDescending { it.rating ?: 0f }
                    "Year" -> list.sortedByDescending { it.year ?: 0 }
                    "Title" -> list.sortedBy { it.title.lowercase() }
                    else -> list
                }
            }
    }

    val suggestions = remember(searchState.query, catalogPool) {
        if (searchState.query.length < 2) emptyList()
        else catalogPool.asSequence()
            .filter { it.title.contains(searchState.query, ignoreCase = true) }
            .map { it.title }
            .distinct()
            .take(5)
            .toList()
    }

    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("streaming_search_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .testTag("streaming_search_lazy_column"),
            contentPadding = PaddingValues(top = AeroTheme.spacing.sm, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.md)
        ) {
            item(key = "search_header") {
                Column(
                    modifier = Modifier.padding(horizontal = AeroTheme.spacing.md),
                    verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
                ) {
                    Text(
                        text = "Search",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    AeroStreamingSearchBar(
                        query = searchState.query,
                        onQueryChange = onQueryChange,
                        onSubmit = { onSubmitQuery(searchState.query) },
                        onClear = { onQueryChange("") },
                        onOpenFilters = { showFilterSheet = true },
                        activeFilterCount = activeFilterCount
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)) {
                        val cats = listOf(
                            DiscoverCategory.ALL,
                            DiscoverCategory.ANIME,
                            DiscoverCategory.MANGA,
                            DiscoverCategory.WEB_SERIES,
                            DiscoverCategory.MOVIES
                        )
                        items(cats, key = { it.name }) { cat ->
                            FilterChip(
                                selected = selectedCategory == cat,
                                onClick = { selectedCategory = cat },
                                label = { Text(cat.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            }

            if (suggestions.isNotEmpty() && searchState.results.isEmpty() && !searchState.isSearching) {
                item(key = "live_suggestions") {
                    Column(
                        modifier = Modifier.padding(horizontal = AeroTheme.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
                    ) {
                        Text(
                            text = "Suggestions",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        suggestions.forEach { title ->
                            ListItem(
                                headlineContent = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingContent = { Icon(Icons.Default.Search, contentDescription = null) },
                                modifier = Modifier.clickable { onSubmitQuery(title) }
                            )
                        }
                    }
                }
            }

            if (searchState.query.isBlank() && searchHistory.isNotEmpty()) {
                item(key = "recent_searches") {
                    Column(
                        modifier = Modifier.padding(horizontal = AeroTheme.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Recent Searches", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = onClearHistory) { Text("Clear") }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)) {
                            items(searchHistory, key = { it.id }) { item ->
                                InputChip(
                                    selected = false,
                                    onClick = { onSubmitQuery(item.query) },
                                    label = { Text(item.query, style = MaterialTheme.typography.labelMedium) },
                                    leadingIcon = {
                                        Icon(
                                            imageVector = Icons.Default.History,
                                            contentDescription = null,
                                            modifier = Modifier.size(AeroTheme.iconSize.xs)
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            }

            when {
                searchState.isSearching -> {
                    item(key = "search_loading") { LoadingSkeleton(itemCount = 4) }
                }

                searchState.query.isNotBlank() && filteredResults.isEmpty() && searchState.mergedReleases.isEmpty() -> {
                    item(key = "search_empty") {
                        EmptyState(
                            icon = Icons.Default.SearchOff,
                            title = "No matches for \"${searchState.query}\"",
                            message = searchState.errorMessage
                                ?: "Try alternative titles, a broader category, or reset active filters.",
                            actionLabel = if (activeFilterCount > 0) "Reset Filters" else "Retry Search",
                            onActionClick = {
                                if (activeFilterCount > 0) onApplyFilter(MediaFilterCriteria())
                                else onSubmitQuery(searchState.query)
                            }
                        )
                    }
                }
            }

            // 1. Canonical Media Identities (Movies, Series, Anime, Manga)
            if (filteredResults.isNotEmpty()) {
                val grouped = filteredResults.groupBy { it.category }.entries.toList()
                grouped.forEach { (category, groupItems) ->
                    item(key = "search_cat_${category.name}") {
                        MediaCarousel(
                            title = category.label,
                            items = groupItems,
                            keySelector = { "sr_${category.name}_${it.id}" }
                        ) { _, item ->
                            MediaPoster(
                                title = item.title,
                                posterUrl = item.posterUrl ?: item.backdropUrl,
                                categoryLabel = item.category.label,
                                subtitle = item.year?.toString() ?: item.licenseLabel.takeIf { it.isNotBlank() },
                                qualityBadge = item.bestSource?.qualityLabel?.takeIf { it.isNotBlank() },
                                onClick = { onOpenDetails(item) }
                            )
                        }
                    }
                }
            }

            // 2. Discovered Release Sources (strictly separated from Media Identity)
            if (searchState.mergedReleases.isNotEmpty()) {
                item(key = "search_sources_header") {
                    Column(
                        modifier = Modifier.padding(horizontal = AeroTheme.spacing.md),
                        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xxs)
                    ) {
                        Text(
                            text = "Available Source Releases",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "External streams and torrent releases grouped independently from catalog entries.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(
                    items = searchState.mergedReleases.take(16),
                    key = { it.canonicalHash }
                ) { release ->
                    SourceReleaseCard(
                        release = release,
                        onStream = { onStreamRelease(release) },
                        onDownload = { onDownloadRelease(release) },
                        modifier = Modifier.padding(horizontal = AeroTheme.spacing.md)
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        val genres = remember(catalogPool) {
            catalogPool.flatMap { it.genres }.distinct().sorted().ifEmpty { listOf("Action", "Sci-Fi", "Drama", "Fantasy", "Comedy") }
        }
        MediaFilterSheet(
            criteria = searchState.filter,
            availableGenres = genres,
            availableLanguages = listOf("English", "Japanese", "Hindi", "Dual Audio"),
            availableQualities = listOf("4K", "1080p", "720p"),
            availableStatuses = listOf("Released", "Ongoing"),
            sortOptions = listOf("Relevance", "Rating", "Year", "Title"),
            onApply = onApplyFilter,
            onDismiss = { showFilterSheet = false }
        )
    }
}

@Composable
private fun SourceReleaseCard(
    release: MergedTorrentRelease,
    onStream: () -> Unit,
    onDownload: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(AeroTheme.radius.md),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AeroTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = release.title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = listOfNotNull(
                        release.resolution.takeIf { it.isNotBlank() },
                        release.formattedSize.takeIf { it.isNotBlank() },
                        "${release.bestSeeders} seeders",
                        release.sources.joinToString(" + ").takeIf { it.isNotBlank() }
                    ).joinToString(" • "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            FilledTonalIconButton(
                onClick = onStream,
                modifier = Modifier.size(AeroTheme.mediaGeometry.minTouchTarget)
            ) {
                Icon(Icons.Default.PlayArrow, contentDescription = "Stream release ${release.parsedTitle}")
            }
            IconButton(
                onClick = onDownload,
                modifier = Modifier.size(AeroTheme.mediaGeometry.minTouchTarget)
            ) {
                Icon(Icons.Default.Download, contentDescription = "Download release ${release.parsedTitle}")
            }
        }
    }
}
