package com.emptysol.aeroplayer.ui.screens.streaming

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.ui.components.media.*
import com.emptysol.aeroplayer.ui.theme.AeroTheme
import com.emptysol.aeroplayer.ui.viewmodel.ContinueWatchingEntry
import com.emptysol.aeroplayer.ui.viewmodel.StreamingHomeUiState

/**
 * Primary cinematic Home destination showcasing Featured Hero spotlight,
 * cross-source Continue Watching with resume progress, and dynamic personalized carousels.
 */
@Composable
fun StreamingHomeScreen(
    homeState: StreamingHomeUiState,
    continueWatching: List<ContinueWatchingEntry>,
    watchlistIds: Set<String>,
    onPlayHero: (DiscoverItem) -> Unit,
    onOpenDetails: (DiscoverItem) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit,
    onResumeContinueWatching: (ContinueWatchingEntry) -> Unit,
    onRemoveContinueWatching: (ContinueWatchingEntry) -> Unit,
    onSeeAllCategory: (DiscoverCategory) -> Unit,
    onOpenLocalLibrary: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("streaming_home_screen"),
        color = MaterialTheme.colorScheme.background
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .testTag("streaming_home_lazy_column"),
            contentPadding = PaddingValues(bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.lg)
        ) {
            when {
                homeState.isLoading && homeState.allItems.isEmpty() -> {
                    item(key = "home_loading") {
                        Spacer(modifier = Modifier.statusBarsPadding().height(AeroTheme.spacing.md))
                        LoadingSkeleton(itemCount = 4)
                        Spacer(modifier = Modifier.height(AeroTheme.spacing.lg))
                        LoadingSkeleton(itemCount = 4)
                    }
                }

                homeState.allItems.isEmpty() -> {
                    item(key = "home_empty") {
                        Spacer(modifier = Modifier.statusBarsPadding().height(AeroTheme.spacing.xl))
                        EmptyState(
                            icon = if (homeState.errorMessage != null) Icons.Default.CloudOff else Icons.Default.Movie,
                            title = if (homeState.errorMessage != null) "Unable to load catalog" else "Nothing featured yet",
                            message = homeState.errorMessage
                                ?: "Browse your offline library or refresh online sources.",
                            actionLabel = "Retry",
                            onActionClick = onRetry
                        )
                    }
                }

                else -> {
                    homeState.hero?.let { hero ->
                        val heroItem = homeState.heroItem
                        item(key = "hero_banner") {
                            Box(
                                modifier = Modifier
                                    .statusBarsPadding()
                                    .padding(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.xs)
                            ) {
                                FeaturedHero(
                                    hero = hero.copy(isInWatchlist = heroItem?.id in watchlistIds),
                                    onPlayClick = { if (heroItem != null) onPlayHero(heroItem) },
                                    onDetailsClick = { if (heroItem != null) onOpenDetails(heroItem) },
                                    onToggleWatchlist = { if (heroItem != null) onToggleWatchlist(heroItem) }
                                )
                            }
                        }
                    }
                }
            }

            if (continueWatching.isNotEmpty()) {
                item(key = "continue_watching_section") {
                    Column(verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)) {
                        Text(
                            text = "Continue Watching",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(horizontal = AeroTheme.spacing.md)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = AeroTheme.spacing.md),
                            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm),
                            modifier = Modifier.testTag("home_continue_watching_row")
                        ) {
                            items(
                                items = continueWatching,
                                key = { it.id }
                            ) { entry ->
                                ContinueWatchingItem(
                                    title = entry.title,
                                    episodeLabel = entry.episodeLabel,
                                    remainingLabel = entry.remainingLabel,
                                    artworkUrl = entry.artworkUrl,
                                    progressFraction = entry.progressFraction,
                                    onResumeClick = { onResumeContinueWatching(entry) },
                                    onRemoveClick = { onRemoveContinueWatching(entry) }
                                )
                            }
                        }
                    }
                }
            }

            items(
                items = homeState.sections,
                key = { it.id }
            ) { section ->
                MediaCarousel(
                    title = section.title,
                    items = section.items,
                    keySelector = { "${section.id}_${it.id}" },
                    onSeeAllClick = { onSeeAllCategory(section.categoryHint) }
                ) { index, item ->
                    MediaPoster(
                        title = item.title,
                        posterUrl = item.posterUrl ?: item.backdropUrl,
                        fallbackUrl = item.archiveIdentifier?.let { "https://archive.org/services/img/$it" },
                        categoryLabel = item.category.label,
                        subtitle = item.year?.toString() ?: item.licenseLabel.takeIf { it.isNotBlank() },
                        qualityBadge = item.bestSource?.qualityLabel?.takeIf { it.isNotBlank() },
                        rankNumber = if (section.id == "trending" && index < 10) index + 1 else null,
                        onClick = { onOpenDetails(item) }
                    )
                }
            }

            if (continueWatching.isEmpty() && homeState.allItems.isEmpty() && !homeState.isLoading) {
                item(key = "offline_fallback_cta") {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        EmptyState(
                            icon = Icons.Default.Movie,
                            title = "Open Local Library",
                            message = "Play downloaded videos and series stored on your device.",
                            actionLabel = "My Library",
                            onActionClick = onOpenLocalLibrary
                        )
                    }
                }
            }
        }
    }
}
