package com.emptysol.aeroplayer.ui.components.media

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.ui.components.DiscoverAsyncImage
import com.emptysol.aeroplayer.ui.theme.AeroTheme

/**
 * Reusable poster card artwork with downsampled image decoding, optional quality & rank badges,
 * resume progress bar, subtle press scaling respecting reduced-motion settings, and TalkBack labels.
 */
@Composable
fun MediaPoster(
    title: String,
    posterUrl: String?,
    fallbackUrl: String? = null,
    categoryLabel: String = "Media",
    subtitle: String? = null,
    qualityBadge: String? = null,
    rankNumber: Int? = null,
    watchProgress: Float? = null,
    width: Dp = AeroTheme.mediaGeometry.standardPosterWidth,
    aspectRatio: Float = AeroTheme.mediaGeometry.posterAspectRatio,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val targetScale = if (isPressed && !AeroTheme.motion.reducedMotion) 0.96f else 1f
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(durationMillis = AeroTheme.motion.duration(AeroTheme.motion.fastMs)),
        label = "poster_scale"
    )

    Column(
        modifier = modifier
            .width(width)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(AeroTheme.radius.md))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClickLabel = "Open details for $title",
                onClick = onClick
            )
            .semantics {
                contentDescription = listOfNotNull(title, subtitle, qualityBadge).joinToString(", ")
            },
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(aspectRatio)
                .clip(RoundedCornerShape(AeroTheme.radius.md))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            DiscoverAsyncImage(
                imageUrl = posterUrl,
                fallbackUrl = fallbackUrl,
                title = title,
                categoryLabel = categoryLabel,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            1f to Color.Black.copy(alpha = 0.65f)
                        )
                    )
            )

            if (rankNumber != null && rankNumber > 0) {
                Surface(
                    shape = RoundedCornerShape(AeroTheme.radius.xs),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(AeroTheme.spacing.xs)
                ) {
                    Text(
                        text = "#$rankNumber",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            if (!qualityBadge.isNullOrBlank()) {
                QualityBadge(
                    label = qualityBadge,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(AeroTheme.spacing.xs)
                )
            }

            if (watchProgress != null && watchProgress > 0f) {
                WatchProgress(
                    progress = watchProgress,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(AeroTheme.spacing.xs)
                )
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Full-bleed widescreen backdrop artwork with readable top and bottom gradient scrims.
 */
@Composable
fun MediaBackdrop(
    title: String,
    backdropUrl: String?,
    fallbackUrl: String? = null,
    categoryLabel: String = "Cinema",
    scrimColor: Color = MaterialTheme.colorScheme.background,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
    ) {
        DiscoverAsyncImage(
            imageUrl = backdropUrl ?: fallbackUrl,
            fallbackUrl = fallbackUrl,
            title = title,
            categoryLabel = categoryLabel,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0f to Color.Black.copy(alpha = 0.22f),
                        0.45f to Color.Black.copy(alpha = 0.42f),
                        1f to scrimColor
                    )
                )
        )
    }
}

/**
 * High-contrast quality, codec, or resolution badge (e.g. 4K, 1080p, HDR, SUB).
 */
@Composable
fun QualityBadge(
    label: String,
    highlighted: Boolean = false,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(AeroTheme.radius.xs),
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Black.copy(alpha = 0.72f)
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            if (highlighted) {
                Icon(
                    imageVector = Icons.Default.HighQuality,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (highlighted) MaterialTheme.colorScheme.onPrimaryContainer else Color.White,
                maxLines = 1
            )
        }
    }
}

/**
 * Clean linear watch progress bar supporting optional secondary buffered fraction.
 */
@Composable
fun WatchProgress(
    progress: Float,
    bufferedProgress: Float = 0f,
    modifier: Modifier = Modifier
) {
    val clampedProgress = progress.coerceIn(0f, 1f)
    val clampedBuffer = bufferedProgress.coerceIn(clampedProgress, 1f)
    Box(
        modifier = modifier
            .height(4.dp)
            .clip(RoundedCornerShape(AeroTheme.radius.pill))
            .background(Color.White.copy(alpha = 0.24f))
    ) {
        if (clampedBuffer > clampedProgress) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clampedBuffer)
                    .background(Color.White.copy(alpha = 0.42f))
            )
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth(clampedProgress)
                .background(MaterialTheme.colorScheme.primary)
        )
    }
}

/**
 * Essential metadata row with progressive disclosure toggle for technical details (language, codec, source).
 */
@Composable
fun MediaMetadata(
    year: Int? = null,
    genres: List<String> = emptyList(),
    durationLabel: String = "",
    rating: Double? = null,
    language: String? = null,
    technicalSummary: String? = null,
    modifier: Modifier = Modifier
) {
    var showTechDetails by remember { mutableStateOf(false) }
    val primaryLine = buildList {
        year?.let { add(it.toString()) }
        if (genres.isNotEmpty()) add(genres.take(2).joinToString(" / "))
        if (durationLabel.isNotBlank()) add(durationLabel)
        if (!language.isNullOrBlank()) add(language)
    }.joinToString(" • ")

    Column(
        modifier = modifier.animateContentSize(),
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
        ) {
            if (rating != null && rating > 0.0) {
                Surface(
                    shape = RoundedCornerShape(AeroTheme.radius.xs),
                    color = MaterialTheme.colorScheme.primaryContainer
                ) {
                    Text(
                        text = "★ ${"%.1f".format(rating)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                    )
                }
            }
            if (primaryLine.isNotBlank()) {
                Text(
                    text = primaryLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
            }
        }

        if (!technicalSummary.isNullOrBlank()) {
            Surface(
                onClick = { showTechDetails = !showTechDetails },
                shape = RoundedCornerShape(AeroTheme.radius.sm),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Column(modifier = Modifier.padding(horizontal = AeroTheme.spacing.sm, vertical = AeroTheme.spacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Audio, Subtitles & Video Specs",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Icon(
                            imageVector = if (showTechDetails) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = if (showTechDetails) "Collapse specs" else "Expand specs",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(AeroTheme.iconSize.sm)
                        )
                    }
                    AnimatedVisibility(visible = showTechDetails) {
                        Text(
                            text = technicalSummary,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = AeroTheme.spacing.xxs)
                        )
                    }
                }
            }
        }
    }
}
