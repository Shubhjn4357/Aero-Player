package com.emptysol.aeroplayer.ui.components.media

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.ui.components.DiscoverAsyncImage
import com.emptysol.aeroplayer.ui.theme.AeroTheme

/**
 * Model backing the cinematic Home Featured Hero spotlight banner.
 */
data class FeaturedHeroData(
    val id: String,
    val title: String,
    val subtitle: String,
    val synopsis: String,
    val backdropUrl: String?,
    val posterUrl: String?,
    val categoryLabel: String,
    val qualityLabel: String? = null,
    val isResumable: Boolean = false,
    val isInWatchlist: Boolean = false
)

/**
 * Large dynamic cinematic Hero Banner with readable dark gradient, metadata strip,
 * primary Play/Resume CTA, secondary Details button, and Watchlist action.
 */
@Composable
fun FeaturedHero(
    hero: FeaturedHeroData,
    onPlayClick: () -> Unit,
    onDetailsClick: () -> Unit,
    onToggleWatchlist: () -> Unit,
    modifier: Modifier = Modifier
) {
    val transitionMs = AeroTheme.motion.duration(AeroTheme.motion.slowMs)
    AnimatedContent(
        targetState = hero,
        transitionSpec = {
            fadeIn(tween(transitionMs)) togetherWith fadeOut(tween(transitionMs))
        },
        label = "featured_hero",
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 340.dp, max = 440.dp)
            .clip(RoundedCornerShape(AeroTheme.radius.xl))
            .testTag("featured_hero_banner")
    ) { current ->
        Box(modifier = Modifier.fillMaxSize()) {
            MediaBackdrop(
                title = current.title,
                backdropUrl = current.backdropUrl,
                fallbackUrl = current.posterUrl,
                categoryLabel = current.categoryLabel,
                scrimColor = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.38f to Color.Black.copy(alpha = 0.25f),
                            0.85f to Color.Black.copy(alpha = 0.86f),
                            1f to Color.Black.copy(alpha = 0.94f)
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(AeroTheme.spacing.lg),
                verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
                ) {
                    Surface(
                        shape = RoundedCornerShape(AeroTheme.radius.xs),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = current.categoryLabel.uppercase(),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (!current.qualityLabel.isNullOrBlank()) {
                        QualityBadge(label = current.qualityLabel)
                    }
                    Text(
                        text = current.subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = current.title,
                    style = MaterialTheme.typography.displaySmall,
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                if (current.synopsis.isNotBlank()) {
                    Text(
                        text = current.synopsis,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = AeroTheme.spacing.xxs),
                    horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPlayClick,
                        shape = RoundedCornerShape(AeroTheme.radius.pill),
                        modifier = Modifier
                            .height(AeroTheme.mediaGeometry.minTouchTarget)
                            .weight(1f)
                            .testTag("featured_hero_play_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(AeroTheme.iconSize.md)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (current.isResumable) "Resume" else "Play Now",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    FilledTonalButton(
                        onClick = onDetailsClick,
                        shape = RoundedCornerShape(AeroTheme.radius.pill),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color.White.copy(alpha = 0.18f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .height(AeroTheme.mediaGeometry.minTouchTarget)
                            .testTag("featured_hero_details_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = null,
                            modifier = Modifier.size(AeroTheme.iconSize.sm)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Details", style = MaterialTheme.typography.labelLarge)
                    }

                    IconButton(
                        onClick = onToggleWatchlist,
                        modifier = Modifier
                            .size(AeroTheme.mediaGeometry.minTouchTarget)
                            .clip(CircleShape)
                            .background(
                                if (current.isInWatchlist) MaterialTheme.colorScheme.primary
                                else Color.White.copy(alpha = 0.18f)
                            )
                            .testTag("featured_hero_watchlist_btn")
                    ) {
                        Icon(
                            imageVector = if (current.isInWatchlist) Icons.Default.BookmarkAdded else Icons.Default.BookmarkBorder,
                            contentDescription = if (current.isInWatchlist) "Remove from Watchlist" else "Add to Watchlist",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

/**
 * Landscape Continue Watching item showing artwork, episode info, remaining resume indicator,
 * linear playback progress bar, and quick remove action.
 */
@Composable
fun ContinueWatchingItem(
    title: String,
    episodeLabel: String,
    remainingLabel: String,
    artworkUrl: String?,
    progressFraction: Float,
    onResumeClick: () -> Unit,
    onRemoveClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .width(AeroTheme.mediaGeometry.landscapeCardWidth)
            .clip(RoundedCornerShape(AeroTheme.radius.md))
            .clickable(onClick = onResumeClick)
            .semantics { contentDescription = "Resume $title, $episodeLabel, $remainingLabel" },
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(AeroTheme.mediaGeometry.backdropAspectRatio)
                .clip(RoundedCornerShape(AeroTheme.radius.md))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            DiscoverAsyncImage(
                imageUrl = artworkUrl,
                fallbackUrl = null,
                title = title,
                categoryLabel = "Continue",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.28f))
            )
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.92f),
                modifier = Modifier
                    .size(40.dp)
                    .align(Alignment.Center)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Resume $title",
                        tint = MaterialTheme.colorScheme.onPrimary
                    )
                }
            }
            IconButton(
                onClick = onRemoveClick,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.56f))
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Remove $title from history",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
            WatchProgress(
                progress = progressFraction,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(AeroTheme.spacing.xs)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = listOf(episodeLabel, remainingLabel).filter { it.isNotBlank() }.joinToString(" • "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * Reusable horizontal carousel with section header, optional "See All" button, and stable keys.
 */
@Composable
fun <T> MediaCarousel(
    title: String,
    items: List<T>,
    keySelector: (T) -> Any,
    onSeeAllClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    itemContent: @Composable (index: Int, item: T) -> Unit
) {
    if (items.isEmpty()) return

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AeroTheme.spacing.md),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onSeeAllClick != null) {
                TextButton(onClick = onSeeAllClick) {
                    Text("See All", style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = AeroTheme.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
        ) {
            itemsIndexed(
                items = items,
                key = { _, item -> keySelector(item) }
            ) { index, item ->
                itemContent(index, item)
            }
        }
    }
}
