package com.emptysol.aeroplayer.ui.components.seanime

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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.data.database.seanime.SeanimeAutoDownloadRuleEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimeLocalLibraryItemEntity
import com.emptysol.aeroplayer.data.sources.ExtToDiscoverySource
import com.emptysol.aeroplayer.discover.CustomDiscoverSourcePlugin
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.seanime.*
import kotlinx.coroutines.launch

/**
 * Minimal focused modal sheet opened from the Discover Navigation Drawer
 * for Offline SAF Scanning, Continuity & Playlists, Direct AniList Sync,
 * and Auto-Download Rules / Ext.to mirror settings.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AeroOfflineWorkspaceSheet(
    mode: DiscoverDrawerSheetMode,
    seanimeState: SeanimeDiscoverStateHolder,
    catalogItems: List<DiscoverItem>,
    customPlugins: List<CustomDiscoverSourcePlugin>,
    onDismiss: () -> Unit,
    onPickSafFolder: () -> Unit,
    onPlayLocalFile: (title: String, uriString: String) -> Unit,
    onOpenMangaArchive: (uriString: String) -> Unit,
    onPlayPlaylist: (SeanimePlaylist) -> Unit,
    onSearchTitle: (String) -> Unit,
    onQueueTorrentDownload: (title: String, magnetOrUrl: String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = seanimeState.offlineRepo

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("aero_offline_workspace_sheet")
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 580.dp),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            when (mode) {
                DiscoverDrawerSheetMode.LOCAL_LIBRARY -> {
                    item {
                        SheetTitleBlock(
                            title = "Local Library & Folder Scanner",
                            subtitle = "Matches local videos & CBZ manga using Seanime title rules"
                        )
                    }
                    item {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onPickSafFolder,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(if (seanimeState.isScanningSafFolder) "Scanning..." else "Scan Folder")
                            }
                        }
                    }
                    if (seanimeState.scanSummaries.isNotEmpty()) {
                        val latest = seanimeState.scanSummaries.first()
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow
                            ) {
                                Text(
                                    text = "Last scan: ${latest.totalFiles} files • ${latest.matchedFiles} matched • ${latest.unmatchedFiles} unmatched",
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }
                    items(seanimeState.localLibraryItems.take(40), key = { it.uriString }) { file ->
                        LocalScannedFileRow(
                            item = file,
                            onClick = {
                                if (file.isMangaArchive) onOpenMangaArchive(file.uriString)
                                else onPlayLocalFile(file.matchedTitle ?: file.parsedTitle, file.uriString)
                            }
                        )
                    }
                }

                DiscoverDrawerSheetMode.PLAYLISTS_CONTINUITY -> {
                    item {
                        SheetTitleBlock(
                            title = "Continuity & Playlists",
                            subtitle = "Stored offline in Room database"
                        )
                    }
                    item {
                        AeroSeanimeContinuityStrip(
                            continuityItems = seanimeState.continuityItems,
                            serverLibraryItems = catalogItems,
                            onResumeItem = { cont, matched ->
                                if (matched != null) onSearchTitle(matched.title)
                                else if (cont.filepath.isNotBlank()) onPlayLocalFile(cont.timeUpdated.ifBlank { "Episode ${cont.episodeNumber}" }, cont.filepath)
                            }
                        )
                    }
                    item {
                        var newName by remember { mutableStateOf("") }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = newName,
                                onValueChange = { newName = it },
                                placeholder = { Text("New offline playlist...") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (newName.isNotBlank() && repo != null) {
                                        val clean = newName.trim()
                                        newName = ""
                                        scope.launch { repo.createPlaylist(clean) }
                                    }
                                },
                                enabled = newName.isNotBlank()
                            ) {
                                Text("Add")
                            }
                        }
                    }
                    items(seanimeState.playlists, key = { it.dbId }) { pl ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onPlayPlaylist(pl) }
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(pl.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text("${pl.episodes.size} items", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                IconButton(
                                    onClick = {
                                        val realId = seanimeState.offlinePlaylistIds[pl.dbId]
                                        if (realId != null && repo != null) {
                                            scope.launch { repo.deletePlaylist(realId) }
                                        }
                                    }
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete playlist")
                                }
                            }
                        }
                    }
                }

                DiscoverDrawerSheetMode.ANILIST_SYNC -> {
                    item {
                        SheetTitleBlock(
                            title = "Direct AniList Sync & Stats",
                            subtitle = "Connects directly to graphql.anilist.co — zero server required"
                        )
                    }
                    item {
                        var username by remember { mutableStateOf(seanimeState.aniListUsername) }
                        var token by remember { mutableStateOf(SeanimeDirectAniListAndFillerService.loadToken(context)) }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("AniList Username") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = token,
                                onValueChange = { token = it },
                                label = { Text("OAuth Token (optional)") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Button(
                                onClick = { seanimeState.syncDirectAniList(username, token) },
                                enabled = username.isNotBlank() && !seanimeState.isSyncingAniList,
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Text(if (seanimeState.isSyncingAniList) "Syncing..." else "Sync Profile & Sequels")
                            }
                        }
                    }
                    seanimeState.statusBanner?.let { banner ->
                        item {
                            Text(banner, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    if (seanimeState.missedSequels.isNotEmpty()) {
                        item {
                            AeroMissedSequelsStrip(
                                sequels = seanimeState.missedSequels,
                                onSelectTitle = onSearchTitle
                            )
                        }
                    }
                    seanimeState.aniListStats?.let { stats ->
                        item {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text("Watch Summary", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                    Text(
                                        "${stats.animeCount} anime • ${stats.episodesWatched} episodes • ${stats.minutesWatched / 60}h watched",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    if (stats.topGenres.isNotEmpty()) {
                                        Text(
                                            "Top genres: ${stats.topGenres.take(4).joinToString(" • ") { it.label }}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                DiscoverDrawerSheetMode.AUTO_DOWNLOADER -> {
                    item {
                        SheetTitleBlock(
                            title = "Auto-Downloader & Indexer Mirrors",
                            subtitle = "Ranks Nyaa.si, Ext.to & Torznab releases offline via Auto-Select"
                        )
                    }
                    item {
                        var extMirror by remember { mutableStateOf(ExtToDiscoverySource.loadCustomBaseUrl(context)) }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = extMirror,
                                onValueChange = { extMirror = it },
                                label = { Text("Ext.to Mirror / Torznab URL (optional)") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            FilledTonalButton(onClick = { ExtToDiscoverySource.saveCustomBaseUrl(context, extMirror) }) {
                                Text("Save")
                            }
                        }
                    }
                    item {
                        AeroAutoSelectAndAutomationCard(
                            autoItems = seanimeState.autoItems,
                            autoSelectProfile = seanimeState.autoSelectProfile,
                            onRunAutoDownloader = {
                                scope.launch {
                                    val pool = mutableMapOf<String, List<SeanimeTorrentCandidate>>()
                                    seanimeState.offlineAutoRules.filter { it.enabled }.forEach { r ->
                                        val res = seanimeState.standalonePipeline.searchAndRankStandalone(
                                            query = r.queryTitle,
                                            category = DiscoverCategory.ANIME,
                                            customPlugins = customPlugins
                                        )
                                        pool[r.queryTitle] = res.map { it.toSeanimeCandidate() }
                                    }
                                    val matched = repo?.evaluateEnabledAutoRules(pool).orEmpty()
                                    matched.forEach { m ->
                                        val link = m.scored.candidate.magnetLink.ifBlank { m.scored.candidate.downloadUrl }
                                        if (link.isNotBlank()) onQueueTorrentDownload(m.scored.candidate.name, link)
                                    }
                                    seanimeState.statusBanner = "Auto-Downloader checked ${pool.size} rule(s), queued ${matched.size}"
                                }
                            },
                            onSaveAutoSelectProfile = { seanimeState.autoSelectProfile = it }
                        )
                    }
                    item {
                        var ruleQuery by remember { mutableStateOf("") }
                        var ruleGroup by remember { mutableStateOf("") }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            OutlinedTextField(
                                value = ruleQuery,
                                onValueChange = { ruleQuery = it },
                                label = { Text("Series title") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = ruleGroup,
                                onValueChange = { ruleGroup = it },
                                label = { Text("Group") },
                                singleLine = true,
                                modifier = Modifier.width(108.dp)
                            )
                            FilledTonalButton(
                                onClick = {
                                    if (ruleQuery.isNotBlank() && repo != null) {
                                        val q = ruleQuery.trim()
                                        val g = ruleGroup.trim()
                                        ruleQuery = ""
                                        ruleGroup = ""
                                        scope.launch { repo.saveAutoRule(queryTitle = q, releaseGroup = g) }
                                    }
                                },
                                enabled = ruleQuery.isNotBlank()
                            ) {
                                Text("Add")
                            }
                        }
                    }
                    items(seanimeState.offlineAutoRules, key = { it.id }) { rule ->
                        AutoRuleRow(
                            rule = rule,
                            onToggle = { enabled -> if (repo != null) scope.launch { repo.toggleAutoRule(rule.id, enabled) } },
                            onDelete = { if (repo != null) scope.launch { repo.deleteAutoRule(rule.id) } }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetTitleBlock(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun LocalScannedFileRow(item: SeanimeLocalLibraryItemEntity, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.matchedTitle ?: item.parsedTitle.ifBlank { item.displayName },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = buildString {
                    if (item.isMangaArchive) append("Manga Archive")
                    else {
                        item.seasonNumber?.let { append("S$it") }
                        item.episodeNumber?.let { append("E$it") }
                    }
                    if (item.resolution.isNotBlank()) append(" • ${item.resolution}")
                    if (item.releaseGroup.isNotBlank()) append(" • ${item.releaseGroup}")
                }.trimStart(' ', '•')
                if (meta.isNotBlank()) {
                    Text(meta, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            Icon(Icons.Default.PlayArrow, contentDescription = "Open", tint = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun AutoRuleRow(
    rule: SeanimeAutoDownloadRuleEntity,
    onToggle: (Boolean) -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(rule.queryTitle, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "${rule.resolution} • ${rule.releaseGroup.ifBlank { "Any group" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Switch(checked = rule.enabled, onCheckedChange = onToggle)
            IconButton(onClick = onDelete) {
                Icon(Icons.Default.DeleteOutline, contentDescription = "Delete rule")
            }
        }
    }
}
