package com.emptysol.aeroplayer.ui.components.seanime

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
import com.emptysol.aeroplayer.resolver.seanime.*

/**
 * Detail Sheet Streaming & Smart Releases Panel:
 * - Works 100% standalone across Nyaa.si, Ext.to, Torznab RSS, Debrid, and local Torrent playback
 * - Shows BOTH Stream and Download buttons on every found release row
 * - Shows direct Jikan filler indicators
 */
@Composable
fun AeroSeanimeAnimeStreamToolsPanel(
    item: DiscoverItem,
    hasAnimeServer: Boolean,
    onlineProviders: List<SeanimeOnlineStreamProvider>,
    onlineEpisodes: List<SeanimeOnlineStreamEpisode>,
    torrentResults: List<SeanimeScoredCandidate>,
    fillerEpisodes: Map<Int, Boolean> = emptyMap(),
    isLoadingTools: Boolean,
    onLoadOnlineProvidersAndEpisodes: (providerId: String, dubbed: Boolean) -> Unit,
    onPlayOnlineEpisode: (providerId: String, episodeNumber: Int, dubbed: Boolean) -> Unit,
    onSearchServerTorrents: (query: String, episodeNumber: Int) -> Unit,
    onStreamTorrentCandidate: (SeanimeTorrentCandidate) -> Unit,
    onDownloadTorrentCandidate: ((SeanimeTorrentCandidate) -> Unit)? = null,
    onSmartPlayBestRelease: ((query: String, episodeNumber: Int) -> Unit)? = null
) {
    var selectedProvider by remember(onlineProviders) {
        mutableStateOf(onlineProviders.firstOrNull()?.id.orEmpty())
    }
    var dubbed by remember(item.id) { mutableStateOf(false) }
    var episodeQuery by remember(item.id) { mutableStateOf("1") }
    var activeTab by remember(item.id, hasAnimeServer) {
        mutableIntStateOf(if (hasAnimeServer && item.isAnime) 0 else 1)
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("aero_seanime_detail_tools_panel")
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Streams & Downloads",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Nyaa.si, Ext.to & feeds • Stream or download offline",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (isLoadingTools) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                }
            }

            if (hasAnimeServer && item.isAnime) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = activeTab == 0,
                        onClick = { activeTab = 0 },
                        label = { Text("Server Streams", fontSize = 12.sp) }
                    )
                    FilterChip(
                        selected = activeTab == 1,
                        onClick = { activeTab = 1 },
                        label = { Text("Releases & Torrents", fontSize = 12.sp) }
                    )
                }
            }

            if (fillerEpisodes.values.any { it }) {
                val fillerList = fillerEpisodes.filterValues { it }.keys.sorted().take(12)
                Text(
                    text = "Filler episodes: ${fillerList.joinToString(", ")}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }

            if (activeTab == 0 && hasAnimeServer && item.isAnime) {
                if (onlineProviders.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(onlineProviders, key = { it.id }) { p ->
                            FilterChip(
                                selected = selectedProvider == p.id,
                                onClick = {
                                    selectedProvider = p.id
                                    onLoadOnlineProvidersAndEpisodes(p.id, dubbed)
                                },
                                label = { Text(p.name, fontSize = 11.sp) }
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilterChip(
                        selected = !dubbed,
                        onClick = {
                            dubbed = false
                            onLoadOnlineProvidersAndEpisodes(selectedProvider, false)
                        },
                        label = { Text("Sub", fontSize = 11.sp) }
                    )
                    FilterChip(
                        selected = dubbed,
                        onClick = {
                            dubbed = true
                            onLoadOnlineProvidersAndEpisodes(selectedProvider, true)
                        },
                        label = { Text("Dub", fontSize = 11.sp) }
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    FilledTonalButton(
                        onClick = { onLoadOnlineProvidersAndEpisodes(selectedProvider, dubbed) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Load Episodes", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }

                if (onlineEpisodes.isNotEmpty()) {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(onlineEpisodes.take(24), key = { "onl_${it.number}" }) { ep ->
                            val isFiller = ep.isFiller || fillerEpisodes[ep.number] == true
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isFiller) MaterialTheme.colorScheme.tertiaryContainer
                                else MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPlayOnlineEpisode(selectedProvider, ep.number, dubbed) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text("Ep ${ep.number}", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    if (isFiller) {
                                        Text("Filler", fontSize = 9.sp, color = MaterialTheme.colorScheme.onTertiaryContainer)
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.isSeries) {
                        OutlinedTextField(
                            value = episodeQuery,
                            onValueChange = { episodeQuery = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Ep #") },
                            singleLine = true,
                            modifier = Modifier.width(84.dp)
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            val epNum = episodeQuery.toIntOrNull() ?: 1
                            val q = if (item.isSeries && epNum > 0) "${item.title} $epNum" else item.title
                            onSearchServerTorrents(q, epNum)
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Find Releases", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    }
                    if (onSmartPlayBestRelease != null) {
                        Button(
                            onClick = {
                                val epNum = episodeQuery.toIntOrNull() ?: 1
                                val q = if (item.isSeries && epNum > 0) "${item.title} $epNum" else item.title
                                onSmartPlayBestRelease(q, epNum)
                            },
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Smart Play", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }

                torrentResults.take(8).forEach { scored ->
                    val c = scored.candidate
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Column(
                                modifier = Modifier
                                    .weight(1f)
                                    .clickable { onStreamTorrentCandidate(c) }
                            ) {
                                Text(
                                    text = c.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        if (c.provider.isNotBlank()) append(c.provider)
                                        if (c.resolution.isNotBlank()) append(" • ${c.resolution}")
                                        if (c.formattedSize.isNotBlank()) append(" • ${c.formattedSize}")
                                        if (c.seeders > 0) append(" • ${c.seeders} seeds")
                                        if (c.isInstantDebridCached) append(" • Debrid")
                                    }.trimStart(' ', '•'),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(
                                onClick = { onStreamTorrentCandidate(c) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(Icons.Default.PlayCircle, contentDescription = "Stream release", tint = MaterialTheme.colorScheme.primary)
                            }
                            if (onDownloadTorrentCandidate != null) {
                                IconButton(
                                    onClick = { onDownloadTorrentCandidate(c) },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Download, contentDescription = "Download release")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
