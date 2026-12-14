package com.emptysol.aeroplayer.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.ui.theme.AeroTheme

data class SelectableTrackOption(
    val id: String,
    val label: String,
    val detail: String = ""
)

/**
 * Reusable modal bottom sheet for selecting audio tracks during playback.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AudioTrackSelector(
    tracks: List<SelectableTrackOption>,
    selectedTrackId: String?,
    onSelectTrack: (SelectableTrackOption) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(AeroTheme.spacing.md)
                .testTag("audio_track_selector_sheet"),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
        ) {
            Text("Audio Track", style = MaterialTheme.typography.titleLarge)
            tracks.forEach { track ->
                val active = track.id == selectedTrackId
                Surface(
                    shape = RoundedCornerShape(AeroTheme.radius.sm),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onSelectTrack(track)
                            onDismiss()
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(AeroTheme.spacing.sm),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(track.label, style = MaterialTheme.typography.titleSmall)
                            if (track.detail.isNotBlank()) {
                                Text(track.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (active) Icon(Icons.Default.Check, contentDescription = "Selected")
                    }
                }
            }
        }
    }
}

/**
 * Reusable modal bottom sheet for adjusting playback speed via presets or smooth slider.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlaybackSpeedSelector(
    currentSpeed: Float,
    onSelectSpeed: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val presets = listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f)
    var sliderSpeed by remember(currentSpeed) { mutableFloatStateOf(currentSpeed.coerceIn(0.25f, 3.0f)) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(AeroTheme.spacing.md)
                .testTag("playback_speed_selector_sheet"),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
        ) {
            Text("Playback Speed (${"%.2fx".format(sliderSpeed)})", style = MaterialTheme.typography.titleLarge)
            Slider(
                value = sliderSpeed,
                onValueChange = { sliderSpeed = ((it * 20).toInt() / 20f).coerceIn(0.25f, 3.0f) },
                onValueChangeFinished = { onSelectSpeed(sliderSpeed) },
                valueRange = 0.25f..3.0f
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
            ) {
                presets.take(4).forEach { speed ->
                    FilterChip(
                        selected = kotlin.math.abs(sliderSpeed - speed) < 0.04f,
                        onClick = {
                            sliderSpeed = speed
                            onSelectSpeed(speed)
                            onDismiss()
                        },
                        label = { Text("${speed}x") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
            ) {
                presets.drop(4).forEach { speed ->
                    FilterChip(
                        selected = kotlin.math.abs(sliderSpeed - speed) < 0.04f,
                        onClick = {
                            sliderSpeed = speed
                            onSelectSpeed(speed)
                            onDismiss()
                        },
                        label = { Text("${speed}x") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    }
}

/**
 * Reusable modal bottom sheet configuring subtitle tracks, synchronization delay (ms),
 * font size, and contrast backdrop readability for bright/dark scenes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SubtitleSettings(
    tracks: List<SelectableTrackOption>,
    selectedTrackId: String?,
    subtitleDelayMs: Long,
    fontSizeSp: Float,
    backgroundBoxEnabled: Boolean,
    onSelectTrack: (SelectableTrackOption?) -> Unit,
    onDelayChange: (Long) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onBackgroundBoxToggle: (Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(AeroTheme.spacing.md)
                .testTag("subtitle_settings_sheet"),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
        ) {
            Text("Subtitles & Sync", style = MaterialTheme.typography.titleLarge)

            Row(horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)) {
                FilterChip(
                    selected = selectedTrackId == null,
                    onClick = { onSelectTrack(null) },
                    label = { Text("Off") }
                )
                tracks.forEach { track ->
                    FilterChip(
                        selected = track.id == selectedTrackId,
                        onClick = { onSelectTrack(track) },
                        label = { Text(track.label) }
                    )
                }
            }

            Text("Sync Offset: ${subtitleDelayMs} ms", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = subtitleDelayMs.toFloat().coerceIn(-5000f, 5000f),
                onValueChange = { onDelayChange((it / 100f).toLong() * 100L) },
                valueRange = -5000f..5000f
            )

            Text("Size: ${fontSizeSp.toInt()} sp", style = MaterialTheme.typography.labelLarge)
            Slider(
                value = fontSizeSp.coerceIn(12f, 36f),
                onValueChange = { onFontSizeChange(it) },
                valueRange = 12f..36f
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("High-Contrast Subtitle Backdrop", style = MaterialTheme.typography.bodyMedium)
                Switch(checked = backgroundBoxEnabled, onCheckedChange = onBackgroundBoxToggle)
            }
        }
    }
}
