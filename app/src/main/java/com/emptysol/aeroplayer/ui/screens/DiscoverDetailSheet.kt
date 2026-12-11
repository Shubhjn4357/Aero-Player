package com.emptysol.aeroplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.data.database.catalogue.CustomCollectionWithCount
import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.ui.components.DiscoverAsyncImage

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverDetailBottomSheet(
    item: DiscoverItem,
    isEnriching: Boolean,
    isInWatchlist: Boolean,
    existingReview: DiscoverUserReviewEntry?,
    onDismiss: () -> Unit,
    onToggleWatchlist: () -> Unit,
    onSaveReview: (rating: Int, moods: List<String>, note: String) -> Unit,
    onStreamUrl: (title: String, streamUrl: String, subtitleUrl: String?) -> Unit,
    onStreamEpisodeQueue: (seasonTitle: String, selectedEpisode: DiscoverEpisode, seasonEpisodes: List<DiscoverEpisode>) -> Unit,
    onStreamTorrentSequential: (title: String, torrentOrMagnetUrl: String) -> Unit,
    onDownloadDirect: (title: String, downloadUrl: String) -> Unit,
    onDownloadTorrent: (title: String, torrentOrMagnetUrl: String) -> Unit,
    onSelectRelatedTitle: (String) -> Unit = {},
    mediaGraph: MediaGraphSnapshot? = null,
    isLoadingMediaGraph: Boolean = false,
    onSelectStudioOrGenre: (String) -> Unit = onSelectRelatedTitle,
    availableCollections: List<CustomCollectionWithCount> = emptyList(),
    onOpenReleaseComparison: () -> Unit = {},
    onOpenMetadataReview: () -> Unit = {},
    onAddToCollection: (collectionId: String) -> Unit = {}
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedSourceIdx by remember(item.id, item.sources.size) { mutableIntStateOf(0) }
    var selectedSeasonIdx by remember(item.id, item.seasons.size) { mutableIntStateOf(0) }
    var seasonDropdownExpanded by remember(item.id) { mutableStateOf(false) }
    var detailTabIdx by remember(item.id) { mutableIntStateOf(0) } // 0 = About & Episodes, 1 = Rate & Moods (Ref 6)
    var showCollectionPicker by remember(item.id) { mutableStateOf(false) }

    val selectedSource = item.sources.getOrNull(selectedSourceIdx) ?: item.bestSource
    val selectedSeason = item.seasons.getOrNull(selectedSeasonIdx)
    val fallbackThumb = item.archiveIdentifier?.let { "https://archive.org/services/img/$it" }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = null
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // 1. Full-bleed Backdrop Hero Header (Ref 5 & Ref 6)
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(248.dp)
                ) {
                    DiscoverAsyncImage(
                        imageUrl = item.backdropUrl ?: item.posterUrl,
                        fallbackUrl = fallbackThumb,
                        title = item.title,
                        categoryLabel = item.category.label,
                        modifier = Modifier.fillMaxSize()
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Black.copy(alpha = 0.25f),
                                    0.45f to Color.Black.copy(alpha = 0.45f),
                                    1f to MaterialTheme.colorScheme.surfaceContainerLow
                                )
                            )
                    )

                    // Top Floating Close & Watchlist Actions (Ref 6)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.55f),
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .clickable { onDismiss() }
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = "Close Details",
                                    tint = Color.White
                                )
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = if (isInWatchlist) MaterialTheme.colorScheme.primary
                            else Color.Black.copy(alpha = 0.55f),
                            modifier = Modifier
                                .height(38.dp)
                                .clip(RoundedCornerShape(20.dp))
                                .clickable { onToggleWatchlist() }
                                .testTag("discover_detail_watchlist_toggle")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = if (isInWatchlist) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                    contentDescription = "Save to Watchlist",
                                    tint = if (isInWatchlist) MaterialTheme.colorScheme.onPrimary else Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = if (isInWatchlist) "In Watchlist" else "+ Watchlist",
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (isInWatchlist) MaterialTheme.colorScheme.onPrimary else Color.White
                                )
                            }
                        }
                    }

                    // Overlapping Poster + Title Header at bottom of hero
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Surface(
                            modifier = Modifier
                                .width(92.dp)
                                .height(132.dp),
                            shape = RoundedCornerShape(16.dp),
                            shadowElevation = 8.dp
                        ) {
                            DiscoverAsyncImage(
                                imageUrl = item.posterUrl,
                                fallbackUrl = fallbackThumb,
                                title = item.title,
                                categoryLabel = item.category.label,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                item.year?.let { y ->
                                    Text(
                                        text = y.toString(),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (item.durationLabel.isNotBlank()) {
                                    Text(
                                        text = "• ${item.durationLabel}",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                item.rating?.let { r ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "★ ${"%.1f".format(r)}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                val metaColor = if (item.metadataSource == MetadataSourceType.NONE) {
                                    MaterialTheme.colorScheme.surfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.tertiaryContainer
                                }
                                val metaTextColor = if (item.metadataSource == MetadataSourceType.NONE) {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                } else {
                                    MaterialTheme.colorScheme.onTertiaryContainer
                                }
                                Surface(shape = RoundedCornerShape(8.dp), color = metaColor) {
                                    Text(
                                        text = item.metadataSource.badgeLabel,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = metaTextColor,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }

                                existingReview?.let { rev ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer
                                    ) {
                                        Text(
                                            text = "Your Rating: ${rev.ratingOutOfTen}/10",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Tab Switcher: [About & Episodes] | [Rate & Moods] (Ref 6 "Flick")
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    listOf("About & Stream" to Icons.Default.Movie, "Rate & Moods" to Icons.Default.Stars).forEachIndexed { idx, (label, icon) ->
                        val active = detailTabIdx == idx
                        Surface(
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { detailTabIdx = idx }
                                .testTag("discover_detail_tab_$idx"),
                            shape = RoundedCornerShape(12.dp),
                            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                        ) {
                            Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = label,
                                    tint = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (active) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }

            if (detailTabIdx == 1) {
                item {
                    DiscoverMoodReviewSection(
                        itemTitle = item.title,
                        existingReview = existingReview,
                        onSave = { rating, moods, note ->
                            onSaveReview(rating, moods, note)
                            detailTabIdx = 0
                        }
                    )
                }
            } else {
                // Enriching live progress banner
                if (isEnriching) {
                    item {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(
                                text = "Resolving direct streams, subtitles, episodes & offline cache...",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Primary Action Buttons (Stream Now, Stream Torrent Live, Direct DL, Torrent Queue)
                item {
                    val streamUrl = selectedSource?.streamUrl
                        ?: selectedSeason?.episodes?.firstOrNull { !it.streamUrl.isNullOrBlank() }?.streamUrl
                    val directUrl = selectedSource?.directDownloadUrl ?: streamUrl
                    val torrentUrl = selectedSource?.torrentOrMagnetUrl
                        ?: selectedSeason?.seasonPackTorrentUrl
                    val firstSubUrl = selectedSource?.subtitles?.firstOrNull()?.url

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                val firstSeason = selectedSeason
                                val firstPlayableEp = firstSeason?.episodes?.firstOrNull { !it.streamUrl.isNullOrBlank() }
                                if (firstSeason != null && firstPlayableEp != null && firstSeason.episodes.count { !it.streamUrl.isNullOrBlank() } > 1) {
                                    onStreamEpisodeQueue(firstSeason.title, firstPlayableEp, firstSeason.episodes)
                                } else if (!streamUrl.isNullOrBlank()) {
                                    onStreamUrl(item.title, streamUrl, firstSubUrl)
                                } else if (!torrentUrl.isNullOrBlank()) {
                                    onStreamTorrentSequential(item.title, torrentUrl)
                                }
                            },
                            enabled = !streamUrl.isNullOrBlank() || !torrentUrl.isNullOrBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("discover_detail_stream_btn"),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = "Stream Now", modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    !streamUrl.isNullOrBlank() -> "Stream Now (${selectedSource?.qualityLabel ?: "Best Pick"})"
                                    !torrentUrl.isNullOrBlank() -> "Stream Torrent Live (Sequential)"
                                    isEnriching -> "Resolving Stream..."
                                    else -> "Stream Unavailable on This Mirror"
                                },
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    if (!directUrl.isNullOrBlank()) {
                                        onDownloadDirect(item.title, directUrl)
                                    }
                                },
                                enabled = !directUrl.isNullOrBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("discover_detail_direct_dl_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Direct DL", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                            }

                            if (!torrentUrl.isNullOrBlank()) {
                                FilledTonalButton(
                                    onClick = { onStreamTorrentSequential(item.title, torrentUrl) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(46.dp)
                                        .testTag("discover_detail_stream_torrent_live_btn"),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Live P2P", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                }
                            }

                            FilledTonalButton(
                                onClick = {
                                    if (!torrentUrl.isNullOrBlank()) {
                                        onDownloadTorrent(item.title, torrentUrl)
                                    }
                                },
                                enabled = !torrentUrl.isNullOrBlank(),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                                    .testTag("discover_detail_torrent_btn"),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (selectedSource?.isBatchPack == true) "Pack DL" else "Torrent",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp
                                )
                            }
                        }

                        // Compact Utility Actions: Compare Releases | Match Metadata | Add to List
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AssistChip(
                                onClick = onOpenReleaseComparison,
                                label = { Text("Compare", fontSize = 11.sp, maxLines = 1) },
                                leadingIcon = {
                                    Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("discover_detail_compare_releases_btn")
                            )
                            AssistChip(
                                onClick = onOpenMetadataReview,
                                label = { Text("Metadata", fontSize = 11.sp, maxLines = 1) },
                                leadingIcon = {
                                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("discover_detail_metadata_review_btn")
                            )
                            AssistChip(
                                onClick = { showCollectionPicker = true },
                                label = { Text("+ List", fontSize = 11.sp, maxLines = 1) },
                                leadingIcon = {
                                    Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, modifier = Modifier.size(15.dp))
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("discover_detail_add_to_collection_btn")
                            )
                        }
                    }
                }

                // Merged Server / Quality / Mirror Picker (Intelligent Best Pick First)
                if (item.sources.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Auto-Combined Servers (${item.sources.size})",
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Best mirror auto-selected",
                                    fontSize = 11.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                itemsIndexed(item.sources) { index, src ->
                                    val isSelected = index == selectedSourceIdx
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = { selectedSourceIdx = index },
                                        modifier = Modifier.testTag("discover_source_chip_$index"),
                                        label = {
                                            val prefix = if (index == 0) "★ Best • " else ""
                                            val subTag = if (src.subtitles.isNotEmpty()) " • CC" else ""
                                            val packTag = if (src.isBatchPack) " • Pack" else ""
                                            Text(
                                                text = "$prefix${src.qualityLabel} • ${src.provider.displayName.substringBefore(' ')}$subTag$packTag",
                                                fontSize = 12.sp,
                                                maxLines = 1
                                            )
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // Overview & License
                item {
                    Column(
                        modifier = Modifier.padding(horizontal = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Synopsis",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                            ) {
                                Text(
                                    text = item.licenseLabel,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Text(
                            text = item.synopsis?.takeIf { it.isNotBlank() }
                                ?: "No verified metadata available for this title.",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // Audio / Subtitle Languages Strip
                        val allSubTracks = (selectedSource?.subtitles.orEmpty() + item.subtitleTracks).distinctBy { it.language }
                        if (allSubTracks.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                item {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        Text(
                                            text = "Audio: Original Stereo/5.1",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                                items(allSubTracks) { track ->
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                    ) {
                                        Text(
                                            text = "CC • ${track.label}",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Screenshot Preview Strip (Borderless)
                if (item.screenshots.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Preview Stills",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(item.screenshots) { shotUrl ->
                                    Surface(
                                        modifier = Modifier
                                            .width(204.dp)
                                            .height(116.dp),
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                                    ) {
                                        DiscoverAsyncImage(
                                            imageUrl = shotUrl,
                                            fallbackUrl = fallbackThumb,
                                            title = "${item.title} preview",
                                            categoryLabel = item.category.label,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Franchise / Sequel Collection Strip (Movie Series & Related Open Films)
                if (item.relatedFranchiseTitles.isNotEmpty()) {
                    item {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Franchise & Related Collection",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 20.dp)
                            )
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = 20.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(item.relatedFranchiseTitles) { relatedTitle ->
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { onSelectRelatedTitle(relatedTitle) }
                                            .testTag("discover_franchise_${relatedTitle.lowercase().replace(' ', '_')}")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AutoStories,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(14.dp)
                                            )
                                            Text(
                                                text = relatedTitle,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Season & Episode Hierarchy with Full-Season In-Player Queue Support
                if (item.seasons.isNotEmpty()) {
                    item {
                        Column(
                            modifier = Modifier.padding(horizontal = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Episodes (${selectedSeason?.episodes?.size ?: 0})",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                selectedSeason?.seasonPackTorrentUrl?.let { packUrl ->
                                    TextButton(
                                        onClick = {
                                            onDownloadTorrent("${item.title} - ${selectedSeason.title}", packUrl)
                                        },
                                        modifier = Modifier.testTag("discover_season_pack_btn")
                                    ) {
                                        Icon(Icons.Default.FolderZip, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Season Pack", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            // Explicit Season Dropdown Selector
                            Box {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .clickable { seasonDropdownExpanded = true }
                                        .testTag("discover_season_dropdown")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = selectedSeason?.title ?: "Season 1",
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Icon(
                                            imageVector = Icons.Default.ArrowDropDown,
                                            contentDescription = "Select Season",
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                DropdownMenu(
                                    expanded = seasonDropdownExpanded,
                                    onDismissRequest = { seasonDropdownExpanded = false }
                                ) {
                                    item.seasons.forEachIndexed { idx, season ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = "${season.title} (${season.episodes.size} eps)",
                                                    fontWeight = if (idx == selectedSeasonIdx) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                selectedSeasonIdx = idx
                                                seasonDropdownExpanded = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    selectedSeason?.let { season ->
                        items(season.episodes, key = { "${season.seasonNumber}_${it.episodeNumber}_${it.title}" }) { ep ->
                            Box(modifier = Modifier.padding(horizontal = 20.dp)) {
                                DiscoverEpisodeRow(
                                    seriesTitle = item.title,
                                    episode = ep,
                                    fallbackThumb = fallbackThumb,
                                    onStreamInQueue = {
                                        onStreamEpisodeQueue(season.title, ep, season.episodes)
                                    },
                                    onDirectDl = { url ->
                                        onDownloadDirect(
                                            "${item.title}_S${ep.seasonNumber}E${ep.episodeNumber}_${ep.title}",
                                            url
                                        )
                                    },
                                    onTorrent = { url ->
                                        onDownloadTorrent("${item.title} - ${ep.title}", url)
                                    }
                                )
                            }
                        }
                    }
                }

                // Phase 2: Interactive Media Graph, Studio/Genre Pivot, Cast Strip & Similar Recommendations
                item {
                    MediaGraphExplorerSection(
                        graph = mediaGraph,
                        isLoading = isLoadingMediaGraph,
                        onSelectRelatedNode = onSelectRelatedTitle,
                        onSelectStudioOrGenre = onSelectStudioOrGenre
                    )
                }
            }
        }
    }

    if (showCollectionPicker) {
        AlertDialog(
            onDismissRequest = { showCollectionPicker = false },
            title = { Text("Add to Custom List", fontWeight = FontWeight.Bold) },
            text = {
                if (availableCollections.isEmpty()) {
                    Text(
                        text = "No custom lists yet. Create a list in the Watchlist tab first.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        availableCollections.forEach { col ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        onAddToCollection(col.collection.id)
                                        showCollectionPicker = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = col.collection.name,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "${col.itemCount} items",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCollectionPicker = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun DiscoverMoodReviewSection(
    itemTitle: String,
    existingReview: DiscoverUserReviewEntry?,
    onSave: (Int, List<String>, String) -> Unit
) {
    var rating by remember(existingReview) { mutableFloatStateOf((existingReview?.ratingOutOfTen ?: 9).toFloat()) }
    val selectedMoods = remember(existingReview) {
        mutableStateListOf<String>().apply {
            existingReview?.moodTags?.let { addAll(it) }
        }
    }
    var note by remember(existingReview) { mutableStateOf(existingReview?.note.orEmpty()) }

    val availableMoods = listOf(
        "Uplifted", "Mind-Blown", "Nostalgic", "Action-Packed",
        "Suspenseful", "Heartwarming", "Inspiring", "Epic Visuals"
    )

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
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
                    Text(
                        text = "Rate $itemTitle",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = "${rating.toInt()} / 10",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Slider(
                    value = rating,
                    onValueChange = { rating = it },
                    valueRange = 1f..10f,
                    steps = 8
                )

                Text(
                    text = "How did it make you feel? (Pick up to 3)",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    availableMoods.chunked(3).forEach { rowMoods ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            rowMoods.forEach { mood ->
                                val isChosen = selectedMoods.contains(mood)
                                FilterChip(
                                    selected = isChosen,
                                    onClick = {
                                        if (isChosen) selectedMoods.remove(mood)
                                        else if (selectedMoods.size < 3) selectedMoods.add(mood)
                                    },
                                    label = { Text(mood, fontSize = 11.sp) }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    placeholder = { Text("Add personal watch notes or thoughts...") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    minLines = 2,
                    maxLines = 4
                )

                Button(
                    onClick = { onSave(rating.toInt(), selectedMoods.toList(), note) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Save Rating & Moods", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun DiscoverEpisodeRow(
    seriesTitle: String,
    episode: DiscoverEpisode,
    fallbackThumb: String?,
    onStreamInQueue: () -> Unit,
    onDirectDl: (String) -> Unit,
    onTorrent: (String) -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = !episode.streamUrl.isNullOrBlank()) { onStreamInQueue() },
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .width(104.dp)
                    .height(64.dp)
                    .clip(RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                DiscoverAsyncImage(
                    imageUrl = episode.thumbnailUrl,
                    fallbackUrl = fallbackThumb,
                    title = episode.title,
                    categoryLabel = "Ep ${episode.episodeNumber}",
                    modifier = Modifier.fillMaxSize(),
                    showLoader = false
                )

                if (!episode.streamUrl.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.6f),
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Play episode ${episode.episodeNumber}",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "E${episode.episodeNumber.toString().padStart(2, '0')} • ${episode.title}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (episode.durationLabel.isNotBlank()) {
                    Text(
                        text = "${episode.durationLabel} • Auto-Queue Next Episode",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }
                if (!episode.synopsis.isNullOrBlank()) {
                    Text(
                        text = episode.synopsis,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!episode.streamUrl.isNullOrBlank()) {
                    IconButton(
                        onClick = onStreamInQueue,
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayCircle,
                            contentDescription = "Stream $seriesTitle episode ${episode.episodeNumber}",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                val dl = episode.directDownloadUrl ?: episode.streamUrl
                if (!dl.isNullOrBlank()) {
                    IconButton(
                        onClick = { onDirectDl(dl) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = "Direct download episode ${episode.episodeNumber}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else if (!episode.torrentOrMagnetUrl.isNullOrBlank()) {
                    IconButton(
                        onClick = { onTorrent(episode.torrentOrMagnetUrl) },
                        modifier = Modifier.size(38.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.CloudDownload,
                            contentDescription = "Torrent download episode ${episode.episodeNumber}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
