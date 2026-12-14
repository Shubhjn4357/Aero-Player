package com.emptysol.aeroplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.*

/**
 * Aero-branded Missing Episodes horizontal strip embedded inside Discover Home.
 */
@Composable
fun AeroMissingEpisodesStrip(
    missingEntries: List<SeanimeMissingEpisodeEntry>,
    onSelectSeriesTitle: (String) -> Unit
) {
    if (missingEntries.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_missing_episodes_strip"),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Missing Episodes (${missingEntries.sumOf { it.totalMissingCount }})",
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 16.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(missingEntries, key = { "missing_${it.mediaId}" }) { entry ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .width(220.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSelectSeriesTitle(entry.seriesTitle) }
                        .testTag("aero_missing_card_${entry.mediaId}")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        DiscoverAsyncImage(
                            imageUrl = entry.posterUrl,
                            title = entry.seriesTitle,
                            categoryLabel = "Anime",
                            modifier = Modifier
                                .size(width = 48.dp, height = 66.dp)
                                .clip(RoundedCornerShape(10.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = entry.seriesTitle,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.errorContainer
                            ) {
                                val epNums = entry.missingEpisodeNumbers.take(3).joinToString(", ") { "E$it" }
                                Text(
                                    text = if (epNums.isNotBlank()) "${entry.totalMissingCount} missing ($epNums)" else "${entry.totalMissingCount} missing",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Aero AniList & Anime Server Progress Sync Panel embedded inside Discover Detail Sheet.
 */
@Composable
fun AeroAnimeServerDetailSyncPanel(
    item: DiscoverItem,
    hasAnimeServer: Boolean,
    missingEntry: SeanimeMissingEpisodeEntry?,
    currentEpisodeProgress: Int,
    onSyncStatusAndProgress: (SeanimeAniListStatus, Int) -> Unit
) {
    if (!hasAnimeServer || !item.isAnime) return
    var selectedStatus by remember(item.id) { mutableStateOf(SeanimeAniListStatus.CURRENT) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("aero_anime_server_sync_panel")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Anime List & Progress",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                missingEntry?.let { m ->
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.errorContainer
                    ) {
                        Text(
                            text = "${m.totalMissingCount} missing eps",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(SeanimeAniListStatus.entries) { status ->
                    FilterChip(
                        selected = selectedStatus == status,
                        onClick = {
                            selectedStatus = status
                            onSyncStatusAndProgress(status, currentEpisodeProgress)
                        },
                        label = { Text(status.label, fontSize = 11.sp) }
                    )
                }
            }

            FilledTonalButton(
                onClick = { onSyncStatusAndProgress(selectedStatus, currentEpisodeProgress + 1) },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .testTag("aero_anime_sync_plus_one_btn")
            ) {
                Icon(Icons.Default.PlusOne, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Save Ep ${currentEpisodeProgress + 1} (${selectedStatus.label})",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

/**
 * Aero Anime Server Hub & On-Device Smart Anime Filename Scanner inside Discover Sources.
 */
@Composable
fun AeroAnimeWorkspaceCard(
    hasSeanimeServer: Boolean,
    serverStatus: SeanimeServerStatus?,
    missingEpisodes: List<SeanimeMissingEpisodeEntry>,
    torrentQueue: List<SeanimeTorrentItem>,
    autoRules: List<SeanimeAutoDownloaderRule>,
    isBusy: Boolean,
    catalogItems: List<DiscoverItem>,
    onTriggerLibraryScan: () -> Unit,
    onRefreshWorkspace: () -> Unit,
    onSyncOfflineSnapshot: () -> Unit = {},
    onToggleAutoRule: (SeanimeAutoDownloaderRule, Boolean) -> Unit,
    onDeleteAutoRule: (SeanimeAutoDownloaderRule) -> Unit = {},
    onTorrentAction: (SeanimeTorrentItem, String) -> Unit = { _, _ -> },
    onPickLocalAnimeFile: () -> Unit,
    onStageParsedAnimeInOrganizer: (SeanimeParsedAnimeFilename, DiscoverItem?) -> Unit
) {
    var sampleFilename by remember {
        mutableStateOf("[SubsPlease] Sousou no Frieren - 14 (1080p) [9A3F1B2C].mkv")
    }
    val parsedPreview = remember(sampleFilename) {
        SeanimeAnimeFilenameParser.parse(sampleFilename)
    }
    val matchedCatalog = remember(parsedPreview, catalogItems) {
        SeanimeAnimeFilenameParser.matchToDiscoverCatalog(parsedPreview, catalogItems)
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_anime_workspace_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.AutoAwesomeMosaic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Anime Hub",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = if (hasSeanimeServer) {
                                buildString {
                                    append("Connected")
                                    serverStatus?.aniListUsername?.let { append(" • $it") }
                                    if (missingEpisodes.isNotEmpty()) {
                                        append(" • ${missingEpisodes.sumOf { it.totalMissingCount }} missing")
                                    }
                                }
                            } else {
                                "Match local anime files and sync with your server"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (hasSeanimeServer) {
                    IconButton(
                        onClick = onRefreshWorkspace,
                        modifier = Modifier
                            .size(44.dp)
                            .testTag("aero_anime_workspace_refresh_btn")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.Refresh, contentDescription = "Refresh Anime Server Hub")
                        }
                    }
                }
            }

            if (hasSeanimeServer) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = onTriggerLibraryScan,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("aero_seanime_scan_library_btn")
                    ) {
                        Icon(Icons.Default.ManageSearch, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Scan Library", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                    FilledTonalButton(
                        onClick = onPickLocalAnimeFile,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("aero_pick_local_anime_btn")
                    ) {
                        Icon(Icons.Default.VideoFile, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pick Local Video", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
                OutlinedButton(
                    onClick = onSyncOfflineSnapshot,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 44.dp)
                        .testTag("aero_seanime_offline_snapshot_btn")
                ) {
                    Icon(Icons.Default.OfflinePin, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Sync Offline Library", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }

                // Active Server Torrent Transfers
                if (torrentQueue.isNotEmpty()) {
                    Text(
                        text = "Active Downloads (${torrentQueue.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    torrentQueue.take(4).forEach { t ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = t.name,
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${t.progressPercent}% • ${t.seeds} seeds",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                LinearProgressIndicator(
                                    progress = { t.progress },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End
                                ) {
                                    val isPaused = t.status.contains("pause", ignoreCase = true)
                                    TextButton(
                                        onClick = { onTorrentAction(t, if (isPaused) "resume" else "pause") },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text(if (isPaused) "Resume" else "Pause", fontSize = 11.sp)
                                    }
                                    TextButton(
                                        onClick = { onTorrentAction(t, "remove") },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                    ) {
                                        Text("Remove", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
                                    }
                                }
                            }
                        }
                    }
                }

                // Auto-Downloader Rules
                if (autoRules.isNotEmpty()) {
                    Text(
                        text = "Auto-Download Rules (${autoRules.size})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    autoRules.take(5).forEach { rule ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rule.title,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(rule.resolution.ifBlank { "1080p" })
                                            if (rule.releaseGroups.isNotEmpty()) {
                                                append(" • ${rule.releaseGroups.joinToString(", ")}")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = rule.enabled,
                                        onCheckedChange = { checked -> onToggleAutoRule(rule, checked) }
                                    )
                                    IconButton(
                                        onClick = { onDeleteAutoRule(rule) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Delete Rule",
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Built-in Smart Episode Filename Matcher (always works on-device, even offline)
            HorizontalDivider()
            Text(
                text = "Episode Filename Matcher",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            OutlinedTextField(
                value = sampleFilename,
                onValueChange = { sampleFilename = it },
                label = { Text("Paste an episode filename") },
                singleLine = true,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("aero_anime_filename_input")
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "${parsedPreview.animeTitle} • S${parsedPreview.seasonNumber.toString().padStart(2, '0')}E${parsedPreview.episodeNumber.toString().padStart(2, '0')}",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    val metaChips = listOfNotNull(
                        parsedPreview.releaseGroup?.let { "Group: $it" },
                        parsedPreview.resolution,
                        parsedPreview.videoCodec,
                        parsedPreview.audioCodec,
                        matchedCatalog?.let { "Matched: ${it.title}" }
                    ).joinToString(" • ")
                    if (metaChips.isNotBlank()) {
                        Text(
                            text = metaChips,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    FilledTonalButton(
                        onClick = { onStageParsedAnimeInOrganizer(parsedPreview, matchedCatalog) },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 44.dp)
                            .testTag("aero_stage_parsed_anime_btn")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save to Organizer", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
