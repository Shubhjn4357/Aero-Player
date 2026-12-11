package com.emptysol.aeroplayer.ui.screens

import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.GenreStatSlice
import com.emptysol.aeroplayer.discover.OfflineSyncQueueProgress
import com.emptysol.aeroplayer.discover.WatchAnalyticsSummary
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Phase 4: Personal Watch Stats Dashboard, Custom Canvas Genre Radar Chart,
 * Achievement Milestones & Smart Offline Metadata/Subtitle Pre-Cache Queue.
 */
@Composable
fun WatchStatsAndOfflineQueuePanel(
    summary: WatchAnalyticsSummary,
    offlineSyncProgress: OfflineSyncQueueProgress,
    cachedItemCount: Int,
    cachedSizeKb: Long,
    onRunOfflinePreCache: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("watch_stats_dashboard_panel"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Hero Stats & Genre Radar Card
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Watch Analytics & Taste Radar",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Local-first insights from your library & airing queue",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.LocalFireDepartment,
                                contentDescription = "Watch Streak",
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${summary.activeStreakDays}d streak",
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                // 4 KPI Metric Tiles
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    WatchKpiTile(
                        label = "Hours",
                        value = "${summary.totalHoursWatched}h",
                        modifier = Modifier.weight(1f)
                    )
                    WatchKpiTile(
                        label = "Saved",
                        value = summary.titlesSaved.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    WatchKpiTile(
                        label = "Tracked",
                        value = summary.trackedAiringCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                    WatchKpiTile(
                        label = "Avg ★",
                        value = summary.averageUserRating?.let { "%.1f".format(it) } ?: "—",
                        modifier = Modifier.weight(1f)
                    )
                }

                // Custom Compose Canvas Genre Radar Visualization + Legend
                if (summary.topGenres.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        GenreRadarCanvas(
                            slices = summary.topGenres,
                            modifier = Modifier
                                .size(118.dp)
                                .testTag("watch_stats_genre_radar")
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            summary.topGenres.take(4).forEach { slice ->
                                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = slice.genre,
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${slice.count}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                    LinearProgressIndicator(
                                        progress = { slice.fraction },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(5.dp),
                                        color = MaterialTheme.colorScheme.primary,
                                        trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                    )
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Save or watch a few movies, anime, or series to illuminate your Genre Radar.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2. Milestone Badges Strip
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(summary.milestones, key = { it.id }) { badge ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (badge.unlocked) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerLow
                    },
                    modifier = Modifier
                        .width(164.dp)
                        .testTag("milestone_badge_${badge.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (badge.unlocked) Icons.Default.EmojiEvents else Icons.Default.WorkspacePremium,
                                contentDescription = null,
                                tint = if (badge.unlocked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = badge.title,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (badge.unlocked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = badge.subtitle,
                            fontSize = 10.sp,
                            color = if (badge.unlocked) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        LinearProgressIndicator(
                            progress = { badge.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            color = if (badge.unlocked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                            trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    }
                }
            }
        }

        // 3. Smart Offline Pre-Cache Sync Queue Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Smart Offline Sync Queue",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (offlineSyncProgress.isRunning) {
                                "Caching ${offlineSyncProgress.completedItems}/${offlineSyncProgress.totalItems} metadata & subtitle bundles..."
                            } else {
                                "$cachedItemCount offline packs cached (${cachedSizeKb} KB)${offlineSyncProgress.lastCompletedLabel?.let { " • $it" }.orEmpty()}"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    FilledTonalButton(
                        onClick = onRunOfflinePreCache,
                        enabled = !offlineSyncProgress.isRunning,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("watch_stats_precache_btn")
                    ) {
                        if (offlineSyncProgress.isRunning) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.OfflinePin, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = if (offlineSyncProgress.isRunning) "Caching..." else "Pre-Cache All",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                if (offlineSyncProgress.isRunning && offlineSyncProgress.totalItems > 0) {
                    LinearProgressIndicator(
                        progress = {
                            (offlineSyncProgress.completedItems.toFloat() / offlineSyncProgress.totalItems.toFloat()).coerceIn(0f, 1f)
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun WatchKpiTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GenreRadarCanvas(
    slices: List<GenreStatSlice>,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)

    Canvas(modifier = modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = (min(size.width, size.height) / 2f) * 0.88f
        val sides = slices.size.coerceAtLeast(3)

        // Concentric radar rings
        listOf(0.33f, 0.66f, 1f).forEach { factor ->
            val ringPath = Path()
            for (i in 0 until sides) {
                val angle = (2.0 * PI * i / sides) - (PI / 2.0)
                val px = center.x + (radius * factor * cos(angle)).toFloat()
                val py = center.y + (radius * factor * sin(angle)).toFloat()
                if (i == 0) ringPath.moveTo(px, py) else ringPath.lineTo(px, py)
            }
            ringPath.close()
            drawPath(path = ringPath, color = gridColor, style = Stroke(width = 1.dp.toPx()))
        }

        // Spokes
        for (i in 0 until sides) {
            val angle = (2.0 * PI * i / sides) - (PI / 2.0)
            val end = Offset(
                center.x + (radius * cos(angle)).toFloat(),
                center.y + (radius * sin(angle)).toFloat()
            )
            drawLine(color = gridColor, start = center, end = end, strokeWidth = 1.dp.toPx())
        }

        // Data polygon
        val dataPath = Path()
        for (i in 0 until sides) {
            val fraction = slices.getOrNull(i)?.fraction ?: 0.25f
            val angle = (2.0 * PI * i / sides) - (PI / 2.0)
            val px = center.x + (radius * fraction * cos(angle)).toFloat()
            val py = center.y + (radius * fraction * sin(angle)).toFloat()
            if (i == 0) dataPath.moveTo(px, py) else dataPath.lineTo(px, py)
        }
        dataPath.close()

        drawPath(
            path = dataPath,
            brush = Brush.radialGradient(
                colors = listOf(primary.copy(alpha = 0.55f), tertiary.copy(alpha = 0.25f)),
                center = center,
                radius = radius
            )
        )
        drawPath(
            path = dataPath,
            color = primary,
            style = Stroke(width = 2.dp.toPx())
        )
    }
}
