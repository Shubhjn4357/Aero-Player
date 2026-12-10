package com.emptysol.aeroplayer.ui.screens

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.R
import com.emptysol.aeroplayer.data.database.catalogue.CataloguePendingIdentityReviewEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSearchHistoryEntity
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceSyncRunEntity
import com.emptysol.aeroplayer.data.database.catalogue.CustomCollectionWithCount
import com.emptysol.aeroplayer.data.metadata.ScoredMetadataCandidate
import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.domain.model.ReleaseItem
import com.emptysol.aeroplayer.domain.release.ReleaseSortOption
import com.emptysol.aeroplayer.domain.release.ReleaseSorter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DiscoverAdvancedFilterState(
    val minResolutionRank: Int = 0, // 0 = Any, 720, 1080, 2160
    val directStreamOnly: Boolean = false,
    val sortMode: String = "TOP_RATED" // TOP_RATED, NEWEST, SOURCES, QUALITY
)

/**
 * Phase 3 & 10: Advanced Filter, Sort & Search History Modal Bottom Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverFilterSortBottomSheet(
    currentFilter: DiscoverAdvancedFilterState,
    searchHistory: List<CatalogueSearchHistoryEntity>,
    onApplyFilter: (DiscoverAdvancedFilterState) -> Unit,
    onSelectHistoryQuery: (String) -> Unit,
    onClearHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(currentFilter) { mutableStateOf(currentFilter) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.discover_filter_button),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.ExtraBold
                )
                TextButton(
                    onClick = { draft = DiscoverAdvancedFilterState() },
                    modifier = Modifier.testTag("filter_reset_button")
                ) {
                    Text("Reset")
                }
            }

            // Resolution Filter
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Minimum Resolution",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Any", 720 to "720p+", 1080 to "1080p+", 2160 to "4K UHD").forEach { (rank, label) ->
                        FilterChip(
                            selected = draft.minResolutionRank == rank,
                            onClick = { draft = draft.copy(minResolutionRank = rank) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("filter_res_$rank")
                        )
                    }
                }
            }

            // Sort Mode
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Sort Catalog By",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val modes = listOf(
                        "TOP_RATED" to "Top Rated",
                        "QUALITY" to "Best Release Score",
                        "NEWEST" to "Newest Year",
                        "SOURCES" to "Most Mirrors"
                    )
                    items(modes) { (key, label) ->
                        FilterChip(
                            selected = draft.sortMode == key,
                            onClick = { draft = draft.copy(sortMode = key) },
                            label = { Text(label) },
                            modifier = Modifier.testTag("filter_sort_$key")
                        )
                    }
                }
            }

            // Playback Availability Toggle
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { draft = draft.copy(directStreamOnly = !draft.directStreamOnly) }
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Direct Instant Streams Only",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Hide items that only offer torrent/magnet sources",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = draft.directStreamOnly,
                    onCheckedChange = { draft = draft.copy(directStreamOnly = it) },
                    modifier = Modifier.testTag("filter_direct_only_switch")
                )
            }

            // Search History Chips
            if (searchHistory.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Recent Searches",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        TextButton(onClick = onClearHistory) {
                            Text("Clear", fontSize = 12.sp)
                        }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(searchHistory, key = { it.id }) { item ->
                            AssistChip(
                                onClick = {
                                    onSelectHistoryQuery(item.query)
                                    onDismiss()
                                },
                                label = { Text(item.query, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                leadingIcon = {
                                    Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(16.dp))
                                }
                            )
                        }
                    }
                }
            }

            Button(
                onClick = {
                    onApplyFilter(draft)
                    onDismiss()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("filter_apply_button")
            ) {
                Text("Apply Filters", fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * Phase 5: Technical Release Comparison Bottom Sheet backed by [ReleaseSorter] and [ReleaseQualityScorer].
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReleaseComparisonBottomSheet(
    item: DiscoverItem,
    onPlayStream: (title: String, streamUrl: String, subtitleUrl: String?) -> Unit,
    onStreamTorrent: (title: String, magnetOrTorrent: String) -> Unit,
    onDismiss: () -> Unit
) {
    var selectedSort by remember { mutableStateOf(ReleaseSortOption.RECOMMENDED) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val domainReleases = remember(item) {
        item.sources.mapIndexed { index, src ->
            val parsed = ReleaseFilenameParser.parse(src.serverLabel.ifBlank { item.title })
            ReleaseItem(
                id = src.id.ifBlank { "${item.id}_rel_$index" },
                mediaId = item.id,
                infoHash = null,
                sourceId = src.provider.name,
                title = src.serverLabel.ifBlank { "${item.title} (${src.qualityLabel})" },
                rawFilename = src.serverLabel,
                season = parsed.season,
                episode = parsed.episode,
                isSeasonPack = src.isBatchPack || parsed.isSeasonPack,
                quality = src.qualityLabel.ifBlank { parsed.resolution },
                codec = parsed.codec ?: if (src.resolutionRank >= 2160) "H.265" else "H.264",
                container = parsed.container ?: if (src.streamUrl?.contains(".m3u8") == true) "HLS" else "MP4",
                audio = parsed.audio ?: "AAC",
                hdrFormat = parsed.hdrFormat,
                edition = parsed.edition,
                releaseGroup = parsed.releaseGroup,
                fileSize = src.fileSizeBytes.takeIf { it > 0L },
                seeders = src.healthScore,
                streamUrl = src.streamUrl,
                magnetOrTorrentUrl = src.torrentOrMagnetUrl,
                subtitleUrl = src.subtitles.firstOrNull()?.url,
                authorized = true
            )
        }
    }

    val rankedReleases = remember(domainReleases, selectedSort) {
        ReleaseSorter.sort(domainReleases, selectedSort)
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.discover_release_compare_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "${item.title} • ${rankedReleases.size} verified release options",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ReleaseSortOption.entries) { option ->
                    FilterChip(
                        selected = selectedSort == option,
                        onClick = { selectedSort = option },
                        label = { Text(option.label) },
                        modifier = Modifier.testTag("release_sort_${option.name}")
                    )
                }
            }

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(rankedReleases, key = { it.release.id }) { scored ->
                    val rel = scored.release
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = rel.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = "Score ${"%.0f".format(scored.compositeScore)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                            }

                            Row(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                listOfNotNull(
                                    rel.quality,
                                    rel.codec,
                                    rel.hdrFormat,
                                    rel.audio,
                                    rel.fileSize?.let { formatBytesCompact(it) },
                                    scored.provenance.label
                                ).forEach { spec ->
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = MaterialTheme.colorScheme.surfaceContainerHighest
                                    ) {
                                        Text(
                                            text = spec,
                                            style = MaterialTheme.typography.labelSmall,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }

                            if (scored.warnings.isNotEmpty()) {
                                Text(
                                    text = scored.warnings.joinToString(" • "),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (!rel.streamUrl.isNullOrBlank()) {
                                    Button(
                                        onClick = {
                                            onDismiss()
                                            onPlayStream(item.title, rel.streamUrl, rel.subtitleUrl)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Play Stream", fontSize = 12.sp)
                                    }
                                }
                                if (!rel.magnetOrTorrentUrl.isNullOrBlank()) {
                                    FilledTonalButton(
                                        onClick = {
                                            onDismiss()
                                            onStreamTorrent(item.title, rel.magnetOrTorrentUrl)
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Icon(Icons.Default.Bolt, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("P2P Stream", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Phase 4 & 6: Metadata Candidate & Pending Identity Conflict Review Bottom Sheet.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MetadataAndIdentityReviewSheet(
    title: String,
    metadataCandidates: List<ScoredMetadataCandidate>,
    pendingReviews: List<CataloguePendingIdentityReviewEntity>,
    isLoadingCandidates: Boolean,
    onSelectMetadataCandidate: (ScoredMetadataCandidate) -> Unit,
    onResolveIdentityReview: (reviewId: String, status: String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.discover_metadata_review_title),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold
            )
            Text(
                text = "Match \"$title\" with verified AniList, Jikan, TVMaze, or TMDB records.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (isLoadingCandidates) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(vertical = 12.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Text("Searching metadata providers...", style = MaterialTheme.typography.bodyMedium)
                }
            } else if (metadataCandidates.isEmpty() && pendingReviews.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No ambiguous matches found. Current metadata is verified.",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 380.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(metadataCandidates, key = { "${it.candidate.providerId}_${it.candidate.externalId}" }) { scored ->
                        val cand = scored.candidate
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelectMetadataCandidate(scored) }
                                .testTag("metadata_candidate_${cand.externalId}")
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = cand.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            cand.providerId.uppercase(Locale.ROOT),
                                            cand.releaseYear?.toString(),
                                            "${(scored.finalConfidence * 100).toInt()}% match"
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                FilledTonalButton(onClick = { onSelectMetadataCandidate(scored) }) {
                                    Text("Apply", fontSize = 12.sp)
                                }
                            }
                        }
                    }

                    items(pendingReviews, key = { it.id }) { rev ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Identity Conflict: ${rev.incomingTitle}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "Source: ${rev.sourceId} • Confidence: ${(rev.topConfidence * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    FilledTonalButton(
                                        onClick = { onResolveIdentityReview(rev.id, "CREATED_NEW") },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Keep Separate", fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onResolveIdentityReview(rev.id, "DISMISSED") },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Dismiss", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Phase 7: Room-Backed Custom Collections Strip & Creation Dialog (SQL itemCount).
 */
@Composable
fun CustomCollectionsSection(
    collections: List<CustomCollectionWithCount>,
    onCreateCollection: (name: String, description: String) -> Unit,
    onDeleteCollection: (collectionId: String) -> Unit,
    onImportLocalVideos: () -> Unit,
    onExportSafBackup: () -> Unit,
    onImportSafBackup: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var colName by remember { mutableStateOf("") }
    var colDesc by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(R.string.discover_collections_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.ExtraBold
            )
            FilledTonalButton(
                onClick = { showCreateDialog = true },
                shape = RoundedCornerShape(50),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier
                    .height(34.dp)
                    .testTag("create_collection_btn")
            ) {
                Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(4.dp))
                Text("New List", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            }
        }

        // Quick SAF Actions: Local Video Import + File Backup/Restore
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                AssistChip(
                    onClick = onImportLocalVideos,
                    label = { Text(stringResource(R.string.discover_import_local_video)) },
                    leadingIcon = { Icon(Icons.Default.VideoLibrary, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("saf_import_local_videos_btn")
                )
            }
            item {
                AssistChip(
                    onClick = onExportSafBackup,
                    label = { Text(stringResource(R.string.discover_export_backup)) },
                    leadingIcon = { Icon(Icons.Default.SaveAlt, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("saf_export_backup_btn")
                )
            }
            item {
                AssistChip(
                    onClick = onImportSafBackup,
                    label = { Text(stringResource(R.string.discover_import_backup)) },
                    leadingIcon = { Icon(Icons.Default.Restore, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("saf_import_backup_btn")
                )
            }
        }

        if (collections.isNotEmpty()) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(collections, key = { it.collection.id }) { colWithCount ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.widthIn(min = 156.dp, max = 210.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = colWithCount.collection.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${colWithCount.itemCount} items",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { onDeleteCollection(colWithCount.collection.id) },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete collection",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Custom Collection", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = colName,
                        onValueChange = { colName = it },
                        label = { Text("Collection Name") },
                        placeholder = { Text("e.g. Weekend Sci-Fi Marathon") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("collection_name_input")
                    )
                    OutlinedTextField(
                        value = colDesc,
                        onValueChange = { colDesc = it },
                        label = { Text("Description (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (colName.isNotBlank()) {
                            onCreateCollection(colName.trim(), colDesc.trim())
                            colName = ""
                            colDesc = ""
                            showCreateDialog = false
                        }
                    },
                    modifier = Modifier.testTag("collection_create_confirm")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Phase 8: Source Sync Controls, Diagnostics History & Required Metadata Attributions.
 */
@Composable
fun SourceSyncHealthAndAttributionPanel(
    recentRuns: List<CatalogueSourceSyncRunEntity>,
    isSyncingNow: Boolean,
    onTriggerManualSync: () -> Unit
) {
    val timeFormatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Catalog Synchronization & Diagnostics",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Syncs Blender 4K, Internet Archive, Public Domain, AniList & configured TMDB into local Room storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = onTriggerManualSync,
                        enabled = !isSyncingNow,
                        shape = RoundedCornerShape(50),
                        modifier = Modifier.testTag("sources_sync_now_btn")
                    ) {
                        if (isSyncingNow) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (isSyncingNow) "Syncing…" else "Sync Now", fontSize = 12.sp)
                    }
                }

                if (recentRuns.isNotEmpty()) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    recentRuns.take(5).forEach { run ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${run.sourceId} • ${run.status}",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (run.status == "FAILED") MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${run.itemsIngested}/${run.itemsFetched} items • ${timeFormatter.format(Date(run.startedAtMs))}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Required Metadata Provider Attribution Card (TMDB / AniList / TVMaze)
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Metadata Attribution",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = stringResource(R.string.tmdb_attribution_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.anilist_attribution_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = stringResource(R.string.tvmaze_attribution_notice),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private fun formatBytesCompact(bytes: Long): String {
    if (bytes <= 0L) return ""
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    return String.format(Locale.US, "%.0f MB", mb)
}
