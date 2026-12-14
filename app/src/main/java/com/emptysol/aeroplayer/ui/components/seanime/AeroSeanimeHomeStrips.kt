package com.emptysol.aeroplayer.ui.components.seanime

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Schedule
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
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.SelfHostedServerClient
import com.emptysol.aeroplayer.resolver.seanime.SeanimeContinuityItem
import com.emptysol.aeroplayer.resolver.seanime.SeanimeMissedSequel
import com.emptysol.aeroplayer.resolver.seanime.SeanimeUpcomingEpisode
import com.emptysol.aeroplayer.ui.components.DiscoverAsyncImage

/**
 * Clean, Seanime-inspired horizontal strips for Discover Home:
 * 1. Server Watch Continuity (resume exact episode & timestamp from Seanime)
 * 2. Upcoming Episodes (airing countdowns for tracked anime)
 * 3. Missed Sequels (related sequels not yet in user's list)
 */
@Composable
fun AeroSeanimeContinuityStrip(
    continuityItems: List<SeanimeContinuityItem>,
    serverLibraryItems: List<DiscoverItem>,
    onResumeItem: (SeanimeContinuityItem, DiscoverItem?) -> Unit
) {
    if (continuityItems.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_seanime_continuity_strip"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Resume on Your Anime Server",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(continuityItems.take(10), key = { "cont_${it.mediaId}" }) { cont ->
                val matched = serverLibraryItems.firstOrNull {
                    SelfHostedServerClient.extractSeanimeIds(it.id)?.second == cont.mediaId
                }
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .width(228.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onResumeItem(cont, matched) }
                        .testTag("aero_continuity_card_${cont.mediaId}")
                ) {
                    Column {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            DiscoverAsyncImage(
                                imageUrl = matched?.posterUrl,
                                title = matched?.title ?: "Anime #${cont.mediaId}",
                                categoryLabel = "Anime",
                                modifier = Modifier
                                    .size(width = 46.dp, height = 64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = matched?.title ?: "Anime #${cont.mediaId}",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "Episode ${cont.episodeNumber} • ${formatMinuteSec(cont.currentTimeSec)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Resume",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                        LinearProgressIndicator(
                            progress = { cont.progressFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun AeroUpcomingEpisodesStrip(
    upcomingEpisodes: List<SeanimeUpcomingEpisode>,
    onSelectTitle: (String) -> Unit
) {
    if (upcomingEpisodes.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_upcoming_episodes_strip"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Upcoming Episodes",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(upcomingEpisodes.take(12), key = { "up_${it.mediaId}_${it.episodeNumber}" }) { ep ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .width(210.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectTitle(ep.seriesTitle) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DiscoverAsyncImage(
                            imageUrl = ep.posterUrl,
                            title = ep.seriesTitle,
                            categoryLabel = "Anime",
                            modifier = Modifier
                                .size(width = 46.dp, height = 64.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = ep.seriesTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "Ep ${ep.episodeNumber} • ${formatCountdown(ep.timeUntilAiringSec)}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AeroMissedSequelsStrip(
    sequels: List<SeanimeMissedSequel>,
    onSelectTitle: (String) -> Unit
) {
    if (sequels.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_missed_sequels_strip"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Sequels You May Have Missed",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(sequels.take(12), key = { "seq_${it.mediaId}" }) { seq ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .width(196.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectTitle(seq.title) }
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DiscoverAsyncImage(
                            imageUrl = seq.posterUrl,
                            title = seq.title,
                            categoryLabel = "Anime",
                            modifier = Modifier
                                .size(width = 46.dp, height = 64.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = seq.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = listOfNotNull(
                                    seq.format.takeIf { it.isNotBlank() },
                                    seq.seasonYear?.toString(),
                                    seq.episodesCount?.let { "$it eps" }
                                ).joinToString(" • "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatMinuteSec(sec: Double): String {
    val total = sec.toInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "${m}m ${s.toString().padStart(2, '0')}s"
}

private fun formatCountdown(seconds: Int): String {
    if (seconds <= 0) return "Airing soon"
    val days = seconds / 86400
    val hours = (seconds % 86400) / 3600
    val mins = (seconds % 3600) / 60
    return when {
        days > 0 -> "${days}d ${hours}h"
        hours > 0 -> "${hours}h ${mins}m"
        else -> "${mins}m"
    }
}
