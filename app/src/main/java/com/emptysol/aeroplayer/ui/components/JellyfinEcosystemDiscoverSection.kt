package com.emptysol.aeroplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.*

/**
 * Integrated Self-Hosted & Ecosystem Discovery Strips rendered directly inside Aero Discover Home.
 * Unifies Jellyfin (Resume / Next Up / Library), Seanime Anime, and Jellyseerr Trending Requests.
 */
@Composable
fun JellyfinDiscoverHomeSection(
    connectedServers: List<SelfHostedServerConfig>,
    resumeAndNextUpItems: List<DiscoverItem>,
    serverLibraryItems: List<DiscoverItem>,
    seerrTrendingItems: List<DiscoverItem>,
    seanimeMissingEpisodes: List<SeanimeMissingEpisodeEntry> = emptyList(),
    isLoadingServersFeed: Boolean,
    watchlistKeys: Set<String>,
    onRefreshServersFeed: () -> Unit,
    onBrowseServer: (SelfHostedServerConfig) -> Unit,
    onSelectMissingSeriesTitle: (String) -> Unit = {},
    onOpenDetail: (DiscoverItem) -> Unit,
    onQuickPlay: (DiscoverItem) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit
) {
    val activeServers = remember(connectedServers) { connectedServers.filter { it.enabled } }
    if (activeServers.isEmpty()) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .testTag("discover_jellyfin_home_section"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Quick Server Status & Filter Strip
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Your Connected Media Servers",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = activeServers.joinToString(" • ") { "${it.serverType.displayName}: ${it.displayName}" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(
                onClick = onRefreshServersFeed,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("discover_refresh_jellyfin_feed_btn")
            ) {
                if (isLoadingServersFeed) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        imageVector = Icons.Default.Sync,
                        contentDescription = "Refresh Server Feeds",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Server Quick Chips
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(activeServers, key = { "srv_chip_${it.id}" }) { srv ->
                AssistChip(
                    onClick = { onBrowseServer(srv) },
                    label = { Text("${srv.displayName} (${srv.serverType.displayName})", fontSize = 11.sp, fontWeight = FontWeight.Bold) },
                    leadingIcon = {
                        Icon(
                            imageVector = when (srv.serverType) {
                                SelfHostedServerType.JELLYFIN -> Icons.Default.Dns
                                SelfHostedServerType.SEANIME -> Icons.Default.Animation
                                SelfHostedServerType.JELLYSEERR -> Icons.Default.AutoAwesome
                            },
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                )
            }
        }

        // 1. Continue Watching & Next Up on Jellyfin (Findroid / Streamyfin Home Hub)
        if (resumeAndNextUpItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Next Up & Resume on Jellyfin",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                val uniqueResume = remember(resumeAndNextUpItems) { resumeAndNextUpItems.distinctBy { it.id } }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uniqueResume, key = { "jf_next_${it.id}" }) { item ->
                        DiscoverRankedPosterCard(
                            item = item,
                            isInWatchlist = watchlistKeys.contains(item.canonicalKey) || watchlistKeys.contains(item.id),
                            onClick = { onOpenDetail(item) },
                            onQuickPlay = { onQuickPlay(item) },
                            onToggleWatchlist = { onToggleWatchlist(item) }
                        )
                    }
                }
            }
        }

        // 2. From Your Media Server Libraries (Jellyfin & Seanime)
        if (serverLibraryItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "From Your Media Server Libraries",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                val uniqueLib = remember(serverLibraryItems) { serverLibraryItems.distinctBy { it.id } }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uniqueLib, key = { "jf_lib_${it.id}" }) { item ->
                        DiscoverRankedPosterCard(
                            item = item,
                            isInWatchlist = watchlistKeys.contains(item.canonicalKey) || watchlistKeys.contains(item.id),
                            onClick = { onOpenDetail(item) },
                            onQuickPlay = { onQuickPlay(item) },
                            onToggleWatchlist = { onToggleWatchlist(item) }
                        )
                    }
                }
            }
        }

        // 2B. Missing Episodes Detected by Connected Anime Server
        if (seanimeMissingEpisodes.isNotEmpty()) {
            AeroMissingEpisodesStrip(
                missingEntries = seanimeMissingEpisodes,
                onSelectSeriesTitle = onSelectMissingSeriesTitle
            )
        }

        // 3. Trending on Jellyseerr (Streamyfin Seerr Integration)
        if (seerrTrendingItems.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Request via Jellyseerr",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                val uniqueSeerr = remember(seerrTrendingItems) { seerrTrendingItems.distinctBy { it.id } }
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uniqueSeerr, key = { "seerr_trend_${it.id}" }) { item ->
                        DiscoverRankedPosterCard(
                            item = item,
                            isInWatchlist = watchlistKeys.contains(item.canonicalKey) || watchlistKeys.contains(item.id),
                            onClick = { onOpenDetail(item) },
                            onQuickPlay = { onOpenDetail(item) },
                            onToggleWatchlist = { onToggleWatchlist(item) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Integrated Ecosystem Actions & Telemetry inside DiscoverDetailBottomSheet:
 * - Jellyfin MediaSegments (Intro / Outro / Recap timestamps)
 * - Jellyfin Trickplay preview info & Direct Play / HLS fallback inspection
 * - Mark Watched sync on Jellyfin
 * - AniFin Anime-to-Jellyfin Queue & Folder Organizer trigger
 * - Jellyseerr Media Request trigger
 */
@Composable
fun JellyfinDetailInsightsPanel(
    item: DiscoverItem,
    isJellyfinItem: Boolean,
    segments: List<JellyfinMediaSegment>,
    playbackInfo: JellyfinPlaybackMediaInfo?,
    isMarkedPlayed: Boolean,
    hasJellyseerrServer: Boolean,
    onTogglePlayedOnJellyfin: () -> Unit,
    onQueueInAniFin: () -> Unit,
    onRequestOnJellyseerr: () -> Unit
) {
    val showAniFinButton = item.isAnime || item.isSeries
    if (!isJellyfinItem && !showAniFinButton && !hasJellyseerrServer) return

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("discover_detail_jellyfin_insights")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoFixHigh,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = "Aero Media Server & Library Tools",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.ExtraBold
                )
            }

            // PlaybackInfo & Trickplay telemetry (Findroid / Streamyfin)
            if (isJellyfinItem && playbackInfo != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = if (playbackInfo.supportsDirectPlay) "Direct Play Verified" else "HLS Transcode Ready",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    playbackInfo.trickplay?.let { tp ->
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = "Trickplay ${tp.width}p • ${tp.thumbnailCount} Thumbs",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }

            // MediaSegments markers (Skip Intro / Outro / Recap)
            if (segments.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "Detected Playback Skip Segments (${segments.size})",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(segments, key = { it.id }) { seg ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer
                            ) {
                                Text(
                                    text = "${seg.type.label} ${seg.startLabel}–${seg.endLabel}",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }
            }

            // AniFin Jellyfin Folder Preview
            if (showAniFinButton) {
                val previewFolder = remember(item.title, item.year) {
                    AniFinOrganizerEngine.buildJellyfinAnimeFolder(
                        animeTitle = item.title,
                        year = item.year,
                        seasonNumber = 1
                    )
                }
                    Text(
                    text = "Aero Library Path: $previewFolder/",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isJellyfinItem) {
                    FilledTonalButton(
                        onClick = onTogglePlayedOnJellyfin,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("jellyfin_toggle_played_btn")
                    ) {
                        Icon(
                            imageVector = if (isMarkedPlayed) Icons.Default.CheckCircle else Icons.Default.CheckCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isMarkedPlayed) "Watched ✓" else "Mark Watched",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                if (showAniFinButton) {
                    FilledTonalButton(
                        onClick = onQueueInAniFin,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("anifin_queue_item_btn")
                    ) {
                        Icon(Icons.Default.CreateNewFolder, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Stage Path", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (hasJellyseerrServer) {
                    FilledTonalButton(
                        onClick = onRequestOnJellyseerr,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 44.dp)
                            .testTag("jellyseerr_request_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Request", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}

/**
 * Modal Dialog for Jellyfin Quick Connect PIN Pairing.
 */
@Composable
fun JellyfinQuickConnectDialog(
    serverUrl: String,
    session: JellyfinQuickConnectSession?,
    isBusy: Boolean,
    errorMessage: String?,
    onInitiate: () -> Unit,
    onCompletePairing: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Default.Pin, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Jellyfin Quick Connect", fontWeight = FontWeight.ExtraBold)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Server: ${serverUrl.ifBlank { "Enter server URL first" }}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (session == null) {
                    Text(
                        text = "Generate a 6-digit Quick Connect code, then approve it in your Jellyfin web dashboard or mobile app.",
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = "ENTER CODE IN JELLYFIN",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = session.code,
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Black,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.testTag("jellyfin_quick_connect_code")
                            )
                        }
                    }
                }
                if (!errorMessage.isNullOrBlank()) {
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            if (session == null) {
                Button(
                    onClick = onInitiate,
                    enabled = !isBusy && serverUrl.isNotBlank(),
                    modifier = Modifier.testTag("quick_connect_generate_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Generate Code")
                    }
                }
            } else {
                Button(
                    onClick = onCompletePairing,
                    enabled = !isBusy,
                    modifier = Modifier.testTag("quick_connect_verify_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Text("Complete Pairing")
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

/**
 * Live Active Sessions Monitor Card for Jellyfin (Streamyfin Admin / Dashboard View).
 */
@Composable
fun JellyfinActiveSessionsCard(
    hasJellyfinServer: Boolean,
    sessions: List<JellyfinActiveSession>,
    isLoading: Boolean,
    onRefreshSessions: () -> Unit
) {
    if (!hasJellyfinServer) return

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("jellyfin_active_sessions_card")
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
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.CastConnected, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Live Server Sessions",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Connected devices & active server playback",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onRefreshSessions,
                    modifier = Modifier
                        .size(44.dp)
                        .testTag("refresh_jellyfin_sessions_btn")
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh Jellyfin Sessions")
                    }
                }
            }

            if (sessions.isEmpty()) {
                Text(
                    text = "Tap refresh to inspect connected devices or active streams on your Jellyfin server.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                sessions.take(6).forEach { s ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${s.deviceName} (${s.clientName})",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = if (s.nowPlayingTitle != null) {
                                        if (s.isPaused) "Paused" else "Playing"
                                    } else "Idle",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = if (s.nowPlayingTitle != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = s.nowPlayingTitle?.let { "${s.userName} • $it" } ?: "${s.userName} • Online",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (s.nowPlayingTitle != null && s.progressFraction > 0f) {
                                LinearProgressIndicator(
                                    progress = { s.progressFraction },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(4.dp)
                                        .clip(RoundedCornerShape(50))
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
 * AniFin Native Workflow Card (Anime-to-Jellyfin Queue & Folder Structure Organizer).
 */
@Composable
fun AniFinOrganizerQueueCard(
    queueItems: List<AniFinOrganizationQueueItem>,
    onSyncWithLibrary: () -> Unit,
    onExportManifest: () -> Unit,
    onClearCompleted: () -> Unit,
    onRemoveItem: (String) -> Unit,
    onDownloadOrOpenSource: (AniFinOrganizationQueueItem) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("anifin_organizer_queue_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.FolderCopy, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Column {
                        Text(
                            text = "Aero Anime Library Organizer (${queueItems.size})",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Builds clean Anime/Series (Year)/Season XX/SXXEXX paths & NFO metadata for your server",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = onSyncWithLibrary,
                    enabled = queueItems.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("anifin_sync_library_btn")
                ) {
                    Icon(Icons.Default.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Match Server", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                FilledTonalButton(
                    onClick = onExportManifest,
                    enabled = queueItems.isNotEmpty(),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 44.dp)
                        .testTag("anifin_export_manifest_btn")
                ) {
                    Icon(Icons.Default.FileUpload, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export SAF", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                }
                if (queueItems.any { it.status == AniFinQueueStatus.SYNCED || it.status == AniFinQueueStatus.EXPORTED }) {
                    OutlinedButton(
                        onClick = onClearCompleted,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.heightIn(min = 44.dp)
                    ) {
                        Text("Clear Done", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (queueItems.isEmpty()) {
                Text(
                    text = "Open any Anime or Series in Discover and tap 'Stage Path' to build clean Jellyfin folders, filenames & episode .nfo XML.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                queueItems.take(8).forEach { entry ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("anifin_queue_item_${entry.id}")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(end = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Surface(
                                        shape = RoundedCornerShape(6.dp),
                                        color = when (entry.status) {
                                            AniFinQueueStatus.SYNCED -> MaterialTheme.colorScheme.primaryContainer
                                            AniFinQueueStatus.EXPORTED -> MaterialTheme.colorScheme.secondaryContainer
                                            else -> MaterialTheme.colorScheme.tertiaryContainer
                                        }
                                    ) {
                                        Text(
                                            text = entry.status.label.uppercase(),
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                        )
                                    }
                                    Text(
                                        text = "S${entry.seasonNumber.toString().padStart(2, '0')}E${entry.episodeNumber.toString().padStart(2, '0')} • ${entry.streamType}",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(
                                    text = "${entry.relativeFolderPath}/${entry.compliantFilename}",
                                    style = MaterialTheme.typography.bodySmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (!entry.sourceUrl.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { onDownloadOrOpenSource(entry) },
                                        modifier = Modifier.size(40.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = "Download ${entry.compliantFilename}",
                                            tint = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onRemoveItem(entry.id) },
                                    modifier = Modifier.size(40.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Remove from AniFin Queue",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
