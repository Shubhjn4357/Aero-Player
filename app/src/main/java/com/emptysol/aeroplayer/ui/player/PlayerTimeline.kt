package com.emptysol.aeroplayer.ui.player

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import com.emptysol.aeroplayer.ui.components.media.WatchProgress
import com.emptysol.aeroplayer.ui.theme.AeroTheme

/**
 * PlayerTimeline rendering elapsed time, remaining time (-MM:SS), buffered track indicator,
 * and smooth seek scrubbing with no frame stutter.
 */
@Composable
fun PlayerTimeline(
    positionMs: Long,
    durationMs: Long,
    bufferedFraction: Float,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val safeDuration = durationMs.coerceAtLeast(1L)
    val liveFraction = (positionMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
    val displayedFraction = if (isDragging) dragFraction else liveFraction
    val displayedPositionMs = (displayedFraction * safeDuration).toLong()

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("modular_player_timeline"),
        verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xxs)
    ) {
        Box(contentAlignment = Alignment.Center) {
            WatchProgress(
                progress = displayedFraction,
                bufferedProgress = bufferedFraction.coerceIn(displayedFraction, 1f),
                modifier = Modifier.fillMaxWidth()
            )
            Slider(
                value = displayedFraction,
                onValueChange = { next ->
                    isDragging = true
                    dragFraction = next.coerceIn(0f, 1f)
                },
                onValueChangeFinished = {
                    val targetMs = (dragFraction * safeDuration).toLong().coerceIn(0L, safeDuration)
                    isDragging = false
                    onSeekTo(targetMs)
                },
                colors = SliderDefaults.colors(
                    thumbColor = MaterialTheme.colorScheme.primary,
                    activeTrackColor = Color.Transparent,
                    inactiveTrackColor = Color.Transparent
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = PlayerGesturePolicy.formatMediaTime(displayedPositionMs),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = Color.White
            )
            Text(
                text = PlayerGesturePolicy.formatRemainingTime(displayedPositionMs, durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.80f)
            )
        }
    }
}
