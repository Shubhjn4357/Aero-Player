package com.emptysol.aeroplayer.ui.components.seanime

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.resolver.seanime.*

/**
 * Seanime Auto-Select Quality Profile & Automation Queue Panel.
 * Minimal surface layout without Watch Party controls.
 */
@Composable
fun AeroAutoSelectAndAutomationCard(
    autoItems: List<SeanimeAutoDownloaderItem>,
    autoSelectProfile: SeanimeAutoSelectProfile?,
    onRunAutoDownloader: () -> Unit,
    onSaveAutoSelectProfile: (SeanimeAutoSelectProfile) -> Unit
) {
    val baseProfile = autoSelectProfile ?: SeanimeAutoSelectProfile()
    var preferResolution by remember(baseProfile) {
        mutableStateOf(baseProfile.resolutions.firstOrNull() ?: "1080p")
    }
    var preferBatch by remember(baseProfile) { mutableStateOf(baseProfile.preferBatch) }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("aero_seanime_autoselect_card")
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
                Column {
                    Text("Quality & Release Rules", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    Text(
                        "Ranks Nyaa, Ext.to & Torznab results automatically",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FilledTonalButton(
                    onClick = onRunAutoDownloader,
                    shape = RoundedCornerShape(10.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Check Now", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(listOf("2160p", "1080p", "720p", "480p")) { res ->
                    FilterChip(
                        selected = preferResolution == res,
                        onClick = {
                            preferResolution = res
                            val reordered = listOf(res) + listOf("2160p", "1080p", "720p", "480p").filterNot { it == res }
                            onSaveAutoSelectProfile(baseProfile.copy(resolutions = reordered, preferBatch = preferBatch))
                        },
                        label = { Text(if (res == "2160p") "4K" else res, fontSize = 11.sp) }
                    )
                }
                item {
                    FilterChip(
                        selected = preferBatch,
                        onClick = {
                            preferBatch = !preferBatch
                            onSaveAutoSelectProfile(baseProfile.copy(preferBatch = preferBatch))
                        },
                        label = { Text("Prefer Season Packs", fontSize = 11.sp) }
                    )
                }
            }

            if (autoItems.isNotEmpty()) {
                Text(
                    text = "Recent Matches (${autoItems.size})",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                autoItems.take(4).forEach { item ->
                    Text(
                        text = "• Ep ${item.episode}: ${item.torrentName}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
