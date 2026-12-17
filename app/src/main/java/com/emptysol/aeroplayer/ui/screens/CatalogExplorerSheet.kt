package com.emptysol.aeroplayer.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.domain.model.CatalogFile
import com.emptysol.aeroplayer.domain.model.CatalogItem
import com.emptysol.aeroplayer.domain.model.LicenseStatus
import com.emptysol.aeroplayer.domain.policy.RightsVerificationPolicy
import com.emptysol.aeroplayer.domain.repository.CatalogRepository
import com.emptysol.aeroplayer.ui.viewmodel.CatalogDiscoveryViewModel
import java.util.Locale

/**
 * Phase 12: Authorized Internet Archive API Explorer Bottom Sheet.
 * Demonstrates the replaceable [CatalogRepository] pipeline end-to-end:
 * Search -> Inspect metadata & individual files -> Review license status -> Stream or Download.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AuthorizedCatalogExplorerSheet(
    catalogRepository: CatalogRepository,
    onPlayStream: (title: String, streamUrl: String, subtitleUrl: String?) -> Unit,
    onDownloadFile: (title: String, downloadUrl: String) -> Unit,
    onDismiss: () -> Unit
) {
    val viewModel = remember(catalogRepository) { CatalogDiscoveryViewModel(catalogRepository) }
    val uiState by viewModel.state.collectAsStateWithLifecycle()
    var queryInput by remember { mutableStateOf("mediatype:movies AND blender") }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    LaunchedEffect(Unit) {
        if (uiState.items.isEmpty() && !uiState.loading) {
            viewModel.search(queryInput)
        }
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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Authorized Catalog API Explorer",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Documented Internet Archive Search & Metadata API",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (uiState.selectedItemDetails != null) {
                    TextButton(onClick = { viewModel.clearSelectedDetails() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Results")
                    }
                }
            }

            val detail = uiState.selectedItemDetails
            if (detail != null) {
                CatalogItemDetailView(
                    item = detail,
                    loadingDetails = uiState.loadingDetails,
                    onPlayFile = { file ->
                        val url = file.streamUrl ?: file.downloadUrl
                        if (!url.isNullOrBlank()) {
                            onDismiss()
                            onPlayStream("${detail.title} — ${file.name}", url, detail.files.firstOrNull { it.isSubtitle }?.downloadUrl)
                        }
                    },
                    onDownloadFile = { file ->
                        val url = file.downloadUrl
                        if (!url.isNullOrBlank()) {
                            onDownloadFile(file.name, url)
                        }
                    }
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = queryInput,
                        onValueChange = { queryInput = it },
                        placeholder = { Text("Search Internet Archive movies, anime, audio...") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(onSearch = { viewModel.search(queryInput) }),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("archive_explorer_query_input")
                    )
                    Button(
                        onClick = { viewModel.search(queryInput) },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .height(54.dp)
                            .testTag("archive_explorer_search_btn")
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "Search Catalog")
                    }
                }

                uiState.error?.let { err ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }

                if (uiState.loading && uiState.items.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                } else {
                    Text(
                        text = "${uiState.items.size} of ${uiState.totalFound} catalog items (Room-indexed)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 380.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(uiState.items, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { viewModel.inspectDetails(item) }
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(
                                        text = item.title,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = listOfNotNull(
                                            item.category.name,
                                            item.year?.toString(),
                                            item.creator?.take(32),
                                            "License: ${item.licenseStatus.label}"
                                        ).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                    item.description?.let { desc ->
                                        Text(
                                            text = desc,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        if (uiState.hasMore) {
                            item {
                                OutlinedButton(
                                    onClick = { viewModel.loadNextPage() },
                                    enabled = !uiState.loadingMore,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (uiState.loadingMore) "Loading more…" else "Load Next Page")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CatalogItemDetailView(
    item: CatalogItem,
    loadingDetails: Boolean,
    onPlayFile: (CatalogFile) -> Unit,
    onDownloadFile: (CatalogFile) -> Unit
) {
    val rightsEval = remember(item) { RightsVerificationPolicy.evaluate(item) }
    var userConfirmedRights by remember(item.id) { mutableStateOf(rightsEval.playbackPermitted) }
    val actionsAllowed = rightsEval.status != LicenseStatus.RESTRICTED && (rightsEval.playbackPermitted || userConfirmedRights)

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = item.title,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.ExtraBold
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = when (rightsEval.status) {
                    LicenseStatus.VERIFIED -> MaterialTheme.colorScheme.primaryContainer
                    LicenseStatus.RESTRICTED -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.secondaryContainer
                }
            ) {
                Text(
                    text = "Rights: ${rightsEval.status.label}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
            item.year?.let { y ->
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = y.toString(),
                        style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }
        }

        // Policy explanation & explicit rights confirmation for unverified items
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = rightsEval.reason,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!rightsEval.playbackPermitted && rightsEval.status != LicenseStatus.RESTRICTED) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Checkbox(
                            checked = userConfirmedRights,
                            onCheckedChange = { userConfirmedRights = it },
                            modifier = Modifier.testTag("rights_confirm_checkbox")
                        )
                        Text(
                            text = "I have verified usage rights for this item",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }

        item.detailUrl?.let { url ->
            Text(
                text = "Provider Page: $url",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        item.licenseUrl?.let { lic ->
            Text(
                text = "License URL: $lic",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        if (loadingDetails) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Text("Fetching verified file list from Archive metadata API…", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            val playableOrDownloadable = item.files.filter { it.isPlayableVideo || it.isSubtitle }.ifEmpty { item.files.take(25) }
            Text(
                text = "Files (${playableOrDownloadable.size} shown of ${item.files.size} total)",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 280.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(playableOrDownloadable, key = { it.name }) { file ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = file.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = listOfNotNull(
                                        file.format,
                                        file.sizeBytes?.let { formatCatalogBytes(it) }
                                    ).joinToString(" • ").ifBlank { "Archive file" },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                if (file.isPlayableVideo && !file.streamUrl.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { onPlayFile(file) },
                                        enabled = actionsAllowed
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Play ${file.name}",
                                            tint = if (actionsAllowed) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline
                                        )
                                    }
                                }
                                if (!file.downloadUrl.isNullOrBlank()) {
                                    IconButton(
                                        onClick = { onDownloadFile(file) },
                                        enabled = actionsAllowed
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Download,
                                            contentDescription = "Download ${file.name}"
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
}

private fun formatCatalogBytes(bytes: Long): String {
    if (bytes <= 0L) return ""
    val gb = bytes / (1024.0 * 1024.0 * 1024.0)
    if (gb >= 1.0) return String.format(Locale.US, "%.2f GB", gb)
    val mb = bytes / (1024.0 * 1024.0)
    if (mb >= 1.0) return String.format(Locale.US, "%.1f MB", mb)
    val kb = bytes / 1024.0
    return String.format(Locale.US, "%.0f KB", kb)
}
