package com.emptysol.aeroplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.resolver.*

/**
 * Aero Cloud Debrid BYOK Manager & Cloud Cache Streamer (Real-Debrid, TorBox, AllDebrid, Seanime Debrid).
 * Stores tokens privately in MODE_PRIVATE prefs and resolves direct HTTPS streams for personal cached files.
 */
@Composable
fun AeroCloudDebridCard(
    accounts: List<DebridAccountConfig>,
    cloudTorrents: List<DebridCloudTorrentItem>,
    isBusy: Boolean,
    statusError: String?,
    hasSeanimeServer: Boolean,
    onConnectAccount: (provider: DebridProviderType, token: String, displayName: String) -> Unit,
    onToggleAccountEnabled: (accountId: String, enabled: Boolean) -> Unit,
    onRemoveAccount: (accountId: String) -> Unit,
    onRefreshCloudFiles: () -> Unit,
    onPlayDebridFile: (DebridAccountConfig, DebridCloudFile) -> Unit,
    onOpenMangaReader: () -> Unit
) {
    var selectedProvider by remember { mutableStateOf(DebridProviderType.REAL_DEBRID) }
    var apiToken by remember { mutableStateOf("") }
    var labelInput by remember { mutableStateOf("") }
    var showAddForm by remember { mutableStateOf(accounts.isEmpty()) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_cloud_debrid_card")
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
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Default.CloudSync,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Aero Cloud Debrid & Manga Hub",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = "Connect Real-Debrid, TorBox, AllDebrid tokens or launch Aero Manga Reader",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = { showAddForm = !showAddForm },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Text(if (showAddForm) "Hide" else "+ Token", fontWeight = FontWeight.Bold)
                }
            }

            // Always-accessible Aero Manga Reader Launch Button (Local CBZ + Server Manga)
            FilledTonalButton(
                onClick = onOpenMangaReader,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("aero_launch_manga_reader_btn")
            ) {
                Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Open Aero Manga Reader (Server & Local CBZ)", fontWeight = FontWeight.Bold)
            }

            if (accounts.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    accounts.forEach { acc ->
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${acc.displayName} (${acc.providerType.displayName})",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "User: ${acc.username.ifBlank { "Verified" }} • Key: ${ServerAndAddonConfigStore.maskToken(acc.apiToken)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Switch(
                                        checked = acc.enabled,
                                        onCheckedChange = { onToggleAccountEnabled(acc.id, it) }
                                    )
                                    IconButton(
                                        onClick = { onRemoveAccount(acc.id) },
                                        modifier = Modifier.size(48.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = "Remove Debrid Account",
                                            tint = MaterialTheme.colorScheme.error
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Personal Cloud Cache (${cloudTorrents.size} items)",
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        TextButton(
                            onClick = onRefreshCloudFiles,
                            enabled = !isBusy
                        ) {
                            Text(if (isBusy) "Refreshing..." else "Refresh Cache", fontSize = 12.sp)
                        }
                    }

                    cloudTorrents.take(6).forEach { torrent ->
                        val firstVideo = torrent.files.firstOrNull { it.isPlayableVideo } ?: torrent.files.firstOrNull()
                        val targetAccount = accounts.firstOrNull { it.enabled }
                        if (firstVideo != null && targetAccount != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onPlayDebridFile(targetAccount, firstVideo) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = torrent.filename,
                                            style = MaterialTheme.typography.labelLarge,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${torrent.status} • ${firstVideo.fileName}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Icon(
                                        imageVector = Icons.Default.PlayCircle,
                                        contentDescription = "Stream ${torrent.filename}",
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (showAddForm) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val providers = DebridProviderType.entries.filter {
                        it != DebridProviderType.SEANIME_DEBRID || hasSeanimeServer
                    }
                    items(providers) { p ->
                        FilterChip(
                            selected = selectedProvider == p,
                            onClick = { selectedProvider = p },
                            label = { Text(p.displayName, fontSize = 12.sp) },
                            modifier = Modifier.testTag("debrid_provider_chip_${p.name}")
                        )
                    }
                }

                if (selectedProvider != DebridProviderType.SEANIME_DEBRID) {
                    OutlinedTextField(
                        value = apiToken,
                        onValueChange = { apiToken = it },
                        label = { Text("${selectedProvider.displayName} API Key / Token") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("debrid_api_token_input")
                    )
                }

                OutlinedTextField(
                    value = labelInput,
                    onValueChange = { labelInput = it },
                    label = { Text("Account Label (optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                if (!statusError.isNullOrBlank()) {
                    Text(
                        text = statusError,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    onClick = {
                        onConnectAccount(selectedProvider, apiToken.trim(), labelInput.trim())
                        apiToken = ""
                    },
                    enabled = !isBusy && (selectedProvider == DebridProviderType.SEANIME_DEBRID || apiToken.isNotBlank()),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("connect_debrid_account_btn")
                ) {
                    if (isBusy) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Verifying Token...", fontWeight = FontWeight.Bold)
                    } else {
                        Icon(Icons.Default.VpnKey, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Verify & Connect ${selectedProvider.displayName}", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
