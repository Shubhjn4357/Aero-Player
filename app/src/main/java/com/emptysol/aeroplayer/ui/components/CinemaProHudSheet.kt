package com.emptysol.aeroplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.ui.AspectRatioFrameLayout
import com.emptysol.aeroplayer.data.database.PreferenceEntity
import com.emptysol.aeroplayer.player.CinemaProHudState
import com.emptysol.aeroplayer.player.CinemaProLogic
import com.emptysol.aeroplayer.player.SubtitleColorPreset
import com.emptysol.aeroplayer.player.VideoColorPreset
import com.emptysol.aeroplayer.ui.viewmodel.EqualizerBand
import com.emptysol.aeroplayer.ui.viewmodel.MainViewModel

/**
 * Zero-latency real-time video color-grading & eye-care overlay composited above the video viewport.
 */
@Composable
fun CinemaProVideoGradeOverlay(
    state: CinemaProHudState,
    modifier: Modifier = Modifier
) {
    if (!state.hasActiveVideoGrade) return
    val visual = remember(state.videoColorPreset, state.brightnessOffset, state.warmthTint) {
        CinemaProLogic.computeVisualGrade(state)
    }
    Box(modifier = modifier) {
        if (visual.tintColor.alpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(visual.tintColor)
            )
        }
        if (visual.dimAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = visual.dimAlpha))
            )
        }
        if (visual.brightenAlpha > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.White.copy(alpha = visual.brightenAlpha))
            )
        }
    }
}

/**
 * Compact Cinema Pro quick pills rendered cleanly inside the player overlay bar:
 * - Active A-B Loop pill (shows range & one-tap clear)
 * - Skip OP (+85s) pill
 * - Cinema Pro HUD trigger button
 */
@Composable
fun CinemaProQuickPills(
    hudState: CinemaProHudState,
    onOpenCinemaProHud: () -> Unit,
    onSkipIntroOp: () -> Unit,
    onClearAbLoop: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (hudState.isAbLoopActive && hudState.loopPointAMs != null && hudState.loopPointBMs != null) {
            Surface(
                onClick = onClearAbLoop,
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.92f),
                modifier = Modifier.testTag("cinema_pro_active_loop_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = "Clear A-B Loop",
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = "${CinemaProLogic.formatTimestamp(hudState.loopPointAMs)}⇄${CinemaProLogic.formatTimestamp(hudState.loopPointBMs)}",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        Surface(
            onClick = onSkipIntroOp,
            shape = RoundedCornerShape(16.dp),
            color = Color.Black.copy(alpha = 0.62f),
            modifier = Modifier.testTag("cinema_pro_skip_op_pill")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.FastForward,
                    contentDescription = "Skip OP",
                    tint = Color.White,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "+${hudState.skipIntroSeconds}s OP",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        }

        Surface(
            onClick = onOpenCinemaProHud,
            shape = RoundedCornerShape(16.dp),
            color = if (hudState.hasActiveVideoGrade || hudState.isAbLoopActive || hudState.loudnessBoostDb > 0.5f) {
                MaterialTheme.colorScheme.primary
            } else {
                Color.Black.copy(alpha = 0.65f)
            },
            modifier = Modifier.testTag("player_cinema_pro_hud_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Tune,
                    contentDescription = "Cinema Pro HUD",
                    tint = if (hudState.hasActiveVideoGrade || hudState.isAbLoopActive || hudState.loudnessBoostDb > 0.5f) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        Color.White
                    },
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "Pro HUD",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (hudState.hasActiveVideoGrade || hudState.isAbLoopActive || hudState.loudnessBoostDb > 0.5f) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        Color.White
                    }
                )
            }
        }
    }
}

/**
 * Unified 3-Tab Cinema Pro Player HUD Console:
 * - Tab 0: Loop & Audio (A-B Loop, Skip OP, 5-Band EQ & Loudness Boost)
 * - Tab 1: Video & Capture (Color Grading Presets, Brightness/Warmth, Aspect Crop & Frame Snapshot)
 * - Tab 2: Sub Studio (Live Delay Sync, Font Size, Color Presets, Background & Position)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CinemaProHudBottomSheet(
    hudState: CinemaProHudState,
    currentPositionMs: Long,
    resizeMode: Int,
    eqEnabled: Boolean,
    eqPreset: String,
    eqBands: List<EqualizerBand>,
    subDelayMs: Long,
    prefs: PreferenceEntity,
    onUpdateHudState: (CinemaProHudState) -> Unit,
    onSkipIntroOp: () -> Unit,
    onToggleEq: (Boolean) -> Unit,
    onApplyEqPreset: (String) -> Unit,
    onUpdateEqBand: (Int, Short) -> Unit,
    onSelectResizeMode: (Int) -> Unit,
    onCaptureSnapshot: () -> Unit,
    onSetSubtitleDelayMs: (Long) -> Unit,
    onUpdateSubtitleStyle: (size: Float?, textHex: String?, outlineHex: String?, bgHex: String?, verticalOffset: Float?) -> Unit,
    onDismiss: () -> Unit
) {
    var activeTab by remember { mutableIntStateOf(0) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 26.dp)
                .testTag("cinema_pro_hud_sheet"),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Cinema Pro HUD",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "Audio EQ • Video Mastering • Live Subtitle Studio",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                TextButton(
                    onClick = {
                        onUpdateHudState(CinemaProHudState())
                        onApplyEqPreset("Flat")
                        onSetSubtitleDelayMs(0L)
                    },
                    modifier = Modifier.testTag("cinema_pro_reset_all_btn")
                ) {
                    Text("Reset All")
                }
            }

            // 3-Tab Studio Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(0, "Loop & Audio", Icons.Default.Equalizer),
                    Triple(1, "Video & Shot", Icons.Default.ColorLens),
                    Triple(2, "Sub Studio", Icons.Default.Subtitles)
                ).forEach { (idx, label, icon) ->
                    val selected = activeTab == idx
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeTab = idx }
                            .testTag("cinema_pro_tab_$idx")
                    ) {
                        Row(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = label,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            when (activeTab) {
                0 -> {
                    // TAB 0: A-B Loop, Skip OP & 5-Band Audio EQ + Loudness Boost
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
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
                                Text("Interactive A-B Loop", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    text = when {
                                        hudState.isAbLoopActive -> "${CinemaProLogic.formatTimestamp(hudState.loopPointAMs ?: 0)} ⇄ ${CinemaProLogic.formatTimestamp(hudState.loopPointBMs ?: 0)}"
                                        hudState.loopPointAMs != null -> "A set at ${CinemaProLogic.formatTimestamp(hudState.loopPointAMs)}"
                                        else -> "Off"
                                    },
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilledTonalButton(
                                    onClick = { onUpdateHudState(CinemaProLogic.markPointA(hudState, currentPositionMs)) },
                                    modifier = Modifier.weight(1f).testTag("cinema_pro_set_a_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Set A", fontWeight = FontWeight.Bold)
                                }
                                FilledTonalButton(
                                    onClick = { onUpdateHudState(CinemaProLogic.markPointB(hudState, currentPositionMs)) },
                                    modifier = Modifier.weight(1f).testTag("cinema_pro_set_b_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Set B", fontWeight = FontWeight.Bold)
                                }
                                OutlinedButton(
                                    onClick = { onUpdateHudState(CinemaProLogic.clearLoop(hudState)) },
                                    enabled = hudState.loopPointAMs != null || hudState.isAbLoopActive,
                                    modifier = Modifier.weight(1f).testTag("cinema_pro_clear_loop_btn"),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Text("Clear")
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text("Skip Intro / Anime OP", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                    Text("One-tap jump duration", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Button(
                                    onClick = onSkipIntroOp,
                                    shape = RoundedCornerShape(50),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                                    modifier = Modifier.testTag("cinema_pro_jump_op_btn")
                                ) {
                                    Icon(Icons.Default.FastForward, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Skip +${hudState.skipIntroSeconds}s", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(30, 60, 85, 90).forEach { sec ->
                                    FilterChip(
                                        selected = hudState.skipIntroSeconds == sec,
                                        onClick = { onUpdateHudState(hudState.copy(skipIntroSeconds = sec)) },
                                        label = { Text("${sec}s", fontSize = 11.sp) }
                                    )
                                }
                            }
                        }
                    }

                    // Audio Mastering: Loudness Boost + 5-Band EQ
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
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
                                    Text("Dialogue & Loudness Boost", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    Text("Hardware LoudnessEnhancer gain", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                Text(
                                    text = "+${"%.1f".format(hudState.loudnessBoostDb)} dB",
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = hudState.loudnessBoostDb,
                                onValueChange = { onUpdateHudState(hudState.copy(loudnessBoostDb = it)) },
                                valueRange = 0f..12f,
                                modifier = Modifier.testTag("cinema_pro_loudness_slider")
                            )

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("5-Band Studio Equalizer", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Switch(
                                    checked = eqEnabled,
                                    onCheckedChange = onToggleEq,
                                    modifier = Modifier.testTag("cinema_pro_eq_switch")
                                )
                            }

                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(MainViewModel.EQUALIZER_PRESETS) { preset ->
                                    FilterChip(
                                        selected = eqPreset == preset,
                                        onClick = {
                                            if (!eqEnabled) onToggleEq(true)
                                            onApplyEqPreset(preset)
                                        },
                                        label = { Text(preset, fontSize = 11.sp) }
                                    )
                                }
                            }

                            eqBands.forEach { band ->
                                val freqLabel = if (band.centerFrequencyHz >= 1000) "${band.centerFrequencyHz / 1000}kHz" else "${band.centerFrequencyHz}Hz"
                                val dbVal = band.currentLevelMilliBel / 100f
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(freqLabel, fontSize = 11.sp, fontWeight = FontWeight.Bold, modifier = Modifier.width(46.dp))
                                    Slider(
                                        value = band.currentLevelMilliBel.toFloat(),
                                        onValueChange = {
                                            if (!eqEnabled) onToggleEq(true)
                                            onUpdateEqBand(band.index.toInt(), it.toInt().toShort())
                                        },
                                        valueRange = band.minLevelMilliBel.toFloat()..band.maxLevelMilliBel.toFloat(),
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = String.format("%+.0fdB", dbVal),
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.width(42.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    // TAB 1: Video Color Grading, Aspect Crop Presets & Frame Snapshot Capture
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Real-Time Video Color Grading", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(VideoColorPreset.entries) { preset ->
                                    FilterChip(
                                        selected = hudState.videoColorPreset == preset,
                                        onClick = { onUpdateHudState(hudState.copy(videoColorPreset = preset)) },
                                        label = { Text(preset.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                        modifier = Modifier.testTag("cinema_pro_color_${preset.name}")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Exposure / Dimmer", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("${(hudState.brightnessOffset * 100).toInt()}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            Slider(
                                value = hudState.brightnessOffset,
                                onValueChange = { onUpdateHudState(hudState.copy(brightnessOffset = it)) },
                                valueRange = -0.35f..0.35f
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Blue-Light Warmth Filter", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("${(hudState.warmthTint * 100).toInt()}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            Slider(
                                value = hudState.warmthTint,
                                onValueChange = { onUpdateHudState(hudState.copy(warmthTint = it)) },
                                valueRange = 0f..0.35f
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Aspect Ratio & Crop Presets", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                val cropModes = listOf(
                                    AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit",
                                    AspectRatioFrameLayout.RESIZE_MODE_FILL to "Stretch",
                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom Crop",
                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH to "16:9",
                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT to "4:3",
                                    100 to "21:9 Cinema"
                                )
                                items(cropModes) { (mode, label) ->
                                    FilterChip(
                                        selected = resizeMode == mode,
                                        onClick = { onSelectResizeMode(mode) },
                                        label = { Text(label, fontSize = 12.sp) }
                                    )
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                            Button(
                                onClick = onCaptureSnapshot,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("cinema_pro_snapshot_btn")
                            ) {
                                Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Capture Frame Snapshot (PNG)", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }

                else -> {
                    // TAB 2: Live Subtitle Styling Studio
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth()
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
                                Text("Subtitle Timing Delay Sync", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                Text(
                                    text = String.format("%+.1fs", subDelayMs / 1000f),
                                    fontWeight = FontWeight.ExtraBold,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(-500L to "-0.5s", -100L to "-0.1s", 0L to "0.0s", 100L to "+0.1s", 500L to "+0.5s").forEach { (delta, lbl) ->
                                    FilledTonalButton(
                                        onClick = {
                                            val next = if (delta == 0L) 0L else (subDelayMs + delta).coerceIn(-10_000L, 10_000L)
                                            onSetSubtitleDelayMs(next)
                                        },
                                        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(lbl, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                            Text("Subtitle Palette Presets", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(SubtitleColorPreset.entries) { preset ->
                                    FilterChip(
                                        selected = prefs.subtitleTextColor.equals(preset.textHex, ignoreCase = true),
                                        onClick = {
                                            onUpdateSubtitleStyle(null, preset.textHex, preset.outlineHex, preset.bgHex, null)
                                        },
                                        label = { Text(preset.label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                                        modifier = Modifier.testTag("cinema_pro_sub_color_${preset.name}")
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Font Scale", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("${prefs.subtitleSize.toInt()}sp", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            Slider(
                                value = prefs.subtitleSize.coerceIn(14f, 36f),
                                onValueChange = { onUpdateSubtitleStyle(it, null, null, null, null) },
                                valueRange = 14f..36f
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text("Vertical Bottom Elevation", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                Text("${prefs.subtitleVerticalOffset.toInt()}dp", fontSize = 12.sp, color = MaterialTheme.colorScheme.primary)
                            }
                            Slider(
                                value = prefs.subtitleVerticalOffset.coerceIn(0f, 140f),
                                onValueChange = { onUpdateSubtitleStyle(null, null, null, null, it) },
                                valueRange = 0f..140f
                            )
                        }
                    }
                }
            }
        }
    }
}
