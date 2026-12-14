package com.emptysol.aeroplayer.ui.components.media

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.ui.theme.AeroTheme

/**
 * Filter parameters shared across Search, Discover, and Personal Library.
 */
data class MediaFilterCriteria(
    val genre: String = "All",
    val language: String = "All",
    val quality: String = "All",
    val status: String = "All",
    val sortBy: String = "Relevance"
)

/**
 * Minimal, mobile-ergonomic SearchBar with clear action, optional filter sheet trigger,
 * and keyboard IME Search action handling.
 */
@Composable
fun AeroStreamingSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onOpenFilters: (() -> Unit)? = null,
    activeFilterCount: Int = 0,
    placeholder: String = "Search movies, anime, series, genres...",
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        shape = RoundedCornerShape(AeroTheme.radius.xl),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = AeroTheme.elevation.low
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AeroTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(AeroTheme.iconSize.md)
            )
            TextField(
                value = query,
                onValueChange = onQueryChange,
                placeholder = {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("streaming_search_input")
            )
            if (query.isNotEmpty()) {
                IconButton(
                    onClick = onClear,
                    modifier = Modifier.size(AeroTheme.mediaGeometry.minTouchTarget)
                ) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "Clear search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (onOpenFilters != null) {
                BadgedBox(
                    badge = {
                        if (activeFilterCount > 0) {
                            Badge { Text(activeFilterCount.toString()) }
                        }
                    }
                ) {
                    IconButton(
                        onClick = onOpenFilters,
                        modifier = Modifier
                            .size(AeroTheme.mediaGeometry.minTouchTarget)
                            .testTag("streaming_filter_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Open Filters",
                            tint = if (activeFilterCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable filter & sort modal bottom sheet shared across Library and Search.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaFilterSheet(
    criteria: MediaFilterCriteria,
    availableGenres: List<String>,
    availableLanguages: List<String>,
    availableQualities: List<String>,
    availableStatuses: List<String>,
    sortOptions: List<String>,
    onApply: (MediaFilterCriteria) -> Unit,
    onDismiss: () -> Unit
) {
    var draft by remember(criteria) { mutableStateOf(criteria) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(AeroTheme.spacing.md),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Filter & Sort", style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = { draft = MediaFilterCriteria() }) {
                    Text("Reset")
                }
            }

            FilterChipGroup("Sort By", sortOptions, draft.sortBy) { draft = draft.copy(sortBy = it) }
            FilterChipGroup("Genre", listOf("All") + availableGenres.distinct(), draft.genre) { draft = draft.copy(genre = it) }
            FilterChipGroup("Language", listOf("All") + availableLanguages.distinct(), draft.language) { draft = draft.copy(language = it) }
            FilterChipGroup("Quality", listOf("All") + availableQualities.distinct(), draft.quality) { draft = draft.copy(quality = it) }
            FilterChipGroup("Status", listOf("All") + availableStatuses.distinct(), draft.status) { draft = draft.copy(status = it) }

            Button(
                onClick = {
                    onApply(draft)
                    onDismiss()
                },
                shape = RoundedCornerShape(AeroTheme.radius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(AeroTheme.mediaGeometry.minTouchTarget)
            ) {
                Text("Apply Filters", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun FilterChipGroup(
    title: String,
    options: List<String>,
    selected: String,
    onSelect: (String) -> Unit
) {
    if (options.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xxs)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)) {
            items(options, key = { it }) { option ->
                FilterChip(
                    selected = selected.equals(option, ignoreCase = true),
                    onClick = { onSelect(option) },
                    label = { Text(option, style = MaterialTheme.typography.labelMedium) }
                )
            }
        }
    }
}

/**
 * Calm, honest empty / offline / error state communicating what happened and a recovery CTA.
 */
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(AeroTheme.spacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
    ) {
        Surface(
            shape = RoundedCornerShape(AeroTheme.radius.lg),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier.size(64.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(AeroTheme.iconSize.lg)
                )
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            FilledTonalButton(
                onClick = onActionClick,
                shape = RoundedCornerShape(AeroTheme.radius.pill),
                modifier = Modifier.heightIn(min = AeroTheme.mediaGeometry.minTouchTarget)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

/**
 * Lightweight skeleton loader respecting reduced-motion settings without fake progress values.
 */
@Composable
fun LoadingSkeleton(
    itemCount: Int = 4,
    modifier: Modifier = Modifier
) {
    val alpha = if (AeroTheme.motion.reducedMotion) {
        0.45f
    } else {
        val transition = rememberInfiniteTransition(label = "skeleton_pulse")
        transition.animateFloat(
            initialValue = 0.28f,
            targetValue = 0.62f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 850, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "skeleton_alpha"
        ).value
    }

    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = AeroTheme.spacing.md),
        horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
    ) {
        items(itemCount) {
            Box(
                modifier = Modifier
                    .width(AeroTheme.mediaGeometry.standardPosterWidth)
                    .aspectRatio(AeroTheme.mediaGeometry.posterAspectRatio)
                    .clip(RoundedCornerShape(AeroTheme.radius.md))
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha))
            )
        }
    }
}
