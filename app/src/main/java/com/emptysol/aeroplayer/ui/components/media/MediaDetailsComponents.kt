package com.emptysol.aeroplayer.ui.components.media

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.ui.components.DiscoverAsyncImage
import com.emptysol.aeroplayer.ui.theme.AeroTheme

/**
 * Reusable immersive Details header with full-width backdrop, overlapping poster,
 * metadata strip, Play/Resume CTA, Watchlist toggle, expandable synopsis, and cast chips.
 */
@Composable
fun MediaDetailsHeader(
    title: String,
    posterUrl: String?,
    backdropUrl: String?,
    categoryLabel: String,
    year: Int? = null,
    genres: List<String> = emptyList(),
    durationLabel: String = "",
    rating: Double? = null,
    language: String? = null,
    technicalSummary: String? = null,
    synopsis: String = "",
    cast: List<String> = emptyList(),
    isResumable: Boolean = false,
    isInWatchlist: Boolean = false,
    canPlay: Boolean = true,
    onBackClick: () -> Unit,
    onPlayClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isSynopsisExpanded by remember(title) { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.md)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(256.dp)
        ) {
            MediaBackdrop(
                title = title,
                backdropUrl = backdropUrl,
                fallbackUrl = posterUrl,
                categoryLabel = categoryLabel,
                modifier = Modifier.fillMaxSize()
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.sm),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onBackClick,
                    modifier = Modifier
                        .size(AeroTheme.mediaGeometry.minTouchTarget)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.56f))
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Close Details",
                        tint = Color.White
                    )
                }

                FilledTonalButton(
                    onClick = onToggleWatchlist,
                    shape = RoundedCornerShape(AeroTheme.radius.pill),
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (isInWatchlist) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.56f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .heightIn(min = AeroTheme.mediaGeometry.minTouchTarget)
                        .testTag("details_watchlist_toggle_btn")
                ) {
                    Icon(
                        imageVector = if (isInWatchlist) Icons.Default.BookmarkAdded else Icons.Default.BookmarkBorder,
                        contentDescription = null,
                        modifier = Modifier.size(AeroTheme.iconSize.sm)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isInWatchlist) "In Watchlist" else "Watchlist",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(horizontal = AeroTheme.spacing.md),
                horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.md),
                verticalAlignment = Alignment.Bottom
            ) {
                Surface(
                    shape = RoundedCornerShape(AeroTheme.radius.md),
                    shadowElevation = AeroTheme.elevation.medium,
                    modifier = Modifier
                        .width(96.dp)
                        .aspectRatio(AeroTheme.mediaGeometry.posterAspectRatio)
                ) {
                    DiscoverAsyncImage(
                        imageUrl = posterUrl,
                        fallbackUrl = backdropUrl,
                        title = title,
                        categoryLabel = categoryLabel,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(bottom = AeroTheme.spacing.xxs),
                    verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xxs)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = categoryLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AeroTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
        ) {
            MediaMetadata(
                year = year,
                genres = genres,
                durationLabel = durationLabel,
                rating = rating,
                language = language,
                technicalSummary = technicalSummary
            )

            Button(
                onClick = onPlayClick,
                enabled = canPlay,
                shape = RoundedCornerShape(AeroTheme.radius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AeroTheme.mediaGeometry.minTouchTarget)
                    .testTag("details_primary_play_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(AeroTheme.iconSize.md)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (isResumable) "Resume Playback" else "Play Now",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            if (synopsis.isNotBlank()) {
                Text(
                    text = synopsis,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (isSynopsisExpanded) Int.MAX_VALUE else 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.clickable { isSynopsisExpanded = !isSynopsisExpanded }
                )
            }

            if (cast.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)) {
                    items(cast.take(10), key = { it }) { person ->
                        AssistChip(
                            onClick = {},
                            label = { Text(person, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Horizontal season selector pills showing season index, episode count, and season completion bar.
 */
@Composable
fun SeasonSelector(
    seasons: List<Pair<Int, String>>,
    selectedSeasonIndex: Int,
    seasonProgressFraction: Float = 0f,
    onSelectSeason: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (seasons.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
    ) {
        LazyRow(
            contentPadding = PaddingValues(horizontal = AeroTheme.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
        ) {
            items(seasons.indices.toList(), key = { seasons[it].first }) { idx ->
                val (_, label) = seasons[idx]
                val selected = idx == selectedSeasonIndex
                FilterChip(
                    selected = selected,
                    onClick = { onSelectSeason(idx) },
                    label = { Text(label, style = MaterialTheme.typography.labelMedium) },
                    modifier = Modifier.testTag("season_chip_$idx")
                )
            }
        }

        if (seasonProgressFraction > 0f) {
            WatchProgress(
                progress = seasonProgressFraction,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AeroTheme.spacing.md)
            )
        }
    }
}

/**
 * Episode row card with optional thumbnail, duration, watched check badge, next-up highlight,
 * progress indicator, and Stream / Download actions.
 */
@Composable
fun EpisodeItem(
    episodeNumber: Int,
    title: String,
    thumbnailUrl: String? = null,
    durationLabel: String = "",
    isWatched: Boolean = false,
    isNextEpisode: Boolean = false,
    isFiller: Boolean = false,
    progressFraction: Float = 0f,
    onPlayClick: () -> Unit,
    onDownloadClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(AeroTheme.radius.md))
            .clickable(onClick = onPlayClick)
            .testTag("episode_item_$episodeNumber"),
        shape = RoundedCornerShape(AeroTheme.radius.md),
        color = if (isNextEpisode) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(AeroTheme.spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .aspectRatio(AeroTheme.mediaGeometry.backdropAspectRatio)
                    .clip(RoundedCornerShape(AeroTheme.radius.sm))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                DiscoverAsyncImage(
                    imageUrl = thumbnailUrl,
                    fallbackUrl = null,
                    title = title,
                    categoryLabel = "EP $episodeNumber",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isWatched) Icons.Default.CheckCircle else Icons.Default.PlayArrow,
                        contentDescription = if (isWatched) "Watched Episode $episodeNumber" else "Play Episode $episodeNumber",
                        tint = Color.White,
                        modifier = Modifier.size(AeroTheme.iconSize.md)
                    )
                }
                if (progressFraction > 0f) {
                    WatchProgress(
                        progress = progressFraction,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(AeroTheme.spacing.xxs)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "E$episodeNumber • $title",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
                ) {
                    if (durationLabel.isNotBlank()) {
                        Text(
                            text = durationLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isNextEpisode) {
                        Text(
                            text = "UP NEXT",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (isFiller) {
                        Text(
                            text = "Filler",
                            style = MaterialTheme.typography.labelSmall,
                            color = AeroTheme.extendedColors.warning
                        )
                    }
                }
            }

            if (onDownloadClick != null) {
                IconButton(
                    onClick = onDownloadClick,
                    modifier = Modifier.size(AeroTheme.mediaGeometry.minTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Default.Download,
                        contentDescription = "Download Episode $episodeNumber",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
