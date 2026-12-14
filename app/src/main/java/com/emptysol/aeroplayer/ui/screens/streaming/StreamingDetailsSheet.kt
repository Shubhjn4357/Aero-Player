package com.emptysol.aeroplayer.ui.screens.streaming

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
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
import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.resolver.seanime.MergedTorrentRelease
import com.emptysol.aeroplayer.ui.components.media.*
import com.emptysol.aeroplayer.ui.theme.AeroTheme

/**
 * Immersive full-height Media Details experience combining MediaDetailsHeader,
 * SeasonSelector + EpisodeItem (watched tracking, progress, next episode),
 * separated Source Releases (direct streams & merged torrents), and Similar Content.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StreamingDetailsSheet(
    item: DiscoverItem,
    isLoadingDetail: Boolean,
    isInWatchlist: Boolean,
    watchedEpisodeKeys: Set<String>,
    episodeProgressMap: Map<String, Float>,
    mergedReleases: List<MergedTorrentRelease>,
    similarItems: List<DiscoverItem>,
    onDismiss: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onPlayPrimary: () -> Unit,
    onPlayEpisode: (seasonIndex: Int, episodeIndex: Int) -> Unit,
    onDownloadEpisode: (DiscoverEpisode) -> Unit,
    onPlaySource: (DiscoverStreamSource) -> Unit,
    onDownloadSource: (DiscoverStreamSource) -> Unit,
    onStreamRelease: (MergedTorrentRelease) -> Unit,
    onDownloadRelease: (MergedTorrentRelease) -> Unit,
    onSelectSimilar: (DiscoverItem) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedSeasonIdx by remember(item.id) { mutableIntStateOf(0) }
    var showSourcesExpanded by remember(item.id) { mutableStateOf(false) }

    val selectedSeason = item.seasons.getOrNull(selectedSeasonIdx)
    val seasonTabs = remember(item.seasons) {
        item.seasons.map { it.seasonNumber to "${it.title} (${it.episodes.size})" }
    }
    val seasonProgress = remember(selectedSeason, watchedEpisodeKeys) {
        val eps = selectedSeason?.episodes.orEmpty()
        if (eps.isEmpty()) 0f
        else eps.count { "${item.id}_s${it.seasonNumber}e${it.episodeNumber}" in watchedEpisodeKeys }
            .toFloat() / eps.size.toFloat()
    }
    val nextEpisodeNumber = remember(selectedSeason, watchedEpisodeKeys) {
        val eps = selectedSeason?.episodes.orEmpty()
        eps.firstOrNull { "${item.id}_s${it.seasonNumber}e${it.episodeNumber}" !in watchedEpisodeKeys }?.episodeNumber
            ?: eps.firstOrNull()?.episodeNumber
    }

    val techSummary = remember(item) {
        buildList {
            val qualities = item.sources.mapNotNull { it.qualityLabel.takeIf { q -> q.isNotBlank() } }.distinct()
            if (qualities.isNotEmpty()) add("Quality: ${qualities.joinToString(", ")}")
            val transports = item.sources.map { it.transport.label }.distinct()
            if (transports.isNotEmpty()) add("Delivery: ${transports.joinToString(", ")}")
            val subs = item.subtitleTracks.map { it.language }.distinct()
            if (subs.isNotEmpty()) add("Subtitles: ${subs.joinToString(", ")}")
            if (item.licenseLabel.isNotBlank()) add("Source: ${item.licenseLabel}")
        }.joinToString(" • ").takeIf { it.isNotBlank() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.background,
        dragHandle = null
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .testTag("streaming_details_sheet"),
            contentPadding = PaddingValues(bottom = AeroTheme.spacing.xl),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.md)
        ) {
            item(key = "details_header_${item.id}") {
                MediaDetailsHeader(
                    title = item.title,
                    posterUrl = item.posterUrl,
                    backdropUrl = item.backdropUrl,
                    categoryLabel = item.category.label,
                    year = item.year,
                    genres = item.genres,
                    durationLabel = item.durationLabel,
                    rating = item.rating?.toDouble(),
                    language = item.subtitleTracks.firstOrNull()?.language,
                    technicalSummary = techSummary,
                    synopsis = item.synopsis.orEmpty(),
                    cast = item.relatedFranchiseTitles,
                    isResumable = item.seasons.any { s ->
                        s.episodes.any { "${item.id}_s${it.seasonNumber}e${it.episodeNumber}" in episodeProgressMap }
                    },
                    isInWatchlist = isInWatchlist,
                    canPlay = item.bestStreamUrl != null || mergedReleases.isNotEmpty() || item.sources.isNotEmpty() || item.seasons.isNotEmpty(),
                    onBackClick = onDismiss,
                    onPlayClick = onPlayPrimary,
                    onToggleWatchlist = onToggleWatchlist
                )
            }

            if (isLoadingDetail && item.seasons.isEmpty() && item.sources.isEmpty()) {
                item(key = "details_loading") { LoadingSkeleton(itemCount = 3) }
            }

            if (item.seasons.isNotEmpty()) {
                item(key = "seasons_selector_${item.id}") {
                    Column(verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)) {
                        Text(
                            text = "Episodes",
                            style = MaterialTheme.typography.titleLarge,
                            modifier = Modifier.padding(horizontal = AeroTheme.spacing.md)
                        )
                        SeasonSelector(
                            seasons = seasonTabs,
                            selectedSeasonIndex = selectedSeasonIdx,
                            seasonProgressFraction = seasonProgress,
                            onSelectSeason = { selectedSeasonIdx = it }
                        )
                    }
                }

                selectedSeason?.let { season ->
                    items(
                        items = season.episodes,
                        key = { "${season.seasonNumber}_${it.episodeNumber}" }
                    ) { episode ->
                        val epKey = "${item.id}_s${episode.seasonNumber}e${episode.episodeNumber}"
                        val isWatched = epKey in watchedEpisodeKeys
                        val progress = episodeProgressMap[epKey] ?: 0f
                        val canDownload = !episode.directDownloadUrl.isNullOrBlank() || !episode.torrentOrMagnetUrl.isNullOrBlank()
                        EpisodeItem(
                            episodeNumber = episode.episodeNumber,
                            title = episode.title,
                            thumbnailUrl = episode.thumbnailUrl ?: item.posterUrl,
                            durationLabel = episode.durationLabel,
                            isWatched = isWatched,
                            isNextEpisode = episode.episodeNumber == nextEpisodeNumber && !isWatched,
                            progressFraction = progress,
                            onPlayClick = {
                                val epIdx = season.episodes.indexOf(episode).coerceAtLeast(0)
                                onPlayEpisode(selectedSeasonIdx, epIdx)
                            },
                            onDownloadClick = if (canDownload) { { onDownloadEpisode(episode) } } else null,
                            modifier = Modifier.padding(horizontal = AeroTheme.spacing.md)
                        )
                    }
                }
            }

            if (item.sources.isNotEmpty() || mergedReleases.isNotEmpty()) {
                item(key = "sources_disclosure_${item.id}") {
                    Surface(
                        onClick = { showSourcesExpanded = !showSourcesExpanded },
                        shape = RoundedCornerShape(AeroTheme.radius.md),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = AeroTheme.spacing.md)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(AeroTheme.spacing.md),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Available Streams & Releases", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "${item.sources.size} direct • ${mergedReleases.size} indexed releases",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Icon(
                                imageVector = if (showSourcesExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                                contentDescription = "Toggle available sources"
                            )
                        }
                    }
                }

                if (showSourcesExpanded) {
                    items(item.sources, key = { "src_${it.id}" }) { src ->
                        Surface(
                            shape = RoundedCornerShape(AeroTheme.radius.sm),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AeroTheme.spacing.md)
                        ) {
                            Row(
                                modifier = Modifier.padding(AeroTheme.spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(src.serverLabel, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = listOf(src.qualityLabel, src.transport.label).filter { it.isNotBlank() }.joinToString(" • "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onPlaySource(src) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Play from ${src.serverLabel}")
                                }
                                IconButton(onClick = { onDownloadSource(src) }) {
                                    Icon(Icons.Default.Download, contentDescription = "Download from ${src.serverLabel}")
                                }
                            }
                        }
                    }

                    items(mergedReleases.take(10), key = { "rel_${it.canonicalHash}" }) { rel ->
                        Surface(
                            shape = RoundedCornerShape(AeroTheme.radius.sm),
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = AeroTheme.spacing.md)
                        ) {
                            Row(
                                modifier = Modifier.padding(AeroTheme.spacing.sm),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(rel.title, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        text = "${rel.resolution} • ${rel.formattedSize} • ${rel.bestSeeders} seeders",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(onClick = { onStreamRelease(rel) }) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = "Stream release ${rel.parsedTitle}")
                                }
                                IconButton(onClick = { onDownloadRelease(rel) }) {
                                    Icon(Icons.Default.Download, contentDescription = "Download release ${rel.parsedTitle}")
                                }
                            }
                        }
                    }
                }
            }

            if (similarItems.isNotEmpty()) {
                item(key = "similar_content_${item.id}") {
                    MediaCarousel(
                        title = "More Like This",
                        items = similarItems,
                        keySelector = { "sim_${it.id}" }
                    ) { _, sim ->
                        MediaPoster(
                            title = sim.title,
                            posterUrl = sim.posterUrl ?: sim.backdropUrl,
                            categoryLabel = sim.category.label,
                            subtitle = sim.year?.toString(),
                            onClick = { onSelectSimilar(sim) }
                        )
                    }
                }
            }
        }
    }
}
