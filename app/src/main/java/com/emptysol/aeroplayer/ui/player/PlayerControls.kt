package com.emptysol.aeroplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.ui.theme.AeroTheme

enum class DoubleTapZone {
    LEFT_REWIND,
    CENTER_TOGGLE,
    RIGHT_FORWARD
}

/**
 * Pure gesture and time math shared across PlayerScreen and unit tests,
 * respecting safe bounds and avoiding system edge navigation zones.
 */
object PlayerGesturePolicy {

    /** Classifies horizontal tap position into left rewind, center play/pause, or right forward zone. */
    fun classifyDoubleTapZone(tapX: Float, surfaceWidth: Float): DoubleTapZone {
        if (surfaceWidth <= 0f) return DoubleTapZone.CENTER_TOGGLE
        val ratio = (tapX / surfaceWidth).coerceIn(0f, 1f)
        return when {
            ratio <= 0.30f -> DoubleTapZone.LEFT_REWIND
            ratio >= 0.70f -> DoubleTapZone.RIGHT_FORWARD
            else -> DoubleTapZone.CENTER_TOGGLE
        }
    }

    /** Computes bounded seek position in milliseconds from horizontal drag delta. */
    fun computeHorizontalSeekTarget(
        startPositionMs: Long,
        dragDeltaX: Float,
        surfaceWidth: Float,
        durationMs: Long,
        fullSwipeSpanMs: Long = 90_000L
    ): Long {
        if (surfaceWidth <= 0f || durationMs <= 0L) return startPositionMs.coerceAtLeast(0L)
        val deltaMs = ((dragDeltaX / surfaceWidth) * fullSwipeSpanMs.toFloat()).toLong()
        return (startPositionMs + deltaMs).coerceIn(0L, durationMs)
    }

    /** Computes vertical level (0..1) from upward/downward drag delta, excluding system gesture margins. */
    fun computeVerticalLevel(
        startLevel: Float,
        dragDeltaY: Float,
        surfaceHeight: Float
    ): Float {
        if (surfaceHeight <= 0f) return startLevel.coerceIn(0f, 1f)
        val deltaFraction = -dragDeltaY / (surfaceHeight * 0.75f)
        return (startLevel + deltaFraction).coerceIn(0f, 1f)
    }

    /** Formats milliseconds cleanly into MM:SS or H:MM:SS. */
    fun formatMediaTime(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L)) / 1000L
        val hrs = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hrs > 0L) {
            "%d:%02d:%02d".format(hrs, mins, secs)
        } else {
            "%02d:%02d".format(mins, secs)
        }
    }

    /** Formats remaining time string (e.g. -14:22). */
    fun formatRemainingTime(positionMs: Long, durationMs: Long): String {
        if (durationMs <= 0L) return "--:--"
        val remaining = (durationMs - positionMs).coerceAtLeast(0L)
        return "-${formatMediaTime(remaining)}"
    }
}

/**
 * Reusable PlayerControls overlay containing top title/episode bar, center transport controls,
 * and minimal bottom utility actions (Lock, Speed, Audio, Subtitles, Quality, Rotation, PiP).
 */
@Composable
fun PlayerControls(
    title: String,
    episodeSubtitle: String?,
    isPlaying: Boolean,
    isLocked: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    bufferedFraction: Float,
    playbackSpeed: Float,
    qualityLabel: String?,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekBackward: () -> Unit,
    onSeekForward: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onToggleLock: () -> Unit,
    onOpenSpeedSelector: () -> Unit,
    onOpenAudioSelector: () -> Unit,
    onOpenSubtitleSettings: () -> Unit,
    onOpenQualitySelector: () -> Unit,
    onToggleOrientation: () -> Unit,
    onEnterPip: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.44f))
            .testTag("player_controls_overlay")
    ) {
        if (isLocked) {
            IconButton(
                onClick = onToggleLock,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .padding(AeroTheme.spacing.md)
                    .size(AeroTheme.mediaGeometry.minTouchTarget)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.70f))
                    .testTag("player_unlock_btn")
            ) {
                Icon(Icons.Default.LockOpen, contentDescription = "Unlock player controls", tint = Color.White)
            }
            return@Box
        }

        // Top Bar: Back + Title + Episode Info + PiP/Rotate
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.sm)
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier
                    .size(AeroTheme.mediaGeometry.minTouchTarget)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.52f))
                    .testTag("modular_player_back_btn")
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!episodeSubtitle.isNullOrBlank()) {
                    Text(
                        text = episodeSubtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.78f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onToggleOrientation, modifier = Modifier.size(AeroTheme.mediaGeometry.minTouchTarget)) {
                Icon(Icons.Default.ScreenRotation, contentDescription = "Toggle Screen Orientation", tint = Color.White)
            }
            IconButton(onClick = onEnterPip, modifier = Modifier.size(AeroTheme.mediaGeometry.minTouchTarget)) {
                Icon(Icons.Default.PictureInPictureAlt, contentDescription = "Picture in Picture", tint = Color.White)
            }
        }

        // Central Minimal Transport Controls
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xl)
        ) {
            IconButton(
                onClick = onSeekBackward,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .testTag("player_rewind_btn")
            ) {
                Icon(Icons.Default.Replay10, contentDescription = "Rewind 10 seconds", tint = Color.White, modifier = Modifier.size(30.dp))
            }

            IconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier
                    .size(72.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .testTag("player_play_pause_btn")
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(38.dp)
                )
            }

            IconButton(
                onClick = onSeekForward,
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f))
                    .testTag("player_forward_btn")
            ) {
                Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(30.dp))
            }
        }

        // Bottom Timeline & Secondary Utility Actions
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = AeroTheme.spacing.md, vertical = AeroTheme.spacing.sm),
            verticalArrangement = Arrangement.spacedBy(AeroTheme.spacing.xs)
        ) {
            PlayerTimeline(
                positionMs = currentPositionMs,
                durationMs = durationMs,
                bufferedFraction = bufferedFraction,
                onSeekTo = onSeekTo
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = onToggleLock, modifier = Modifier.testTag("player_lock_btn")) {
                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Lock", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onOpenSpeedSelector, modifier = Modifier.testTag("player_speed_btn")) {
                    Text("${playbackSpeed}x", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                }
                if (!qualityLabel.isNullOrBlank()) {
                    TextButton(onClick = onOpenQualitySelector, modifier = Modifier.testTag("player_quality_btn")) {
                        Text(qualityLabel, color = Color.White, style = MaterialTheme.typography.labelMedium)
                    }
                }
                TextButton(onClick = onOpenAudioSelector, modifier = Modifier.testTag("player_audio_btn")) {
                    Icon(Icons.Default.Audiotrack, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Audio", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
                TextButton(onClick = onOpenSubtitleSettings, modifier = Modifier.testTag("player_subtitles_btn")) {
                    Icon(Icons.Default.Subtitles, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Subtitles", color = Color.White, style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}
