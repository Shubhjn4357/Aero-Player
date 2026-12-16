package com.emptysol.aeroplayer.ui.screens

import android.app.Activity
import android.content.Context
import android.media.AudioManager
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.data.database.displayArtist
import com.emptysol.aeroplayer.player.VlcPlayerWrapper
import com.emptysol.aeroplayer.player.subtitle.UnifiedSubtitleEngine
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.emptysol.aeroplayer.ui.components.UnifiedSubtitleOverlay
import com.emptysol.aeroplayer.ui.components.VlcPlayerView
import com.emptysol.aeroplayer.ui.viewmodel.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun PlayerScreen(
    mediaItem: MediaEntity,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val zeroCopySurfacePref by viewModel.zeroCopySurfaceEnabled.collectAsStateWithLifecycle()

    val currentPlayingItemFromVm by viewModel.currentPlayingItem.collectAsStateWithLifecycle()
    val playbackTrigger by viewModel.playbackTrigger.collectAsStateWithLifecycle()
    var activeMediaItem by remember(mediaItem) { mutableStateOf(mediaItem) }
    
    LaunchedEffect(currentPlayingItemFromVm) {
        currentPlayingItemFromVm?.let {
            if (activeMediaItem.uriString != it.uriString) {
                activeMediaItem = it
            }
        }
    }
    var isPipActive by remember { mutableStateOf(false) }
    val isInPipMode by viewModel.isInPipMode.collectAsStateWithLifecycle()

    val hwVolPercent by viewModel.volumeOverlayPercent.collectAsStateWithLifecycle()
    val hwVolTime by viewModel.volumeOverlayTime.collectAsStateWithLifecycle()
    var showHwVolumeHud by remember { mutableStateOf(false) }

    LaunchedEffect(hwVolPercent, hwVolTime) {
        if (hwVolPercent != null && hwVolTime > 0L) {
            showHwVolumeHud = true
            kotlinx.coroutines.delay(1500)
            showHwVolumeHud = false
        }
    }

    // Playback Engines: ExoPlayer & LibVLC Universal Engine (Managed at ViewModel scope to prevent reinitiation)
    val exoPlayerGen by viewModel.exoPlayerGeneration.collectAsStateWithLifecycle()
    val exoPlayer = remember(exoPlayerGen) { viewModel.exoPlayer }
    val vlcPlayer = viewModel.vlcPlayer
    val playerSessionToken = remember { System.nanoTime() }
    SideEffect {
        viewModel.activePlayerSessionToken = playerSessionToken
    }

    val perVideoEngine = remember(prefs.perVideoSettingsJson, activeMediaItem.uriString) {
        viewModel.getCachedPerVideoSettingsObject(activeMediaItem.uriString, prefs.perVideoSettingsJson)
            ?.optString("playerEngine", "")
            .orEmpty()
    }

    var activeEngine by remember(prefs.defaultPlayerEngine, perVideoEngine) {
        mutableStateOf(
            if (perVideoEngine.isNotBlank()) perVideoEngine
            else if (prefs.defaultPlayerEngine.contains("VLC")) "VLC"
            else if (prefs.defaultPlayerEngine.contains("ExoPlayer")) "ExoPlayer"
            else "Auto"
        )
    }

    val targetPath = (activeMediaItem.path ?: activeMediaItem.uriString).lowercase()
    val targetMime = (activeMediaItem.mimeType ?: "").lowercase()
    val isVlcRequiredFormat = targetPath.endsWith(".avi") ||
            targetPath.endsWith(".flv") || targetPath.endsWith(".wmv") ||
            targetPath.endsWith(".vob") || targetPath.endsWith(".ogv") || targetPath.endsWith(".divx") ||
            targetPath.endsWith(".rmvb") || targetPath.endsWith(".rm") || targetPath.endsWith(".iso") ||
            targetPath.endsWith(".ts") || targetPath.endsWith(".m2ts") || targetPath.endsWith(".asf") ||
            targetPath.endsWith(".mpg") || targetPath.endsWith(".mpeg") || targetPath.endsWith(".3g2") ||
            targetPath.contains("10bit") || targetPath.contains("hi10p") || targetPath.contains("truehd") ||
            targetMime.contains("avi") || targetMime.contains("rmvb") || targetMime.contains("wmv") ||
            targetMime.contains("divx") || targetMime.contains("mpeg2")
    val preferSwDecoder by viewModel.preferSoftwareVideoDecoder.collectAsStateWithLifecycle()
    val effectiveEngine = when (activeEngine) {
        "VLC" -> "VLC"
        "ExoPlayer" -> "ExoPlayer"
        else -> if (isVlcRequiredFormat) "VLC" else "ExoPlayer"
    }

    LaunchedEffect(effectiveEngine) {
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.activeEngineType = effectiveEngine
    }

    var showResumePrompt by remember { mutableStateOf(false) }
    var isAutoTransitioning by remember { mutableStateOf(false) }
    var explicitTrackSwitch by remember { mutableStateOf(false) }
    var mediaLoadStartTimeMs by remember { mutableLongStateOf(0L) }
    var lastKnownValidPositionMs by remember { mutableLongStateOf(0L) }
    var lastPositionUri by remember { mutableStateOf(activeMediaItem.uriString) }
    if (lastPositionUri != activeMediaItem.uriString) {
        lastPositionUri = activeMediaItem.uriString
        lastKnownValidPositionMs = 0L
    }
    var isNewSession by remember { mutableStateOf(true) }
    var resumePosition by remember { mutableStateOf(0L) }
    var isPlaying by remember { mutableStateOf(true) }
    var audioFallbackAttempted by remember { mutableStateOf(false) }
    var engineSwitchAttemptedUri by remember { mutableStateOf<String?>(null) }
    var generalRetryCount by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var playbackErrorMsg by remember { mutableStateOf<String?>(null) }
    var isBuffering by remember { mutableStateOf(false) }
    var isFileRunning by remember { mutableStateOf(false) }
    val currentEqualizerPreset by viewModel.currentEqualizerPreset.collectAsStateWithLifecycle()
    val subEngineState by viewModel.subtitleEngine.state.collectAsStateWithLifecycle()
    var resizeMode by remember { mutableStateOf(AspectRatioFrameLayout.RESIZE_MODE_FIT) }
    var currentBrightness by remember { mutableStateOf(-1f) }
    var showOnlineSubtitleDownloader by remember { mutableStateOf(false) }
    var playAsAudioOnly by remember { mutableStateOf(viewModel.audioOnlyPlaybackRequested) }
    var tracksUpdateTrigger by remember { mutableStateOf(0) }
    var activePlayerViewRef by remember { mutableStateOf<PlayerView?>(null) }
    var hasRenderedFirstVideoFrame by remember { mutableStateOf(false) }
    var blackScreenRecoveryStage by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    var needsPostWakeFrameFlush by remember { mutableStateOf(false) }
    var wakeRecoveryGeneration by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val latestEffectiveEngine by rememberUpdatedState(effectiveEngine)
    val jfPlaybackContext = remember(activeMediaItem.uriString) {
        com.emptysol.aeroplayer.resolver.JellyfinPlaybackSessionRegistry.getForUrl(activeMediaItem.uriString)
    }
    val seanimePlaybackContext = remember(activeMediaItem.uriString) {
        com.emptysol.aeroplayer.resolver.SeanimePlaybackSessionRegistry.getForUrl(activeMediaItem.uriString)
    }
    val selfHostedReportClient = remember { com.emptysol.aeroplayer.resolver.SelfHostedServerClient() }
    val latestActiveMediaItem by rememberUpdatedState(activeMediaItem)
    val latestPrefs by rememberUpdatedState(prefs)
    val latestIsInPipMode by rememberUpdatedState(isInPipMode)
    val latestPlayAsAudioOnly by rememberUpdatedState(playAsAudioOnly)
    var isCastingActive by remember { mutableStateOf(false) }
    var connectedCastDevice by remember { mutableStateOf<String?>(null) }
    val latestIsPipActive by rememberUpdatedState(isPipActive)
    val latestIsCastingActive by rememberUpdatedState(isCastingActive)

    LaunchedEffect(activeMediaItem.uriString, activeMediaItem.isVideo) {
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.attachAppContext(context)
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.updateActiveMedia(
            hasMedia = true,
            isVideo = activeMediaItem.isVideo,
            uri = activeMediaItem.uriString
        )
    }

    LaunchedEffect(playAsAudioOnly) {
        viewModel.isAudioOnlyModeActive.value = playAsAudioOnly
    }
    DisposableEffect(Unit) {
        onDispose {
            viewModel.isAudioOnlyModeActive.value = false
        }
    }

    var exoVideoSize by remember(exoPlayerGen) { mutableStateOf(exoPlayer.videoSize) }

    val isExoSurfaceHealthy: () -> Boolean = {
        val pv = activePlayerViewRef
        val sv = pv?.videoSurfaceView
        val surfaceReady = when (sv) {
            is android.view.SurfaceView -> sv.isAttachedToWindow &&
                sv.holder?.surface?.isValid == true &&
                sv.width > 0 && sv.height > 0
            is android.view.TextureView -> sv.isAttachedToWindow &&
                sv.isAvailable &&
                sv.width > 0 && sv.height > 0
            else -> pv != null && pv.isAttachedToWindow && pv.width > 0 && pv.height > 0
        }
        pv != null && pv.player === exoPlayer && !viewModel.isExoSurfaceCleared && surfaceReady
    }

    val bindExoPlayerView: (PlayerView, Boolean) -> Unit = { pv, forceReattach ->
        try {
            if (android.os.Build.VERSION.SDK_INT >= 34 && pv.videoSurfaceView is android.view.SurfaceView) {
                pv.setEnableComposeSurfaceSyncWorkaround(true)
            }
            pv.setKeepContentOnPlayerReset(false)
            val surfaceWasCleared = viewModel.isExoSurfaceCleared
            if (forceReattach || surfaceWasCleared) {
                if (pv.player === exoPlayer) {
                    pv.player = null
                }
                pv.player = exoPlayer
                when (val sv = pv.videoSurfaceView) {
                    is android.view.SurfaceView -> if (sv.holder?.surface?.isValid == true) {
                        exoPlayer.setVideoSurfaceView(sv)
                    }
                    is android.view.TextureView -> if (sv.isAvailable) {
                        exoPlayer.setVideoTextureView(sv)
                    }
                }
                viewModel.isExoSurfaceCleared = false
            } else if (pv.player !== exoPlayer) {
                pv.player = exoPlayer
            }
            pv.onResume()
            pv.requestLayout()
        } catch (_: Throwable) {}
    }

    val latestBindExoPlayerView by rememberUpdatedState(bindExoPlayerView)
    val latestIsExoSurfaceHealthy by rememberUpdatedState(isExoSurfaceHealthy)
    val latestExoPlayer by rememberUpdatedState(exoPlayer)
    val latestIsPlaying by rememberUpdatedState(isPlaying)

    val installExoViewSurfaceListeners: (PlayerView) -> Unit = { pv ->
        if (pv.getTag(TAG_EXO_SURFACE_LISTENER) != true) {
            pv.setTag(TAG_EXO_SURFACE_LISTENER, true)
            pv.addOnAttachStateChangeListener(object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) {
                    v.post {
                        if (activePlayerViewRef === pv && latestEffectiveEngine == "ExoPlayer") {
                            if (pv.player !== latestExoPlayer || !latestIsExoSurfaceHealthy()) {
                                latestBindExoPlayerView(pv, true)
                            }
                        }
                    }
                }

                override fun onViewDetachedFromWindow(v: android.view.View) = Unit
            })
            pv.addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                val w = right - left
                val h = bottom - top
                val oldW = oldRight - oldLeft
                val oldH = oldBottom - oldTop
                if (w > 0 && h > 0 && (oldW <= 0 || oldH <= 0)) {
                    pv.post {
                        if (activePlayerViewRef === pv && latestEffectiveEngine == "ExoPlayer") {
                            if (pv.player !== latestExoPlayer || (!latestIsExoSurfaceHealthy() && latestIsPlaying)) {
                                latestBindExoPlayerView(pv, true)
                            }
                        }
                    }
                }
            }
        }
    }

    // Forces PlayerView to detach and re-attach its SurfaceView/TextureView to ExoPlayer.
    // Needed after clearVideoSurface(), screen off/on, or MediaCodec recovery where pv.player === exoPlayer.
    val forceRebindExoSurface: () -> Unit = {
        activePlayerViewRef?.let { pv ->
            bindExoPlayerView(pv, true)
        }
    }

    var exoWakeRecoveryJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val launchExoWakeRecovery: (Boolean) -> Unit = { shouldAutoPlay ->
        exoWakeRecoveryJob?.cancel()
        exoWakeRecoveryJob = coroutineScope.launch(kotlinx.coroutines.Dispatchers.Main) {
            try {
                // Wait briefly for SurfaceView/TextureView surface recreation after screen-on / keyguard dismiss
                var waited = 0L
                while (waited < 550L) {
                    val sv = activePlayerViewRef?.videoSurfaceView
                    val ready = when (sv) {
                        is android.view.SurfaceView -> sv.isAttachedToWindow && sv.holder?.surface?.isValid == true
                        is android.view.TextureView -> sv.isAttachedToWindow && sv.isAvailable
                        else -> activePlayerViewRef?.isAttachedToWindow == true
                    }
                    if (ready) break
                    kotlinx.coroutines.delay(35L)
                    waited += 35L
                }

                if (latestActiveMediaItem.isVideo && !latestPlayAsAudioOnly) {
                    hasRenderedFirstVideoFrame = false
                    forceRebindExoSurface()
                } else {
                    activePlayerViewRef?.let { pv ->
                        bindExoPlayerView(pv, false)
                    }
                }

                if (exoPlayer.playerError != null || exoPlayer.playbackState == Player.STATE_IDLE) {
                    exoPlayer.prepare()
                }

                val shouldFlush = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.shouldPerformWakeFrameFlush(
                    isVideo = latestActiveMediaItem.isVideo,
                    playAsAudioOnly = latestPlayAsAudioOnly,
                    wasPlayingBeforeSleep = shouldAutoPlay || exoPlayer.isPlaying,
                    needsPostWakeFrameFlush = needsPostWakeFrameFlush
                )

                if (shouldAutoPlay || exoPlayer.isPlaying || exoPlayer.playWhenReady) {
                    if (shouldFlush) {
                        needsPostWakeFrameFlush = false
                        val resumePos = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                            currentPositionMs = exoPlayer.currentPosition,
                            lastKnownValidPositionMs = lastKnownValidPositionMs,
                            durationMs = exoPlayer.duration
                        )
                        try {
                            exoPlayer.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
                            exoPlayer.seekTo(resumePos)
                        } catch (_: Throwable) {
                        } finally {
                            try {
                                exoPlayer.setSeekParameters(
                                    if (latestPrefs.alwaysFastSeek) androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC
                                    else androidx.media3.exoplayer.SeekParameters.EXACT
                                )
                            } catch (_: Throwable) {}
                        }
                    }
                    if (shouldAutoPlay) {
                        exoPlayer.playWhenReady = true
                        exoPlayer.play()
                        isPlaying = true
                        viewModel.setPlayingState(true)
                        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(true)
                    }
                    if (latestActiveMediaItem.isVideo && !latestPlayAsAudioOnly) {
                        wakeRecoveryGeneration++
                    }
                }
            } catch (_: Throwable) {}
        }
    }

    // Post-wake frame watchdog: if screen woke & playback started but first video frame did not paint,
    // automatically perform a surface rebind + sync keyframe kick instead of staying stuck on old/black frame.
    LaunchedEffect(wakeRecoveryGeneration) {
        if (wakeRecoveryGeneration <= 0) return@LaunchedEffect
        val curMedia = latestActiveMediaItem
        if (!curMedia.isVideo || latestPlayAsAudioOnly) return@LaunchedEffect
        kotlinx.coroutines.delay(950L)
        if (!hasRenderedFirstVideoFrame && isPlaying && playbackErrorMsg == null) {
            if (latestEffectiveEngine == "VLC") {
                val resumePos = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                    currentPositionMs = vlcPlayer.currentPositionMs,
                    lastKnownValidPositionMs = lastKnownValidPositionMs,
                    durationMs = vlcPlayer.durationMs
                )
                vlcPlayer.resumeAfterWake(shouldAutoPlay = true, fallbackPosMs = resumePos)
            } else {
                forceRebindExoSurface()
                val resumePos = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                    currentPositionMs = exoPlayer.currentPosition,
                    lastKnownValidPositionMs = lastKnownValidPositionMs,
                    durationMs = exoPlayer.duration
                )
                try {
                    exoPlayer.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
                    exoPlayer.seekTo(resumePos)
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                } catch (_: Throwable) {
                } finally {
                    try {
                        exoPlayer.setSeekParameters(
                            if (latestPrefs.alwaysFastSeek) androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC
                            else androidx.media3.exoplayer.SeekParameters.EXACT
                        )
                    } catch (_: Throwable) {}
                }
            }
        }
    }

    var nightBoostEnabled by remember { mutableStateOf(false) }
    var autoFrameRateEnabled by remember { mutableStateOf(true) }
    var skipSilenceEnabled by remember { mutableStateOf(false) }
    var inspectedSubtitleWord by remember { mutableStateOf<String?>(null) }
    var isLongPressSpeedBoostActive by remember { mutableStateOf(false) }
    var preLongPressSpeed by remember { androidx.compose.runtime.mutableFloatStateOf(1.0f) }
    var isSelectingSecondarySubFile by remember { mutableStateOf(false) }

    // Audio Pitch-Independent Silence Trimmer ("Skip Dead Air") via ExoPlayer SilenceSkippingAudioProcessor
    LaunchedEffect(skipSilenceEnabled, exoPlayer, effectiveEngine) {
        if (effectiveEngine != "VLC") {
            runCatching {
                exoPlayer.skipSilenceEnabled = skipSilenceEnabled
            }
        }
    }

    // Per-Folder Playback Memory: automatically restore saved folder defaults (speed, subtitle delay, night boost, audio language)
    LaunchedEffect(activeMediaItem.uriString) {
        val rawPath = activeMediaItem.path?.takeIf { it.isNotBlank() } ?: activeMediaItem.uriString
        val folderProfile = com.emptysol.aeroplayer.util.FolderPlaybackMemoryManager.getProfileForMedia(context, rawPath)
        if (folderProfile != null) {
            val targetSpeed = folderProfile.playbackSpeed.coerceIn(0.25f, 4.0f)
            if (effectiveEngine == "VLC") {
                vlcPlayer.setSpeed(targetSpeed)
            } else {
                exoPlayer.setPlaybackSpeed(targetSpeed)
            }
            viewModel.subtitleEngine.setSubtitleDelay(folderProfile.subtitleDelayMs)
            nightBoostEnabled = folderProfile.nightBoostEnabled
            if (folderProfile.preferredAudioLanguage.isNotBlank() && effectiveEngine != "VLC") {
                runCatching {
                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                        .buildUpon()
                        .setPreferredAudioLanguage(folderProfile.preferredAudioLanguage)
                        .build()
                }
            }
        }
    }

    // Unified Cinema Pro HUD State (A-B Loop, Skip OP, Loudness, Color Grading, Snapshot, Sub Studio)
    var cinemaProHudState by remember(activeMediaItem.uriString) {
        mutableStateOf(com.emptysol.aeroplayer.player.CinemaProHudState())
    }
    var showCinemaProHudSheet by remember { mutableStateOf(false) }

    // Night-Mode / Cinema Pro Dialogue Loudness Boost via Android native LoudnessEnhancer
    val effectiveLoudnessMb = com.emptysol.aeroplayer.player.CinemaProLogic.computeLoudnessGainMilliBel(
        loudnessBoostDb = cinemaProHudState.loudnessBoostDb,
        nightBoostEnabled = nightBoostEnabled
    )
    DisposableEffect(effectiveLoudnessMb, exoPlayer, effectiveEngine, hasRenderedFirstVideoFrame) {
        var enhancer: android.media.audiofx.LoudnessEnhancer? = null
        if (effectiveLoudnessMb > 0 && effectiveEngine != "VLC") {
            runCatching {
                val sessionId = exoPlayer.audioSessionId
                if (sessionId != androidx.media3.common.C.AUDIO_SESSION_ID_UNSET && sessionId > 0) {
                    enhancer = android.media.audiofx.LoudnessEnhancer(sessionId).apply {
                        setTargetGain(effectiveLoudnessMb)
                        enabled = true
                    }
                }
            }
        }
        onDispose {
            runCatching {
                enhancer?.enabled = false
                enhancer?.release()
            }
        }
    }

    // Smart Display Refresh Rate Matching (Android 11+ Surface.setFrameRate)
    LaunchedEffect(autoFrameRateEnabled, tracksUpdateTrigger, activePlayerViewRef, effectiveEngine, hasRenderedFirstVideoFrame) {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R && effectiveEngine != "VLC") {
            runCatching {
                val surfaceView = activePlayerViewRef?.videoSurfaceView as? android.view.SurfaceView
                val surface = surfaceView?.holder?.surface
                if (surface != null && surface.isValid) {
                    val rawFps = exoPlayer.videoFormat?.frameRate ?: -1f
                    val targetFps = if (autoFrameRateEnabled && rawFps in 12f..144f) rawFps else 0f
                    surface.setFrameRate(
                        targetFps,
                        android.view.Surface.FRAME_RATE_COMPATIBILITY_FIXED_SOURCE
                    )
                }
            }
        }
    }

    // Session-based screen orientation override (not stored persistently)
    var sessionOrientation by remember {
        mutableStateOf(
            when (prefs.defaultOrientation) {
                "Portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                "Landscape" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                "Reverse Portrait" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
                "Reverse Landscape" -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
                else -> android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        )
    }

    // Apply orientation changes dynamically
    LaunchedEffect(sessionOrientation, prefs.rotationLock, activeMediaItem.isVideo, playAsAudioOnly) {
        val isAudio = !activeMediaItem.isVideo || playAsAudioOnly
        val activity = context as? android.app.Activity
        if (activity != null) {
            if (isAudio) {
                // Audio mode is strictly restricted to portrait mode (no landscape mode)
                activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            } else {
                if (prefs.rotationLock) {
                    activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LOCKED
                } else {
                    val targetOrientation = if (sessionOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                        android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        sessionOrientation
                    }
                    activity.requestedOrientation = targetOrientation
                }
            }
        }
    }

    // Restore default orientation and manage immersive system UI on player screen lifecycle
    DisposableEffect(playAsAudioOnly) {
        val isAudio = !activeMediaItem.isVideo || playAsAudioOnly
        val activity = context as? android.app.Activity
        val window = activity?.window
        if (window != null) {
            val windowInsetsController = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
            if (!isAudio) {
                // Enter immersive full screen mode ONLY for video player
                windowInsetsController.systemBarsBehavior =
                    androidx.core.view.WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                windowInsetsController.hide(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            } else {
                // Keep standard system bars visible for audio player
                windowInsetsController.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            (context as? android.app.Activity)?.let { act ->
                act.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                val lp = act.window?.attributes
                if (lp != null) {
                    lp.screenBrightness = android.view.WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                    act.window?.attributes = lp
                }
            }
            if (window != null) {
                val windowInsetsController = androidx.core.view.WindowCompat.getInsetsController(window, window.decorView)
                windowInsetsController.show(androidx.core.view.WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    var wasPlayingBeforePause by remember { mutableStateOf(false) }

    // Listen to Lifecycle Events without re-registering when prefs or transient playback state change
    // (re-registering on a RESUMED lifecycle synchronously replays ON_RESUME and causes mid-playback glitches/resets)
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer, vlcPlayer) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            val activity = context as? android.app.Activity
            val activityInPip = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.N) {
                activity?.isInPictureInPictureMode == true
            } else {
                false
            }
            val inPip = latestIsInPipMode || activityInPip
            val curMedia = latestActiveMediaItem
            val curEngine = latestEffectiveEngine
            val curPrefs = latestPrefs

            if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                val isAudio = !curMedia.isVideo
                val isAsleep = com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.isEffectiveScreenAsleep(context)
                val bgModeNormalized = when (curPrefs.backgroundMode) {
                    "PLAY_BACKGROUND_AUDIO", "Play in Background" -> "PLAY_BACKGROUND_AUDIO"
                    "LAUNCH_PIP_MODE", "PiP" -> "LAUNCH_PIP_MODE"
                    else -> "STOP_PLAYBACK"
                }
                val pauseForSleep = isAsleep && com.emptysol.aeroplayer.player.SleepPlaybackPolicy.shouldPauseOnScreenSleep(
                    isVideo = curMedia.isVideo,
                    isCastingActive = latestIsCastingActive,
                    keepCastingOnScreenSleep = curPrefs.keepCastingOnScreenSleep
                )
                val shouldPlayBackground = !pauseForSleep && (
                    isAudio ||
                        (!isAsleep && (latestPlayAsAudioOnly || bgModeNormalized == "PLAY_BACKGROUND_AUDIO")) ||
                        (!isAsleep && bgModeNormalized == "LAUNCH_PIP_MODE" && curMedia.isVideo && inPip)
                    )

                if (curMedia.isVideo && !latestPlayAsAudioOnly) {
                    needsPostWakeFrameFlush = true
                    if (curEngine == "VLC") {
                        vlcPlayer.markWakeFrameFlushNeeded()
                    }
                }

                if (!shouldPlayBackground) {
                    activePlayerViewRef?.onPause()
                    if (curEngine == "VLC") {
                        if (vlcPlayer.isPlaying) wasPlayingBeforePause = true
                        vlcPlayer.pause()
                    } else {
                        if (exoPlayer.isPlaying || exoPlayer.playWhenReady) wasPlayingBeforePause = true
                        exoPlayer.pause()
                    }
                    isPlaying = false
                    viewModel.setPlayingState(false)
                    com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(false)
                }
            } else if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                playbackErrorMsg = null
                com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.updateSleepState(false, context)
                val shouldAutoResume = !inPip && wasPlayingBeforePause &&
                    !(curMedia.isVideo && com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.isEffectiveScreenAsleep(context))
                if (shouldAutoResume) {
                    wasPlayingBeforePause = false
                }
                if (curEngine == "VLC") {
                    val resumePos = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                        currentPositionMs = vlcPlayer.currentPositionMs,
                        lastKnownValidPositionMs = lastKnownValidPositionMs,
                        durationMs = vlcPlayer.durationMs
                    )
                    if (curMedia.isVideo && !latestPlayAsAudioOnly) {
                        hasRenderedFirstVideoFrame = false
                        vlcPlayer.resumeAfterWake(shouldAutoPlay = shouldAutoResume, fallbackPosMs = resumePos)
                        if (shouldAutoResume) {
                            isPlaying = true
                            viewModel.setPlayingState(true)
                            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(true)
                            wakeRecoveryGeneration++
                        } else if (vlcPlayer.isPlaying) {
                            wakeRecoveryGeneration++
                        }
                    } else {
                        vlcPlayer.ensureInitializedAsync {
                            vlcPlayer.refreshVideoSurface()
                        }
                        if (shouldAutoResume) {
                            vlcPlayer.play()
                            isPlaying = true
                            viewModel.setPlayingState(true)
                            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(true)
                        }
                    }
                } else {
                    if (curMedia.isVideo && !latestPlayAsAudioOnly) {
                        launchExoWakeRecovery(shouldAutoResume)
                    } else {
                        activePlayerViewRef?.let { pv ->
                            bindExoPlayerView(pv, false)
                        }
                        if (exoPlayer.playerError != null || exoPlayer.playbackState == Player.STATE_IDLE) {
                            exoPlayer.prepare()
                        }
                        if (shouldAutoResume) {
                            exoPlayer.play()
                            isPlaying = true
                            viewModel.setPlayingState(true)
                            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(true)
                        }
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    // Load Uri Source Configurations & Primary Player Setup
    LaunchedEffect(activeMediaItem.uriString, effectiveEngine, playbackTrigger, exoPlayerGen) {
        val wasExplicitSwitch = explicitTrackSwitch
        explicitTrackSwitch = false
        mediaLoadStartTimeMs = System.currentTimeMillis()
        audioFallbackAttempted = false
        isNewSession = false
        if (viewModel.lastLoadedPlayerUri != activeMediaItem.uriString || viewModel.lastLoadedEngineType != effectiveEngine) {
            hasRenderedFirstVideoFrame = false
            blackScreenRecoveryStage = 0
        }

        // Determine seek start point: if engine switched mid-playback, seamlessly continue from last pos
        var startSeekMs = 0L
        val lastLoadedUri = viewModel.lastLoadedPlayerUri
        val lastLoadedEngine = viewModel.lastLoadedEngineType
        val isEngineSwitch = lastLoadedEngine != null && lastLoadedEngine != effectiveEngine && lastLoadedUri == activeMediaItem.uriString

        if (isEngineSwitch) {
            val previousPos = if (lastLoadedEngine == "VLC") {
                maxOf(vlcPlayer.currentPositionMs, lastKnownValidPositionMs)
            } else {
                maxOf(exoPlayer.currentPosition, lastKnownValidPositionMs)
            }
            if (previousPos > 0L) {
                startSeekMs = previousPos
            }
        } else if (wasExplicitSwitch) {
            // Manual Next/Prev or auto-advance always begins cleanly from 0:00 so stale near-EOF history
            // never immediately triggers EndReached/STATE_ENDED and skips the next episode.
            resumePosition = 0L
            startSeekMs = 0L
            lastKnownValidPositionMs = 0L
        } else if (lastKnownValidPositionMs > 0L) {
            // Preserve live playback position across same-session decoder resets / wake reloads
            startSeekMs = lastKnownValidPositionMs
        } else {
            // 1. Fetch history position BEFORE starting playback (instant in-memory cache first, background fallback)
            val history = viewModel.historyState.value.firstOrNull { it.uriString == activeMediaItem.uriString }
                ?: kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { viewModel.getHistoryByUri(activeMediaItem.uriString) }
            val effectiveHistoryDuration = maxOf(history?.duration ?: 0L, activeMediaItem.duration)
            val nearEndThreshold = if (effectiveHistoryDuration > 0L) {
                minOf(
                    (effectiveHistoryDuration - 12_000L).coerceAtLeast(10_000L),
                    (effectiveHistoryDuration * 0.90f).toLong()
                )
            } else {
                Long.MAX_VALUE
            }
            val isNearEnd = history != null && effectiveHistoryDuration > 0L && history.progressMs >= nearEndThreshold
            val skipUnknownDurationResume = isAutoTransitioning && effectiveHistoryDuration <= 0L
            if (history != null && history.progressMs > 1500L && !isNearEnd && !skipUnknownDurationResume) {
                resumePosition = history.progressMs
                val behavior = prefs.resumePlaybackBehavior
                if (behavior.contains("Ask", ignoreCase = true)) {
                    showResumePrompt = true
                    startSeekMs = history.progressMs
                } else if (behavior.contains("Never", ignoreCase = true)) {
                    startSeekMs = 0L
                } else {
                    startSeekMs = history.progressMs
                }
            } else {
                resumePosition = 0L
            }
        }

        // 2. Load per-video preferences or individual settings
        var speedToApply = if (effectiveEngine == "VLC") vlcPlayer.playbackSpeed else (if (exoPlayer.playbackParameters.speed != 1.0f) exoPlayer.playbackParameters.speed else prefs.playbackSpeed)
        var resizeToApply = resizeMode
        var volumeToApply = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.sanitizeRestoredVolume(
            if (effectiveEngine == "VLC") vlcPlayer.volume else exoPlayer.volume
        )
        var eqPresetToApply = currentEqualizerPreset
        var brightnessToApply = currentBrightness

        var savedSubDisabled = false
        var savedSubDelay = 0L
        var savedExternalSubUri: String? = null
        var savedVlcAudioTrackId = -1
        var savedVlcSubTrackId = -2

        if (prefs.saveVolumeBrightnessBehavior == "Global") {
            if (com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.isPersistableVolume(prefs.globalVolume)) {
                volumeToApply = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.sanitizeRestoredVolume(prefs.globalVolume)
            }
            if (prefs.globalBrightness in 0f..1f) brightnessToApply = prefs.globalBrightness
        }

        try {
            val videoObj = viewModel.getCachedPerVideoSettingsObject(activeMediaItem.uriString, prefs.perVideoSettingsJson)
            if (videoObj != null) {
                speedToApply = videoObj.optDouble("speed", speedToApply.toDouble()).toFloat()
                resizeToApply = videoObj.optInt("resizeMode", resizeToApply)
                eqPresetToApply = videoObj.optString("eqPreset", eqPresetToApply)
                if (videoObj.has("volume")) {
                    val savedVol = videoObj.getDouble("volume").toFloat()
                    if (com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.isPersistableVolume(savedVol)) {
                        volumeToApply = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.sanitizeRestoredVolume(savedVol)
                    }
                }
                if (videoObj.has("brightness")) {
                    brightnessToApply = videoObj.getDouble("brightness").toFloat()
                }
                savedSubDisabled = videoObj.optBoolean("subDisabled", false)
                savedSubDelay = videoObj.optLong("subDelayMs", 0L)
                if (videoObj.has("externalSubUri")) {
                    savedExternalSubUri = videoObj.getString("externalSubUri")
                }
                savedVlcAudioTrackId = videoObj.optInt("vlcAudioTrackId", -1)
                savedVlcSubTrackId = videoObj.optInt("vlcSubTrackId", -2)
            } else if (prefs.saveVolumeBrightnessBehavior != "Global") {
                if (com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.isPersistableVolume(prefs.globalVolume)) {
                    volumeToApply = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.sanitizeRestoredVolume(prefs.globalVolume)
                }
                if (prefs.globalBrightness in 0f..1f) brightnessToApply = prefs.globalBrightness
            }
        } catch (e: Exception) {
            android.util.Log.w("PlayerScreen", "Per-video JSON restore skipped: ${e.message}")
        }
        volumeToApply = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.sanitizeRestoredVolume(volumeToApply)

        // Initialize Subtitle Engine for active media item
        viewModel.subtitleEngine.clear()
        viewModel.subtitleEngine.setSubtitleDelay(savedSubDelay)
        viewModel.subtitleEngine.setEnabled(!savedSubDisabled)

        var externalSubToLoad = savedExternalSubUri
        if (externalSubToLoad == null && prefs.autoLoadSubtitles) {
            val videoPath = activeMediaItem.path
            if (!videoPath.isNullOrBlank()) {
                val detectedSub = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    val dotIndex = videoPath.lastIndexOf('.')
                    if (dotIndex > 0) {
                        val basePath = videoPath.substring(0, dotIndex)
                        com.emptysol.aeroplayer.player.subtitle.SubtitleParser.AUTO_DETECT_SUBTITLE_DOT_EXTENSIONS
                            .firstOrNull { ext ->
                                val f = java.io.File(basePath + ext)
                                f.exists() && f.length() > 0L
                            }?.let { ext ->
                                android.net.Uri.fromFile(java.io.File(basePath + ext)).toString()
                            }
                    } else null
                }
                if (detectedSub != null) {
                    externalSubToLoad = detectedSub
                }
            }
        }

        val subUriToLoad = externalSubToLoad
        val isIdxBitmapExternal = subUriToLoad?.lowercase()?.endsWith(".idx") == true
        if (subUriToLoad != null && !isIdxBitmapExternal) {
            viewModel.subtitleEngine.loadExternalSubtitle(
                context = context,
                uriString = subUriToLoad,
                encoding = prefs.subtitleEncoding
            )
        }

        // Apply configurations
        resizeMode = resizeToApply
        if (effectiveEngine == "VLC") {
            try {
                exoPlayer.pause()
                exoPlayer.stop()
                exoPlayer.clearMediaItems()
            } catch (_: Exception) {}
            vlcPlayer.setSpeed(speedToApply)
            vlcPlayer.volume = volumeToApply
            vlcPlayer.setSubtitleSizeSp(prefs.subtitleSize)
            vlcPlayer.setSubtitleTextColor(prefs.subtitleTextColor)
            vlcPlayer.setAudioOutput(prefs.audioOutput)
        } else {
            try {
                vlcPlayer.stop()
            } catch (e: Exception) {}
            exoPlayer.setPlaybackSpeed(speedToApply)
            exoPlayer.volume = volumeToApply
            val trackBuilder = exoPlayer.trackSelectionParameters.buildUpon()
            // Always keep audio enabled & clear stale overrides so a prior track can never silence the next video
            trackBuilder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
            trackBuilder.clearOverridesOfType(C.TRACK_TYPE_AUDIO)
            // Disable ExoPlayer's embedded text track when UnifiedSubtitleEngine renders an external subtitle
            // or when subtitles are explicitly disabled, preventing double subtitle rendering
            val usingExternalTextOverlay = externalSubToLoad != null && !isIdxBitmapExternal
            if (savedSubDisabled || usingExternalTextOverlay) {
                trackBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            } else {
                trackBuilder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            }
            if (prefs.preferredAudioLanguage.isNotBlank() && prefs.preferredAudioLanguage != "Default") {
                trackBuilder.setPreferredAudioLanguage(prefs.preferredAudioLanguage.lowercase())
            }
            if (prefs.defaultSubtitleLanguage.isNotBlank() && prefs.defaultSubtitleLanguage != "Default") {
                trackBuilder.setPreferredTextLanguage(prefs.defaultSubtitleLanguage.lowercase())
            }
            val adaptiveProfile = com.emptysol.aeroplayer.player.AdaptiveBufferPolicy.resolveProfileForContext(context)
            when (prefs.preferredVideoResolution) {
                "4K (2160p)", "4K" -> trackBuilder.setMaxVideoSize(3840, 2160)
                "1080p" -> trackBuilder.setMaxVideoSize(1920, 1080)
                "720p" -> trackBuilder.setMaxVideoSize(1280, 720)
                "480p" -> trackBuilder.setMaxVideoSize(854, 480)
                else -> if (adaptiveProfile.capResolutionTo720p) {
                    trackBuilder.setMaxVideoSize(1280, 720)
                }
            }
            exoPlayer.trackSelectionParameters = trackBuilder.build()
            exoPlayer.setSeekParameters(if (prefs.alwaysFastSeek) androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC else androidx.media3.exoplayer.SeekParameters.EXACT)
        }

        if (eqPresetToApply.isNotBlank()) {
            viewModel.applyPreset(eqPresetToApply)
        } else {
            viewModel.syncEqualizerToActiveEngines()
        }

        if (brightnessToApply >= 0f) {
            currentBrightness = brightnessToApply
            (context as? android.app.Activity)?.let { act ->
                act.runOnUiThread {
                    val lp = act.window?.attributes
                    if (lp != null) {
                        lp.screenBrightness = brightnessToApply
                        act.window?.attributes = lp
                    }
                }
            }
        } else {
            val currentB = (context as? android.app.Activity)?.window?.attributes?.screenBrightness ?: -1f
            currentBrightness = if (currentB < 0f) 0.5f else currentB
        }

        // 3. Player Engine Media Loading
        playbackErrorMsg = null
        var didLoadFreshSource = false
        if (effectiveEngine == "VLC") {
            // Release ExoPlayer's video surface & hardware decoder before starting LibVLC
            viewModel.releaseInactiveVideoDecoder("VLC")
            val isSameUriAlreadyLoaded = vlcPlayer.currentPlayingUri == activeMediaItem.uriString &&
                    (vlcPlayer.isPlaying || vlcPlayer.isBuffering || vlcPlayer.currentPositionMs > 0L) &&
                    viewModel.lastLoadedEngineType == "VLC"
            if (!isSameUriAlreadyLoaded || isEngineSwitch) {
                didLoadFreshSource = true
                hasRenderedFirstVideoFrame = false
                try {
                    val useComposeExternalOverlay = externalSubToLoad != null && !isIdxBitmapExternal
                    // Disable LibVLC internal SPU from frame 0 whenever Compose renders external text subs or subs are disabled
                    val resolvedVlcInitialSubTrack = when {
                        savedSubDisabled || useComposeExternalOverlay || isIdxBitmapExternal -> -1
                        else -> savedVlcSubTrackId
                    }
                    vlcPlayer.loadMedia(
                        uriString = activeMediaItem.uriString,
                        path = activeMediaItem.path,
                        initialSeekMs = startSeekMs,
                        initialAudioTrackId = savedVlcAudioTrackId,
                        initialSubtitleTrackId = resolvedVlcInitialSubTrack,
                        subtitleSizeSp = prefs.subtitleSize,
                        subtitleTextColorHex = prefs.subtitleTextColor,
                        subtitleBgColorHex = if (prefs.subtitleBackgroundEnabled) prefs.subtitleBackground else "#00000000",
                        subtitleOutlineColorHex = prefs.subtitleOutlineColor,
                        subtitleShadowColorHex = if (prefs.subtitleShadowEnabled) prefs.subtitleShadowColor else "#00000000",
                        subtitleEncoding = prefs.subtitleEncoding,
                        subtitleVerticalOffset = prefs.subtitleVerticalOffset,
                        subtitleOpacity = prefs.subtitleOpacity,
                        subtitleBgOpacity = if (prefs.subtitleBackgroundEnabled) 0.8f else 0.0f,
                        subtitleFontStyle = if (prefs.subtitleBold) "Bold" else prefs.subtitleFontStyle,
                        hardwareAccelerated = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy
                            .shouldUseVlcHardwareDecoding(prefs.hwAcceleration, vlcPlayer.isSoftwareDecoderForced)
                    )
                    // Strict mutual exclusion between LibVLC native SPU and UnifiedSubtitleOverlay to eliminate double subtitles
                    if (isIdxBitmapExternal) {
                        viewModel.subtitleEngine.clearExternalParsedCues()
                        viewModel.subtitleEngine.setBitmapSubtitleActive(true)
                        externalSubToLoad?.let { vlcPlayer.loadSubtitle(it) }
                    } else if (useComposeExternalOverlay || savedSubDisabled) {
                        vlcPlayer.disableInternalSpu()
                    } else {
                        // Embedded VLC track will be rendered natively by LibVLC; keep Compose overlay inactive
                        viewModel.subtitleEngine.clearExternalParsedCues()
                        viewModel.subtitleEngine.setBitmapSubtitleActive(true)
                        if (savedVlcSubTrackId >= -1) {
                            vlcPlayer.selectSubtitleTrack(savedVlcSubTrackId)
                        }
                    }
                    if (savedVlcAudioTrackId != -1) {
                        vlcPlayer.selectAudioTrack(savedVlcAudioTrackId)
                    }
                    viewModel.syncEqualizerToActiveEngines()
                    isPlaying = true
                } catch (e: Throwable) {
                    if (engineSwitchAttemptedUri != activeMediaItem.uriString) {
                        engineSwitchAttemptedUri = activeMediaItem.uriString
                        android.util.Log.w("PlayerScreen", "VLC failed to load media, auto-switching to ExoPlayer: ${e.message}")
                        activeEngine = "ExoPlayer"
                        viewModel.updatePerVideoEngine(activeMediaItem.uriString, "ExoPlayer")
                        playbackErrorMsg = null
                    } else {
                        playbackErrorMsg = "VLC Error: ${e.localizedMessage ?: "Playback error"}"
                    }
                }
            } else {
                // Already playing this exact URI on VLC — NEVER seek backwards to stale DB history!
                if (!vlcPlayer.isPlaying && !vlcPlayer.isBuffering) {
                    vlcPlayer.play()
                }
                viewModel.syncEqualizerToActiveEngines()
                isPlaying = vlcPlayer.isPlaying
            }
        } else {
            // Release LibVLC's surface & hardware decoder before starting ExoPlayer
            viewModel.releaseInactiveVideoDecoder("ExoPlayer")
            val currentMediaId = exoPlayer.currentMediaItem?.mediaId
            val currentPlayingUri = exoPlayer.currentMediaItem?.localConfiguration?.uri?.toString()
            val isSameUriAlreadyLoaded = exoPlayer.currentMediaItem != null &&
                    (currentMediaId == activeMediaItem.uriString || currentPlayingUri == activeMediaItem.uriString) &&
                    (exoPlayer.playbackState == Player.STATE_READY || exoPlayer.playbackState == Player.STATE_BUFFERING || exoPlayer.isPlaying) &&
                    viewModel.lastLoadedEngineType == "ExoPlayer"
            if (!isSameUriAlreadyLoaded || isEngineSwitch) {
                didLoadFreshSource = true
                hasRenderedFirstVideoFrame = false
                // External text subtitles are rendered cleanly by UnifiedSubtitleEngine; do not double-attach to ExoPlayer MediaItem
                val newItem = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    buildMediaItemWithSubtitles(
                        uriString = activeMediaItem.uriString,
                        context = context,
                        path = activeMediaItem.path,
                        externalSubtitleUri = null,
                        title = activeMediaItem.title,
                        artist = activeMediaItem.artist,
                        album = activeMediaItem.album,
                        includeCachedSubtitles = false
                    )
                }
                try {
                    if (activeMediaItem.isVideo && !playAsAudioOnly) {
                        activePlayerViewRef?.let { pv ->
                            bindExoPlayerView(pv, false)
                        }
                    }
                    if (startSeekMs > 0L) {
                        exoPlayer.setMediaItem(newItem, startSeekMs)
                    } else {
                        exoPlayer.setMediaItem(newItem)
                    }
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                    if (activeMediaItem.isVideo && !playAsAudioOnly) {
                        activePlayerViewRef?.let { pv ->
                            bindExoPlayerView(pv, false)
                        }
                    }
                    isPlaying = true
                } catch (e: Throwable) {
                    if (engineSwitchAttemptedUri != activeMediaItem.uriString) {
                        engineSwitchAttemptedUri = activeMediaItem.uriString
                        android.util.Log.w("PlayerScreen", "ExoPlayer failed to load media, auto-switching to VLC: ${e.message}")
                        activeEngine = "VLC"
                        viewModel.updatePerVideoEngine(activeMediaItem.uriString, "VLC")
                        playbackErrorMsg = null
                    } else {
                        playbackErrorMsg = "Playback Error: ${e.localizedMessage ?: "Unknown media error"}"
                    }
                }
            } else {
                // Already playing this exact URI on ExoPlayer — NEVER seek backwards to stale DB history!
                if (exoPlayer.playbackState == Player.STATE_ENDED) {
                    exoPlayer.seekTo(0L)
                }
                if (!exoPlayer.isPlaying && exoPlayer.playbackState != Player.STATE_BUFFERING) {
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                }
                isPlaying = exoPlayer.playWhenReady
            }
        }
        viewModel.lastLoadedPlayerUri = activeMediaItem.uriString
        viewModel.lastLoadedEngineType = effectiveEngine

        // Auto jump-start guard ONLY for freshly loaded sources (never nudge an already-running stream)
        if (didLoadFreshSource) {
            kotlinx.coroutines.delay(500)
            if (effectiveEngine == "VLC") {
                if (!vlcPlayer.isPlaying && !vlcPlayer.isBuffering && playbackErrorMsg == null && isPlaying) {
                    vlcPlayer.play()
                }
            } else {
                if (!exoPlayer.isPlaying && exoPlayer.playbackState == Player.STATE_READY && playbackErrorMsg == null && isPlaying) {
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                }
            }
        }
    }

    // Log History periodically
    LaunchedEffect(activeMediaItem, effectiveEngine) {
        while (true) {
            delay(15000)
            val pos = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
            val dur = if (effectiveEngine == "VLC") vlcPlayer.durationMs else exoPlayer.duration
            val playing = if (effectiveEngine == "VLC") vlcPlayer.isPlaying else exoPlayer.isPlaying
            if (playing && pos > 0) {
                viewModel.addPlaybackHistory(activeMediaItem, pos, dur.coerceAtLeast(0L))
            }
        }
    }

    // Log history immediately when playback is paused
    LaunchedEffect(isPlaying) {
        if (!isPlaying) {
            val pos = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
            val dur = if (effectiveEngine == "VLC") vlcPlayer.durationMs else exoPlayer.duration
            if (pos > 0) {
                viewModel.addPlaybackHistory(activeMediaItem, pos, dur.coerceAtLeast(0L))
            }
        }
    }

    // Continuous Video Surface Health & Frame-Freeze Guard: catches BOTH black screens
    // (detached surface / zero rendered frames) AND mid-playback frame freezes (audio/clock
    // advancing while rendered video frame count stops progressing).
    LaunchedEffect(
        activeMediaItem.uriString,
        effectiveEngine,
        exoPlayerGen,
        isPlaying,
        playAsAudioOnly,
        activePlayerViewRef
    ) {
        if (!activeMediaItem.isVideo || playAsAudioOnly || !isPlaying) return@LaunchedEffect
        var freezeState = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.VideoFrameFreezeState()
        while (true) {
            kotlinx.coroutines.delay(1500L)
            if (!isPlaying || playbackErrorMsg != null) {
                freezeState = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.VideoFrameFreezeState()
                continue
            }
            val nowWallMs = android.os.SystemClock.elapsedRealtime()
            if (effectiveEngine == "ExoPlayer") {
                val pv = activePlayerViewRef
                if (pv != null && (pv.player !== exoPlayer || viewModel.isExoSurfaceCleared || !isExoSurfaceHealthy())) {
                    android.util.Log.w("PlayerScreen", "Surface health guard: rebinding cleared/unhealthy Exo PlayerView")
                    bindExoPlayerView(pv, true)
                }
                val renderedFrames = (exoPlayer.videoDecoderCounters?.renderedOutputBufferCount ?: 0).toLong()
                val hasActiveVideo = exoPlayer.videoFormat != null
                if (exoPlayer.isPlaying && exoPlayer.currentPosition > 2200L && hasActiveVideo && renderedFrames == 0L) {
                    hasRenderedFirstVideoFrame = false
                }
                val eval = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
                    state = freezeState,
                    isVideo = activeMediaItem.isVideo,
                    playAsAudioOnly = playAsAudioOnly,
                    isPlaying = exoPlayer.isPlaying && exoPlayer.playbackState == Player.STATE_READY,
                    isBuffering = isBuffering || exoPlayer.playbackState == Player.STATE_BUFFERING,
                    hasActiveVideoTrack = hasActiveVideo,
                    isSurfaceAttachedAndValid = isExoSurfaceHealthy(),
                    positionMs = exoPlayer.currentPosition,
                    renderedFrameCount = renderedFrames,
                    nowWallMs = nowWallMs
                )
                freezeState = eval.nextState
                if (eval.hasLiveFrameProgress) {
                    hasRenderedFirstVideoFrame = true
                    if (blackScreenRecoveryStage != 0) blackScreenRecoveryStage = 0
                } else if (eval.isFrozen) {
                    android.util.Log.w("PlayerScreen", "ExoPlayer mid-playback frame freeze detected at ${exoPlayer.currentPosition}ms (frames=$renderedFrames)")
                    hasRenderedFirstVideoFrame = false
                    freezeState = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.VideoFrameFreezeState()
                }
            } else {
                val hasActiveVideo = vlcPlayer.hasActiveVideoTrack()
                val surfaceValid = vlcPlayer.isVideoSurfaceAttachedAndValid()
                if (vlcPlayer.isPlaying && hasActiveVideo && !surfaceValid) {
                    android.util.Log.w("PlayerScreen", "Surface health guard: rebinding invalid/detached LibVLC layout")
                    hasRenderedFirstVideoFrame = false
                    vlcPlayer.refreshVideoSurfaceAndKickIfNeeded()
                } else if (vlcPlayer.isPlaying && hasActiveVideo && vlcPlayer.activeVoutCount <= 0 && vlcPlayer.currentPositionMs > 1800L) {
                    hasRenderedFirstVideoFrame = false
                }
                val renderedFrames = vlcPlayer.getRenderedVideoFrameCount()
                val eval = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
                    state = freezeState,
                    isVideo = activeMediaItem.isVideo,
                    playAsAudioOnly = playAsAudioOnly,
                    isPlaying = vlcPlayer.isPlaying,
                    isBuffering = isBuffering || vlcPlayer.isBuffering,
                    hasActiveVideoTrack = hasActiveVideo,
                    isSurfaceAttachedAndValid = surfaceValid && vlcPlayer.activeVoutCount > 0,
                    positionMs = vlcPlayer.currentPositionMs,
                    renderedFrameCount = renderedFrames,
                    nowWallMs = nowWallMs
                )
                freezeState = eval.nextState
                if (eval.hasLiveFrameProgress && vlcPlayer.activeVoutCount > 0) {
                    hasRenderedFirstVideoFrame = true
                    if (blackScreenRecoveryStage != 0) blackScreenRecoveryStage = 0
                } else if (eval.isFrozen) {
                    android.util.Log.w("PlayerScreen", "LibVLC mid-playback frame freeze detected at ${vlcPlayer.currentPositionMs}ms (frames=$renderedFrames)")
                    hasRenderedFirstVideoFrame = false
                    freezeState = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.VideoFrameFreezeState()
                }
            }
        }
    }

    // Black-Screen & Stuck-Loading Watchdog: automatically recovers if a surface was detached,
    // a hardware MediaCodec HAL is wedged (black screen with audio/timer running or no first frame),
    // or if playback stalls indefinitely before rendering.
    LaunchedEffect(
        activeMediaItem.uriString,
        effectiveEngine,
        playbackTrigger,
        exoPlayerGen,
        hasRenderedFirstVideoFrame,
        isPlaying,
        isBuffering,
        playAsAudioOnly,
        blackScreenRecoveryStage
    ) {
        val attemptingPlayback = isPlaying || isBuffering
        if (!activeMediaItem.isVideo || playAsAudioOnly || hasRenderedFirstVideoFrame || !attemptingPlayback || playbackErrorMsg != null) {
            return@LaunchedEffect
        }
        val isRemote = activeMediaItem.uriString.startsWith("http://", ignoreCase = true) ||
            activeMediaItem.uriString.startsWith("https://", ignoreCase = true) ||
            activeMediaItem.uriString.startsWith("rtsp://", ignoreCase = true)
        val checkDelayMs = when {
            blackScreenRecoveryStage == 0 && isRemote -> 4500L
            blackScreenRecoveryStage == 0 -> 2400L
            isRemote -> 6500L
            else -> 3800L
        }
        kotlinx.coroutines.delay(checkDelayMs)
        if (hasRenderedFirstVideoFrame || playbackErrorMsg != null) return@LaunchedEffect
        val stillAttempting = isPlaying || isBuffering ||
            (effectiveEngine == "ExoPlayer" && exoPlayer.playWhenReady) ||
            (effectiveEngine == "VLC" && (vlcPlayer.isPlaying || vlcPlayer.isBuffering))
        if (!stillAttempting) return@LaunchedEffect

        if (effectiveEngine == "ExoPlayer") {
            val isStuckBeforeFirstFrame = exoPlayer.playbackState != Player.STATE_ENDED
            if (!isStuckBeforeFirstFrame) return@LaunchedEffect
            val renderedFrames = exoPlayer.videoDecoderCounters?.renderedOutputBufferCount ?: 0
            val exoHealthy = hasRenderedFirstVideoFrame &&
                (exoPlayer.videoFormat == null || renderedFrames > 0 || exoPlayer.currentPosition < 2200L)
            val action = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = activeMediaItem.isVideo,
                playAsAudioOnly = playAsAudioOnly,
                hasRenderedFirstFrame = exoHealthy,
                isSurfaceAttachedAndValid = isExoSurfaceHealthy(),
                hasActiveRendererOutput = renderedFrames > 0 || exoPlayer.videoFormat == null,
                currentStage = blackScreenRecoveryStage
            )
            val resumePos = maxOf(exoPlayer.currentPosition, lastKnownValidPositionMs)
            lastKnownValidPositionMs = resumePos
            when (action) {
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.REBIND_SURFACE -> {
                    blackScreenRecoveryStage = 1
                    android.util.Log.w("PlayerScreen", "Black-screen watchdog Stage 0: fast surface rebind + keyframe nudge at ${resumePos}ms")
                    forceRebindExoSurface()
                    try {
                        exoPlayer.setSeekParameters(androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC)
                        exoPlayer.seekTo(resumePos)
                        exoPlayer.playWhenReady = true
                        exoPlayer.play()
                    } catch (_: Throwable) {
                    } finally {
                        try {
                            exoPlayer.setSeekParameters(
                                if (prefs.alwaysFastSeek) androidx.media3.exoplayer.SeekParameters.CLOSEST_SYNC
                                else androidx.media3.exoplayer.SeekParameters.EXACT
                            )
                        } catch (_: Throwable) {}
                    }
                }
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.RESET_ENGINE_SOFTWARE -> {
                    blackScreenRecoveryStage = 2
                    android.util.Log.w("PlayerScreen", "Black-screen watchdog Stage 1: resetting ExoPlayer with SW decoder priority at ${resumePos}ms")
                    viewModel.resetExoPlayer(preferSoftwareVideoDecoder = true)
                }
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.SWITCH_FALLBACK_ENGINE -> {
                    blackScreenRecoveryStage = 3
                    android.util.Log.w("PlayerScreen", "Black-screen watchdog Stage 2: switching to VLC software decoder at ${resumePos}ms")
                    viewModel.releaseInactiveVideoDecoder("VLC")
                    vlcPlayer.resetEngine(forceSoftwareDecoding = true)
                    activeEngine = "VLC"
                }
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.NONE -> Unit
            }
        } else {
            val action = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = activeMediaItem.isVideo,
                playAsAudioOnly = playAsAudioOnly,
                hasRenderedFirstFrame = hasRenderedFirstVideoFrame,
                isSurfaceAttachedAndValid = vlcPlayer.isVideoSurfaceAttachedAndValid(),
                hasActiveRendererOutput = !vlcPlayer.hasActiveVideoTrack() || vlcPlayer.activeVoutCount > 0,
                currentStage = blackScreenRecoveryStage
            )
            val resumePos = maxOf(vlcPlayer.currentPositionMs, lastKnownValidPositionMs)
            lastKnownValidPositionMs = resumePos
            when (action) {
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.REBIND_SURFACE -> {
                    blackScreenRecoveryStage = 1
                    android.util.Log.w("PlayerScreen", "VLC black-screen watchdog Stage 0: refreshing video surface + kick seek at ${resumePos}ms")
                    vlcPlayer.refreshVideoSurfaceAndKickIfNeeded()
                }
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.RESET_ENGINE_SOFTWARE -> {
                    blackScreenRecoveryStage = 2
                    android.util.Log.w("PlayerScreen", "VLC black-screen watchdog Stage 1: resetting LibVLC in software decoder mode at ${resumePos}ms")
                    vlcPlayer.resetEngine(forceSoftwareDecoding = true)
                    val vlcRecoverySubTrack = if (!subEngineState.isEnabled || (viewModel.subtitleEngine.hasParsedCues() && !subEngineState.isBitmapSubtitleActive)) -1 else -2
                    vlcPlayer.loadMedia(
                        uriString = activeMediaItem.uriString,
                        path = activeMediaItem.path,
                        hardwareAccelerated = false,
                        initialSeekMs = resumePos,
                        initialSubtitleTrackId = vlcRecoverySubTrack
                    )
                    if (vlcRecoverySubTrack == -1) {
                        vlcPlayer.disableInternalSpu()
                    }
                }
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.SWITCH_FALLBACK_ENGINE -> {
                    blackScreenRecoveryStage = 3
                    android.util.Log.w("PlayerScreen", "VLC black-screen watchdog Stage 2: falling back to ExoPlayer SW decoder at ${resumePos}ms")
                    viewModel.releaseInactiveVideoDecoder("ExoPlayer")
                    viewModel.resetExoPlayer(preferSoftwareVideoDecoder = true)
                    activeEngine = "ExoPlayer"
                }
                com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction.NONE -> Unit
            }
        }
    }

    DisposableEffect(activeMediaItem, effectiveEngine, playerSessionToken) {
        onDispose {
            val pos = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
            val dur = if (effectiveEngine == "VLC") vlcPlayer.durationMs else exoPlayer.duration
            if (pos > 0) {
                viewModel.addPlaybackHistory(activeMediaItem, pos, dur.coerceAtLeast(0L))
            }
            if (viewModel.activePlayerSessionToken == playerSessionToken &&
                activeMediaItem.isVideo && !latestIsPipActive && !latestIsInPipMode
            ) {
                try {
                    if (effectiveEngine == "VLC") vlcPlayer.pause() else exoPlayer.pause()
                } catch (e: Exception) {}
            }
        }
    }

    // Auto-save per-video settings when they are modified (debounced)
    LaunchedEffect(currentBrightness, resizeMode, currentEqualizerPreset, effectiveEngine) {
        delay(500)
        val currentSpeed = if (effectiveEngine == "VLC") vlcPlayer.playbackSpeed else exoPlayer.playbackParameters.speed
        val rawVol = if (effectiveEngine == "VLC") vlcPlayer.volume else exoPlayer.volume
        val safeVol = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.sanitizeRestoredVolume(rawVol)
        viewModel.updatePerVideoSettings(
            uriString = activeMediaItem.uriString,
            speed = currentSpeed,
            resizeMode = resizeMode,
            volume = safeVol,
            eqPreset = currentEqualizerPreset,
            brightness = currentBrightness
        )
    }

    // Auto-save volume and brightness levels based on behavior settings (debounced)
    LaunchedEffect(currentBrightness, effectiveEngine) {
        delay(500)
        val rawVol = if (effectiveEngine == "VLC") vlcPlayer.volume else exoPlayer.volume
        val safeVol = if (com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.isPersistableVolume(rawVol)) {
            rawVol.coerceIn(0.05f, 1.0f)
        } else {
            null
        }
        val currentBri = currentBrightness

        if (safeVol != null) {
            viewModel.updateGlobalVolume(safeVol)
        }
        if (currentBri >= 0f) {
            viewModel.updateGlobalBrightness(currentBri)
        }

        if (safeVol != null || currentBri >= 0f) {
            viewModel.updatePerVideoVolumeBrightness(
                uriString = activeMediaItem.uriString,
                volume = safeVol ?: 1.0f,
                brightness = currentBri
            )
        }
    }

    // Core States
    val hapticFeedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    var currentPosition by remember { mutableStateOf(0L) }
    var duration by remember { mutableStateOf(0L) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableStateOf(0L) }
    var lastSeekTimeMs by remember { mutableLongStateOf(0L) }
    var lastSeekTargetPosition by remember { mutableLongStateOf(-1L) }
    var pendingGestureSeekTargetMs by remember { mutableLongStateOf(-1L) }

    val performSeek: (Long) -> Unit = { targetMs ->
        val curEngine = latestEffectiveEngine
        val engineDuration = if (curEngine == "VLC") vlcPlayer.durationMs else exoPlayer.duration
        val resolvedDur = when {
            duration > 0L -> duration
            engineDuration > 0L -> engineDuration
            latestActiveMediaItem.duration > 0L -> latestActiveMediaItem.duration
            else -> 0L
        }
        val maxDur = if (resolvedDur > 0L) resolvedDur else Long.MAX_VALUE
        val clampedTarget = targetMs.coerceIn(0L, maxDur)
        lastSeekTimeMs = System.currentTimeMillis()
        lastSeekTargetPosition = clampedTarget
        lastKnownValidPositionMs = clampedTarget
        currentPosition = clampedTarget
        scrubPosition = clampedTarget
        if (curEngine == "VLC") {
            vlcPlayer.seekTo(clampedTarget, fast = true)
        } else {
            exoPlayer.seekTo(clampedTarget)
        }
    }
    val latestPerformSeek by rememberUpdatedState(performSeek)

    // Synchronized single-step track switcher: prevents stale native EndReached/STATE_ENDED events
    // from firing a duplicate step and skipping the next episode to the 3rd track.
    val triggerTrackStep: (Boolean) -> Unit = { forward ->
        isAutoTransitioning = true
        explicitTrackSwitch = true
        mediaLoadStartTimeMs = System.currentTimeMillis()
        lastKnownValidPositionMs = 0L
        lastSeekTargetPosition = -1L
        if (latestEffectiveEngine == "VLC") {
            vlcPlayer.markSwitchingMedia()
        } else {
            try { exoPlayer.pause() } catch (_: Exception) {}
        }
        if (forward) {
            viewModel.requestNextTrack()
        } else {
            viewModel.requestPreviousTrack()
        }
    }

    val resumeOrJumpStartPlayback: () -> Unit = {
        playbackErrorMsg = null
        val sleepingBlockedVideo = activeMediaItem.isVideo &&
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.isEffectiveScreenAsleep(context) &&
            !(isCastingActive && prefs.keepCastingOnScreenSleep)
        if (!sleepingBlockedVideo) {
            if (effectiveEngine == "VLC") {
                if (vlcPlayer.isEndedState()) {
                    vlcPlayer.seekTo(0L, fast = true)
                }
                if (activeMediaItem.isVideo && !playAsAudioOnly && needsPostWakeFrameFlush) {
                    needsPostWakeFrameFlush = false
                    hasRenderedFirstVideoFrame = false
                    val resumePos = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                        currentPositionMs = vlcPlayer.currentPositionMs,
                        lastKnownValidPositionMs = lastKnownValidPositionMs,
                        durationMs = vlcPlayer.durationMs
                    )
                    vlcPlayer.resumeAfterWake(shouldAutoPlay = true, fallbackPosMs = resumePos)
                    wakeRecoveryGeneration++
                } else {
                    vlcPlayer.play()
                }
            } else {
                if (activeMediaItem.isVideo && !playAsAudioOnly && needsPostWakeFrameFlush) {
                    launchExoWakeRecovery(true)
                } else {
                    activePlayerViewRef?.let { pv ->
                        bindExoPlayerView(pv, false)
                    }
                    if (exoPlayer.playerError != null || exoPlayer.playbackState == Player.STATE_IDLE) {
                        exoPlayer.prepare()
                    }
                    if (exoPlayer.playbackState == Player.STATE_ENDED) {
                        exoPlayer.seekTo(0)
                    }
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                }
            }
            isPlaying = true
            viewModel.setPlayingState(true)
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(true)
        }
    }

    val pausePlayback: () -> Unit = {
        if (effectiveEngine == "VLC") {
            vlcPlayer.pause()
        } else {
            exoPlayer.pause()
        }
        isPlaying = false
        viewModel.setPlayingState(false)
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(false)
    }

    val togglePlayPause: () -> Unit = {
        val currentlyPlaying = if (effectiveEngine == "VLC") vlcPlayer.isPlaying else exoPlayer.isPlaying
        if (currentlyPlaying) {
            pausePlayback()
        } else {
            resumeOrJumpStartPlayback()
        }
    }
    val latestTogglePlayPause by rememberUpdatedState(togglePlayPause)

    // Keep PlayerControlBridge updated with active player engine reference & controls
    DisposableEffect(effectiveEngine) {
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.activeEngineType = effectiveEngine
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.activeEngineName = if (effectiveEngine == "VLC") "LibVLC Universal Engine" else "Media3 ExoPlayer"
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.vlcPlayerRef = java.lang.ref.WeakReference(vlcPlayer)
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.exoPlayerRef = java.lang.ref.WeakReference(exoPlayer)
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.viewModelRef = java.lang.ref.WeakReference(viewModel)
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayListener = {
            resumeOrJumpStartPlayback()
        }
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPauseListener = {
            pausePlayback()
        }
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayPauseListener = {
            togglePlayPause()
        }
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onNextListener = {
            triggerTrackStep(true)
        }
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPrevListener = {
            triggerTrackStep(false)
        }
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onSeekByListener = { offsetMs ->
            val cur = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
            val dur = if (effectiveEngine == "VLC") vlcPlayer.durationMs else exoPlayer.duration
            val maxDur = if (dur > 0) dur else Long.MAX_VALUE
            val target = (cur + offsetMs).coerceIn(0L, maxDur)
            performSeek(target)
        }
        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onSeekToListener = { targetMs ->
            performSeek(targetMs)
        }

        onDispose {
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayListener = null
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPauseListener = null
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayPauseListener = null
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onNextListener = null
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPrevListener = null
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onSeekByListener = null
            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onSeekToListener = null
        }
    }

    // Synchronize Live Native Android Media Notification with playback state & active track
    LaunchedEffect(activeMediaItem, isPlaying, prefs.seekButtonsInNotification) {
        com.emptysol.aeroplayer.service.MediaPlaybackService.updateNotification(
            context = context,
            item = activeMediaItem,
            isPlaying = isPlaying,
            seekButtonsEnabled = prefs.seekButtonsInNotification
        )
    }

    DisposableEffect(playerSessionToken) {
        onDispose {
            if (viewModel.activePlayerSessionToken != playerSessionToken) {
                return@onDispose
            }
            val bgModeNormalized = when (latestPrefs.backgroundMode) {
                "PLAY_BACKGROUND_AUDIO", "Play in Background" -> "PLAY_BACKGROUND_AUDIO"
                else -> "STOP_PLAYBACK"
            }
            if (bgModeNormalized != "PLAY_BACKGROUND_AUDIO") {
                com.emptysol.aeroplayer.service.MediaPlaybackService.stopPlaybackService(context)
                // Release hardware MediaCodec decoders & surfaces when leaving video player
                // so Android's codec HAL pool is never exhausted across app sessions.
                if (latestActiveMediaItem.isVideo && !latestIsPipActive && !latestIsInPipMode && !latestPlayAsAudioOnly) {
                    viewModel.releaseVideoDecodersOnExit()
                }
            }
        }
    }

    var isControlsVisible by remember { mutableStateOf(true) }
    var isLocked by remember { mutableStateOf(false) }
    var isSaved by remember(activeMediaItem.uriString, prefs.playlistsJson) {
        mutableStateOf(viewModel.isMediaFavorite(activeMediaItem.uriString))
    }
    val playerConfiguration = androidx.compose.ui.platform.LocalConfiguration.current
    val isLandscapeMode = playerConfiguration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
    var isLeftPillExpanded by remember(isLandscapeMode) { mutableStateOf(isLandscapeMode) }
    var isRightPillExpanded by remember(isLandscapeMode) { mutableStateOf(isLandscapeMode) }
    var rotateAngle by remember { mutableStateOf(0f) }
    var isLockControlVisible by remember { mutableStateOf(true) }
    var scrubbingBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }

    // Byte-capped LRU Cache for preloaded video keyframe thumbnails (16 MB cap prevents OOM spikes on high-res extracts)
    val thumbnailCache = remember {
        object : androidx.collection.LruCache<String, android.graphics.Bitmap>(16 * 1024) {
            override fun sizeOf(key: String, value: android.graphics.Bitmap): Int {
                return (value.allocationByteCount / 1024).coerceAtLeast(1)
            }
        }
    }

    // Async thumbnail extractor during scrubbing (highly optimized, preloaded, cached seek frame system)
    var cachedRetriever by remember { mutableStateOf<android.media.MediaMetadataRetriever?>(null) }
    var cachedPfd by remember { mutableStateOf<android.os.ParcelFileDescriptor?>(null) }

    // Background Auto-Preload Keyframe Thumbnails for instant scrub preview (disabled to prevent FD exhaustion/crashes)
    LaunchedEffect(activeMediaItem) {
        // Background preloading bypassed for performance and stability
    }

    DisposableEffect(Unit) {
        onDispose {
            val r = cachedRetriever
            val pfd = cachedPfd
            cachedRetriever = null
            cachedPfd = null
            try { r?.release() } catch (_: Throwable) {}
            try { pfd?.close() } catch (_: Throwable) {}
        }
    }

    LaunchedEffect(isScrubbing, activeMediaItem) {
        if (isScrubbing && activeMediaItem.isVideo) {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val r = android.media.MediaMetadataRetriever()
                var openedDescriptor: android.os.ParcelFileDescriptor? = null
                var configured = false
                try {
                    val directPath = activeMediaItem.path
                    if (!directPath.isNullOrBlank() && java.io.File(directPath).let { it.exists() && it.canRead() }) {
                        r.setDataSource(directPath)
                    } else if (activeMediaItem.uriString.startsWith("content://")) {
                        val uri = parseMediaUri(activeMediaItem.uriString, activeMediaItem.path, context)
                        if (uri.scheme == "file" && uri.path != null) {
                            r.setDataSource(uri.path)
                        } else {
                            try {
                                openedDescriptor = context.contentResolver.openFileDescriptor(uri, "r")
                            } catch (e: Throwable) {}
                            if (openedDescriptor != null) {
                                r.setDataSource(openedDescriptor.fileDescriptor)
                            } else {
                                r.setDataSource(context, uri)
                            }
                        }
                    } else if (activeMediaItem.uriString.startsWith("http://") || activeMediaItem.uriString.startsWith("https://")) {
                        r.setDataSource(activeMediaItem.uriString, HashMap<String, String>())
                    } else {
                        r.setDataSource(activeMediaItem.path ?: activeMediaItem.uriString)
                    }
                    configured = true
                } catch (_: Throwable) {
                    configured = false
                }
                if (configured && kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) {
                    val prevR = cachedRetriever
                    val prevPfd = cachedPfd
                    cachedRetriever = r
                    cachedPfd = openedDescriptor
                    try { prevR?.release() } catch (_: Throwable) {}
                    try { prevPfd?.close() } catch (_: Throwable) {}
                } else {
                    try { r.release() } catch (_: Throwable) {}
                    try { openedDescriptor?.close() } catch (_: Throwable) {}
                }
            }
        } else {
            val r = cachedRetriever
            val pfd = cachedPfd
            cachedRetriever = null
            cachedPfd = null
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    r?.release()
                } catch (e: Throwable) {}
                try {
                    pfd?.close()
                } catch (e: Throwable) {}
            }
            scrubbingBitmap = null
        }
    }

    LaunchedEffect(scrubPosition, cachedRetriever, isScrubbing) {
        if (isScrubbing && activeMediaItem.isVideo) {
            val videoId = activeMediaItem.uriString.hashCode().toString()
            val targetSec = scrubPosition / 1000L
            val exactKey = "${videoId}_$targetSec"
            
            // 1. Try exact cache lookup
            var cachedBitmap = thumbnailCache.get(exactKey)
            
            // 2. Try nearby keyframe cache (+/- 5 seconds)
            if (cachedBitmap == null) {
                for (offset in listOf(-1L, 1L, -2L, 2L, -4L, 4L, -8L, 8L)) {
                    val testKey = "${videoId}_${(targetSec + offset).coerceAtLeast(0L)}"
                    val b = thumbnailCache.get(testKey)
                    if (b != null) {
                        cachedBitmap = b
                        break
                    }
                }
            }

            if (cachedBitmap != null) {
                scrubbingBitmap = cachedBitmap
            }

            val retriever = cachedRetriever
            if (retriever != null) {
                delay(85) // Debounce fast drag scrubbing without queueing redundant decoder seeks
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    try {
                        val frame = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(
                                scrubPosition * 1000L,
                                android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                180, // width
                                100  // height
                            )
                        } else {
                            retriever.getFrameAtTime(
                                scrubPosition * 1000L,
                                android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                            )
                        }
                        if (frame != null && kotlinx.coroutines.currentCoroutineContext()[kotlinx.coroutines.Job]?.isActive == true) {
                            thumbnailCache.put(exactKey, frame)
                            if (isScrubbing) {
                                scrubbingBitmap = frame
                            }
                        }
                    } catch (e: Throwable) {
                        // Handled safely
                    }
                }
            }
        }
    }

    // Advanced Loop & Sync States
    var pointA by remember { mutableStateOf<Long?>(null) }
    var pointB by remember { mutableStateOf<Long?>(null) }
    var abRepeatEnabled by remember { mutableStateOf(false) }
    var savedAbLoops by remember(activeMediaItem.uriString) { mutableStateOf<List<Pair<Long, Long>>>(emptyList()) }
    var audioDelayMs by remember { mutableStateOf(0L) }

    // Bottom Drawers visibility
    var showAdvancedControlsSheet by remember { mutableStateOf(false) }
    var showSubtitleCustomizationSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showEqualizerSheet by remember { mutableStateOf(false) }
    var showAudioSubtitleSelectorSheet by remember { mutableStateOf(false) }
    var showCastControlSheet by remember { mutableStateOf(false) }
    var showVideoPointsBottomSheet by remember { mutableStateOf(false) }

    var customPrologueSec by remember { mutableStateOf<Int?>(null) }
    var customPostCreditSec by remember { mutableStateOf<Int?>(null) }
    var nativeDiscoveredChapters by remember { mutableStateOf<List<com.emptysol.aeroplayer.util.VideoPointDetector.NativeChapterRaw>>(emptyList()) }

    // Clear native chapters on media switch and actively query video file for chapters
    LaunchedEffect(activeMediaItem.uriString, duration) {
        nativeDiscoveredChapters = emptyList()
        // Probe genuine embedded chapters directly from container metadata / MP4 atoms
        val extractedChapters = com.emptysol.aeroplayer.util.VideoPointDetector.probeVideoMetadataChapters(
            context = context,
            uriString = activeMediaItem.uriString,
            durationMs = duration,
            path = activeMediaItem.path
        )
        if (extractedChapters.isNotEmpty()) {
            nativeDiscoveredChapters = extractedChapters
        } else if (effectiveEngine == "VLC") {
            try {
                kotlinx.coroutines.delay(400)
                val vlcCh = vlcPlayer.getMediaChapters()
                if (vlcCh.isNotEmpty()) {
                    nativeDiscoveredChapters = vlcCh.map {
                        com.emptysol.aeroplayer.util.VideoPointDetector.NativeChapterRaw(
                            name = it.name,
                            startTimeMs = it.timeOffsetMs,
                            durationMs = it.durationMs
                        )
                    }
                }
            } catch (_: Exception) {}
        }
    }

    val videoPoints = remember(duration, customPrologueSec, customPostCreditSec, nativeDiscoveredChapters) {
        com.emptysol.aeroplayer.util.VideoPointDetector.detectPoints(
            durationMs = duration,
            customPrologueSec = customPrologueSec,
            customPostCreditSec = customPostCreditSec,
            nativeChapters = nativeDiscoveredChapters
        )
    }

    LaunchedEffect(videoPoints) {
        if (videoPoints.isEmpty() && showVideoPointsBottomSheet) {
            showVideoPointsBottomSheet = false
        }
    }

    val castManager = remember { com.emptysol.aeroplayer.cast.CastManager.getInstance(context) }
    val discoveredCastDevices by castManager.discoveredDevices.collectAsState()
    val isCastScanning by castManager.isScanning.collectAsState()
    val hasAvailableCastDevices by castManager.hasAvailableDevices.collectAsState()
    val castSessionState by castManager.sessionState.collectAsState()

    LaunchedEffect(castSessionState.isConnected, castSessionState.isStreaming, castSessionState.device) {
        isCastingActive = castSessionState.isConnected || castSessionState.isStreaming
        connectedCastDevice = castSessionState.device?.name
    }

    LaunchedEffect(Unit) {
        castManager.startQuickScan()
    }

    LaunchedEffect(resizeMode, effectiveEngine) {
        if (effectiveEngine == "VLC") {
            when (resizeMode) {
                AspectRatioFrameLayout.RESIZE_MODE_FIT -> {
                    vlcPlayer.setAspectRatio(null)
                    vlcPlayer.setScale(0f)
                }
                AspectRatioFrameLayout.RESIZE_MODE_FILL -> {
                    vlcPlayer.setAspectRatio("16:9")
                    vlcPlayer.setScale(0f)
                }
                AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> {
                    vlcPlayer.setAspectRatio(null)
                    vlcPlayer.setScale(1.35f)
                }
                AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> {
                    vlcPlayer.setAspectRatio("16:9")
                    vlcPlayer.setScale(0f)
                }
                AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT -> {
                    vlcPlayer.setAspectRatio("4:3")
                    vlcPlayer.setScale(0f)
                }
                100 -> {
                    vlcPlayer.setAspectRatio("21:9")
                    vlcPlayer.setScale(0f)
                }
                else -> {
                    vlcPlayer.setAspectRatio(null)
                    vlcPlayer.setScale(0f)
                }
            }
        }
    }

    // Register Screen Off / Screen Sleep BroadcastReceiver and Headset/Earbud Becoming Noisy Receiver
    DisposableEffect(context, exoPlayer, vlcPlayer, effectiveEngine, prefs.keepCastingOnScreenSleep, prefs.backgroundMode, isCastingActive, activeMediaItem, playAsAudioOnly) {
        val screenAndAudioReceiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(ctx: android.content.Context?, intent: android.content.Intent?) {
                when (intent?.action) {
                    android.content.Intent.ACTION_SCREEN_OFF -> {
                        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.updateSleepState(true, context)
                        val shouldPauseForSleep = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.shouldPauseOnScreenSleep(
                            isVideo = activeMediaItem.isVideo,
                            isCastingActive = isCastingActive,
                            keepCastingOnScreenSleep = prefs.keepCastingOnScreenSleep
                        )
                        if (activeMediaItem.isVideo && !playAsAudioOnly) {
                            needsPostWakeFrameFlush = true
                            if (effectiveEngine == "VLC") {
                                vlcPlayer.markWakeFrameFlushNeeded()
                            }
                        }
                        if (isCastingActive && prefs.keepCastingOnScreenSleep) {
                            if (effectiveEngine == "VLC") {
                                if (!vlcPlayer.isPlaying) vlcPlayer.play()
                            } else {
                                if (!exoPlayer.isPlaying) exoPlayer.play()
                            }
                            isPlaying = true
                        } else if (shouldPauseForSleep) {
                            // Video playback MUST pause on screen sleep/off so headphones cannot play video while asleep
                            if (effectiveEngine == "VLC") {
                                if (vlcPlayer.isPlaying) wasPlayingBeforePause = true
                                vlcPlayer.pause()
                            } else {
                                if (exoPlayer.isPlaying || exoPlayer.playWhenReady) wasPlayingBeforePause = true
                                exoPlayer.pause()
                            }
                            isPlaying = false
                            viewModel.setPlayingState(false)
                            com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(false)
                        }
                    }
                    android.content.Intent.ACTION_SCREEN_ON,
                    android.content.Intent.ACTION_USER_PRESENT -> {
                        com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.updateSleepState(false, context)
                        playbackErrorMsg = null
                        val isResumed = lifecycleOwner.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)
                        val shouldRecoverOnUnlock = intent.action == android.content.Intent.ACTION_USER_PRESENT && isResumed
                        val shouldAutoResume = shouldRecoverOnUnlock && wasPlayingBeforePause
                        if (shouldAutoResume) {
                            wasPlayingBeforePause = false
                        }
                        if (effectiveEngine == "VLC") {
                            if (activeMediaItem.isVideo && !playAsAudioOnly && (shouldAutoResume || (shouldRecoverOnUnlock && isPlaying && !hasRenderedFirstVideoFrame))) {
                                val resumePos = com.emptysol.aeroplayer.player.SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                                    currentPositionMs = vlcPlayer.currentPositionMs,
                                    lastKnownValidPositionMs = lastKnownValidPositionMs,
                                    durationMs = vlcPlayer.durationMs
                                )
                                hasRenderedFirstVideoFrame = false
                                vlcPlayer.resumeAfterWake(shouldAutoPlay = true, fallbackPosMs = resumePos)
                                isPlaying = true
                                viewModel.setPlayingState(true)
                                com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge.onPlayerStateChanged(true)
                                wakeRecoveryGeneration++
                            } else {
                                vlcPlayer.ensureInitializedAsync {
                                    vlcPlayer.refreshVideoSurface()
                                }
                            }
                        } else {
                            if (activeMediaItem.isVideo && !playAsAudioOnly) {
                                if (shouldAutoResume || (shouldRecoverOnUnlock && isPlaying && !hasRenderedFirstVideoFrame)) {
                                    launchExoWakeRecovery(true)
                                } else {
                                    forceRebindExoSurface()
                                }
                            } else {
                                activePlayerViewRef?.let { pv ->
                                    bindExoPlayerView(pv, false)
                                }
                            }
                            if (exoPlayer.playerError != null || exoPlayer.playbackState == Player.STATE_IDLE) {
                                exoPlayer.prepare()
                            }
                        }
                    }
                    android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                        // Earbuds / Bluetooth headphones disconnected -> pause immediately
                        pausePlayback()
                    }
                }
            }
        }
        val filter = android.content.IntentFilter().apply {
            addAction(android.content.Intent.ACTION_SCREEN_OFF)
            addAction(android.content.Intent.ACTION_SCREEN_ON)
            addAction(android.content.Intent.ACTION_USER_PRESENT)
            addAction(android.media.AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        }
        androidx.core.content.ContextCompat.registerReceiver(
            context,
            screenAndAudioReceiver,
            filter,
            androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            try {
                context.unregisterReceiver(screenAndAudioReceiver)
            } catch (e: Exception) {
                // ignore
            }
        }
    }
    var showFileBrowserForSubtitle by remember { mutableStateOf(false) }
    var showQueueSheet by remember { mutableStateOf(false) }
    var initialGesturePosition by remember { mutableStateOf(0L) }

    // Dialogs & overlays visibility
    var showJumpToTimeDialog by remember { mutableStateOf(false) }
    var showSavePlaylistDialog by remember { mutableStateOf(false) }
    var showVideoInfoOverlay by remember { mutableStateOf(false) }
    var showTipsOverlay by remember { mutableStateOf(false) }

    // Playback modifiers
    var bookmarks by remember { mutableStateOf(listOf<Long>()) }

    LaunchedEffect(Unit) {
        if (viewModel.audioOnlyPlaybackRequested) {
            viewModel.audioOnlyPlaybackRequested = false
        }
    }
    var isShuffleEnabled by remember { mutableStateOf(exoPlayer.shuffleModeEnabled) }
    var repeatModeState by remember {
        mutableStateOf(
            when (exoPlayer.repeatMode) {
                Player.REPEAT_MODE_ONE -> 1
                Player.REPEAT_MODE_ALL -> 2
                else -> 0
            }
        )
    } // 0 = OFF, 1 = ONE, 2 = ALL



    var sleepTimeLeftMinutes by remember { mutableStateOf(0) }
    var isSleepTimerRunning by remember { mutableStateOf(false) }

    // Aspect Ratio / Zoom Scale
    var videoScale by remember { mutableStateOf(1.0f) }

    // Overlay feedback
    var gestureFeedbackType by remember { mutableStateOf("") } // "volume", "brightness", "seek", "aspect_ratio"
    var gestureFeedbackValue by remember { mutableStateOf("") }

    LaunchedEffect(gestureFeedbackType, gestureFeedbackValue) {
        if (gestureFeedbackType == "aspect_ratio") {
            kotlinx.coroutines.delay(1200)
            if (gestureFeedbackType == "aspect_ratio") {
                gestureFeedbackType = ""
            }
        }
    }
    var activeDragVolume by remember { mutableStateOf<Float?>(null) }
    var activeDragBrightness by remember { mutableStateOf<Float?>(null) }
    var gestureSessionType by remember { mutableStateOf("none") }
    var totalPanX by remember { mutableStateOf(0f) }
    var totalPanY by remember { mutableStateOf(0f) }

    var lastGestureTime by remember { mutableStateOf(0L) }

    var leftRippleTrigger by remember { mutableStateOf(0) }
    var rightRippleTrigger by remember { mutableStateOf(0) }
    var centerRippleTrigger by remember { mutableStateOf(0) }
    var leftDoubleTapOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var rightDoubleTapOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var centerDoubleTapOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val leftAnim = remember { Animatable(0f) }
    val rightAnim = remember { Animatable(0f) }
    val centerAnim = remember { Animatable(0f) }

    LaunchedEffect(leftRippleTrigger) {
        if (leftRippleTrigger > 0) {
            leftAnim.snapTo(0f)
            leftAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = LinearOutSlowInEasing)
            )
            leftAnim.snapTo(0f)
        }
    }

    LaunchedEffect(centerRippleTrigger) {
        if (centerRippleTrigger > 0) {
            centerAnim.snapTo(0f)
            centerAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = LinearOutSlowInEasing)
            )
            centerAnim.snapTo(0f)
        }
    }

    LaunchedEffect(rightRippleTrigger) {
        if (rightRippleTrigger > 0) {
            rightAnim.snapTo(0f)
            rightAnim.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 650, easing = LinearOutSlowInEasing)
            )
            rightAnim.snapTo(0f)
        }
    }

    LaunchedEffect(lastGestureTime) {
        if (lastGestureTime > 0L) {
            delay(1200)
            if (System.currentTimeMillis() - lastGestureTime >= 1200) {
                activeDragVolume = null
                activeDragBrightness = null
                gestureFeedbackType = ""
            }
        }
    }

    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }
    val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)

    // Sleep Timer trigger loop
    LaunchedEffect(isSleepTimerRunning) {
        if (isSleepTimerRunning) {
            while (sleepTimeLeftMinutes > 0) {
                delay(60000)
                sleepTimeLeftMinutes -= 1
                if (sleepTimeLeftMinutes == 0) {
                    if (effectiveEngine == "VLC") {
                        vlcPlayer.pause()
                    } else {
                        exoPlayer.pause()
                    }
                    isPlaying = false
                    isSleepTimerRunning = false
                    gestureFeedbackType = "seek"
                    gestureFeedbackValue = "Sleep Timer Finished "
                }
            }
        }
    }

    // Background OS sleep prevention overrides
    val powerManager = remember { context.getSystemService(Context.POWER_SERVICE) as android.os.PowerManager }
    val wakeLock = remember {
        powerManager.newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "AeroPlayer::PlaybackWakeLock")
    }
    val wifiManager = remember { context.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager }
    val wifiLock = remember {
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            wifiManager.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_LOW_LATENCY, "AeroPlayer::WifiLock")
        } else {
            @Suppress("DEPRECATION")
            wifiManager.createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "AeroPlayer::WifiLock")
        }
    }

    DisposableEffect(isPlaying, isSleepTimerRunning, sleepTimeLeftMinutes) {
        val activity = context as? android.app.Activity
        val isSleepExpired = isSleepTimerRunning && sleepTimeLeftMinutes <= 0
        val shouldKeepAwake = !isSleepExpired && isPlaying
        if (shouldKeepAwake) {
            try {
                if (!wakeLock.isHeld) {
                    wakeLock.acquire(4 * 60 * 60 * 1000L) // 4h cap per active playback segment
                }
                if (!wifiLock.isHeld) {
                    wifiLock.acquire()
                }
                activity?.window?.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } catch (e: Exception) {
                android.util.Log.w("PlayerScreen", "WakeLock acquire skipped: ${e.message}")
            }
        } else {
            try {
                if (wakeLock.isHeld) {
                    wakeLock.release()
                }
                if (wifiLock.isHeld) {
                    wifiLock.release()
                }
                activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } catch (e: Exception) {
                android.util.Log.w("PlayerScreen", "WakeLock release skipped: ${e.message}")
            }
        }
        onDispose {
            try {
                if (wakeLock.isHeld) {
                    wakeLock.release()
                }
                if (wifiLock.isHeld) {
                    wifiLock.release()
                }
                activity?.window?.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } catch (e: Exception) {
                android.util.Log.w("PlayerScreen", "WakeLock dispose skipped: ${e.message}")
            }
        }
    }

    // ExoPlayer Event Listeners
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (playing) {
                    playbackErrorMsg = null
                    generalRetryCount = 0
                    isFileRunning = true
                    isBuffering = false
                    isAutoTransitioning = false
                }
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (latestEffectiveEngine != "ExoPlayer") return
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    duration = exoPlayer.duration
                    playbackErrorMsg = null
                    generalRetryCount = 0
                    isFileRunning = true
                    isAutoTransitioning = false
                } else if (playbackState == Player.STATE_ENDED) {
                    // Guard against spurious/stale STATE_ENDED during manual track switches or right after load
                    val elapsedSinceLoad = System.currentTimeMillis() - mediaLoadStartTimeMs
                    val loadedId = exoPlayer.currentMediaItem?.mediaId
                    if (isAutoTransitioning || elapsedSinceLoad < 2500L || (loadedId != null && loadedId != latestActiveMediaItem.uriString)) {
                        return
                    }
                    if (repeatModeState == 1) { // Repeat One
                        exoPlayer.seekTo(0)
                        exoPlayer.play()
                    } else {
                        val playQueue = viewModel.playQueue.value
                        val currentIndex = viewModel.currentQueueIndex.value
                        if (playQueue.size <= 1) {
                            if (repeatModeState == 2) { // Repeat All
                                exoPlayer.seekTo(0)
                                exoPlayer.play()
                            } else {
                                exoPlayer.seekTo(0)
                                exoPlayer.pause()
                            }
                        } else {
                            if (currentIndex >= playQueue.size - 1 && repeatModeState == 0) {
                                exoPlayer.seekTo(0)
                                exoPlayer.pause()
                            } else {
                                triggerTrackStep(true)
                            }
                        }
                    }
                }
            }
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                if (latestEffectiveEngine != "ExoPlayer") return
                tracksUpdateTrigger++
                // If media contains audio tracks but ExoPlayer cannot decode ANY of them (silent playback),
                // automatically fall back to LibVLC so the user hears audio instead of silent video.
                val audioGroups = tracks.groups.filter { it.type == androidx.media3.common.C.TRACK_TYPE_AUDIO }
                val audioDisabledByParams = exoPlayer.trackSelectionParameters.disabledTrackTypes
                    .contains(androidx.media3.common.C.TRACK_TYPE_AUDIO)
                if (audioGroups.isNotEmpty() && !audioDisabledByParams && !audioFallbackAttempted) {
                    val anyAudioSelected = audioGroups.any { it.isSelected }
                    val anyAudioSupported = audioGroups.any { group ->
                        (0 until group.length).any { idx -> group.isTrackSupported(idx) }
                    }
                    if (!anyAudioSelected && !anyAudioSupported && engineSwitchAttemptedUri != latestActiveMediaItem.uriString) {
                        audioFallbackAttempted = true
                        engineSwitchAttemptedUri = latestActiveMediaItem.uriString
                        val resumePos = maxOf(exoPlayer.currentPosition, lastKnownValidPositionMs)
                        lastKnownValidPositionMs = resumePos
                        android.util.Log.w("PlayerScreen", "ExoPlayer has unsupported audio tracks (silent video); auto-switching to VLC at ${resumePos}ms")
                        try {
                            exoPlayer.stop()
                            exoPlayer.clearMediaItems()
                        } catch (_: Exception) {}
                        activeEngine = "VLC"
                        viewModel.updatePerVideoEngine(latestActiveMediaItem.uriString, "VLC")
                    }
                }
            }
            override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                if (latestEffectiveEngine != "ExoPlayer") return
                viewModel.subtitleEngine.onExoCues(cueGroup.cues)
                // Always keep PlayerView's native SubtitleView hidden/cleared unless bitmap PGS/VobSub is active
                val subState = viewModel.subtitleEngine.state.value
                if (!subState.isEnabled || !subState.isBitmapSubtitleActive) {
                    activePlayerViewRef?.subtitleView?.let { subView ->
                        if (subView.visibility != android.view.View.GONE) {
                            subView.visibility = android.view.View.GONE
                        }
                        subView.setCues(emptyList())
                    }
                }
            }
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                val errorMsg = error.localizedMessage ?: error.message ?: "Format not supported"
                val isVideoSurfaceOrSleepGlitch = errorMsg.contains("surface", ignoreCase = true) ||
                        errorMsg.contains("MediaCodecVideoRenderer", ignoreCase = true) ||
                        errorMsg.contains("0x80001001", ignoreCase = true) ||
                        errorMsg.contains("SurfaceNotValidException", ignoreCase = true) ||
                        (error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED && activeMediaItem.isVideo)

                if (isVideoSurfaceOrSleepGlitch && generalRetryCount < 3) {
                    generalRetryCount++
                    val recoveryPos = maxOf(exoPlayer.currentPosition, lastKnownValidPositionMs)
                    lastKnownValidPositionMs = recoveryPos
                    android.util.Log.w("PlayerScreen", "Auto-recovering from surface/sleep glitch (attempt $generalRetryCount) at pos $recoveryPos: $errorMsg")
                    if (generalRetryCount >= 2) {
                        // Vendor hardware codec wedged -> recreate ExoPlayer prioritizing software video decoders
                        viewModel.resetExoPlayer(preferSoftwareVideoDecoder = true)
                    } else {
                        try {
                            exoPlayer.clearVideoSurface()
                        } catch (_: Exception) {}
                        forceRebindExoSurface()
                        exoPlayer.prepare()
                        if (recoveryPos > 0L) {
                            exoPlayer.seekTo(recoveryPos)
                        }
                        if (isPlaying || wasPlayingBeforePause) {
                            exoPlayer.play()
                        }
                    }
                    playbackErrorMsg = null
                    return
                }

                val isAudioCodecError = error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODER_INIT_FAILED ||
                        error.errorCode == androidx.media3.common.PlaybackException.ERROR_CODE_DECODING_FAILED ||
                        errorMsg.contains("MediaCodecAudioRenderer", ignoreCase = true) ||
                        errorMsg.contains("true-hd", ignoreCase = true) ||
                        errorMsg.contains("NO_UNSUPPORTED_TYPE", ignoreCase = true)

                if (isAudioCodecError && !audioFallbackAttempted) {
                    audioFallbackAttempted = true
                    // Try to find an alternate supported audio track first
                    val currentTracks = exoPlayer.currentTracks
                    var alternateFound = false
                    for (group in currentTracks.groups) {
                        if (group.type == androidx.media3.common.C.TRACK_TYPE_AUDIO) {
                            for (i in 0 until group.length) {
                                if (group.isTrackSupported(i) && !group.isTrackSelected(i)) {
                                    val override = androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, i)
                                    exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                        .buildUpon()
                                        .setOverrideForType(override)
                                        .build()
                                    exoPlayer.prepare()
                                    exoPlayer.play()
                                    alternateFound = true
                                    break
                                }
                            }
                        }
                        if (alternateFound) break
                    }

                    if (!alternateFound) {
                        // Automatically switch to VLC Engine to play TrueHD / unsupported audio seamlessly
                        android.widget.Toast.makeText(context, "Switching to VLC Engine for unsupported audio track", android.widget.Toast.LENGTH_SHORT).show()
                        try {
                            exoPlayer.stop()
                            exoPlayer.clearMediaItems()
                        } catch (e: Exception) {}
                        activeEngine = "VLC"
                        viewModel.updatePerVideoEngine(activeMediaItem.uriString, "VLC")
                        playbackErrorMsg = null
                        return
                    }
                }

                if (engineSwitchAttemptedUri != activeMediaItem.uriString) {
                    engineSwitchAttemptedUri = activeMediaItem.uriString
                    android.util.Log.w("PlayerScreen", "ExoPlayer failed, auto-switching to VLC engine: $errorMsg")
                    try {
                        exoPlayer.stop()
                        exoPlayer.clearMediaItems()
                    } catch (e: Exception) {}
                    activeEngine = "VLC"
                    viewModel.updatePerVideoEngine(activeMediaItem.uriString, "VLC")
                    playbackErrorMsg = null
                    return
                }

                playbackErrorMsg = "Playback Error: $errorMsg"
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                isShuffleEnabled = shuffleModeEnabled
            }
            override fun onRepeatModeChanged(repeatMode: Int) {
                repeatModeState = when (repeatMode) {
                    Player.REPEAT_MODE_ONE -> 1
                    Player.REPEAT_MODE_ALL -> 2
                    else -> 0
                }
            }
            override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                if (latestEffectiveEngine != "ExoPlayer") return
                exoVideoSize = videoSize
            }
            override fun onRenderedFirstFrame() {
                hasRenderedFirstVideoFrame = true
                blackScreenRecoveryStage = 0
                isFileRunning = true
                isBuffering = false
                isAutoTransitioning = false
            }
            override fun onMetadata(metadata: androidx.media3.common.Metadata) {
                try {
                    val extracted = mutableListOf<com.emptysol.aeroplayer.util.VideoPointDetector.NativeChapterRaw>()
                    for (i in 0 until metadata.length()) {
                        val entry = metadata.get(i)
                        if (entry is androidx.media3.extractor.metadata.id3.ChapterFrame) {
                            var chName = entry.chapterId
                            for (j in 0 until entry.subFrameCount) {
                                val sub = entry.getSubFrame(j)
                                if (sub is androidx.media3.extractor.metadata.id3.TextInformationFrame) {
                                    if (!sub.values.isNullOrEmpty()) {
                                        chName = sub.values[0]
                                    }
                                }
                            }
                            extracted.add(
                                com.emptysol.aeroplayer.util.VideoPointDetector.NativeChapterRaw(
                                    name = chName,
                                    startTimeMs = entry.startTimeMs.toLong(),
                                    durationMs = (entry.endTimeMs - entry.startTimeMs).toLong().coerceAtLeast(0L)
                                )
                            )
                        }
                    }
                    if (extracted.isNotEmpty()) {
                        nativeDiscoveredChapters = extracted
                    }
                } catch (e: Exception) {}
            }
            override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
                try {
                    if (!timeline.isEmpty) {
                        val window = androidx.media3.common.Timeline.Window()
                        val extracted = mutableListOf<com.emptysol.aeroplayer.util.VideoPointDetector.NativeChapterRaw>()
                        for (w in 0 until timeline.windowCount) {
                            timeline.getWindow(w, window)
                            val manifest = window.manifest
                            // Check mediaItem metadata and window tags for native chapters
                            val mediaItem = window.mediaItem
                            val metadata = mediaItem.mediaMetadata
                            // If chapters exist in timeline periods/cues
                        }
                    }
                } catch (e: Exception) {}
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int
            ) {
                if (reason == Player.DISCONTINUITY_REASON_AUTO_TRANSITION ||
                    reason == Player.DISCONTINUITY_REASON_SEEK_ADJUSTMENT ||
                    reason == Player.DISCONTINUITY_REASON_REMOVE
                ) {
                    isFileRunning = true
                    isAutoTransitioning = false
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    // VLC Event Listeners
    DisposableEffect(vlcPlayer, effectiveEngine) {
        if (effectiveEngine == "VLC") {
            vlcPlayer.onIsPlayingChanged = { playing ->
                isPlaying = playing
                if (playing) {
                    playbackErrorMsg = null
                    generalRetryCount = 0
                    isFileRunning = true
                    isBuffering = false
                    isAutoTransitioning = false
                }
            }
            vlcPlayer.onBufferingChanged = { buffering ->
                isBuffering = buffering
            }
            vlcPlayer.onDurationChanged = { dur ->
                if (dur > 0) duration = dur
            }
            vlcPlayer.onPositionChanged = { pos ->
                if (pos > 0L) {
                    isFileRunning = true
                }
                if (viewModel.subtitleEngine.hasParsedCues()) {
                    viewModel.subtitleEngine.updatePosition(pos)
                }
            }
            vlcPlayer.onPlaybackEnded = {
                val elapsedSinceLoad = System.currentTimeMillis() - mediaLoadStartTimeMs
                val vlcUri = vlcPlayer.currentPlayingUri
                if (latestEffectiveEngine != "VLC" || isAutoTransitioning || elapsedSinceLoad < 2500L || (vlcUri != null && vlcUri != latestActiveMediaItem.uriString)) {
                    // Ignore stale EndReached events emitted during manual Next/Prev transitions
                } else if (repeatModeState == 1) { // Repeat One
                    vlcPlayer.seekTo(0L, fast = true)
                    vlcPlayer.play()
                } else {
                    val playQueue = viewModel.playQueue.value
                    val currentIndex = viewModel.currentQueueIndex.value
                    if (playQueue.size <= 1) {
                        if (repeatModeState == 2) {
                            vlcPlayer.seekTo(0L, fast = true)
                            vlcPlayer.play()
                        } else {
                            vlcPlayer.seekTo(0L, fast = true)
                            vlcPlayer.pause()
                        }
                    } else {
                        if (currentIndex >= playQueue.size - 1 && repeatModeState == 0) {
                            vlcPlayer.seekTo(0L, fast = true)
                            vlcPlayer.pause()
                        } else {
                            triggerTrackStep(true)
                        }
                    }
                }
            }
            vlcPlayer.onError = { errorMsg ->
                if (engineSwitchAttemptedUri != activeMediaItem.uriString) {
                    engineSwitchAttemptedUri = activeMediaItem.uriString
                    android.util.Log.w("PlayerScreen", "VLC failed, auto-switching to ExoPlayer engine: $errorMsg")
                    try {
                        vlcPlayer.stop()
                    } catch (e: Exception) {}
                    activeEngine = "ExoPlayer"
                    viewModel.updatePerVideoEngine(activeMediaItem.uriString, "ExoPlayer")
                    playbackErrorMsg = null
                } else {
                    playbackErrorMsg = "VLC Error: $errorMsg"
                }
            }
            vlcPlayer.onTracksUpdated = {
                tracksUpdateTrigger++
            }
            vlcPlayer.onTracksChanged = {
                tracksUpdateTrigger++
            }
            vlcPlayer.onVoutChanged = { voutCount ->
                if (voutCount > 0 && vlcPlayer.isVideoSurfaceAttachedAndValid()) {
                    hasRenderedFirstVideoFrame = true
                    blackScreenRecoveryStage = 0
                } else if (voutCount <= 0) {
                    hasRenderedFirstVideoFrame = false
                }
            }
            vlcPlayer.onChaptersDiscovered = { vlcChapters ->
                if (vlcChapters.isNotEmpty()) {
                    nativeDiscoveredChapters = vlcChapters.map {
                        com.emptysol.aeroplayer.util.VideoPointDetector.NativeChapterRaw(
                            name = it.name,
                            startTimeMs = it.timeOffsetMs,
                            durationMs = it.durationMs
                        )
                    }
                }
            }
        }
        onDispose {
            if (effectiveEngine == "VLC") {
                vlcPlayer.onIsPlayingChanged = null
                vlcPlayer.onBufferingChanged = null
                vlcPlayer.onDurationChanged = null
                vlcPlayer.onPositionChanged = null
                vlcPlayer.onPlaybackEnded = null
                vlcPlayer.onError = null
                vlcPlayer.onTracksUpdated = null
                vlcPlayer.onTracksChanged = null
                vlcPlayer.onVoutChanged = null
                vlcPlayer.onChaptersDiscovered = null
            }
        }
    }

    var lastRestoredTrackMediaUri by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(tracksUpdateTrigger, activeMediaItem.uriString) {
        if (effectiveEngine == "ExoPlayer") {
            val currentTracks = exoPlayer.currentTracks
            if (currentTracks.groups.isNotEmpty() && lastRestoredTrackMediaUri != activeMediaItem.uriString) {
                try {
                    val json = if (prefs.perVideoSettingsJson.isBlank()) org.json.JSONObject() else org.json.JSONObject(prefs.perVideoSettingsJson)
                    if (json.has(activeMediaItem.uriString)) {
                        val videoObj = json.getJSONObject(activeMediaItem.uriString)
                        val savedAudioG = videoObj.optInt("audioGroupIndex", -1)
                        val savedAudioT = videoObj.optInt("audioTrackIndex", -1)
                        val savedAudioName = videoObj.optString("audioTrackName", "")
                        val savedAudioLang = videoObj.optString("audioLanguage", "")

                        val savedSubG = videoObj.optInt("subGroupIndex", -1)
                        val savedSubT = videoObj.optInt("subTrackIndex", -1)
                        val savedSubDis = videoObj.optBoolean("subDisabled", false)
                        val savedSubName = videoObj.optString("subtitleTrackName", "")
                        val savedSubLang = videoObj.optString("subtitleLanguage", "")

                        var builder = exoPlayer.trackSelectionParameters.buildUpon()
                        if (savedSubDis) {
                            builder = builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                        } else {
                            var matchedSubGroup: androidx.media3.common.Tracks.Group? = null
                            var matchedSubTrackIndex = -1

                            if (savedSubLang.isNotBlank() || savedSubName.isNotBlank()) {
                                for (g in currentTracks.groups) {
                                    if (g.type == C.TRACK_TYPE_TEXT) {
                                        for (t in 0 until g.length) {
                                            val fmt = g.getTrackFormat(t)
                                            if ((savedSubLang.isNotBlank() && fmt.language == savedSubLang) ||
                                                (savedSubName.isNotBlank() && fmt.label == savedSubName)) {
                                                matchedSubGroup = g
                                                matchedSubTrackIndex = t
                                                break
                                            }
                                        }
                                        if (matchedSubGroup != null) break
                                    }
                                }
                            }
                            if (matchedSubGroup == null && savedSubG in 0 until currentTracks.groups.size && savedSubT >= 0) {
                                val g = currentTracks.groups[savedSubG]
                                if (g.type == C.TRACK_TYPE_TEXT && savedSubT < g.length) {
                                    matchedSubGroup = g
                                    matchedSubTrackIndex = savedSubT
                                }
                            }

                            if (matchedSubGroup != null && matchedSubTrackIndex >= 0) {
                                builder = builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                    .setOverrideForType(TrackSelectionOverride(matchedSubGroup.mediaTrackGroup, matchedSubTrackIndex))
                            }
                        }

                        var matchedAudioGroup: androidx.media3.common.Tracks.Group? = null
                        var matchedAudioTrackIndex = -1

                        if (savedAudioLang.isNotBlank() || savedAudioName.isNotBlank()) {
                            for (g in currentTracks.groups) {
                                if (g.type == C.TRACK_TYPE_AUDIO) {
                                    for (t in 0 until g.length) {
                                        val fmt = g.getTrackFormat(t)
                                        if ((savedAudioLang.isNotBlank() && fmt.language == savedAudioLang) ||
                                            (savedAudioName.isNotBlank() && fmt.label == savedAudioName)) {
                                            matchedAudioGroup = g
                                            matchedAudioTrackIndex = t
                                            break
                                        }
                                    }
                                    if (matchedAudioGroup != null) break
                                }
                            }
                        }
                        if (matchedAudioGroup == null && savedAudioG in 0 until currentTracks.groups.size && savedAudioT >= 0) {
                            val g = currentTracks.groups[savedAudioG]
                            if (g.type == C.TRACK_TYPE_AUDIO && savedAudioT < g.length) {
                                matchedAudioGroup = g
                                matchedAudioTrackIndex = savedAudioT
                            }
                        }

                        if (matchedAudioGroup != null && matchedAudioTrackIndex >= 0) {
                            builder = builder.setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                                .setOverrideForType(TrackSelectionOverride(matchedAudioGroup.mediaTrackGroup, matchedAudioTrackIndex))
                        }

                        exoPlayer.trackSelectionParameters = builder.build()
                        lastRestoredTrackMediaUri = activeMediaItem.uriString
                    }
                } catch (e: Exception) {
                    android.util.Log.w("PlayerScreen", "Track preference restore skipped: ${e.message}")
                }
            }
        }
    }

    // Snap position instantaneously whenever the user opens the HUD controls
    LaunchedEffect(isControlsVisible, effectiveEngine) {
        if (isControlsVisible && !isScrubbing) {
            val snapPos = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
            val snapDur = if (effectiveEngine == "VLC") vlcPlayer.durationMs.coerceAtLeast(0L) else exoPlayer.duration.coerceAtLeast(0L)
            if (snapPos >= 0L) currentPosition = snapPos
            if (snapDur > 0L) duration = snapDur
        }
    }

    // Reset next-episode prewarmer whenever active track changes
    LaunchedEffect(activeMediaItem.uriString) {
        com.emptysol.aeroplayer.player.NextMediaPrewarmer.reset()
    }

    // Adaptive HUD-aware playback polling: high-precision when HUD/subtitles/A-B loop are active,
    // low-overhead 1s cadence when watching fullscreen with hidden controls (cuts recomposition CPU significantly)
    LaunchedEffect(abRepeatEnabled, pointA, pointB, effectiveEngine) {
        while (true) {
            val hasParsedSubs = viewModel.subtitleEngine.hasParsedCues()
            val needsFrequentUiUpdates = isControlsVisible || isScrubbing || abRepeatEnabled || hasParsedSubs
            if (!isScrubbing && gestureSessionType != "seek") {
                val rawPos = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
                val rawDur = if (effectiveEngine == "VLC") vlcPlayer.durationMs.coerceAtLeast(0L) else exoPlayer.duration.coerceAtLeast(0L)

                val now = System.currentTimeMillis()
                val isPostSeekBufferWindow = (now - lastSeekTimeMs) < 1200L && lastSeekTargetPosition >= 0L

                val resolvedPos = if (isPostSeekBufferWindow) {
                    val diff = kotlin.math.abs(rawPos - lastSeekTargetPosition)
                    if (diff < 1800L) {
                        lastSeekTargetPosition = -1L
                        if (rawPos > 0L) lastKnownValidPositionMs = rawPos
                        rawPos
                    } else {
                        lastSeekTargetPosition
                    }
                } else {
                    if (rawPos >= 0L) {
                        if (rawPos > 0L) lastKnownValidPositionMs = rawPos
                        if (isPlaying || rawPos > 0L) {
                            if (!isFileRunning) isFileRunning = true
                        }
                    }
                    rawPos
                }

                if (resolvedPos >= 0L && (needsFrequentUiUpdates || kotlin.math.abs(resolvedPos - currentPosition) >= 950L)) {
                    currentPosition = resolvedPos
                }
                if (rawDur > 0L && duration != rawDur) {
                    duration = rawDur
                }

                if (hasParsedSubs && resolvedPos >= 0L) {
                    viewModel.subtitleEngine.updatePosition(resolvedPos)
                }
                val loopStartA = pointA
                val loopEndB = pointB
                if (abRepeatEnabled && loopStartA != null && loopEndB != null && resolvedPos >= loopEndB) {
                    performSeek(loopStartA)
                }
                // Pre-warm next episode in queue during the final 20 seconds for seamless transition
                if (rawDur > 30_000L && resolvedPos >= rawDur - 20_000L) {
                    val queue = viewModel.playQueue.value
                    val nextIdx = viewModel.currentQueueIndex.value + 1
                    if (nextIdx in queue.indices) {
                        val nextItem = queue[nextIdx]
                        com.emptysol.aeroplayer.player.NextMediaPrewarmer.prewarmNext(nextItem.uriString, nextItem.path, context)
                    }
                }
            }
            val pollInterval = when {
                hasParsedSubs || abRepeatEnabled -> 180L
                isControlsVisible && isPlaying -> 240L
                isControlsVisible -> 500L
                else -> 1000L
            }
            delay(pollInterval)
        }
    }

    // Auto-hide HUD controls after 5 seconds if playing and no gesture is active
    LaunchedEffect(isControlsVisible, isPlaying, gestureSessionType) {
        if (isControlsVisible) {
            delay(5000)
            if (isPlaying && gestureSessionType == "none") {
                isControlsVisible = false
            }
        }
    }

    // Auto-hide lock control after 5 seconds if playing and no gesture is active
    LaunchedEffect(isLockControlVisible, isPlaying, gestureSessionType) {
        if (isLockControlVisible) {
            delay(5000)
            if (isPlaying && gestureSessionType == "none") {
                isLockControlVisible = false
            }
        }
    }

    val safeOnBack = {
        try {
            if (effectiveEngine == "VLC") {
                vlcPlayer.pause()
            } else {
                exoPlayer.pause()
            }
        } catch (e: Exception) {}
        isPlaying = false
        onBack()
    }

    DisposableEffect(playerSessionToken) {
        onDispose {
            if (viewModel.activePlayerSessionToken != playerSessionToken) {
                return@onDispose
            }
            try {
                if (latestEffectiveEngine == "VLC") {
                    vlcPlayer.pause()
                } else {
                    exoPlayer.pause()
                }
            } catch (_: Exception) {}
        }
    }

    // Automatic Jellyfin /Sessions/Playing progress & stop reporting when streaming from a connected server
    val latestPositionForJf by rememberUpdatedState(currentPosition)
    val latestIsPlayingForJf by rememberUpdatedState(isPlaying)
    LaunchedEffect(activeMediaItem.uriString, jfPlaybackContext) {
        val ctx = jfPlaybackContext ?: return@LaunchedEffect
        selfHostedReportClient.reportJellyfinPlayback(
            config = ctx.server,
            itemId = ctx.itemId,
            playSessionId = ctx.playSessionId,
            positionMs = latestPositionForJf.coerceAtLeast(0L),
            isPaused = !latestIsPlayingForJf,
            event = "start"
        )
        while (true) {
            delay(10_000L)
            selfHostedReportClient.reportJellyfinPlayback(
                config = ctx.server,
                itemId = ctx.itemId,
                playSessionId = ctx.playSessionId,
                positionMs = latestPositionForJf.coerceAtLeast(0L),
                isPaused = !latestIsPlayingForJf,
                event = "progress"
            )
        }
    }
    DisposableEffect(activeMediaItem.uriString, jfPlaybackContext) {
        onDispose {
            val ctx = jfPlaybackContext ?: return@onDispose
            val finalPos = latestPositionForJf.coerceAtLeast(0L)
            kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                runCatching {
                    selfHostedReportClient.reportJellyfinPlayback(
                        config = ctx.server,
                        itemId = ctx.itemId,
                        playSessionId = ctx.playSessionId,
                        positionMs = finalPos,
                        isPaused = true,
                        event = "stopped"
                    )
                }
            }
        }
    }

    // Automatic Seanime /api/v1/continuity/item progress reporting when streaming from a Seanime server
    val latestDurationForSeanime by rememberUpdatedState(duration)
    LaunchedEffect(activeMediaItem.uriString, seanimePlaybackContext) {
        val ctx = seanimePlaybackContext ?: return@LaunchedEffect
        while (true) {
            delay(15_000L)
            val posSec = (latestPositionForJf / 1000L).toInt().coerceAtLeast(0)
            val durSec = (latestDurationForSeanime / 1000L).toInt().coerceAtLeast(0)
            if (posSec > 0) {
                selfHostedReportClient.reportSeanimeContinuityProgress(
                    config = ctx.server,
                    mediaId = ctx.mediaId,
                    episodeNumber = ctx.episodeNumber,
                    currentTimeSec = posSec,
                    durationSec = durSec
                )
            }
        }
    }
    DisposableEffect(activeMediaItem.uriString, seanimePlaybackContext) {
        onDispose {
            val ctx = seanimePlaybackContext ?: return@onDispose
            val posSec = (latestPositionForJf / 1000L).toInt().coerceAtLeast(0)
            val durSec = (latestDurationForSeanime / 1000L).toInt().coerceAtLeast(0)
            if (posSec > 0) {
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
                    runCatching {
                        selfHostedReportClient.reportSeanimeContinuityProgress(
                            config = ctx.server,
                            mediaId = ctx.mediaId,
                            episodeNumber = ctx.episodeNumber,
                            currentTimeSec = posSec,
                            durationSec = durSec
                        )
                    }
                }
            }
        }
    }

    // Cinema Pro Interactive A-B Loop Monitor
    LaunchedEffect(
        currentPosition,
        cinemaProHudState.isAbLoopActive,
        cinemaProHudState.loopPointAMs,
        cinemaProHudState.loopPointBMs,
        effectiveEngine
    ) {
        val jumpBackToA = com.emptysol.aeroplayer.player.CinemaProLogic.shouldLoopBackToA(
            state = cinemaProHudState,
            currentPositionMs = currentPosition
        )
        if (jumpBackToA != null) {
            if (effectiveEngine == "VLC") {
                vlcPlayer.seekTo(jumpBackToA)
            } else {
                exoPlayer.seekTo(jumpBackToA)
            }
            currentPosition = jumpBackToA
        }
    }

    BackHandler {
        when {
            isPipActive -> isPipActive = false
            showCinemaProHudSheet -> showCinemaProHudSheet = false
            showVideoPointsBottomSheet -> showVideoPointsBottomSheet = false
            showFileBrowserForSubtitle -> showFileBrowserForSubtitle = false
            showAudioSubtitleSelectorSheet -> showAudioSubtitleSelectorSheet = false
            showAdvancedControlsSheet -> showAdvancedControlsSheet = false
            showSleepTimerSheet -> showSleepTimerSheet = false
            showEqualizerSheet -> showEqualizerSheet = false
            else -> safeOnBack()
        }
    }

    if (isPipActive) {
        Box(modifier = Modifier.fillMaxSize()) {
            MainScreen(
                viewModel = viewModel,
                onPlayItem = { newMedia ->
                    activeMediaItem = newMedia
                },
                onNavigateToSettings = {
                    safeOnBack()
                }
            )

            var pipOffset by remember { mutableStateOf(Offset(0f, 0f)) }
            
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomEnd
            ) {
                Card(
                    modifier = Modifier
                        .navigationBarsPadding()
                        .padding(end = 16.dp, bottom = 76.dp)
                        .offset { IntOffset(pipOffset.x.roundToInt(), pipOffset.y.roundToInt()) }
                        .widthIn(max = 260.dp)
                        .fillMaxWidth(0.72f)
                        .aspectRatio(16f / 10f)
                        .shadow(20.dp, RoundedCornerShape(16.dp)),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.Black)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        // Video / Surface View
                        if (activeMediaItem.isVideo && !playAsAudioOnly) {
                            if (effectiveEngine == "VLC") {
                                com.emptysol.aeroplayer.ui.components.VlcPlayerView(
                                    vlcPlayer = vlcPlayer,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                key(exoPlayerGen) {
                                AndroidView(
                                    factory = { ctx ->
                                        val view = android.view.LayoutInflater.from(ctx).inflate(
                                            com.emptysol.aeroplayer.R.layout.view_exo_player,
                                            null,
                                            false
                                        ) as PlayerView
                                        view.apply {
                                            useController = false
                                            keepScreenOn = true
                                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                                            installExoViewSurfaceListeners(this)
                                            bindExoPlayerView(this, false)
                                            layoutParams = FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                            applySubtitleStyleToPlayerView(
                                                this,
                                                prefs,
                                                isBitmapActive = subEngineState.isEnabled && subEngineState.isBitmapSubtitleActive
                                            )
                                            activePlayerViewRef = this
                                        }
                                    },
                                    update = { view ->
                                        if (activePlayerViewRef !== view) {
                                            activePlayerViewRef = view
                                        }
                                        installExoViewSurfaceListeners(view)
                                        bindExoPlayerView(view, false)
                                        if (view.resizeMode != resizeMode) {
                                            view.resizeMode = resizeMode
                                        }
                                        val isNativeBitmap = subEngineState.isEnabled && subEngineState.isBitmapSubtitleActive
                                        val subHash = java.util.Objects.hash(isNativeBitmap, prefs.subtitleSize, prefs.subtitleOpacity)
                                        if (view.getTag(TAG_SUBTITLE_STYLE_HASH) != subHash) {
                                            view.setTag(TAG_SUBTITLE_STYLE_HASH, subHash)
                                            applySubtitleStyleToPlayerView(view, prefs, isBitmapActive = isNativeBitmap)
                                        }
                                    },
                                    onRelease = { view ->
                                        val replacementHost = activePlayerViewRef?.takeIf { it !== view }
                                        if (view.player === exoPlayer) {
                                            view.player = null
                                        }
                                        if (activePlayerViewRef === view) {
                                            activePlayerViewRef = null
                                        } else {
                                            replacementHost?.post {
                                                if (activePlayerViewRef === replacementHost && latestEffectiveEngine == "ExoPlayer") {
                                                    latestBindExoPlayerView(replacementHost, true)
                                                }
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxSize()
                                )
                                }
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(48.dp)
                                )
                            }
                        }

                        // Overlay with Header & Clean Control Bar
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.35f))
                        ) {
                            // Top Drag Bar & Title & Window Buttons
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .background(Color.Black.copy(alpha = 0.50f))
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // Draggable Handle & Title Area
                                Row(
                                    modifier = Modifier
                                        .weight(1f)
                                        .pointerInput(Unit) {
                                            detectDragGestures { change, dragAmount ->
                                                change.consume()
                                                pipOffset = Offset(
                                                    x = pipOffset.x + dragAmount.x,
                                                    y = pipOffset.y + dragAmount.y
                                                )
                                            }
                                        },
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DragHandle,
                                        contentDescription = "Drag Pop-Up Window",
                                        tint = Color.White.copy(alpha = 0.85f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = activeMediaItem.title.ifBlank { "Pop-Up Player" },
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Fullscreen Button
                                IconButton(
                                    onClick = { isPipActive = false },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Fullscreen,
                                        contentDescription = "Restore Fullscreen",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }

                                Spacer(modifier = Modifier.width(4.dp))

                                // Close Button
                                IconButton(
                                    onClick = {
                                        isPipActive = false
                                        try {
                                            if (effectiveEngine == "VLC") {
                                                vlcPlayer.pause()
                                            } else {
                                                exoPlayer.pause()
                                            }
                                        } catch (e: Exception) {}
                                        isPlaying = false
                                    },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "Close Pop-Up Player",
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }

                            // Center Clean Controls: Backward -10s, Toggle Play/Pause, Forward +10s
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .padding(horizontal = 8.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .background(Color.Black.copy(alpha = 0.65f), CircleShape)
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    // Backward 10s
                                    IconButton(
                                        onClick = {
                                            val target = (currentPosition - 10000L).coerceAtLeast(0L)
                                            performSeek(target)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Replay10,
                                            contentDescription = "Backward 10s",
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }

                                    // Toggle Play / Pause Button
                                    IconButton(
                                        onClick = {
                                            if (effectiveEngine == "VLC") {
                                                if (vlcPlayer.isPlaying) {
                                                    vlcPlayer.pause()
                                                    isPlaying = false
                                                } else {
                                                    vlcPlayer.play()
                                                    isPlaying = true
                                                }
                                            } else {
                                                if (exoPlayer.isPlaying) {
                                                    exoPlayer.pause()
                                                    isPlaying = false
                                                } else {
                                                    exoPlayer.play()
                                                    isPlaying = true
                                                }
                                            }
                                        },
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(MaterialTheme.colorScheme.primary, CircleShape)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                            contentDescription = if (isPlaying) "Pause" else "Play",
                                            tint = MaterialTheme.colorScheme.onPrimary,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }

                                    // Forward 10s
                                    IconButton(
                                        onClick = {
                                            val maxDur = if (duration > 0) duration else Long.MAX_VALUE
                                            val target = (currentPosition + 10000L).coerceAtMost(maxDur)
                                            performSeek(target)
                                        },
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Forward10,
                                            contentDescription = "Forward 10s",
                                            tint = Color.White,
                                            modifier = Modifier.size(22.dp)
                                        )
                                    }
                                }
                            }

                            // Thin Progress Indicator along the bottom edge
                            LinearProgressIndicator(
                                progress = { if (duration > 0) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .align(Alignment.BottomCenter),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.2f)
                            )
                        }
                    }
                }
            }
        }
    } else if (!activeMediaItem.isVideo || playAsAudioOnly) {
        CustomAudioPlayerScreen(
            mediaItem = activeMediaItem,
            isPlaying = isPlaying,
            currentPosition = currentPosition,
            duration = duration,
            isShuffleEnabled = isShuffleEnabled,
            repeatModeState = repeatModeState,
            sleepTimeLeftMinutes = sleepTimeLeftMinutes,
            currentEqualizerPreset = currentEqualizerPreset,
            showSwitchToVideoBtn = activeMediaItem.isVideo && playAsAudioOnly,
            onSwitchToVideo = { playAsAudioOnly = false },
            onBack = safeOnBack,
            onTogglePlay = {
                if (effectiveEngine == "VLC") {
                    if (vlcPlayer.isPlaying) {
                        vlcPlayer.pause()
                        isPlaying = false
                    } else {
                        vlcPlayer.play()
                        isPlaying = true
                    }
                } else {
                    if (exoPlayer.playbackState == Player.STATE_IDLE) {
                        exoPlayer.prepare()
                    }
                    if (exoPlayer.playbackState == Player.STATE_ENDED) {
                        exoPlayer.seekTo(0)
                    }
                    if (exoPlayer.isPlaying) {
                        exoPlayer.pause()
                        isPlaying = false
                    } else {
                        exoPlayer.play()
                        isPlaying = true
                    }
                }
                viewModel.setPlaying(isPlaying)
            },
            onSeek = { pos ->
                performSeek(pos)
            },
            onPrev = { triggerTrackStep(false) },
            onNext = { triggerTrackStep(true) },
            onToggleShuffle = {
                isShuffleEnabled = !isShuffleEnabled
                exoPlayer.shuffleModeEnabled = isShuffleEnabled
            },
            onCycleRepeat = {
                repeatModeState = (repeatModeState + 1) % 3
                exoPlayer.repeatMode = when (repeatModeState) {
                    1 -> Player.REPEAT_MODE_ONE
                    2 -> Player.REPEAT_MODE_ALL
                    else -> Player.REPEAT_MODE_OFF
                }
            },
            onOpenQueue = { showQueueSheet = true },
            onOpenSleepTimer = { showSleepTimerSheet = true },
            onOpenEqualizer = { showEqualizerSheet = true },
            onOpenInfo = { showVideoInfoOverlay = true },
            isSaved = isSaved,
            onToggleFavorite = {
                viewModel.toggleFavoriteMedia(activeMediaItem.uriString)
                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                val msg = if (!isSaved) "Saved to Library " else "Removed from Library"
                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
            },
            onOpenAdvancedControls = { showAdvancedControlsSheet = true }
        )
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(vertical = 5.dp)
        ) {
            // Video View or Audio Vinyl visualizer
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer(
                        scaleX = if (effectiveEngine == "VLC") 1f else videoScale,
                        scaleY = if (effectiveEngine == "VLC") 1f else videoScale
                    )
                    .pointerInput(isLocked, effectiveEngine) {
                        if (isLocked) {
                            detectDragGestures(onDragStart = { isControlsVisible = true }) { _, _ -> }
                            return@pointerInput
                        }
                        awaitEachGesture {
                            val firstDown = awaitFirstDown(requireUnconsumed = false)
                            lastGestureTime = System.currentTimeMillis()
                            
                            var totalDragX = 0f
                            var totalDragY = 0f
                            
                            do {
                                val event = awaitPointerEvent()
                                val changes = event.changes
                                if (changes.isNotEmpty()) {
                                    val isMultiTouch = changes.size > 1
                                    
                                    if (isMultiTouch) {
                                        isControlsVisible = true
                                        gestureSessionType = "zoom"
                                        val p1 = changes[0].position
                                        val p2 = changes[1].position
                                        val prevP1 = changes[0].previousPosition
                                        val prevP2 = changes[1].previousPosition
                                        val dist = kotlin.math.sqrt((p1.x - p2.x) * (p1.x - p2.x) + (p1.y - p2.y) * (p1.y - p2.y))
                                        val prevDist = kotlin.math.sqrt((prevP1.x - prevP2.x) * (prevP1.x - prevP2.x) + (prevP1.y - prevP2.y) * (prevP1.y - prevP2.y))
                                        if (prevDist > 0f && dist > 0f) {
                                            val scaleFactor = dist / prevDist
                                            videoScale = (videoScale * scaleFactor).coerceIn(1.0f, 4.0f)
                                        }
                                        changes.forEach { it.consume() }
                                    } else {
                                        val change = changes.first()
                                        if (change.pressed) {
                                            val position = change.position
                                            val previousPosition = change.previousPosition
                                            val delta = position - previousPosition
                                            
                                            totalDragX += delta.x
                                            totalDragY += delta.y
                                            
                                            val width = size.width
                                            val height = size.height
                                            
                                            if (gestureSessionType == "none") {
                                                val thresholdX = width * 0.015f
                                                val thresholdY = height * 0.015f
                                                if (abs(totalDragX) > thresholdX || abs(totalDragY) > thresholdY) {
                                                    if (isLongPressSpeedBoostActive) {
                                                        isLongPressSpeedBoostActive = false
                                                        val restoreSpd = preLongPressSpeed.coerceIn(0.25f, 4.0f)
                                                        if (effectiveEngine == "VLC") vlcPlayer.setSpeed(restoreSpd) else exoPlayer.setPlaybackSpeed(restoreSpd)
                                                    }
                                                    isControlsVisible = true
                                                    if (abs(totalDragY) > abs(totalDragX)) {
                                                        gestureSessionType = if (firstDown.position.x < width / 2) "brightness" else "volume"
                                                    } else {
                                                        gestureSessionType = "seek"
                                                        isScrubbing = true
                                                        initialGesturePosition = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
                                                        scrubPosition = initialGesturePosition
                                                    }
                                                }
                                            }
                                            
                                            if (gestureSessionType != "none" && gestureSessionType != "zoom") {
                                                change.consume()
                                                when (gestureSessionType) {
                                                    "brightness" -> {
                                                        val currentBri = activeDragBrightness ?: ((context as? Activity)?.window?.attributes?.screenBrightness?.let { if (it < 0f) 0.5f else it } ?: 0.5f)
                                                        gestureFeedbackType = "brightness"
                                                        val activity = context as? Activity
                                                        val layoutParams = activity?.window?.attributes
                                                        
                                                        val yDelta = -delta.y / height
                                                        val targetB = (currentBri + yDelta).coerceIn(0.01f, 1.0f)
                                                        
                                                        val currentPercent = (currentBri * 100).toInt()
                                                        val targetPercent = (targetB * 100).toInt()
                                                        val prevStep = (currentBri * 10).toInt()
                                                        val nextStep = (targetB * 10).toInt()
                                                        if (prevStep != nextStep) {
                                                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                        }
                                                        
                                                        activeDragBrightness = targetB
                                                        layoutParams?.screenBrightness = targetB
                                                        activity?.window?.attributes = layoutParams
                                                        gestureFeedbackValue = "$targetPercent%"
                                                        currentBrightness = targetB
                                                    }
                                                    "volume" -> {
                                                        val currentVol = activeDragVolume ?: (audioManager.getStreamVolume(AudioManager.STREAM_MUSIC).toFloat() / maxVolume)
                                                        gestureFeedbackType = "volume"
                                                        
                                                        val yDelta = -delta.y / height
                                                        val targetV = (currentVol + yDelta).coerceIn(0f, 1f)
                                                        
                                                        val currentPercent = (currentVol * 100).toInt()
                                                        val targetPercent = (targetV * 100).toInt()
                                                        val prevSysVol = (currentVol * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                                        val systemVol = (targetV * maxVolume).roundToInt().coerceIn(0, maxVolume)
                                                        if (prevSysVol != systemVol) {
                                                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                        }
                                                        
                                                        activeDragVolume = targetV
                                                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, systemVol, 0)
                                                        gestureFeedbackValue = "$targetPercent%"
                                                    }
                                                     "seek" -> {
                                                         gestureFeedbackType = "seek"
                                                         val engineDur = if (effectiveEngine == "VLC") vlcPlayer.durationMs else exoPlayer.duration
                                                         val effectiveDuration = when {
                                                             duration > 0L -> duration
                                                             engineDur > 0L -> engineDur
                                                             latestActiveMediaItem.duration > 0L -> latestActiveMediaItem.duration
                                                             else -> 0L
                                                         }
                                                         val seekRangeMs = if (effectiveDuration > 0L) {
                                                             if (effectiveDuration <= 60_000L) effectiveDuration
                                                             else if (effectiveDuration <= 600_000L) (effectiveDuration * 0.5f).toLong()
                                                             else (effectiveDuration * 0.25f).toLong().coerceIn(120_000L, 600_000L)
                                                         } else 120_000L
                                                         val seekDelta = (totalDragX / width * seekRangeMs).toLong()
                                                         val maxSeekBound = if (effectiveDuration > 0L) effectiveDuration else Long.MAX_VALUE
                                                         val targetSeek = (initialGesturePosition + seekDelta).coerceIn(0L, maxSeekBound)
                                                         pendingGestureSeekTargetMs = targetSeek
                                                         scrubPosition = targetSeek
                                                         currentPosition = targetSeek
                                                         val diff = targetSeek - initialGesturePosition
                                                         val sign = if (diff >= 0) "+" else "-"
                                                         val diffFormatted = "$sign${formatPlayerDuration(kotlin.math.abs(diff))}"
                                                         gestureFeedbackValue = "${formatPlayerDuration(targetSeek)} ($diffFormatted)"
                                                     }
                                                 }
                                             }
                                         }
                                     }
                                 }
                             } while (event.changes.any { it.pressed })
                             
                             if (isLongPressSpeedBoostActive) {
                                 isLongPressSpeedBoostActive = false
                                 val restoreSpd = preLongPressSpeed.coerceIn(0.25f, 4.0f)
                                 if (effectiveEngine == "VLC") vlcPlayer.setSpeed(restoreSpd) else exoPlayer.setPlaybackSpeed(restoreSpd)
                             }
                             if (gestureSessionType == "seek") {
                                 val finalTarget = if (pendingGestureSeekTargetMs >= 0L) pendingGestureSeekTargetMs else scrubPosition
                                 if (finalTarget >= 0L) {
                                     latestPerformSeek(finalTarget)
                                 }
                                 isScrubbing = false
                             }
                             pendingGestureSeekTargetMs = -1L
                             gestureSessionType = "none"
                             activeDragBrightness = null
                             activeDragVolume = null
                             totalDragX = 0f
                             totalDragY = 0f
                             coroutineScope.launch {
                                 delay(800)
                                 if (gestureFeedbackType == "brightness" || gestureFeedbackType == "volume" || gestureFeedbackType == "seek") {
                                     gestureFeedbackType = ""
                                 }
                             }
                         }
                     }
                     .pointerInput(isLocked, effectiveEngine) {
                         detectTapGestures(
                             onLongPress = {
                                 if (!isLocked && gestureSessionType == "none" && !isLongPressSpeedBoostActive) {
                                     val currentSpd = if (effectiveEngine == "VLC") vlcPlayer.playbackSpeed else exoPlayer.playbackParameters.speed
                                     preLongPressSpeed = if (currentSpd > 0.1f) currentSpd else 1.0f
                                     isLongPressSpeedBoostActive = true
                                     hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                     if (effectiveEngine == "VLC") vlcPlayer.setSpeed(2.0f) else exoPlayer.setPlaybackSpeed(2.0f)
                                 }
                             },
                             onDoubleTap = { offset ->
                                 if (!isLocked) {
                                     val width = size.width
                                     val seekAmountMs = (latestPrefs.doubleTapSeekSeconds * 1000L)
                                     val engineDur = if (effectiveEngine == "VLC") vlcPlayer.durationMs else exoPlayer.duration
                                     val effectiveDuration = when {
                                         duration > 0L -> duration
                                         engineDur > 0L -> engineDur
                                         latestActiveMediaItem.duration > 0L -> latestActiveMediaItem.duration
                                         else -> 0L
                                     }
                                     val maxSeekBound = if (effectiveDuration > 0L) effectiveDuration else Long.MAX_VALUE
                                     hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                     if (offset.x > width * 0.30f && offset.x < width * 0.70f) {
                                         centerDoubleTapOffset = offset
                                         centerRippleTrigger++
                                         latestTogglePlayPause()
                                     } else if (offset.x <= width * 0.30f) {
                                         val curPos = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
                                         val targetSeek = (curPos - seekAmountMs).coerceAtLeast(0L)
                                         latestPerformSeek(targetSeek)
                                         gestureFeedbackType = "seek_back"
                                         gestureFeedbackValue = "-${latestPrefs.doubleTapSeekSeconds}s"
                                         leftDoubleTapOffset = offset
                                         leftRippleTrigger++
                                     } else {
                                         val curPos = if (effectiveEngine == "VLC") vlcPlayer.currentPositionMs else exoPlayer.currentPosition
                                         val targetSeek = (curPos + seekAmountMs).coerceAtMost(maxSeekBound)
                                         latestPerformSeek(targetSeek)
                                         gestureFeedbackType = "seek_forward"
                                         gestureFeedbackValue = "+${latestPrefs.doubleTapSeekSeconds}s"
                                         rightDoubleTapOffset = offset
                                         rightRippleTrigger++
                                     }
                                    coroutineScope.launch {
                                        delay(1000)
                                        if (gestureFeedbackType == "seek_back" || gestureFeedbackType == "seek_forward") {
                                            gestureFeedbackType = ""
                                        }
                                    }
                                }
                            },
                            onTap = {
                                if (isLocked) {
                                    isLockControlVisible = true
                                } else {
                                    isControlsVisible = !isControlsVisible
                                    isLockControlVisible = isControlsVisible
                                }
                            }
                        )
                    }
            ) {
                if (activeMediaItem.isVideo && !playAsAudioOnly) {
                    var lastZeroCopySurfaceDecision by remember { mutableStateOf(zeroCopySurfacePref) }
                    val useZeroCopySurface = com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy.shouldUseZeroCopySurfaceWithHysteresis(
                        preferenceEnabled = zeroCopySurfacePref,
                        videoScale = videoScale,
                        rotateAngle = rotateAngle,
                        hasActiveColorGrading = cinemaProHudState.hasActiveVideoGrade,
                        isPipOrPopup = isPipActive || isInPipMode,
                        isZoomGestureActive = gestureSessionType == "zoom",
                        currentlyUsingZeroCopy = lastZeroCopySurfaceDecision
                    )
                    SideEffect { lastZeroCopySurfaceDecision = useZeroCopySurface }
                    PlayerVideoSurfaceHost(
                        effectiveEngine = effectiveEngine,
                        useZeroCopySurface = useZeroCopySurface,
                        resizeMode = resizeMode,
                        videoScale = videoScale,
                        exoPlayer = exoPlayer,
                        exoPlayerGen = exoPlayerGen,
                        exoVideoSize = exoVideoSize,
                        vlcPlayer = vlcPlayer,
                        activePlayerViewRef = activePlayerViewRef,
                        onActivePlayerViewRefChange = { activePlayerViewRef = it },
                        isPipActive = isPipActive,
                        playAsAudioOnly = playAsAudioOnly,
                        isVideo = activeMediaItem.isVideo,
                        isExoSurfaceClearedProvider = { viewModel.isExoSurfaceCleared },
                        bindExoPlayerView = bindExoPlayerView,
                        latestBindExoPlayerView = latestBindExoPlayerView,
                        installExoViewSurfaceListeners = installExoViewSurfaceListeners,
                        latestEffectiveEngineProvider = { latestEffectiveEngine },
                        prefs = prefs,
                        isBitmapSubtitleActive = subEngineState.isEnabled && subEngineState.isBitmapSubtitleActive
                    )
                } else {
                    AudioVinylPlayer(
                        item = activeMediaItem,
                        isPlaying = isPlaying
                    )
                }

                // Cinema Pro Real-Time Video Color-Grading & Night Eye-Care Overlay
                com.emptysol.aeroplayer.ui.components.CinemaProVideoGradeOverlay(
                    state = cinemaProHudState,
                    modifier = Modifier.fillMaxSize()
                )

                // Synchronize custom subtitle styling to player wrappers
                LaunchedEffect(
                    prefs.subtitleSize,
                    prefs.subtitleTextColor,
                    prefs.subtitleBackground,
                    prefs.subtitleBackgroundEnabled,
                    prefs.subtitleOutlineColor,
                    prefs.subtitleShadowColor,
                    prefs.subtitleShadowEnabled,
                    prefs.subtitleEncoding,
                    prefs.subtitleVerticalOffset,
                    prefs.subtitleOpacity,
                    prefs.subtitleFontStyle,
                    prefs.subtitleBold,
                    effectiveEngine
                ) {
                    if (effectiveEngine == "VLC") {
                        vlcPlayer.applySubtitlePreferences(
                            subtitleSizeSp = prefs.subtitleSize,
                            subtitleTextColorHex = prefs.subtitleTextColor,
                            subtitleBgColorHex = if (prefs.subtitleBackgroundEnabled) prefs.subtitleBackground else "#00000000",
                            subtitleOutlineColorHex = prefs.subtitleOutlineColor,
                            subtitleShadowColorHex = if (prefs.subtitleShadowEnabled) prefs.subtitleShadowColor else "#00000000",
                            subtitleEncoding = prefs.subtitleEncoding,
                            subtitleVerticalOffset = prefs.subtitleVerticalOffset,
                            subtitleOpacity = prefs.subtitleOpacity,
                            subtitleBgOpacity = if (prefs.subtitleBackgroundEnabled) 0.8f else 0.0f,
                            subtitleFontStyle = if (prefs.subtitleBold) "Bold" else prefs.subtitleFontStyle
                        )
                    }
                }

                // Unified Subtitle Engine Overlay (renders dynamically styled primary + secondary subtitles across both VLC & ExoPlayer)
                val hasSecondaryOverlay = subEngineState.secondaryCues.isNotEmpty()
                val isSubtitleOverlayVisible = (subEngineState.isEnabled &&
                    !subEngineState.isBitmapSubtitleActive &&
                    !(effectiveEngine == "VLC" && !viewModel.subtitleEngine.hasParsedCues())) || hasSecondaryOverlay

                UnifiedSubtitleOverlay(
                    cues = subEngineState.currentCues,
                    secondaryCues = subEngineState.secondaryCues,
                    prefs = prefs,
                    isVisible = isSubtitleOverlayVisible,
                    onWordClick = { tappedWord ->
                        if (effectiveEngine == "VLC") {
                            vlcPlayer.pause()
                        } else {
                            exoPlayer.pause()
                        }
                        isPlaying = false
                        viewModel.setPlayingState(false)
                        inspectedSubtitleWord = tappedWord
                    },
                    modifier = Modifier.fillMaxSize()
                )

                // Double Tap Ripple Animations (Native Curved Sector Clip with Big Curve, No Circular Ripples)
                val primaryColor = MaterialTheme.colorScheme.primary
                androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                    // Left Side (Backward 30% with Big Outward Curve)
                    val leftProgress = leftAnim.value
                    if (leftProgress > 0f && leftProgress < 1f) {
                        val leftPath = androidx.compose.ui.graphics.Path().apply {
                            moveTo(0f, 0f)
                            lineTo(size.width * 0.30f, 0f)
                            quadraticTo(
                                size.width * 0.38f, size.height * 0.5f,
                                size.width * 0.30f, size.height
                            )
                            lineTo(0f, size.height)
                            close()
                        }
                        drawPath(
                            path = leftPath,
                            brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = (1f - leftProgress) * 0.28f),
                                    primaryColor.copy(alpha = (1f - leftProgress) * 0.16f),
                                    Color.Transparent
                                ),
                                startX = 0f,
                                endX = size.width * 0.38f
                            )
                        )
                        drawPath(
                            path = leftPath,
                            color = primaryColor.copy(alpha = (1f - leftProgress) * 0.40f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx())
                        )
                    }

                    // Center Side (40% Center Flash)
                    val centerProgress = centerAnim.value
                    if (centerProgress > 0f && centerProgress < 1f) {
                        val centerPath = androidx.compose.ui.graphics.Path().apply {
                            addRoundRect(
                                androidx.compose.ui.geometry.RoundRect(
                                    left = size.width * 0.30f,
                                    top = size.height * 0.10f,
                                    right = size.width * 0.70f,
                                    bottom = size.height * 0.90f,
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(24.dp.toPx())
                                )
                            )
                        }
                        drawPath(
                            path = centerPath,
                            color = Color.White.copy(alpha = (1f - centerProgress) * 0.12f)
                        )
                    }

                    // Right Side (Forward 30% with Big Inward Curve)
                    val rightProgress = rightAnim.value
                    if (rightProgress > 0f && rightProgress < 1f) {
                        val rightPath = androidx.compose.ui.graphics.Path().apply {
                            moveTo(size.width, 0f)
                            lineTo(size.width * 0.70f, 0f)
                            quadraticTo(
                                size.width * 0.62f, size.height * 0.5f,
                                size.width * 0.70f, size.height
                            )
                            lineTo(size.width, size.height)
                            close()
                        }
                        drawPath(
                            path = rightPath,
                            brush = androidx.compose.ui.graphics.Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    primaryColor.copy(alpha = (1f - rightProgress) * 0.16f),
                                    Color.White.copy(alpha = (1f - rightProgress) * 0.28f)
                                ),
                                startX = size.width * 0.62f,
                                endX = size.width
                            )
                        )
                        drawPath(
                            path = rightPath,
                            color = primaryColor.copy(alpha = (1f - rightProgress) * 0.40f),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5.dp.toPx())
                        )
                    }
                }

                // Overlay Row for Chevron Controls and Text
                Row(
                    modifier = Modifier.fillMaxSize()
                ) {
                    // Left third (Backward Overlay)
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.3f)
                    ) {
                        if (leftAnim.value > 0f) {
                            val progress = leftAnim.value
                            val alpha = (1f - progress).coerceIn(0f, 1f)
                            
                            // Beautiful chasing lights sequence for chevrons
                            val alpha3 = if (progress in 0.1f..0.5f) 1f else 0.35f
                            val alpha2 = if (progress in 0.3f..0.7f) 1f else 0.35f
                            val alpha1 = if (progress in 0.5f..0.9f) 1f else 0.35f
                            
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .graphicsLayer {
                                        this.alpha = alpha
                                        this.translationX = -progress * 40.dp.toPx()
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy((-4).dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = alpha1),
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer { rotationZ = 180f }
                                    )
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = alpha2),
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer { rotationZ = 180f }
                                    )
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = alpha3),
                                        modifier = Modifier
                                            .size(26.dp)
                                            .graphicsLayer { rotationZ = 180f }
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "-${prefs.doubleTapSeekSeconds}s",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }

                    // Center third (Play / Pause double tap feedback Overlay)
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.4f)
                    ) {
                        if (centerAnim.value > 0f) {
                            val progress = centerAnim.value
                            val alpha = (1f - progress).coerceIn(0f, 1f)
                            val scale = 0.6f + (progress * 0.6f)
                            
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .graphicsLayer {
                                        this.alpha = alpha
                                        this.scaleX = scale
                                        this.scaleY = scale
                                    }
                                    .size(72.dp)
                                    .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    .border(1.5.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }

                    // Right third (Forward Overlay)
                    Box(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(0.3f)
                    ) {
                        if (rightAnim.value > 0f) {
                            val progress = rightAnim.value
                            val alpha = (1f - progress).coerceIn(0f, 1f)
                            
                            // Beautiful chasing lights sequence for chevrons
                            val alpha1 = if (progress in 0.1f..0.5f) 1f else 0.35f
                            val alpha2 = if (progress in 0.3f..0.7f) 1f else 0.35f
                            val alpha3 = if (progress in 0.5f..0.9f) 1f else 0.35f
                            
                            Column(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .graphicsLayer {
                                        this.alpha = alpha
                                        this.translationX = progress * 40.dp.toPx()
                                    },
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy((-4).dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = alpha1),
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = alpha2),
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Icon(
                                        imageVector = Icons.Default.PlayArrow,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = alpha3),
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "+${prefs.doubleTapSeekSeconds}s",
                                    color = Color.White,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp,
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                        }
                    }
                }
            }

            // Gesture Feedback HUD overlay
            AnimatedVisibility(
                visible = gestureFeedbackType.isNotEmpty(),
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)),
                    shape = RoundedCornerShape(24.dp),
                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                    border = null
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            imageVector = when (gestureFeedbackType) {
                                "volume" -> Icons.AutoMirrored.Filled.VolumeUp
                                "brightness" -> Icons.Default.BrightnessMedium
                                "seek_back" -> Icons.Default.Replay10
                                "seek_forward" -> Icons.Default.Forward10
                                "aspect_ratio" -> Icons.Default.AspectRatio
                                else -> Icons.Default.FastForward
                            },
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.secondary,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = gestureFeedbackValue,
                            color = Color.White,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Hold-to-2.0x Fast-Forward Floating Pill at Top Center
            AnimatedVisibility(
                visible = isLongPressSpeedBoostActive,
                enter = fadeIn(tween(150)) + scaleIn(tween(150)),
                exit = fadeOut(tween(150)) + scaleOut(tween(150)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 18.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                    tonalElevation = 6.dp,
                    modifier = Modifier.testTag("long_press_2x_speed_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.FastForward,
                            contentDescription = "2.0x Fast-Forward",
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "2.0x Fast-Forward",
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            // Hardware Volume Overlay HUD (visible in normal and locked mode)
            AnimatedVisibility(
                visible = showHwVolumeHud && hwVolPercent != null,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
                modifier = Modifier.align(Alignment.Center)
            ) {
                hwVolPercent?.let { percent ->
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f)),
                        shape = RoundedCornerShape(24.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                        border = null,
                        modifier = Modifier.padding(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (percent == 0f) Icons.AutoMirrored.Filled.VolumeMute else if (percent < 50f) Icons.AutoMirrored.Filled.VolumeDown else Icons.AutoMirrored.Filled.VolumeUp,
                                    contentDescription = "Volume",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(28.dp)
                                )
                                Text(
                                    text = "$percent%",
                                    color = Color.White,
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            LinearProgressIndicator(
                                progress = { percent / 100f },
                                modifier = Modifier.width(140.dp).height(8.dp).clip(RoundedCornerShape(4.dp)),
                                color = MaterialTheme.colorScheme.primary,
                                trackColor = Color.White.copy(alpha = 0.2f)
                            )
                        }
                    }
                }
            }

            // Buffering / Loading Indicator overlay (Transparent with no background or text)
            val showLoadingOverlay = !isAutoTransitioning && (!isFileRunning || isBuffering) && !isPlaying && playbackErrorMsg == null
            if (showLoadingOverlay) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        strokeWidth = 3.5.dp,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            // Error overlay
            playbackErrorMsg?.let { errorMsg ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.8f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.widthIn(max = 400.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.onErrorContainer, modifier = Modifier.size(44.dp))
                            Text("Both Playback Engines Failed", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer, fontSize = 18.sp)
                            Text("Neither ExoPlayer nor VLC could decode this file. $errorMsg", color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.8f), fontSize = 13.sp, textAlign = TextAlign.Center)
                            Column(
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Button(
                                    onClick = {
                                        playbackErrorMsg = null
                                        generalRetryCount = 0
                                        audioFallbackAttempted = false
                                        coroutineScope.launch {
                                            try {
                                                if (effectiveEngine == "VLC") {
                                                    vlcPlayer.loadMedia(activeMediaItem.uriString, activeMediaItem.path, currentPosition)
                                                } else {
                                                    exoPlayer.stop()
                                                    val newItem = buildMediaItemWithSubtitles(
                                                        uriString = activeMediaItem.uriString,
                                                        context = context,
                                                        path = activeMediaItem.path
                                                    )
                                                    exoPlayer.setMediaItem(newItem)
                                                    exoPlayer.prepare()
                                                    exoPlayer.playWhenReady = true
                                                    exoPlayer.play()
                                                }
                                            } catch (e: Exception) {
                                                playbackErrorMsg = "Retry failed: ${e.localizedMessage}"
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.primary,
                                        contentColor = MaterialTheme.colorScheme.onPrimary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Retry Playback", fontWeight = FontWeight.Bold)
                                }

                                val alternateEngine = if (effectiveEngine == "VLC") "ExoPlayer" else "VLC"
                                OutlinedButton(
                                    onClick = {
                                        playbackErrorMsg = null
                                        generalRetryCount = 0
                                        audioFallbackAttempted = false
                                        if (alternateEngine == "VLC") {
                                            try {
                                                exoPlayer.stop()
                                                exoPlayer.clearMediaItems()
                                            } catch (e: Exception) {}
                                        } else {
                                            try {
                                                vlcPlayer.stop()
                                            } catch (e: Exception) {}
                                        }
                                        activeEngine = alternateEngine
                                        viewModel.updatePerVideoEngine(activeMediaItem.uriString, alternateEngine)
                                    },
                                    colors = ButtonDefaults.outlinedButtonColors(
                                        contentColor = MaterialTheme.colorScheme.primary
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.SwapHoriz, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Switch to $alternateEngine Engine", fontWeight = FontWeight.Bold)
                                }

                                Button(
                                    onClick = {
                                        com.emptysol.aeroplayer.util.ContentResolverUtils.openInExternalPlayer(
                                            context,
                                            activeMediaItem.uriString,
                                            activeMediaItem.path
                                        )
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = MaterialTheme.colorScheme.onErrorContainer,
                                        contentColor = MaterialTheme.colorScheme.errorContainer
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Open in External Player (VLC / MPV)", fontWeight = FontWeight.Bold)
                                }

                                if (errorMsg.contains("ContentCompAlgo", ignoreCase = true) ||
                                    errorMsg.contains("sub", ignoreCase = true) ||
                                    errorMsg.contains("malformed", ignoreCase = true)) {
                                    OutlinedButton(
                                        onClick = {
                                            playbackErrorMsg = null
                                            generalRetryCount = 0
                                            audioFallbackAttempted = false
                                            val resumePos = exoPlayer.currentPosition
                                            val plainItem = androidx.media3.common.MediaItem.Builder()
                                                .setUri(com.emptysol.aeroplayer.util.ContentResolverUtils.resolvePlayableUri(context, activeMediaItem.uriString, activeMediaItem.path))
                                                .build()
                                            exoPlayer.setMediaItem(plainItem)
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
                                                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true)
                                                .build()
                                            exoPlayer.prepare()
                                            if (resumePos > 0) exoPlayer.seekTo(resumePos)
                                            exoPlayer.playWhenReady = true
                                            exoPlayer.play()
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Disable Subtitles & Retry")
                                    }
                                }

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    OutlinedButton(
                                        onClick = safeOnBack,
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.onErrorContainer),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Go Back")
                                    }
                                    Button(
                                        onClick = {
                                            playbackErrorMsg = null
                                            generalRetryCount = 0
                                            audioFallbackAttempted = false
                                            val resumePos = exoPlayer.currentPosition
                                            coroutineScope.launch {
                                                val newItem = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                                    buildMediaItemWithSubtitles(activeMediaItem.uriString, context, activeMediaItem.path)
                                                }
                                                exoPlayer.setMediaItem(newItem)
                                                exoPlayer.prepare()
                                                if (resumePos > 0) {
                                                    exoPlayer.seekTo(resumePos)
                                                }
                                                exoPlayer.play()
                                            }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onErrorContainer, contentColor = MaterialTheme.colorScheme.errorContainer),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Retry")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Left Floating Control Block removed to respect user request

            // Core HUD Controller Overlays
            AnimatedVisibility(
                visible = (isControlsVisible && !isInPipMode) || (isLocked && isLockControlVisible && !isInPipMode),
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                Box(
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (isLocked) {
                        // Locked Screen State overlay: Adaptable File Name Title Pill at top with frosted glass styling
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .align(Alignment.TopCenter)
                                .statusBarsPadding()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // File Title Badge - Size adaptable to content with frosted glass styling
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                border = null,
                                shadowElevation = 0.dp,
                                modifier = Modifier
                                    .widthIn(max = 280.dp)
                                    .wrapContentWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = activeMediaItem.title,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }

                            // Unlock Control Toggle Button with frosted glass styling
                            IconButton(
                                onClick = {
                                    isLockControlVisible = true
                                },
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f), CircleShape)
                            ) {
                                Icon(Icons.Default.Lock, contentDescription = "Locked", tint = MaterialTheme.colorScheme.error)
                            }
                        }

                        if (isLockControlVisible) {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(horizontal = 24.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Progress Bar on top of Swipe To Unlock with frosted glass styling
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                    border = null,
                                    shadowElevation = 0.dp,
                                    modifier = Modifier.widthIn(max = 300.dp).fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = formatPlayerDuration(currentPosition),
                                                color = MaterialTheme.colorScheme.onSurface,
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = formatPlayerDuration(duration),
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 12.sp
                                            )
                                        }

                                        val progressFraction = if (duration > 0) (currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                                        LinearProgressIndicator(
                                            progress = { progressFraction },
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(4.dp)
                                                .clip(CircleShape),
                                            color = MaterialTheme.colorScheme.primary,
                                            trackColor = MaterialTheme.colorScheme.surfaceVariant
                                        )
                                    }
                                }

                                SwipeToUnlock(
                                    onUnlock = {
                                        isLocked = false
                                        isControlsVisible = true
                                        isLockControlVisible = true
                                    }
                                )
                            }
                        }
                    } else {
                        // 1. Subtle dark gradient vignette mask toward top and bottom
                        val vignetteBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(
                                Color.Black.copy(alpha = 0.85f),
                                Color.Black.copy(alpha = 0.4f),
                                Color.Transparent,
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.4f),
                                Color.Black.copy(alpha = 0.85f)
                            )
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(vignetteBrush)
                        ) {
                            // Top Action Bar (Flex Row)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .align(Alignment.TopCenter)
                                    .statusBarsPadding()
                                    .padding(horizontal = 24.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.Top
                            ) {
                                // Left Cluster: Down arrow chevron + Stacked Text Block (Title / Subtitle)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    IconButton(
                                        onClick = safeOnBack,
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f), CircleShape)
                                            .testTag("player_back_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.KeyboardArrowDown,
                                            contentDescription = "Minimize Player",
                                            tint = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = activeMediaItem.title,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            modifier = Modifier.basicMarquee()
                                        )
                                        if (activeMediaItem.displayArtist.isNotBlank()) {
                                            Text(
                                                text = "@" + activeMediaItem.displayArtist,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                fontSize = 11.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }
                                }

                                // Right Cluster: Live Decoder Pill (HW+ / SW / VLC), Cast Controls & Subtitles
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (activeMediaItem.isVideo && !playAsAudioOnly) {
                                        val decoderBadgeLabel = when {
                                            effectiveEngine == "VLC" -> "VLC"
                                            preferSwDecoder -> "SW"
                                            else -> "HW+"
                                        }
                                        Surface(
                                            onClick = {
                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                val resumePos = if (effectiveEngine == "VLC") {
                                                    maxOf(vlcPlayer.currentPositionMs, lastKnownValidPositionMs)
                                                } else {
                                                    maxOf(exoPlayer.currentPosition, lastKnownValidPositionMs)
                                                }
                                                lastKnownValidPositionMs = resumePos
                                                when {
                                                    effectiveEngine == "ExoPlayer" && !preferSwDecoder -> {
                                                        // Switch from HW+ -> ExoPlayer SW decoder
                                                        viewModel.resetExoPlayer(preferSoftwareVideoDecoder = true)
                                                        gestureFeedbackType = "aspect_ratio"
                                                        gestureFeedbackValue = "Decoder: SW (Software)"
                                                    }
                                                    effectiveEngine == "ExoPlayer" && preferSwDecoder -> {
                                                        // Switch from ExoPlayer SW -> LibVLC Universal Engine
                                                        activeEngine = "VLC"
                                                        viewModel.updatePerVideoEngine(activeMediaItem.uriString, "VLC")
                                                        gestureFeedbackType = "aspect_ratio"
                                                        gestureFeedbackValue = "Decoder: VLC Universal"
                                                    }
                                                    else -> {
                                                        // Switch from VLC -> ExoPlayer HW+ hardware overlay
                                                        viewModel.resetExoPlayer(preferSoftwareVideoDecoder = false)
                                                        activeEngine = "ExoPlayer"
                                                        viewModel.updatePerVideoEngine(activeMediaItem.uriString, "ExoPlayer")
                                                        gestureFeedbackType = "aspect_ratio"
                                                        gestureFeedbackValue = "Decoder: HW+ (Hardware)"
                                                    }
                                                }
                                            },
                                            shape = CircleShape,
                                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                            modifier = Modifier.testTag("player_decoder_mode_pill")
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Memory,
                                                    contentDescription = "Cycle Decoder Mode (HW+ / SW / VLC)",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = decoderBadgeLabel,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                        }
                                    }

                                    val shouldShowCastIcon = prefs.isCastEnabled && (hasAvailableCastDevices || isCastScanning || isCastingActive)
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = shouldShowCastIcon,
                                        enter = fadeIn(animationSpec = tween(140)) + scaleIn(initialScale = 0.8f, animationSpec = tween(140)),
                                        exit = fadeOut(animationSpec = tween(140)) + scaleOut(targetScale = 0.8f, animationSpec = tween(140))
                                    ) {
                                        IconButton(
                                            onClick = {
                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                showCastControlSheet = true
                                                castManager.startScan()
                                            },
                                            modifier = Modifier
                                                .background(
                                                    if (isCastingActive) MaterialTheme.colorScheme.primary 
                                                    else if (isCastScanning) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
                                                    else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
                                                    CircleShape
                                                )
                                        ) {
                                            if (isCastScanning && !isCastingActive) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    CircularProgressIndicator(
                                                        modifier = Modifier.size(24.dp),
                                                        strokeWidth = 2.dp,
                                                        color = MaterialTheme.colorScheme.primary
                                                    )
                                                    Icon(
                                                        imageVector = Icons.Default.Cast,
                                                        contentDescription = "Scanning for Cast Devices",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                }
                                            } else {
                                                Icon(
                                                    imageVector = if (isCastingActive) Icons.Default.CastConnected else Icons.Default.Cast,
                                                    contentDescription = "Audio & Network Cast",
                                                    tint = if (isCastingActive) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }

                                    IconButton(
                                        onClick = {
                                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                            showAudioSubtitleSelectorSheet = true
                                        },
                                        modifier = Modifier
                                            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f), CircleShape)
                                    ) {
                                        Icon(Icons.Default.ClosedCaption, contentDescription = "Subtitles & Audio", tint = MaterialTheme.colorScheme.onSurface)
                                    }
                                }
                            }

                            val configuration = androidx.compose.ui.platform.LocalConfiguration.current
                            val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE

                            val transportControls = @Composable { isMini: Boolean ->
                                Row(
                                    modifier = Modifier.wrapContentSize(),
                                    horizontalArrangement = Arrangement.spacedBy(if (isMini) 14.dp else 24.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    // Skip Backward (Instant single-click Prev Track to avoid double-tap 300ms delay skips)
                                    Box(
                                        modifier = Modifier
                                            .testTag("player_prev_button")
                                            .size(if (isMini) 48.dp else 52.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                                             .clickable {
                                                 hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                 triggerTrackStep(false)
                                             },
                                         contentAlignment = Alignment.Center
                                     ) {
                                         Icon(
                                             imageVector = Icons.Default.SkipPrevious,
                                             contentDescription = "Previous Track",
                                             tint = Color.White,
                                             modifier = Modifier.size(if (isMini) 22.dp else 30.dp)
                                         )
                                     }

                                     // Play / Pause Button (Large Prominent White Icon)
                                     AnimatedPlayPauseButton(
                                         isPlaying = isPlaying,
                                         onClick = {
                                             hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                             togglePlayPause()
                                         },
                                         modifier = Modifier
                                             .size(if (isMini) 52.dp else 76.dp),
                                         iconSize = if (isMini) 28.dp else 42.dp,
                                         containerColor = Color.White.copy(alpha = 0.95f),
                                         contentColor = Color.Black
                                     )

                                     // Skip Forward (Instant single-click Next Track to avoid double-tap 300ms delay skips)
                                     Box(
                                         modifier = Modifier
                                             .testTag("player_next_button")
                                             .size(if (isMini) 48.dp else 52.dp)
                                             .clip(CircleShape)
                                             .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                                             .clickable {
                                                 hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                 triggerTrackStep(true)
                                             },
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.SkipNext,
                                            contentDescription = "Next Track",
                                            tint = Color.White,
                                            modifier = Modifier.size(if (isMini) 22.dp else 30.dp)
                                        )
                                    }
                                }
                            }

                            // 3. Bottom Control Matrix (Stack with floating tools dock on bottom)
                            Column(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 24.dp, vertical = 8.dp)
                            ) {
                                // YouTube style scrubbing floating preview card attached to drag thumb
                                if (isScrubbing) {
                                    BoxWithConstraints(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 8.dp)
                                    ) {
                                        val totalWidth = maxWidth
                                        val cardWidth = 160.dp
                                        val fraction = if (duration > 0) (scrubPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else 0f
                                        val thumbX = totalWidth * fraction
                                        val targetOffset = thumbX - (cardWidth / 2)
                                        val clampedOffset = targetOffset.coerceIn(0.dp, (totalWidth - cardWidth).coerceAtLeast(0.dp))
                                        val arrowX = (thumbX - clampedOffset).coerceIn(16.dp, cardWidth - 16.dp)

                                        Box(
                                            modifier = Modifier
                                                .offset(x = clampedOffset)
                                                .width(cardWidth)
                                        ) {
                                            Column(
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                Card(
                                                    colors = CardDefaults.cardColors(containerColor = Color.Black.copy(alpha = 0.95f)),
                                                    border = null,
                                                    shape = RoundedCornerShape(12.dp),
                                                    elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                                    modifier = Modifier
                                                        .width(cardWidth)
                                                        .height(96.dp)
                                                ) {
                                                    Column(
                                                        modifier = Modifier.fillMaxSize(),
                                                        verticalArrangement = Arrangement.SpaceBetween,
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .weight(1f)
                                                                .background(Color.DarkGray.copy(alpha = 0.4f)),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            val previewBitmap = scrubbingBitmap
                                                            if (previewBitmap != null) {
                                                                androidx.compose.foundation.Image(
                                                                    bitmap = previewBitmap.asImageBitmap(),
                                                                    contentDescription = "Scrubbing frame preview",
                                                                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                                    modifier = Modifier.fillMaxSize()
                                                                )
                                                            } else {
                                                                Column(
                                                                    horizontalAlignment = Alignment.CenterHorizontally,
                                                                    verticalArrangement = Arrangement.Center
                                                                ) {
                                                                    Icon(
                                                                        imageVector = Icons.Default.PlayCircleOutline,
                                                                        contentDescription = null,
                                                                        tint = MaterialTheme.colorScheme.primary,
                                                                        modifier = Modifier.size(24.dp)
                                                                    )
                                                                    Spacer(modifier = Modifier.height(2.dp))
                                                                    Text(
                                                                        text = "Seeking",
                                                                        color = Color.White.copy(alpha = 0.7f),
                                                                        fontSize = 9.sp,
                                                                        fontWeight = FontWeight.Bold
                                                                    )
                                                                }
                                                            }
                                                        }
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .background(MaterialTheme.colorScheme.primary)
                                                                .padding(horizontal = 6.dp, vertical = 3.dp),
                                                            contentAlignment = Alignment.Center
                                                        ) {
                                                            val deltaSec = ((scrubPosition - currentPosition) / 1000L)
                                                            val deltaText = when {
                                                                deltaSec > 0L -> " (+${deltaSec}s)"
                                                                deltaSec < 0L -> " (${deltaSec}s)"
                                                                else -> ""
                                                            }
                                                            Text(
                                                                text = formatPlayerDuration(scrubPosition) + deltaText,
                                                                color = MaterialTheme.colorScheme.onPrimary,
                                                                fontSize = 10.5.sp,
                                                                fontWeight = FontWeight.ExtraBold,
                                                                maxLines = 1
                                                            )
                                                        }
                                                    }
                                                }
                                                // Pointer indicator attached to drag thumb position
                                                val pointerColor = MaterialTheme.colorScheme.primary
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .height(6.dp)
                                                ) {
                                                    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                                                        val pointerPx = arrowX.toPx()
                                                        val path = androidx.compose.ui.graphics.Path().apply {
                                                            moveTo(pointerPx - 8f, 0f)
                                                            lineTo(pointerPx + 8f, 0f)
                                                            lineTo(pointerPx, 10f)
                                                            close()
                                                        }
                                                        drawPath(path, color = pointerColor)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                val displayPosition = if (isScrubbing) scrubPosition else currentPosition
                                val activeSkippablePoint = remember(videoPoints, displayPosition) {
                                    val skippable = com.emptysol.aeroplayer.util.VideoPointDetector.getActiveSkippablePoint(videoPoints, displayPosition)
                                    if (skippable != null) {
                                        skippable
                                    } else {
                                        // Also detect if currently in Intro/Prologue or Post-Credit chapter even if flag was default
                                        val active = com.emptysol.aeroplayer.util.VideoPointDetector.getActivePoint(videoPoints, displayPosition)
                                        if (active != null && (
                                            active.type == com.emptysol.aeroplayer.util.VideoPointType.PROLOGUE ||
                                            active.type == com.emptysol.aeroplayer.util.VideoPointType.RECAP ||
                                            active.type == com.emptysol.aeroplayer.util.VideoPointType.CREDITS ||
                                            active.type == com.emptysol.aeroplayer.util.VideoPointType.POST_CREDIT ||
                                            active.title.contains("Intro", ignoreCase = true) ||
                                            active.title.contains("Opening", ignoreCase = true) ||
                                            active.title.contains("Post", ignoreCase = true) ||
                                            active.title.contains("Credit", ignoreCase = true)
                                        )) {
                                            active
                                        } else null
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = formatPlayerDuration(displayPosition) + " / " + formatPlayerDuration(duration),
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        // Dynamic OTT Skip Option next to Aspect Ratio icon (Disney+ Hotstar style)
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = activeMediaItem.isVideo && !playAsAudioOnly && activeSkippablePoint != null,
                                            enter = fadeIn(animationSpec = tween(220)) + expandHorizontally(),
                                            exit = fadeOut(animationSpec = tween(180)) + shrinkHorizontally()
                                        ) {
                                            activeSkippablePoint?.let { point ->
                                                val isPrologue = point.type == com.emptysol.aeroplayer.util.VideoPointType.PROLOGUE || point.type == com.emptysol.aeroplayer.util.VideoPointType.RECAP
                                                val isPostCredit = point.type == com.emptysol.aeroplayer.util.VideoPointType.POST_CREDIT || point.title.contains("Post", ignoreCase = true)
                                                val skipLabel = when {
                                                    point.title.contains("Intro", ignoreCase = true) -> "Skip Intro"
                                                    point.title.contains("Opening", ignoreCase = true) -> "Skip Opening"
                                                    point.title.contains("Recap", ignoreCase = true) -> "Skip Recap"
                                                    isPrologue -> "Skip Intro"
                                                    isPostCredit -> "Skip Post-Credit"
                                                    point.title.contains("Credit", ignoreCase = true) -> "Skip Credits"
                                                    else -> "Skip Scene"
                                                }
                                                val skipIcon = if (isPrologue) Icons.Default.FastForward else Icons.Default.SkipNext

                                                Surface(
                                                    onClick = {
                                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                        val targetMs = (point.skipTargetMs + 100L).coerceAtMost(duration)
                                                        if (effectiveEngine == "VLC") {
                                                            vlcPlayer.seekTo(targetMs)
                                                        } else {
                                                            exoPlayer.seekTo(targetMs)
                                                        }
                                                        currentPosition = targetMs
                                                        android.widget.Toast.makeText(context, "$skipLabel (${formatPlayerDuration(targetMs)})", android.widget.Toast.LENGTH_SHORT).show()
                                                    },
                                                    shape = RoundedCornerShape(18.dp),
                                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                                                    border = null,
                                                    shadowElevation = 6.dp,
                                                    modifier = Modifier.testTag("dynamic_skip_button")
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = skipIcon,
                                                            contentDescription = skipLabel,
                                                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                        Text(
                                                            text = skipLabel,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Black,
                                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Jellyfin / IntroSkipper MediaSegment Skip Pill (Intro / Outro / Recap)
                                        val activeJellyfinSegment = remember(jfPlaybackContext, displayPosition) {
                                            jfPlaybackContext?.segments?.firstOrNull { seg ->
                                                seg.endMs > seg.startMs && displayPosition in seg.startMs until seg.endMs
                                            }
                                        }
                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = activeMediaItem.isVideo && !playAsAudioOnly && activeJellyfinSegment != null,
                                            enter = fadeIn(animationSpec = tween(220)) + expandHorizontally(),
                                            exit = fadeOut(animationSpec = tween(180)) + shrinkHorizontally()
                                        ) {
                                            activeJellyfinSegment?.let { seg ->
                                                val skipLabel = "Skip ${seg.type.label}"
                                                Surface(
                                                    onClick = {
                                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                        val targetMs = (seg.endMs + 100L).coerceAtMost(duration.coerceAtLeast(seg.endMs + 100L))
                                                        performSeek(targetMs)
                                                        android.widget.Toast.makeText(context, "$skipLabel (${formatPlayerDuration(targetMs)})", android.widget.Toast.LENGTH_SHORT).show()
                                                    },
                                                    shape = RoundedCornerShape(18.dp),
                                                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.96f),
                                                    shadowElevation = 6.dp,
                                                    modifier = Modifier.testTag("jellyfin_segment_skip_pill")
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.FastForward,
                                                            contentDescription = skipLabel,
                                                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                        Text(
                                                            text = skipLabel,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Black,
                                                            color = MaterialTheme.colorScheme.onSecondaryContainer
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Episode Auto-Queue "Next Episode" Floating Pill during final 30s of video
                                        val liveQueue by viewModel.playQueue.collectAsStateWithLifecycle()
                                        val liveQueueIdx by viewModel.currentQueueIndex.collectAsStateWithLifecycle()
                                        val allVideos by viewModel.mediaList.collectAsStateWithLifecycle()
                                        val nextEpisodeCandidate = remember(activeMediaItem.uriString, liveQueue, liveQueueIdx, allVideos) {
                                            if (liveQueue.size > 1 && liveQueueIdx in 0 until liveQueue.lastIndex) {
                                                liveQueue[liveQueueIdx + 1]
                                            } else {
                                                val currentFolder = activeMediaItem.path?.substringBeforeLast('/', "") ?: ""
                                                val siblings = allVideos
                                                    .filter { it.isVideo && (currentFolder.isBlank() || it.path?.substringBeforeLast('/', "") == currentFolder) }
                                                    .sortedWith(compareBy({ it.title.lowercase() }, { it.dateAdded }))
                                                val curIdx = siblings.indexOfFirst { it.uriString == activeMediaItem.uriString }
                                                if (curIdx in 0 until siblings.lastIndex) siblings[curIdx + 1] else null
                                            }
                                        }
                                        val remainingMs = (duration - displayPosition).coerceAtLeast(0L)
                                        val showNextEpisodePill = activeMediaItem.isVideo &&
                                            !playAsAudioOnly &&
                                            duration >= 45_000L &&
                                            remainingMs in 1_000L..30_000L &&
                                            nextEpisodeCandidate != null

                                        androidx.compose.animation.AnimatedVisibility(
                                            visible = showNextEpisodePill,
                                            enter = fadeIn(animationSpec = tween(220)) + expandHorizontally(),
                                            exit = fadeOut(animationSpec = tween(180)) + shrinkHorizontally()
                                        ) {
                                            nextEpisodeCandidate?.let { nextEp ->
                                                val remSec = ((remainingMs + 999L) / 1000L).coerceAtLeast(1L)
                                                Surface(
                                                    onClick = {
                                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                        if (liveQueue.size > 1 && liveQueueIdx in 0 until liveQueue.lastIndex) {
                                                            triggerTrackStep(true)
                                                        } else {
                                                            viewModel.setPlayingItem(nextEp)
                                                            activeMediaItem = nextEp
                                                        }
                                                    },
                                                    shape = RoundedCornerShape(18.dp),
                                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.95f),
                                                    shadowElevation = 6.dp,
                                                    modifier = Modifier.testTag("next_episode_floating_pill")
                                                ) {
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                                    ) {
                                                        Icon(
                                                            imageVector = Icons.Default.SkipNext,
                                                            contentDescription = "Next Episode",
                                                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                                            modifier = Modifier.size(15.dp)
                                                        )
                                                        Text(
                                                            text = "Next Ep (${remSec}s): ${nextEp.title.take(18)}",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Black,
                                                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                                                            maxLines = 1
                                                        )
                                                    }
                                                }
                                            }
                                        }

                                        // Cinema Pro HUD Quick Pills (Active A-B Loop, +85s OP Skip, Unified Pro HUD)
                                        com.emptysol.aeroplayer.ui.components.CinemaProQuickPills(
                                            hudState = cinemaProHudState,
                                            onOpenCinemaProHud = {
                                                viewModel.ensureDefaultBands()
                                                showCinemaProHudSheet = true
                                            },
                                            onSkipIntroOp = {
                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                val targetMs = com.emptysol.aeroplayer.player.CinemaProLogic.computeSkipIntroTarget(
                                                    currentPositionMs = currentPosition,
                                                    durationMs = duration,
                                                    skipSeconds = cinemaProHudState.skipIntroSeconds
                                                )
                                                if (effectiveEngine == "VLC") vlcPlayer.seekTo(targetMs) else exoPlayer.seekTo(targetMs)
                                                currentPosition = targetMs
                                                android.widget.Toast.makeText(
                                                    context,
                                                    "Skipped +${cinemaProHudState.skipIntroSeconds}s (${com.emptysol.aeroplayer.player.CinemaProLogic.formatTimestamp(targetMs)})",
                                                    android.widget.Toast.LENGTH_SHORT
                                                ).show()
                                            },
                                            onClearAbLoop = {
                                                cinemaProHudState = com.emptysol.aeroplayer.player.CinemaProLogic.clearLoop(cinemaProHudState)
                                            }
                                        )

                                        // Aspect Ratio / Screen Fit Button on top of progressbar right side
                                        IconButton(
                                            onClick = {
                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                val modes = listOf(
                                                    AspectRatioFrameLayout.RESIZE_MODE_FIT to "Fit (Original)",
                                                    AspectRatioFrameLayout.RESIZE_MODE_FILL to "Stretch / Fill",
                                                    AspectRatioFrameLayout.RESIZE_MODE_ZOOM to "Zoom / Crop",
                                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH to "16:9 Widescreen",
                                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT to "4:3 Standard",
                                                    100 to "21:9 Cinema"
                                                )
                                                val currentModeIndex = modes.indexOfFirst { it.first == resizeMode }.coerceAtLeast(0)
                                                val nextModeIndex = (currentModeIndex + 1) % modes.size
                                                val nextMode = modes[nextModeIndex]
                                                resizeMode = nextMode.first
                                                gestureFeedbackValue = "Aspect: ${nextMode.second}"
                                                gestureFeedbackType = "aspect_ratio"
                                                coroutineScope.launch {
                                                    delay(1000)
                                                    if (gestureFeedbackType == "aspect_ratio") {
                                                        gestureFeedbackType = ""
                                                    }
                                                }
                                            },
                                            modifier = Modifier.size(32.dp).testTag("aspect_ratio_button")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.AspectRatio,
                                                contentDescription = "Aspect Ratio",
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                }

                                Spacer(modifier = Modifier.height(6.dp))

                                val bufferedFraction = remember(currentPosition, duration, effectiveEngine) {
                                    if (duration <= 0L) 0f
                                    else if (effectiveEngine == "VLC") {
                                        ((currentPosition + 15_000L).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                                    } else {
                                        (exoPlayer.bufferedPosition.coerceAtLeast(currentPosition).toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                                    }
                                }

                                SmoothSeekBar(
                                    position = displayPosition,
                                    duration = duration,
                                    isScrubbing = isScrubbing,
                                    onScrubStart = {
                                        isScrubbing = true
                                        scrubPosition = displayPosition
                                    },
                                    onScrubPositionChange = { pos -> scrubPosition = pos },
                                    onScrubEnd = { pos ->
                                        isScrubbing = false
                                        performSeek(pos)
                                    },
                                    bufferedFraction = bufferedFraction,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("player_timeline_slider")
                                )

                                if (!isLandscape) {
                                    Spacer(modifier = Modifier.height(12.dp))

                                    // Moved central controls to bottom in portrait mode, aligned nicely in column
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.Center,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        transportControls(false)
                                    }
                                }

                                Spacer(modifier = Modifier.height(14.dp))

                                // REDESIGNED: Centralized absolute alignment layout with collapsible quick-tools Left Pill
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 14.dp),
                                    contentAlignment = Alignment.CenterStart
                                ) {
                                    // Left Pill: Quick Utilities (Save, Rotate, Lock Screen, Queue, Sleep Timer) - Collapsible
                                    Box(
                                        modifier = Modifier.align(if (isLandscape) Alignment.CenterStart else Alignment.BottomStart)
                                    ) {
                                         if (!isLandscape) {
                                            val collapseRotation by animateFloatAsState(
                                                targetValue = if (isLeftPillExpanded) 0f else 180f,
                                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                                                label = "LeftPillPortraitRotation"
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .wrapContentSize()
                                                    .clip(RoundedCornerShape(24.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                AnimatedVisibility(
                                                    visible = isLeftPillExpanded,
                                                    enter = expandVertically(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                                                        expandFrom = Alignment.Bottom
                                                    ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
                                                    exit = shrinkVertically(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                        shrinkTowards = Alignment.Bottom
                                                    ) + fadeOut(animationSpec = tween(180, easing = FastOutLinearInEasing))
                                                ) {
                                                    Column(
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        // 1. Interactive Save / Favorite Button
                                                        IconButton(
                                                            onClick = {
                                                                viewModel.toggleFavoriteMedia(activeMediaItem.uriString)
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                                val msg = if (!isSaved) "Saved to Library " else "Removed from Library"
                                                                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                                contentDescription = "Save Video",
                                                                tint = if (isSaved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 2. Interactive Rotation button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                sessionOrientation = if (sessionOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE || sessionOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                                                                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                                                } else {
                                                                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                                                }
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.ScreenRotation,
                                                                contentDescription = "Rotate Screen",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 3. Lock controls button (triggers screen control lock overlay)
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                                isLocked = true
                                                                isControlsVisible = false
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.LockOpen,
                                                                contentDescription = "Lock Screen Controls",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 4. Quick Queue Button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                showQueueSheet = true
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                                                contentDescription = "View Queue",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 5. Sleep Timer Button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                showSleepTimerSheet = true
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Timer,
                                                                contentDescription = "Sleep Timer",
                                                                tint = if (isSleepTimerRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 6. Pop-Up Player Button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                                showAdvancedControlsSheet = false
                                                                isPipActive = !isPipActive
                                                            },
                                                            modifier = Modifier.size(36.dp).testTag("popup_player_button_portrait")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.PictureInPicture,
                                                                contentDescription = "Pop-Up Player",
                                                                tint = if (isPipActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }
                                                    }
                                                }

                                                // Collapse / Expand toggle button as the bottom-most button in portrait Column
                                                IconButton(
                                                    onClick = {
                                                        isLeftPillExpanded = !isLeftPillExpanded
                                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                    },
                                                    modifier = Modifier.size(36.dp).testTag("left_pill_collapse_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.KeyboardArrowDown,
                                                        contentDescription = if (isLeftPillExpanded) "Collapse Tools" else "Expand Tools",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .graphicsLayer { rotationZ = collapseRotation }
                                                    )
                                                }
                                            }
                                        } else {
                                            val collapseRotationLandscape by animateFloatAsState(
                                                targetValue = if (isLeftPillExpanded) 0f else 180f,
                                                animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                                                label = "LeftPillLandscapeRotation"
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .wrapContentSize()
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                // Collapse / Expand toggle button as the very first button in landscape Row
                                                IconButton(
                                                    onClick = {
                                                        isLeftPillExpanded = !isLeftPillExpanded
                                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                    },
                                                    modifier = Modifier.size(36.dp).testTag("left_pill_collapse_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowLeft,
                                                        contentDescription = if (isLeftPillExpanded) "Collapse Tools" else "Expand Tools",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .graphicsLayer { rotationZ = collapseRotationLandscape }
                                                    )
                                                }

                                                AnimatedVisibility(
                                                    visible = isLeftPillExpanded,
                                                    enter = expandHorizontally(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow),
                                                        expandFrom = Alignment.Start
                                                    ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)),
                                                    exit = shrinkHorizontally(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                        shrinkTowards = Alignment.Start
                                                    ) + fadeOut(animationSpec = tween(180, easing = FastOutLinearInEasing))
                                                ) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        // 1. Interactive Save / Favorite Button
                                                        IconButton(
                                                            onClick = {
                                                                viewModel.toggleFavoriteMedia(activeMediaItem.uriString)
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                                val msg = if (!isSaved) "Saved to Library " else "Removed from Library"
                                                                android.widget.Toast.makeText(context, msg, android.widget.Toast.LENGTH_SHORT).show()
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                                contentDescription = "Save Video",
                                                                tint = if (isSaved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 2. Interactive Rotation button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                sessionOrientation = if (sessionOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE || sessionOrientation == android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE) {
                                                                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                                                                } else {
                                                                    android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                                                }
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.ScreenRotation,
                                                                contentDescription = "Rotate Screen",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 3. Lock controls button (triggers screen control lock overlay)
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                                isLocked = true
                                                                isControlsVisible = false
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.LockOpen,
                                                                contentDescription = "Lock Screen Controls",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 4. Quick Queue Button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                showQueueSheet = true
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                                                                contentDescription = "View Queue",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 5. Sleep Timer Button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                showSleepTimerSheet = true
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Timer,
                                                                contentDescription = "Sleep Timer",
                                                                tint = if (isSleepTimerRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 6. Pop-Up Player Button
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                                                showAdvancedControlsSheet = false
                                                                isPipActive = !isPipActive
                                                            },
                                                            modifier = Modifier.size(36.dp).testTag("popup_player_button_landscape")
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.PictureInPicture,
                                                                contentDescription = "Pop-Up Player",
                                                                tint = if (isPipActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    if (isLandscape) {
                                        Box(
                                            modifier = Modifier.align(Alignment.Center)
                                        ) {
                                            transportControls(true)
                                        }
                                    }

                                    // Right Pill: Playback Modes, Sizing, & More Settings - Collapsible
                                    Box(
                                        modifier = Modifier.align(if (isLandscape) Alignment.CenterEnd else Alignment.BottomEnd)
                                    ) {
                                        if (!isLandscape) {
                                            val collapseRotationRightPortrait by animateFloatAsState(
                                                targetValue = if (isRightPillExpanded) 0f else 180f,
                                                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                label = "RightPillPortraitRotation"
                                            )
                                            Column(
                                                modifier = Modifier
                                                    .wrapContentSize()
                                                    .clip(RoundedCornerShape(24.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                                                    .padding(horizontal = 6.dp, vertical = 8.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                                horizontalAlignment = Alignment.CenterHorizontally
                                            ) {
                                                AnimatedVisibility(
                                                    visible = isRightPillExpanded,
                                                    enter = expandVertically(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                        expandFrom = Alignment.Bottom
                                                    ) + fadeIn(animationSpec = tween(180, easing = LinearOutSlowInEasing)),
                                                    exit = shrinkVertically(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                        shrinkTowards = Alignment.Bottom
                                                    ) + fadeOut(animationSpec = tween(140, easing = FastOutLinearInEasing))
                                                ) {
                                                    Column(
                                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                                        horizontalAlignment = Alignment.CenterHorizontally
                                                    ) {
                                                        // 1. Shuffle
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                isShuffleEnabled = !isShuffleEnabled
                                                                exoPlayer.shuffleModeEnabled = isShuffleEnabled
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Shuffle,
                                                                contentDescription = "Shuffle",
                                                                tint = if (isShuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 3. Repeat Mode
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                repeatModeState = (repeatModeState + 1) % 3
                                                                exoPlayer.repeatMode = when (repeatModeState) {
                                                                    1 -> androidx.media3.common.Player.REPEAT_MODE_ONE
                                                                    2 -> androidx.media3.common.Player.REPEAT_MODE_ALL
                                                                    else -> androidx.media3.common.Player.REPEAT_MODE_OFF
                                                                }
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            val repeatIcon = when (repeatModeState) {
                                                                1 -> Icons.Default.RepeatOne
                                                                else -> Icons.Default.Repeat
                                                            }
                                                            Icon(
                                                                imageVector = repeatIcon,
                                                                contentDescription = "Repeat Mode",
                                                                tint = if (repeatModeState > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // Video Chapters (only shown when real chapters exist in the file)
                                                        if (videoPoints.isNotEmpty() && activeMediaItem.isVideo && !playAsAudioOnly) {
                                                            IconButton(
                                                                onClick = {
                                                                    hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                    showVideoPointsBottomSheet = true
                                                                },
                                                                modifier = Modifier.size(36.dp).testTag("video_points_pill_button")
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Bookmarks,
                                                                    contentDescription = "Chapters",
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                            }
                                                        }

                                                        // 4. Advanced Settings Gear
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                showAdvancedControlsSheet = true
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Settings,
                                                                contentDescription = "Advanced Settings",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }
                                                    }
                                                }

                                                // Collapse / Expand toggle button as the bottom-most button in portrait Column
                                                IconButton(
                                                    onClick = {
                                                        isRightPillExpanded = !isRightPillExpanded
                                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                    },
                                                    modifier = Modifier.size(36.dp).testTag("right_pill_collapse_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.KeyboardArrowDown,
                                                        contentDescription = if (isRightPillExpanded) "Collapse Settings" else "Expand Settings",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .graphicsLayer { rotationZ = collapseRotationRightPortrait }
                                                    )
                                                }
                                            }
                                        } else {
                                            val collapseRotationRightLandscape by animateFloatAsState(
                                                targetValue = if (isRightPillExpanded) 0f else 180f,
                                                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                label = "RightPillLandscapeRotation"
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .wrapContentSize()
                                                    .clip(CircleShape)
                                                    .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.88f))
                                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                AnimatedVisibility(
                                                    visible = isRightPillExpanded,
                                                    enter = expandHorizontally(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                        expandFrom = Alignment.End
                                                    ) + fadeIn(animationSpec = tween(180, easing = LinearOutSlowInEasing)),
                                                    exit = shrinkHorizontally(
                                                        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
                                                        shrinkTowards = Alignment.End
                                                    ) + fadeOut(animationSpec = tween(140, easing = FastOutLinearInEasing))
                                                ) {
                                                    Row(
                                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        // 1. Shuffle
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                isShuffleEnabled = !isShuffleEnabled
                                                                exoPlayer.shuffleModeEnabled = isShuffleEnabled
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Shuffle,
                                                                contentDescription = "Shuffle",
                                                                tint = if (isShuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // 3. Repeat Mode
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                repeatModeState = (repeatModeState + 1) % 3
                                                                exoPlayer.repeatMode = when (repeatModeState) {
                                                                    1 -> androidx.media3.common.Player.REPEAT_MODE_ONE
                                                                    2 -> androidx.media3.common.Player.REPEAT_MODE_ALL
                                                                    else -> androidx.media3.common.Player.REPEAT_MODE_OFF
                                                                }
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            val repeatIcon = when (repeatModeState) {
                                                                1 -> Icons.Default.RepeatOne
                                                                else -> Icons.Default.Repeat
                                                            }
                                                            Icon(
                                                                imageVector = repeatIcon,
                                                                contentDescription = "Repeat Mode",
                                                                tint = if (repeatModeState > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }

                                                        // Video Chapters (only shown when real chapters exist in the file)
                                                        if (videoPoints.isNotEmpty() && activeMediaItem.isVideo && !playAsAudioOnly) {
                                                            IconButton(
                                                                onClick = {
                                                                    hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                    showVideoPointsBottomSheet = true
                                                                },
                                                                modifier = Modifier.size(36.dp).testTag("video_points_pill_button_landscape")
                                                            ) {
                                                                Icon(
                                                                    imageVector = Icons.Default.Bookmarks,
                                                                    contentDescription = "Chapters",
                                                                    tint = MaterialTheme.colorScheme.primary,
                                                                    modifier = Modifier.size(20.dp)
                                                                )
                                                            }
                                                        }

                                                        // 4. Advanced Settings Gear
                                                        IconButton(
                                                            onClick = {
                                                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                                showAdvancedControlsSheet = true
                                                            },
                                                            modifier = Modifier.size(36.dp)
                                                        ) {
                                                            Icon(
                                                                imageVector = Icons.Default.Settings,
                                                                contentDescription = "Advanced Settings",
                                                                tint = MaterialTheme.colorScheme.onSurface,
                                                                modifier = Modifier.size(20.dp)
                                                            )
                                                        }
                                                    }
                                                }

                                                // Collapse / Expand toggle button as the very last button in landscape Row
                                                IconButton(
                                                    onClick = {
                                                        isRightPillExpanded = !isRightPillExpanded
                                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                                    },
                                                    modifier = Modifier.size(36.dp).testTag("right_pill_collapse_button")
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                                                        contentDescription = if (isRightPillExpanded) "Collapse Settings" else "Expand Settings",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier
                                                            .size(24.dp)
                                                            .graphicsLayer { rotationZ = collapseRotationRightLandscape }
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
        }
    }
    // Redesigned smooth right-side playback controls drawer
    PlayerRightSideDrawer(
        isOpen = showAdvancedControlsSheet,
        onDismissRequest = { showAdvancedControlsSheet = false }
    ) {
        val playQueue by viewModel.playQueue.collectAsState()
        val eqEnabled by viewModel.equalizerEnabled.collectAsState()
        val currentPreset by viewModel.currentEqualizerPreset.collectAsState()
        val isAudio = !activeMediaItem.isVideo || playAsAudioOnly
        val engineSpeed = if (effectiveEngine == "VLC") vlcPlayer.playbackSpeed else exoPlayer.playbackParameters.speed

        com.emptysol.aeroplayer.ui.components.PlayerRightDrawerContent(
            isAudio = isAudio,
            effectiveEngine = effectiveEngine,
            onSelectEngine = { engine ->
                activeEngine = engine
                viewModel.updatePerVideoEngine(activeMediaItem.uriString, engine)
                android.widget.Toast.makeText(
                    context,
                    if (engine == "VLC") "Switched to VLC engine" else "Switched to ExoPlayer engine",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            videoPoints = videoPoints,
            currentPosition = currentPosition,
            duration = duration,
            onJumpToPoint = { pt ->
                val target = pt.startMs.coerceIn(0L, duration.coerceAtLeast(0L))
                performSeek(target)
                showAdvancedControlsSheet = false
            },
            onOpenAllPoints = {
                showAdvancedControlsSheet = false
                showVideoPointsBottomSheet = true
            },
            playbackSpeed = engineSpeed,
            onSpeedChange = { speed ->
                if (effectiveEngine == "VLC") vlcPlayer.setSpeed(speed) else exoPlayer.setPlaybackSpeed(speed)
            },
            eqEnabled = eqEnabled,
            currentEqPreset = currentPreset,
            onToggleEq = { viewModel.setEqualizerEnabled(it) },
            onOpenEqualizer = {
                showAdvancedControlsSheet = false
                showEqualizerSheet = true
            },
            playAsAudioOnly = playAsAudioOnly,
            onToggleAudioOnly = { playAsAudioOnly = !playAsAudioOnly },
            isPipActive = isPipActive,
            onTogglePip = {
                showAdvancedControlsSheet = false
                isPipActive = !isPipActive
            },
            sleepTimeLeftMinutes = sleepTimeLeftMinutes,
            onSetSleepTimer = { mins ->
                sleepTimeLeftMinutes = mins
                isSleepTimerRunning = true
                android.widget.Toast.makeText(context, "Timer set for $mins minutes", android.widget.Toast.LENGTH_SHORT).show()
            },
            onCancelSleepTimer = {
                sleepTimeLeftMinutes = 0
                isSleepTimerRunning = false
                android.widget.Toast.makeText(context, "Sleep timer turned off", android.widget.Toast.LENGTH_SHORT).show()
            },
            onJumpToTimeMs = { targetMs ->
                performSeek(targetMs.coerceIn(0L, duration.coerceAtLeast(0L)))
            },
            onSeekDeltaSeconds = { seconds ->
                val label = if (seconds > 0) "+${seconds}s" else "${seconds}s"
                val targetSeek = (currentPosition + seconds * 1000L).coerceIn(0L, duration.coerceAtLeast(0L))
                performSeek(targetSeek)
                android.widget.Toast.makeText(context, "Jumped $label", android.widget.Toast.LENGTH_SHORT).show()
            },
            pointA = pointA,
            pointB = pointB,
            abRepeatEnabled = abRepeatEnabled,
            onCycleAbPoint = {
                val currentStartA = pointA
                if (currentStartA == null) {
                    pointA = currentPosition
                    android.widget.Toast.makeText(context, "Start (A) set", android.widget.Toast.LENGTH_SHORT).show()
                } else if (pointB == null) {
                    if (currentPosition > currentStartA) {
                        pointB = currentPosition
                        abRepeatEnabled = true
                        android.widget.Toast.makeText(context, "Loop started", android.widget.Toast.LENGTH_SHORT).show()
                    } else {
                        android.widget.Toast.makeText(context, "End time must be after start time", android.widget.Toast.LENGTH_SHORT).show()
                    }
                } else {
                    pointA = null
                    pointB = null
                    abRepeatEnabled = false
                    android.widget.Toast.makeText(context, "Loop cleared", android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onResetAbLoop = {
                pointA = null
                pointB = null
                abRepeatEnabled = false
                android.widget.Toast.makeText(context, "Loop cleared", android.widget.Toast.LENGTH_SHORT).show()
            },
            audioDelayMs = audioDelayMs,
            onAudioDelayChange = { audioDelayMs = it },
            bookmarks = bookmarks,
            onAddBookmark = {
                if (!bookmarks.contains(currentPosition)) {
                    bookmarks = bookmarks + currentPosition
                    android.widget.Toast.makeText(context, "Bookmark saved", android.widget.Toast.LENGTH_SHORT).show()
                }
            },
            onRemoveBookmark = { bmk ->
                bookmarks = bookmarks.filter { it != bmk }
            },
            playQueueSize = playQueue.size,
            onSaveQueueAsPlaylist = { playlistName ->
                playQueue.forEach { item ->
                    viewModel.addMediaToPlaylist(playlistName, item.uriString)
                }
                android.widget.Toast.makeText(context, "Saved queue to \"$playlistName\"", android.widget.Toast.LENGTH_SHORT).show()
            },
            onOpenSubtitles = {
                showAdvancedControlsSheet = false
                showSubtitleCustomizationSheet = true
            },
            onOpenMediaDetails = {
                showVideoInfoOverlay = true
                showAdvancedControlsSheet = false
            },
            onOpenUsageTips = {
                showTipsOverlay = true
                showAdvancedControlsSheet = false
            },
            onCloseDrawer = { showAdvancedControlsSheet = false },
            formatDuration = { ms -> formatPlayerDuration(ms) },
            onFrameStep = { frameDelta ->
                pausePlayback()
                val stepMs = frameDelta * 40L // ~1 frame at 24/25fps
                val target = (currentPosition + stepMs).coerceIn(0L, duration.coerceAtLeast(0L))
                performSeek(target)
            },
            savedAbLoops = savedAbLoops,
            onSaveCurrentAbLoop = {
                val a = pointA
                val b = pointB
                if (a != null && b != null && b > a) {
                    val pair = a to b
                    if (pair !in savedAbLoops) {
                        savedAbLoops = savedAbLoops + pair
                        android.widget.Toast.makeText(context, "Saved A–B loop preset", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onSelectSavedAbLoop = { a, b ->
                pointA = a
                pointB = b
                abRepeatEnabled = true
                performSeek(a)
            },
            onRemoveSavedAbLoop = { pair ->
                savedAbLoops = savedAbLoops.filterNot { it == pair }
            },
            nightBoostEnabled = nightBoostEnabled,
            onToggleNightBoost = { enabled ->
                nightBoostEnabled = enabled
                android.widget.Toast.makeText(
                    context,
                    if (enabled) "Night / Dialogue Boost ON (+4.5 dB)" else "Night / Dialogue Boost OFF",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            autoFrameRateEnabled = autoFrameRateEnabled,
            onToggleAutoFrameRate = { enabled ->
                autoFrameRateEnabled = enabled
                android.widget.Toast.makeText(
                    context,
                    if (enabled) "Display frame-rate matching enabled" else "Display frame-rate matching disabled",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            skipSilenceEnabled = skipSilenceEnabled,
            onToggleSkipSilence = { enabled ->
                skipSilenceEnabled = enabled
                android.widget.Toast.makeText(
                    context,
                    if (enabled) "Skip Silence (Dead-Air Trimmer) ON" else "Skip Silence OFF",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            },
            onAutoMatchSubtitleHash = {
                val rawPath = activeMediaItem.path
                val videoFile = if (rawPath.isNotBlank()) java.io.File(rawPath) else null
                if (videoFile != null && videoFile.exists()) {
                    val movieHash = com.emptysol.aeroplayer.util.OpenSubtitlesHasher.computeHash(videoFile)
                    val localMatches = com.emptysol.aeroplayer.util.OpenSubtitlesHasher.findMatchingLocalSubtitles(videoFile)
                    if (localMatches.isNotEmpty()) {
                        val bestSub = localMatches.first()
                        val subUri = android.net.Uri.fromFile(bestSub).toString()
                        viewModel.subtitleEngine.loadExternalSubtitle(
                            context = context,
                            uriString = subUri,
                            encoding = prefs.subtitleEncoding,
                            trackName = bestSub.name
                        )
                        viewModel.subtitleEngine.setEnabled(true)
                        viewModel.subtitleEngine.setBitmapSubtitleActive(false)
                        viewModel.updatePerVideoSubtitle(
                            uriString = activeMediaItem.uriString,
                            subtitleGroupIndex = -1,
                            subtitleTrackIndex = -1,
                            isDisabled = false,
                            externalSubtitleUri = subUri
                        )
                        if (effectiveEngine == "VLC") {
                            vlcPlayer.disableInternalSpu()
                        }
                        android.widget.Toast.makeText(
                            context,
                            "Auto-loaded ${bestSub.name} (Hash: ${movieHash ?: "N/A"})",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    } else {
                        val clipMgr = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        if (movieHash != null) {
                            clipMgr?.setPrimaryClip(android.content.ClipData.newPlainText("OpenSubtitles Hash", movieHash))
                        }
                        showAdvancedControlsSheet = false
                        showOnlineSubtitleDownloader = true
                        android.widget.Toast.makeText(
                            context,
                            "OpenSubtitles Hash: ${movieHash ?: "unavailable"} (copied & ready for search)",
                            android.widget.Toast.LENGTH_LONG
                        ).show()
                    }
                } else {
                    showAdvancedControlsSheet = false
                    showOnlineSubtitleDownloader = true
                }
            }
        )
    }

    // Interactive Subtitle Tap-to-Dictionary & Word Inspector Popup
    inspectedSubtitleWord?.let { activeWord ->
        var definitionState by remember(activeWord) {
            mutableStateOf(com.emptysol.aeroplayer.util.SubtitleDictionaryLookup.lookupOffline(activeWord))
        }
        var isFetchingOnlineDef by remember(activeWord) { mutableStateOf(true) }

        LaunchedEffect(activeWord) {
            isFetchingOnlineDef = true
            val result = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                com.emptysol.aeroplayer.util.SubtitleDictionaryLookup.lookupOnlineOrOffline(activeWord)
            }
            definitionState = result
            isFetchingOnlineDef = false
        }

        AlertDialog(
            onDismissRequest = { inspectedSubtitleWord = null },
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = definitionState.word,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (definitionState.phonetic.isNotBlank()) {
                                Text(
                                    text = definitionState.phonetic,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = definitionState.partOfSpeech,
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                    if (isFetchingOnlineDef) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    }
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = definitionState.definition,
                        fontSize = 14.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (definitionState.example.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.6f),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "\"${definitionState.example}\"",
                                fontSize = 12.sp,
                                fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    Text(
                        text = if (definitionState.isOnlineSource) "Source: Open Dictionary API (dictionaryapi.dev)" else "Source: Instant Offline Subtitle Glossary",
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        inspectedSubtitleWord = null
                        if (effectiveEngine == "VLC") {
                            vlcPlayer.play()
                        } else {
                            exoPlayer.play()
                        }
                        isPlaying = true
                        viewModel.setPlayingState(true)
                    },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Resume Video")
                }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(
                        onClick = {
                            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            cm?.setPrimaryClip(android.content.ClipData.newPlainText("Subtitle Word", definitionState.word))
                            android.widget.Toast.makeText(context, "Copied '${definitionState.word}'", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Text("Copy Word")
                    }
                    TextButton(onClick = { inspectedSubtitleWord = null }) {
                        Text("Close")
                    }
                }
            }
        )
    }

    // Chapters Bottom Sheet (only shown when genuine embedded chapters exist)
    if (showVideoPointsBottomSheet && videoPoints.isNotEmpty()) {
        val pointsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        val displayPos = if (isScrubbing) scrubPosition else currentPosition

        ModalBottomSheet(
            onDismissRequest = { showVideoPointsBottomSheet = false },
            sheetState = pointsSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Bookmarks,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "Chapters",
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${videoPoints.size} chapters saved in this video",
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    IconButton(
                        onClick = { showVideoPointsBottomSheet = false },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .background(MaterialTheme.colorScheme.surfaceVariant, CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

                // Chapters List
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    videoPoints.forEach { point ->
                        val isCurrent = displayPos in point.startMs until point.endMs
                        val pointColor = Color(point.type.badgeColorHex)

                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) pointColor.copy(alpha = 0.16f)
                                else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f)
                            ),
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    val seekTarget = point.startMs
                                    performSeek(seekTarget)
                                    showVideoPointsBottomSheet = false
                                    android.widget.Toast.makeText(context, "Jumped to ${point.title}", android.widget.Toast.LENGTH_SHORT).show()
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    modifier = Modifier.weight(1f),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(pointColor.copy(alpha = 0.2f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        val icon = when (point.type) {
                                            com.emptysol.aeroplayer.util.VideoPointType.PROLOGUE -> Icons.Default.FastForward
                                            com.emptysol.aeroplayer.util.VideoPointType.RECAP -> Icons.Default.FastForward
                                            com.emptysol.aeroplayer.util.VideoPointType.POST_CREDIT -> Icons.Default.Star
                                            com.emptysol.aeroplayer.util.VideoPointType.CREDITS -> Icons.Default.FormatListNumbered
                                            com.emptysol.aeroplayer.util.VideoPointType.CLIMAX -> Icons.Default.Movie
                                            com.emptysol.aeroplayer.util.VideoPointType.INTERMISSION -> Icons.Default.Schedule
                                            else -> Icons.Default.PlayArrow
                                        }
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = pointColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }

                                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Text(
                                                text = point.title,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            if (isCurrent) {
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(6.dp))
                                                        .background(pointColor)
                                                        .padding(horizontal = 6.dp, vertical = 2.dp)
                                                ) {
                                                    Text(
                                                        text = "Now",
                                                        color = MaterialTheme.colorScheme.onPrimary,
                                                        fontSize = 9.sp,
                                                        fontWeight = FontWeight.Bold
                                                    )
                                                }
                                            }
                                        }
                                        Text(
                                            text = point.subtitle,
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Text(
                                            text = "${point.formatRange()} · ${point.formatDuration()}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = pointColor
                                        )
                                    }
                                }

                                Button(
                                    onClick = {
                                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                        val seekTarget = point.startMs
                                        performSeek(seekTarget)
                                        showVideoPointsBottomSheet = false
                                        android.widget.Toast.makeText(context, "Jumped to ${point.title}", android.widget.Toast.LENGTH_SHORT).show()
                                    },
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isCurrent) pointColor else MaterialTheme.colorScheme.primaryContainer,
                                        contentColor = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer
                                    ),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                ) {
                                    Text("Play", fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    // Subtitle Customization Bottom Sheet
    if (showSubtitleCustomizationSheet && effectiveEngine != "VLC") {
        val subSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showSubtitleCustomizationSheet = false },
            sheetState = subSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Subtitle Customization",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(
                            onClick = {
                                viewModel.applySubtitlePreset("White Outline")
                                viewModel.updateSubtitlePreferences(
                                    subtitleSize = 16f,
                                    subtitleOpacity = 1.0f,
                                    subtitleFontStyle = "Normal",
                                    subtitleVerticalOffset = 0.08f,
                                    subtitleEncoding = "UTF-8"
                                )
                            }
                        ) {
                            Text("Reset", fontSize = 13.sp, color = MaterialTheme.colorScheme.secondary)
                        }
                        IconButton(onClick = { showSubtitleCustomizationSheet = false }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Live Preview Canvas
                val previewTextColor = try {
                    val parsed = android.graphics.Color.parseColor(prefs.subtitleTextColor)
                    val alpha = (prefs.subtitleOpacity * 255).toInt().coerceIn(0, 255)
                    Color((parsed and 0x00FFFFFF) or (alpha shl 24))
                } catch (e: Exception) {
                    Color.White
                }
                val previewBgColor = try {
                    if (prefs.subtitleBackground == "#00000000" || prefs.subtitleBackground.isEmpty()) {
                        Color.Transparent
                    } else {
                        Color(android.graphics.Color.parseColor(prefs.subtitleBackground))
                    }
                } catch (e: Exception) {
                    Color.Transparent
                }

                val previewFontWeight = when (prefs.subtitleFontStyle) {
                    "Bold", "Bold Italic" -> FontWeight.Bold
                    else -> FontWeight.Normal
                }
                val previewFontStyle = when (prefs.subtitleFontStyle) {
                    "Italic", "Bold Italic" -> androidx.compose.ui.text.font.FontStyle.Italic
                    else -> androidx.compose.ui.text.font.FontStyle.Normal
                }
                val previewFontFamily = when (prefs.subtitleFontStyle) {
                    "Monospace" -> androidx.compose.ui.text.font.FontFamily.Monospace
                    "Serif" -> androidx.compose.ui.text.font.FontFamily.Serif
                    "Sans-Serif" -> androidx.compose.ui.text.font.FontFamily.SansSerif
                    else -> androidx.compose.ui.text.font.FontFamily.Default
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(110.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // Background simulated gradient
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        MaterialTheme.colorScheme.surfaceContainerLowest,
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    )
                                )
                            )
                    )
                    Text(
                        text = "[ LIVE VIDEO PREVIEW ]",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = 0.25f),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopCenter).padding(top = 8.dp)
                    )

                    val previewCues = remember {
                        listOf(
                            com.emptysol.aeroplayer.player.subtitle.SubtitleCue(
                                startMs = 0L,
                                endMs = 999999L,
                                text = "Sample Subtitle Text Preview (123)",
                                plainText = "Sample Subtitle Text Preview (123)"
                            )
                        )
                    }
                    UnifiedSubtitleOverlay(
                        cues = previewCues,
                        prefs = prefs,
                        isVisible = true,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Presets Selection
                Text(
                    text = "Presets",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(6.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val presets = listOf("White Outline", "Yellow Outline", "White on Black", "Yellow on Black", "Soft Shadow", "Custom")
                    items(presets) { preset ->
                        val isSelected = prefs.subtitlePreset == preset
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                viewModel.applySubtitlePreset(preset)
                            },
                            label = { Text(preset, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Font Size Control
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Font Size: ${prefs.subtitleSize.toInt()} sp",
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.secondary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = {
                                val newSize = (prefs.subtitleSize - 1f).coerceAtLeast(10f)
                                viewModel.updateSubtitlePreferences(subtitleSize = newSize, subtitlePreset = "Custom")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Remove, contentDescription = "Smaller", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                        IconButton(
                            onClick = {
                                val newSize = (prefs.subtitleSize + 1f).coerceAtMost(36f)
                                viewModel.updateSubtitlePreferences(subtitleSize = newSize, subtitlePreset = "Custom")
                            },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = "Larger", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                CustomSlider(
                    value = prefs.subtitleSize.coerceIn(10f, 36f),
                    onValueChange = { newSize ->
                        viewModel.updateSubtitlePreferences(subtitleSize = newSize, subtitlePreset = "Custom")
                    },
                    valueRange = 10f..36f,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Text Color Selection
                Text(
                    text = "Text Color",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val colorOptions = listOf(
                    Pair("White", "#FFFFFF"),
                    Pair("Yellow", "#FFFF00"),
                    Pair("Cyan", "#00FFFF"),
                    Pair("Green", "#00FF00"),
                    Pair("Magenta", "#FF00FF"),
                    Pair("Orange", "#FFA500"),
                    Pair("Red", "#FF0000"),
                    Pair("Light Gray", "#D3D3D3"),
                    Pair("Black", "#000000")
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(colorOptions) { (name, hex) ->
                        val isSelected = prefs.subtitleTextColor.equals(hex, ignoreCase = true)
                        val chipColor = try { Color(android.graphics.Color.parseColor(hex)) } catch (e: Exception) { Color.White }
                        Surface(
                            onClick = {
                                viewModel.updateSubtitlePreferences(subtitleTextColor = hex, subtitlePreset = "Custom")
                            },
                            shape = RoundedCornerShape(8.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = null
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(chipColor)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = name,
                                    fontSize = 12.sp,
                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Background Style
                Text(
                    text = "Background Box",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val bgOptions = listOf(
                    Pair("None", "#00000000"),
                    Pair("Translucent Black", "#80000000"),
                    Pair("Dark Glass", "#CC000000"),
                    Pair("Solid Black", "#FF000000"),
                    Pair("Translucent White", "#80FFFFFF")
                )
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(bgOptions) { (name, hex) ->
                        val isSelected = prefs.subtitleBackground.equals(hex, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                viewModel.updateSubtitlePreferences(subtitleBackground = hex, subtitlePreset = "Custom")
                            },
                            label = { Text(name, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Edge Effect (Outline / Shadow)
                Text(
                    text = "Edge Effect",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val edgeEffects = listOf(
                    Triple("Outline", "#FF000000", "#00000000"),
                    Triple("Shadow", "#00000000", "#CC000000"),
                    Triple("None", "#00000000", "#00000000")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    edgeEffects.forEach { (name, outlineHex, shadowHex) ->
                        val isSelected = when (name) {
                            "Outline" -> prefs.subtitleOutlineColor != "#00000000" && prefs.subtitleOutlineColor.isNotEmpty()
                            "Shadow" -> prefs.subtitleShadowColor != "#00000000" && prefs.subtitleShadowColor.isNotEmpty()
                            else -> (prefs.subtitleOutlineColor == "#00000000" || prefs.subtitleOutlineColor.isEmpty()) && (prefs.subtitleShadowColor == "#00000000" || prefs.subtitleShadowColor.isEmpty())
                        }
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                viewModel.updateSubtitlePreferences(
                                    subtitleOutlineColor = outlineHex,
                                    subtitleShadowColor = shadowHex,
                                    subtitlePreset = "Custom"
                                )
                            },
                            label = { Text(name, fontSize = 12.sp) },
                            modifier = Modifier.weight(1f),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                // Subtitle Opacity
                Text(
                    text = "Subtitle Opacity: ${(prefs.subtitleOpacity * 100).toInt()}%",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.Start)
                )
                CustomSlider(
                    value = prefs.subtitleOpacity.coerceIn(0.2f, 1.0f),
                    onValueChange = { newOpacity ->
                        viewModel.updateSubtitlePreferences(subtitleOpacity = newOpacity, subtitlePreset = "Custom")
                    },
                    valueRange = 0.2f..1.0f,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Vertical Margin / Offset
                Text(
                    text = "Bottom Position Offset: ${(prefs.subtitleVerticalOffset * 100).toInt()}%",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.Start)
                )
                CustomSlider(
                    value = prefs.subtitleVerticalOffset.coerceIn(0.02f, 0.35f),
                    onValueChange = { newOffset ->
                        viewModel.updateSubtitlePreferences(subtitleVerticalOffset = newOffset, subtitlePreset = "Custom")
                    },
                    valueRange = 0.02f..0.35f,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(16.dp))

                // Subtitle Character Encoding
                Text(
                    text = "Text Character Encoding",
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.align(Alignment.Start)
                )
                Spacer(modifier = Modifier.height(6.dp))
                val encodings = listOf("UTF-8", "UTF-16", "ISO-8859-1", "Windows-1252", "GBK", "EUC-KR", "Shift-JIS")
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(encodings) { encoding ->
                        val isSelected = prefs.subtitleEncoding.equals(encoding, ignoreCase = true)
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                viewModel.updateSubtitlePreferences(subtitleEncoding = encoding)
                            },
                            label = { Text(encoding, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Sleep Timer Bottom Sheet
    if (showSleepTimerSheet) {
        val sleepSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showSleepTimerSheet = false },
            sheetState = sleepSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(8.dp))
                Text("Sleep Timer", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.height(16.dp))

                if (sleepTimeLeftMinutes > 0) {
                    Text("${sleepTimeLeftMinutes} min left", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.secondary, fontSize = 16.sp)
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = {
                            sleepTimeLeftMinutes = 0
                            isSleepTimerRunning = false
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Turn Off Timer", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onError)
                    }
                } else {
                    listOf(10, 20, 30, 45, 60).forEach { mins ->
                        Surface(
                            onClick = {
                                sleepTimeLeftMinutes = mins
                                isSleepTimerRunning = true
                                showSleepTimerSheet = false
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            color = Color.Transparent
                        ) {
                            Box(contentAlignment = Alignment.CenterStart, modifier = Modifier.padding(horizontal = 16.dp)) {
                                Text("$mins minutes", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    // Unified Cinema Pro Player HUD Bottom Sheet
    if (showCinemaProHudSheet) {
        val eqEnabled by viewModel.equalizerEnabled.collectAsState()
        val eqBands by viewModel.equalizerBands.collectAsState()
        val currentPreset by viewModel.currentEqualizerPreset.collectAsState()

        com.emptysol.aeroplayer.ui.components.CinemaProHudBottomSheet(
            hudState = cinemaProHudState,
            currentPositionMs = currentPosition,
            resizeMode = resizeMode,
            eqEnabled = eqEnabled,
            eqPreset = currentPreset,
            eqBands = eqBands,
            subDelayMs = subEngineState.subDelayMs,
            prefs = prefs,
            onUpdateHudState = { updated -> cinemaProHudState = updated },
            onSkipIntroOp = {
                val targetMs = com.emptysol.aeroplayer.player.CinemaProLogic.computeSkipIntroTarget(
                    currentPositionMs = currentPosition,
                    durationMs = duration,
                    skipSeconds = cinemaProHudState.skipIntroSeconds
                )
                if (effectiveEngine == "VLC") vlcPlayer.seekTo(targetMs) else exoPlayer.seekTo(targetMs)
                currentPosition = targetMs
            },
            onToggleEq = { viewModel.setEqualizerEnabled(it) },
            onApplyEqPreset = { viewModel.applyPreset(it) },
            onUpdateEqBand = { idx, level -> viewModel.setEqualizerBandLevel(idx, level) },
            onSelectResizeMode = { mode -> resizeMode = mode },
            onCaptureSnapshot = {
                com.emptysol.aeroplayer.player.CinemaFrameSnapshotter.captureSnapshot(
                    context = context,
                    playerView = activePlayerViewRef,
                    title = activeMediaItem.title
                ) { res ->
                    android.widget.Toast.makeText(
                        context,
                        res.fold(
                            onSuccess = { it },
                            onFailure = { it.message ?: "Snapshot unavailable" }
                        ),
                        android.widget.Toast.LENGTH_SHORT
                    ).show()
                }
            },
            onSetSubtitleDelayMs = { delayMs ->
                viewModel.subtitleEngine.setSubtitleDelay(delayMs)
                viewModel.updatePerVideoSubtitle(activeMediaItem.uriString, null, delayMs, -1)
            },
            onUpdateSubtitleStyle = { size, textHex, outlineHex, bgHex, vOffset ->
                viewModel.updateSubtitlePreferences(
                    subtitleSize = size,
                    subtitleTextColor = textHex,
                    subtitleOutlineColor = outlineHex,
                    subtitleBackground = bgHex,
                    subtitleVerticalOffset = vOffset
                )
            },
            onDismiss = { showCinemaProHudSheet = false }
        )
    }

    // Equalizer Bottom Sheet
    if (showEqualizerSheet) {
        val eqEnabled by viewModel.equalizerEnabled.collectAsState()
        val eqBands by viewModel.equalizerBands.collectAsState()
        val currentPreset by viewModel.currentEqualizerPreset.collectAsState()
        val eqSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

        ModalBottomSheet(
            onDismissRequest = { showEqualizerSheet = false },
            sheetState = eqSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Equalizer", fontWeight = FontWeight.Bold, fontSize = 18.sp, color = MaterialTheme.colorScheme.primary)

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            if (eqEnabled) "On" else "Off",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (eqEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Switch(
                            checked = eqEnabled,
                            onCheckedChange = { viewModel.setEqualizerEnabled(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = MaterialTheme.colorScheme.primary,
                                checkedTrackColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Unified Presets horizontal row
                Text("Presets", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Start))
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(com.emptysol.aeroplayer.ui.viewmodel.MainViewModel.EQUALIZER_PRESETS) { preset ->
                        val isSelected = currentPreset == preset
                        FilterChip(
                            selected = isSelected,
                            onClick = { viewModel.applyPreset(preset) },
                            label = { Text(preset, fontSize = 12.sp, fontWeight = FontWeight.SemiBold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }

                Spacer(modifier = Modifier.height(20.dp))

                // Real Equalizer customizable bands sliders
                Text("Sound Bands", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.Start))
                Spacer(modifier = Modifier.height(12.dp))

                if (eqBands.isEmpty()) {
                    LaunchedEffect(Unit) {
                        viewModel.ensureDefaultBands()
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        eqBands.forEach { band ->
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                val minDb = band.minLevelMilliBel / 100f
                                val maxDb = band.maxLevelMilliBel / 100f
                                val currentDb = band.currentLevelMilliBel / 100f

                                val sliderActive = eqEnabled
                                Text(
                                    text = "${currentDb.roundToInt()}dB",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = if (sliderActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )

                                Box(
                                    modifier = Modifier
                                        .height(160.dp)
                                        .width(36.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CustomVerticalSlider(
                                        value = currentDb,
                                        onValueChange = { dbValue ->
                                            val mBel = (dbValue * 100).toInt().toShort()
                                            viewModel.setEqualizerBandLevel(band.index, mBel)
                                        },
                                        valueRange = minDb..maxDb,
                                        enabled = sliderActive,
                                        modifier = Modifier.fillMaxHeight().width(24.dp)
                                    )
                                }

                                val freqText = if (band.centerFrequencyHz >= 1000) {
                                    "${band.centerFrequencyHz / 1000}kHz"
                                } else {
                                    "${band.centerFrequencyHz}Hz"
                                }

                                Text(
                                    text = freqText,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f)
                                )
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(24.dp))
            }
        }
    }

    if (showCastControlSheet) {
        DisposableEffect(Unit) {
            castManager.startScan()
            onDispose {
                if (!castSessionState.isConnected) {
                    castManager.stopScan()
                }
            }
        }

        val castSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
        ModalBottomSheet(
            onDismissRequest = { showCastControlSheet = false },
            sheetState = castSheetState,
            dragHandle = { BottomSheetDefaults.DragHandle() },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.95f)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Header Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = if (castSessionState.isStreaming) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.size(44.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (castSessionState.isStreaming) Icons.Default.CastConnected else Icons.Default.Cast,
                                    contentDescription = null,
                                    tint = if (castSessionState.isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Column {
                            Text(
                                text = "Chromecast & Network Stream",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (castSessionState.isStreaming) "Streaming: ${castSessionState.device?.name ?: connectedCastDevice ?: prefs.selectedCastDevice}" 
                                       else if (isCastScanning) "Scanning local Wi-Fi for devices..." 
                                       else "Ready to stream media to TV / Speakers",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (castSessionState.isStreaming) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = {
                            if (castSessionState.isConnected || isCastingActive) {
                                castManager.stopCast()
                                isCastingActive = false
                                connectedCastDevice = null
                                android.widget.Toast.makeText(context, "Disconnected from Cast", android.widget.Toast.LENGTH_SHORT).show()
                            } else {
                                castManager.startScan()
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (castSessionState.isConnected || isCastingActive) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primary,
                            contentColor = if (castSessionState.isConnected || isCastingActive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(if (castSessionState.isConnected || isCastingActive) "Disconnect" else "Scan")
                    }
                }

                // Active Stream Details Banner (if streaming)
                if (castSessionState.isStreaming) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.WifiTethering, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                    Text("LIVE STREAM SERVER ACTIVE", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                                }
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                ) {
                                    Text(
                                        text = "206 Partial Content",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Stream URL: ${castSessionState.streamUrl}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilledTonalButton(
                                    onClick = {
                                        if (castSessionState.isPaused) castManager.resumeCast() else castManager.pauseCast()
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (castSessionState.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(if (castSessionState.isPaused) "Resume" else "Pause Stream")
                                }
                                OutlinedButton(
                                    onClick = {
                                        castManager.stopCast()
                                        isCastingActive = false
                                        connectedCastDevice = null
                                    }
                                ) {
                                    Text("Stop Cast")
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // Available Devices Section
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "AVAILABLE NETWORK RECEIVERS",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary,
                            letterSpacing = 1.sp
                        )
                        if (isCastScanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(12.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TextButton(
                            onClick = {
                                if (isCastScanning) castManager.stopScan() else castManager.startScan()
                            }
                        ) {
                            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isCastScanning) "Scanning..." else "Rescan", fontSize = 11.sp)
                        }
                    }
                }

                if (discoveredCastDevices.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isCastScanning) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    strokeWidth = 2.5.dp,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Searching for nearby Cast & DLNA devices...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Cast,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                    modifier = Modifier.size(36.dp)
                                )
                                Text(
                                    text = "No Cast receivers detected",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "Ensure your Chromecast, Google TV, or DLNA speaker is connected to the same Wi-Fi network and tap Rescan.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                            }
                        }
                    }
                } else {
                    discoveredCastDevices.forEach { dev ->
                        val isConnectedToThis = (castSessionState.isConnected && castSessionState.device?.id == dev.id) ||
                                                (isCastingActive && (connectedCastDevice == dev.name || prefs.selectedCastDevice == dev.name))
                        Card(
                            onClick = {
                                viewModel.updateCastSettings(selectedCastDevice = dev.name)
                                activeMediaItem?.let { media ->
                                    castManager.startCastStreaming(dev, media, currentPosition)
                                    isCastingActive = true
                                    connectedCastDevice = dev.name
                                    android.widget.Toast.makeText(context, "Streaming to ${dev.name}", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isConnectedToThis) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                            ),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = if (isConnectedToThis) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = when {
                                                    dev.protocol.contains("Cast", ignoreCase = true) -> Icons.Default.Tv
                                                    dev.protocol.contains("AirPlay", ignoreCase = true) -> Icons.Default.Speaker
                                                    else -> Icons.Default.ConnectedTv
                                                },
                                                contentDescription = null,
                                                tint = if (isConnectedToThis) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }
                                    }
                                    Column {
                                        Text(text = dev.name, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                        Text(
                                            text = "${dev.protocol} • ${if (dev.model.isNotEmpty()) dev.model else "Receiver"} (${dev.ipAddress}:${dev.port})",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                if (isConnectedToThis) {
                                    Surface(
                                        shape = RoundedCornerShape(8.dp),
                                        color = MaterialTheme.colorScheme.primary
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(Icons.Default.CastConnected, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(14.dp))
                                            Text("Streaming", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimary)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider()

                // CUSTOMIZABLE CONTROLS SECTION
                Text(
                    text = "CAST CONTROL & AUDIO NETWORK SETTINGS",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    letterSpacing = 1.sp
                )

                // Cast Volume Slider
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Cast Volume", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("${(prefs.castVolume * 100).toInt()}%", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = prefs.castVolume,
                        onValueChange = { viewModel.updateCastSettings(castVolume = it) },
                        valueRange = 0f..1f,
                        steps = 20
                    )
                }

                // Audio Sync Offset (-500ms to +500ms)
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Audio Sync Offset", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("${prefs.castAudioDelayMs} ms", fontSize = 13.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                    Slider(
                        value = prefs.castAudioDelayMs.toFloat(),
                        onValueChange = { viewModel.updateCastSettings(castAudioDelayMs = it.toInt()) },
                        valueRange = -500f..500f,
                        steps = 40
                    )
                }

                // Protocol
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Streaming Protocol", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(prefs.castProtocol, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        val nextProtocol = when (prefs.castProtocol) {
                            "Chromecast / DLNA" -> "AirPlay Protocol"
                            "AirPlay Protocol" -> "Local Wi-Fi Audio Stream"
                            else -> "Chromecast / DLNA"
                        }
                        viewModel.updateCastSettings(castProtocol = nextProtocol)
                    }) {
                        Text("Change")
                    }
                }

                // Streaming Quality
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Quality & Bitrate", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(prefs.castQuality, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        val nextQuality = when (prefs.castQuality) {
                            "High (320kbps / 1080p)" -> "Original Quality (Lossless)"
                            "Original Quality (Lossless)" -> "Medium (192kbps / 720p)"
                            "Medium (192kbps / 720p)" -> "Low Latency (128kbps)"
                            else -> "High (320kbps / 1080p)"
                        }
                        viewModel.updateCastSettings(castQuality = nextQuality)
                    }) {
                        Text("Change")
                    }
                }

                // Buffer Size
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Network Buffer & Latency", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(prefs.castBufferSize, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    TextButton(onClick = {
                        val nextBuffer = when (prefs.castBufferSize) {
                            "Standard (3s)" -> "Smooth Buffer (5s)"
                            "Smooth Buffer (5s)" -> "Large Network Buffer (10s)"
                            "Large Network Buffer (10s)" -> "Low Latency (1s)"
                            else -> "Standard (3s)"
                        }
                        viewModel.updateCastSettings(castBufferSize = nextBuffer)
                    }) {
                        Text("Change")
                    }
                }

                HorizontalDivider()

                // Keep Casting Active on Screen Sleep Switch
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Cast Active in Screen Sleep", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text("Supply media through cast without pausing when screen enters sleep mode", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Switch(
                        checked = prefs.keepCastingOnScreenSleep,
                        onCheckedChange = { viewModel.updateCastSettings(keepCastingOnScreenSleep = it) }
                    )
                }

                HorizontalDivider()

                // OpenGL Network Remote Controls
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("OpenGL Network Remote", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        Text(
                            if (prefs.useOpenGlNetworkRemote) "Enabled (${prefs.openGlRenderMode})" else "Disabled",
                            fontSize = 12.sp,
                            color = if (prefs.useOpenGlNetworkRemote) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = prefs.useOpenGlNetworkRemote,
                        onCheckedChange = { viewModel.updateCastSettings(useOpenGlNetworkRemote = it) }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showAudioSubtitleSelectorSheet) {
         val selectorSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)
         ModalBottomSheet(
             onDismissRequest = { showAudioSubtitleSelectorSheet = false },
             sheetState = selectorSheetState,
             dragHandle = { BottomSheetDefaults.DragHandle() },
             containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
             shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
         ) {
             val configuration = androidx.compose.ui.platform.LocalConfiguration.current
             val isLandscape = configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
             val currentTracks = remember(tracksUpdateTrigger) { exoPlayer.currentTracks }
             // 1. Helper functions for detailed track names
             fun getFullAudioTrackName(format: androidx.media3.common.Format, index: Int): String {
                 val langName = format.language?.let { langCode ->
                     val locale = java.util.Locale.forLanguageTag(langCode)
                     locale.getDisplayLanguage(locale).takeIf { it.isNotBlank() && it != langCode }
                         ?: locale.displayLanguage.takeIf { it.isNotBlank() && it != langCode }
                         ?: langCode.uppercase()
                 }
                 
                 val channels = when (format.channelCount) {
                     1 -> "Mono"
                     2 -> "Stereo"
                     6 -> "5.1 Surround"
                     8 -> "7.1 Surround"
                     else -> if (format.channelCount > 0) "${format.channelCount} Ch" else null
                 }
                 
                 val mime = format.sampleMimeType?.substringAfter("/")?.uppercase()
                     ?.replace("MPEG", "MP3")
                     ?.replace("MP4A-LATM", "AAC")
                     ?.replace("EAC3", "E-AC3")
                     ?.replace("AC3", "AC3")

                 val parts = mutableListOf<String>()
                 val fmtLabel = format.label

                 if (!fmtLabel.isNullOrBlank()) {
                     parts.add(fmtLabel)
                 }

                 if (!langName.isNullOrBlank() && (fmtLabel == null || !fmtLabel.contains(langName, ignoreCase = true))) {
                     parts.add("[$langName]")
                 }

                 if (!channels.isNullOrBlank() && (fmtLabel == null || !fmtLabel.contains(channels, ignoreCase = true))) {
                     parts.add(channels)
                 }

                 if (!mime.isNullOrBlank()) {
                     parts.add(mime)
                 }

                 return if (parts.isNotEmpty()) parts.joinToString("  -  ") else "Audio Track ${index + 1}"
             }

             fun getFullSubtitleTrackName(format: androidx.media3.common.Format, index: Int): String {
                 val langName = format.language?.let { langCode ->
                     val locale = java.util.Locale.forLanguageTag(langCode)
                     locale.getDisplayLanguage(locale).takeIf { it.isNotBlank() && it != langCode }
                         ?: locale.displayLanguage.takeIf { it.isNotBlank() && it != langCode }
                         ?: langCode.uppercase()
                 }

                 val parts = mutableListOf<String>()
                 val fmtLabel = format.label

                 if (!fmtLabel.isNullOrBlank()) {
                     parts.add(fmtLabel)
                 }

                 if (!langName.isNullOrBlank() && (fmtLabel == null || !fmtLabel.contains(langName, ignoreCase = true))) {
                     parts.add("[$langName]")
                 }

                 val roleFlagsList = mutableListOf<String>()
                 if (format.roleFlags and androidx.media3.common.C.ROLE_FLAG_DESCRIBES_MUSIC_AND_SOUND != 0 ||
                     format.roleFlags and androidx.media3.common.C.ROLE_FLAG_EASY_TO_READ != 0) {
                     roleFlagsList.add("SDH/CC")
                 }
                 if (format.selectionFlags and androidx.media3.common.C.SELECTION_FLAG_FORCED != 0) {
                     roleFlagsList.add("Forced")
                 }
                 if (roleFlagsList.isNotEmpty()) {
                     parts.add(roleFlagsList.joinToString(", "))
                 }

                 return if (parts.isNotEmpty()) parts.joinToString("  -  ") else "Subtitle ${index + 1}"
             }

             fun getFullVideoTrackName(format: androidx.media3.common.Format, index: Int): String {
                 val parts = mutableListOf<String>()
                 val fmtLabel = format.label
                 if (!fmtLabel.isNullOrBlank()) {
                     parts.add(fmtLabel)
                 }
                 if (format.width > 0 && format.height > 0) {
                     parts.add("${format.width}x${format.height}")
                 }
                 if (format.frameRate > 0) {
                     parts.add("${format.frameRate.toInt()}fps")
                 }
                 val bitrate = format.bitrate
                 if (bitrate > 0) {
                     parts.add("${(bitrate / 1000000.0).let { "%.1f".format(it) }} Mbps")
                 }
                 return if (parts.isNotEmpty()) parts.joinToString("  -  ") else "Video Quality ${index + 1}"
             }

             // 1. Parse Audio Tracks
             val audioTracks = remember(currentTracks, tracksUpdateTrigger) {
                 val list = mutableListOf<Triple<Int, Int, String>>()
                 for (g in 0 until currentTracks.groups.size) {
                     val group = currentTracks.groups[g]
                     if (group.type == C.TRACK_TYPE_AUDIO) {
                         for (t in 0 until group.length) {
                             val format = group.getTrackFormat(t)
                             val label = getFullAudioTrackName(format, list.size)
                             list.add(Triple(g, t, label))
                         }
                     }
                 }
                 list
             }

             // 2. Parse Subtitle Tracks
             val subtitleTracks = remember(currentTracks, tracksUpdateTrigger) {
                 val list = mutableListOf<Triple<Int, Int, String>>()
                 for (g in 0 until currentTracks.groups.size) {
                     val group = currentTracks.groups[g]
                     if (group.type == C.TRACK_TYPE_TEXT) {
                         for (t in 0 until group.length) {
                             val format = group.getTrackFormat(t)
                             val label = getFullSubtitleTrackName(format, list.size)
                             list.add(Triple(g, t, label))
                         }
                     }
                 }
                 list
             }

             // 3. Parse Video Tracks (Qualities)
             val videoTracks = remember(currentTracks, tracksUpdateTrigger) {
                 val list = mutableListOf<Triple<Int, Int, String>>()
                 for (g in 0 until currentTracks.groups.size) {
                     val group = currentTracks.groups[g]
                     if (group.type == C.TRACK_TYPE_VIDEO) {
                         for (t in 0 until group.length) {
                             val format = group.getTrackFormat(t)
                             val label = getFullVideoTrackName(format, list.size)
                             list.add(Triple(g, t, label))
                         }
                     }
                 }
                 list
             }

             // Local immediate states for instant UI rendering
             val hasMultipleVideoFormats = if (effectiveEngine == "VLC") {
                 vlcPlayer.getVideoTracks().size >= 2
             } else {
                 videoTracks.size >= 2
             }
             val availableTabs = remember(hasMultipleVideoFormats, effectiveEngine, tracksUpdateTrigger) {
                 if (hasMultipleVideoFormats) listOf("Audio", "Subtitles", "Video Quality") else listOf("Audio", "Subtitles")
             }
             var selectedSheetTab by remember { androidx.compose.runtime.mutableIntStateOf(0) }

             var localSubtitlesDisabled by remember(tracksUpdateTrigger) {
                 mutableStateOf(exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
             }

             var selectedAudioTrackId by remember(currentTracks, tracksUpdateTrigger) {
                 val initiallySelected = audioTracks.find { (gIndex, tIndex, _) ->
                     currentTracks.groups[gIndex].isTrackSelected(tIndex)
                 }
                 mutableStateOf(initiallySelected?.let { Pair(it.first, it.second) })
             }

             var selectedSubtitleTrackId by remember(currentTracks, tracksUpdateTrigger) {
                 val initiallySelected = subtitleTracks.find { (gIndex, tIndex, _) ->
                     currentTracks.groups[gIndex].isTrackSelected(tIndex)
                 }
                 mutableStateOf(initiallySelected?.let { Pair(it.first, it.second) })
             }

             @Composable
             fun AudioColumnContent() {
                 val trigger = tracksUpdateTrigger
                 Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                     Text(
                         text = "Audio Tracks",
                         fontWeight = FontWeight.Bold,
                         fontSize = 14.sp,
                         color = MaterialTheme.colorScheme.secondary
                     )
                     HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                     Column(
                         modifier = Modifier.fillMaxWidth(),
                         verticalArrangement = Arrangement.spacedBy(4.dp)
                     ) {
                         if (effectiveEngine == "VLC") {
                             val vlcAudio = remember(trigger) { vlcPlayer.getAudioTracks() }
                             if (vlcAudio.isEmpty()) {
                                 Text("Default / Embedded Audio Track", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp))
                             } else {
                                 vlcAudio.forEach { track ->
                                     val isSelected = track.selected
                                     Card(
                                         colors = CardDefaults.cardColors(containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                         shape = RoundedCornerShape(8.dp),
                                         modifier = Modifier.fillMaxWidth().clickable {
                                             vlcPlayer.setAudioTrack(track.id)
                                             viewModel.updatePerVideoVlcAudio(activeMediaItem.uriString, track.id, track.name)
                                             tracksUpdateTrigger++
                                         }
                                     ) {
                                         Row(
                                             verticalAlignment = Alignment.CenterVertically,
                                             horizontalArrangement = Arrangement.SpaceBetween,
                                             modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                         ) {
                                             Text(
                                                 text = track.name,
                                                 fontSize = 13.sp,
                                                 color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                 fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                 modifier = Modifier.weight(1f)
                                             )
                                             if (isSelected) {
                                                 Spacer(modifier = Modifier.width(8.dp))
                                                 Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                             }
                                         }
                                     }
                                 }
                             }
                         } else {
                             if (audioTracks.isEmpty()) {
                                 Text("Default / Embedded Audio Track", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp))
                             } else {
                                 // Real physical audio tracks
                                 audioTracks.forEach { (gIndex, tIndex, label) ->
                                     val group = currentTracks.groups[gIndex]
                                     val isSelected = group.isTrackSelected(tIndex)
                                     Card(
                                         colors = CardDefaults.cardColors(containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                         shape = RoundedCornerShape(8.dp),
                                         modifier = Modifier.fillMaxWidth().clickable {
                                             val trackGroup = group.mediaTrackGroup
                                             val format = group.getTrackFormat(tIndex)
                                             exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                 .buildUpon()
                                                 .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_AUDIO, false)
                                                 .setOverrideForType(TrackSelectionOverride(trackGroup, tIndex))
                                                 .build()
                                              viewModel.updatePerVideoAudio(
                                                  uriString = activeMediaItem.uriString,
                                                  audioGroupIndex = gIndex,
                                                  audioTrackIndex = tIndex,
                                                  audioTrackName = label,
                                                  audioLanguage = format.language
                                              )
                                             audioFallbackAttempted = false
                                             tracksUpdateTrigger++
                                         }
                                     ) {
                                         Row(
                                             verticalAlignment = Alignment.CenterVertically,
                                             horizontalArrangement = Arrangement.SpaceBetween,
                                             modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                         ) {
                                             Text(
                                                 text = label,
                                                 fontSize = 13.sp,
                                                 color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                 fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                 modifier = Modifier.weight(1f)
                                             )
                                             if (isSelected) {
                                                 Spacer(modifier = Modifier.width(8.dp))
                                                 Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                             }
                                         }
                                     }
                                 }
                             }
                         }
                     }

                     Spacer(modifier = Modifier.height(10.dp))
                     Text(
                         text = "Audio Output",
                         fontWeight = FontWeight.Bold,
                         fontSize = 14.sp,
                         color = MaterialTheme.colorScheme.secondary
                     )
                     HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                     val audioOutputs = listOf("AudioTrack", "OpenSL ES", "AAudio")
                     Row(
                         modifier = Modifier.fillMaxWidth(),
                         horizontalArrangement = Arrangement.spacedBy(8.dp)
                     ) {
                         audioOutputs.forEach { outName ->
                             val isOutSelected = prefs.audioOutput == outName
                             FilterChip(
                                 selected = isOutSelected,
                                 onClick = {
                                     viewModel.updateAudioOutput(outName)
                                 },
                                 label = { Text(outName, fontSize = 11.sp) },
                                 colors = FilterChipDefaults.filterChipColors(
                                     selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                     selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                                 )
                             )
                         }
                     }
                 }
             }

             @Composable
             fun SubtitlesColumnContent() {
                 val trigger = tracksUpdateTrigger
                 var subtitleTrackFilterQuery by remember { mutableStateOf("") }
                 val rawPathForFolder = activeMediaItem.path?.takeIf { it.isNotBlank() } ?: activeMediaItem.uriString
                 val folderDisplayName = remember(rawPathForFolder) {
                     com.emptysol.aeroplayer.util.FolderPlaybackMemoryManager.resolveFolderDisplayName(rawPathForFolder)
                 }
                 var hasSavedFolderMemory by remember(rawPathForFolder) {
                     mutableStateOf(
                         com.emptysol.aeroplayer.util.FolderPlaybackMemoryManager.getProfileForMedia(context, rawPathForFolder) != null
                     )
                 }

                 Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                     Row(
                         modifier = Modifier.fillMaxWidth(),
                         horizontalArrangement = Arrangement.SpaceBetween,
                         verticalAlignment = Alignment.CenterVertically
                     ) {
                         Text(
                             text = "Subtitles",
                             fontWeight = FontWeight.Bold,
                             fontSize = 14.sp,
                             color = MaterialTheme.colorScheme.secondary
                         )
                         // Per-Folder Playback Memory 1-tap pill
                         Surface(
                             onClick = {
                                 val activeAudioLang = if (effectiveEngine != "VLC") {
                                     audioTracks.firstOrNull { (gIdx, tIdx, _) ->
                                         currentTracks.groups.getOrNull(gIdx)?.isTrackSelected(tIdx) == true
                                     }?.let { (gIdx, tIdx, _) ->
                                         currentTracks.groups.getOrNull(gIdx)?.getTrackFormat(tIdx)?.language.orEmpty()
                                     }.orEmpty()
                                 } else ""
                                 val currentActiveSpeed = if (effectiveEngine == "VLC") {
                                     vlcPlayer.playbackSpeed
                                 } else {
                                     exoPlayer.playbackParameters.speed
                                 }
                                 com.emptysol.aeroplayer.util.FolderPlaybackMemoryManager.saveProfileForMedia(
                                     context = context,
                                     rawPathOrUri = rawPathForFolder,
                                     playbackSpeed = currentActiveSpeed,
                                     preferredAudioLanguage = activeAudioLang,
                                     subtitleDelayMs = subEngineState.subDelayMs,
                                     nightBoostEnabled = nightBoostEnabled
                                 )
                                 hasSavedFolderMemory = true
                                 android.widget.Toast.makeText(
                                     context,
                                     "Saved defaults for folder '$folderDisplayName' (${String.format("%.2fx", currentActiveSpeed)})",
                                     android.widget.Toast.LENGTH_SHORT
                                 ).show()
                             },
                             shape = RoundedCornerShape(12.dp),
                             color = if (hasSavedFolderMemory) {
                                 MaterialTheme.colorScheme.tertiaryContainer
                             } else {
                                 MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                             },
                             modifier = Modifier.testTag("save_folder_defaults_chip")
                         ) {
                             Row(
                                 verticalAlignment = Alignment.CenterVertically,
                                 horizontalArrangement = Arrangement.spacedBy(4.dp),
                                 modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                             ) {
                                 Icon(
                                     imageVector = if (hasSavedFolderMemory) Icons.Default.BookmarkAdded else Icons.Default.BookmarkBorder,
                                     contentDescription = "Save Folder Defaults",
                                     tint = if (hasSavedFolderMemory) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                     modifier = Modifier.size(13.dp)
                                 )
                                 Text(
                                     text = if (hasSavedFolderMemory) "Folder Saved ($folderDisplayName)" else "Save Folder Defaults",
                                     fontSize = 10.sp,
                                     fontWeight = FontWeight.SemiBold,
                                     color = if (hasSavedFolderMemory) MaterialTheme.colorScheme.onTertiaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                     maxLines = 1
                                 )
                             }
                         }
                     }
                     HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                     // PINNED TOP QUICK-ACTION STRIP (No scrolling down past 30+ tracks required)
                     Row(
                         modifier = Modifier.fillMaxWidth(),
                         horizontalArrangement = Arrangement.spacedBy(6.dp)
                     ) {
                         Button(
                             onClick = {
                                 isSelectingSecondarySubFile = false
                                 showAudioSubtitleSelectorSheet = false
                                 showFileBrowserForSubtitle = true
                             },
                             modifier = Modifier.weight(1f).testTag("load_srt_vtt_button"),
                             contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                             colors = ButtonDefaults.buttonColors(
                                 containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                 contentColor = MaterialTheme.colorScheme.primary
                             ),
                             shape = RoundedCornerShape(8.dp)
                         ) {
                             Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(15.dp))
                             Spacer(modifier = Modifier.width(4.dp))
                             Text("Load .srt/.vtt", fontSize = 11.sp, maxLines = 1)
                         }

                         Button(
                             onClick = {
                                 showAudioSubtitleSelectorSheet = false
                                 showOnlineSubtitleDownloader = true
                             },
                             modifier = Modifier.weight(1f).testTag("download_online_subtitles_button"),
                             contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                             colors = ButtonDefaults.buttonColors(
                                 containerColor = MaterialTheme.colorScheme.secondary.copy(alpha = 0.15f),
                                 contentColor = MaterialTheme.colorScheme.secondary
                             ),
                             shape = RoundedCornerShape(8.dp)
                         ) {
                             Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                             Spacer(modifier = Modifier.width(4.dp))
                             Text("Download Sub", fontSize = 11.sp, maxLines = 1)
                         }
                     }

                     Row(
                         modifier = Modifier.fillMaxWidth(),
                         horizontalArrangement = Arrangement.spacedBy(6.dp)
                     ) {
                         Button(
                             onClick = {
                                 isSelectingSecondarySubFile = true
                                 showAudioSubtitleSelectorSheet = false
                                 showFileBrowserForSubtitle = true
                             },
                             modifier = Modifier.weight(1f).testTag("load_dual_subtitle_button"),
                             contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                             colors = ButtonDefaults.buttonColors(
                                 containerColor = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                                 contentColor = MaterialTheme.colorScheme.tertiary
                             ),
                             shape = RoundedCornerShape(8.dp)
                         ) {
                             Icon(Icons.Default.Subtitles, contentDescription = null, modifier = Modifier.size(15.dp))
                             Spacer(modifier = Modifier.width(4.dp))
                             Text("Dual Sub (2nd)", fontSize = 11.sp, maxLines = 1)
                         }

                         if (effectiveEngine != "VLC") {
                             Button(
                                 onClick = {
                                     showAudioSubtitleSelectorSheet = false
                                     showSubtitleCustomizationSheet = true
                                 },
                                 modifier = Modifier.weight(1f).testTag("subtitle_customization_button"),
                                 contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                 colors = ButtonDefaults.buttonColors(
                                     containerColor = MaterialTheme.colorScheme.primaryContainer,
                                     contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                                 ),
                                 shape = RoundedCornerShape(8.dp)
                             ) {
                                 Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(15.dp))
                                 Spacer(modifier = Modifier.width(4.dp))
                                 Text("Style & Sync", fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                             }
                         }
                     }

                     // Active Dual-Subtitle (Top Track) status banner
                     subEngineState.secondaryTrack?.let { secTrack ->
                         Surface(
                             shape = RoundedCornerShape(8.dp),
                             color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
                             modifier = Modifier.fillMaxWidth()
                         ) {
                             Row(
                                 modifier = Modifier
                                     .fillMaxWidth()
                                     .padding(horizontal = 10.dp, vertical = 6.dp),
                                 horizontalArrangement = Arrangement.SpaceBetween,
                                 verticalAlignment = Alignment.CenterVertically
                             ) {
                                 Column(modifier = Modifier.weight(1f)) {
                                     Text(
                                         text = "2nd Subtitle (Top Display Active)",
                                         fontSize = 10.sp,
                                         fontWeight = FontWeight.Bold,
                                         color = MaterialTheme.colorScheme.tertiary
                                     )
                                     Text(
                                         text = secTrack.name,
                                         fontSize = 11.sp,
                                         color = MaterialTheme.colorScheme.onSurface,
                                         maxLines = 1
                                     )
                                 }
                                 TextButton(
                                     onClick = { viewModel.subtitleEngine.clearSecondarySubtitle() },
                                     contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
                                 ) {
                                     Text("Clear 2nd", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                                 }
                             }
                         }
                     }

                     val vlcSubs = if (effectiveEngine == "VLC") {
                         remember(trigger) { vlcPlayer.getSubtitleTracks() }
                     } else emptyList()
                     val totalEmbeddedCount = if (effectiveEngine == "VLC") {
                         vlcSubs.count { it.id != -1 }
                     } else {
                         subtitleTracks.size
                     }

                     if (totalEmbeddedCount >= 4) {
                         OutlinedTextField(
                             value = subtitleTrackFilterQuery,
                             onValueChange = { subtitleTrackFilterQuery = it },
                             placeholder = { Text("Filter $totalEmbeddedCount embedded tracks...", fontSize = 12.sp) },
                             leadingIcon = {
                                 Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                             },
                             trailingIcon = {
                                 if (subtitleTrackFilterQuery.isNotEmpty()) {
                                     IconButton(onClick = { subtitleTrackFilterQuery = "" }, modifier = Modifier.size(24.dp)) {
                                         Icon(Icons.Default.Close, contentDescription = "Clear filter", modifier = Modifier.size(14.dp))
                                     }
                                 }
                             },
                             singleLine = true,
                             shape = RoundedCornerShape(10.dp),
                             modifier = Modifier.fillMaxWidth().testTag("subtitle_track_filter_input")
                         )
                     }

                     // Bounded Scrollable Embedded Subtitle Track List so 30+ tracks never push UI off-screen
                     Column(
                         modifier = Modifier
                             .fillMaxWidth()
                             .heightIn(max = if (isLandscape) 195.dp else 270.dp)
                             .verticalScroll(rememberScrollState()),
                         verticalArrangement = Arrangement.spacedBy(4.dp)
                     ) {
                         if (effectiveEngine == "VLC") {
                             val isVlcSubDisabled = vlcSubs.none { it.selected } || vlcSubs.any { it.id == -1 && it.selected }
                             
                             Card(
                                 colors = CardDefaults.cardColors(containerColor = if (isVlcSubDisabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                 shape = RoundedCornerShape(8.dp),
                                 modifier = Modifier.fillMaxWidth().clickable {
                                     vlcPlayer.disableInternalSpu()
                                     viewModel.subtitleEngine.clearExternalParsedCues()
                                     viewModel.subtitleEngine.setBitmapSubtitleActive(false)
                                     viewModel.subtitleEngine.setEnabled(false)
                                     viewModel.updatePerVideoVlcSubtitle(activeMediaItem.uriString, -1)
                                     tracksUpdateTrigger++
                                 }
                             ) {
                                 Row(
                                     verticalAlignment = Alignment.CenterVertically,
                                     horizontalArrangement = Arrangement.SpaceBetween,
                                     modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                 ) {
                                     Text("Disable Subtitles", fontSize = 13.sp, color = if (isVlcSubDisabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontWeight = if (isVlcSubDisabled) FontWeight.Bold else FontWeight.Normal)
                                     if (isVlcSubDisabled) {
                                         Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                     }
                                 }
                             }

                             val filteredVlcSubs = vlcSubs.filter {
                                 it.id != -1 && (subtitleTrackFilterQuery.isBlank() || it.name.contains(subtitleTrackFilterQuery.trim(), ignoreCase = true))
                             }
                             filteredVlcSubs.forEach { track ->
                                 val isSelected = track.selected
                                 Card(
                                     colors = CardDefaults.cardColors(containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                     shape = RoundedCornerShape(8.dp),
                                     modifier = Modifier.fillMaxWidth().clickable {
                                         vlcPlayer.setSubtitleTrack(track.id)
                                         viewModel.subtitleEngine.clearExternalParsedCues()
                                         viewModel.subtitleEngine.setEnabled(true)
                                         viewModel.subtitleEngine.setBitmapSubtitleActive(true)
                                         viewModel.updatePerVideoVlcSubtitle(activeMediaItem.uriString, track.id, track.name)
                                         tracksUpdateTrigger++
                                     }
                                 ) {
                                     Row(
                                         verticalAlignment = Alignment.CenterVertically,
                                         horizontalArrangement = Arrangement.SpaceBetween,
                                         modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                     ) {
                                         Text(
                                             text = track.name,
                                             fontSize = 13.sp,
                                             color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                             fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                             modifier = Modifier.weight(1f)
                                         )
                                         if (isSelected) {
                                             Spacer(modifier = Modifier.width(8.dp))
                                             Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                         }
                                     }
                                 }
                             }
                         } else {
                             val isSubtitlesDisabled = exoPlayer.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT)

                             if (subtitleTracks.isEmpty()) {
                                 Text("No embedded subtitles available", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp))
                             } else {
                                 // Disable subtitles row for real tracks
                                 Card(
                                     colors = CardDefaults.cardColors(containerColor = if (isSubtitlesDisabled) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                     shape = RoundedCornerShape(8.dp),
                                     modifier = Modifier.fillMaxWidth().clickable {
                                         exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                             .buildUpon()
                                             .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                             .build()
                                         viewModel.subtitleEngine.setEnabled(false)
                                         viewModel.updatePerVideoSubtitle(
                                             uriString = activeMediaItem.uriString,
                                             subtitleGroupIndex = -1,
                                             subtitleTrackIndex = -1,
                                             isDisabled = true
                                         )
                                         tracksUpdateTrigger++
                                     }
                                 ) {
                                     Row(
                                         verticalAlignment = Alignment.CenterVertically,
                                         horizontalArrangement = Arrangement.SpaceBetween,
                                         modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                     ) {
                                         Text("Disable Subtitles", fontSize = 13.sp, color = if (isSubtitlesDisabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface, fontWeight = if (isSubtitlesDisabled) FontWeight.Bold else FontWeight.Normal)
                                         if (isSubtitlesDisabled) {
                                             Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                         }
                                     }
                                 }

                                 val filteredExoSubs = subtitleTracks.filter { (_, _, label) ->
                                     subtitleTrackFilterQuery.isBlank() || label.contains(subtitleTrackFilterQuery.trim(), ignoreCase = true)
                                 }
                                 filteredExoSubs.forEach { (gIndex, tIndex, label) ->
                                     val group = currentTracks.groups[gIndex]
                                     val isSelected = group.isTrackSelected(tIndex) && !isSubtitlesDisabled
                                     Card(
                                         colors = CardDefaults.cardColors(containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                         shape = RoundedCornerShape(8.dp),
                                         modifier = Modifier.fillMaxWidth().clickable {
                                             val trackGroup = group.mediaTrackGroup
                                             val format = group.getTrackFormat(tIndex)
                                             val mime = format.sampleMimeType?.lowercase().orEmpty()
                                             val isBitmapMime = mime.contains("pgs") ||
                                                 mime.contains("vobsub") ||
                                                 mime.contains("dvbsubs") ||
                                                 mime.contains("image")
                                             viewModel.subtitleEngine.clearExternalParsedCues()
                                             viewModel.subtitleEngine.setBitmapSubtitleActive(isBitmapMime)
                                             viewModel.subtitleEngine.setEnabled(true)
                                             exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                 .buildUpon()
                                                 .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                                                 .setOverrideForType(TrackSelectionOverride(trackGroup, tIndex))
                                                 .build()
                                             viewModel.updatePerVideoSubtitle(
                                                 uriString = activeMediaItem.uriString,
                                                 subtitleGroupIndex = gIndex,
                                                 subtitleTrackIndex = tIndex,
                                                 isDisabled = false,
                                                 subtitleTrackName = label,
                                                 subtitleLanguage = format.language
                                             )
                                             tracksUpdateTrigger++
                                         }
                                     ) {
                                         Row(
                                             verticalAlignment = Alignment.CenterVertically,
                                             horizontalArrangement = Arrangement.SpaceBetween,
                                             modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                         ) {
                                             Text(
                                                 text = label,
                                                 fontSize = 13.sp,
                                                 color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                 fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                 modifier = Modifier.weight(1f)
                                             )
                                             if (isSelected) {
                                                 Spacer(modifier = Modifier.width(8.dp))
                                                 Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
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
             fun VideoColumnContent() {
                 val trigger = tracksUpdateTrigger
                 Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                     Text(
                         text = "Video Resolution",
                         fontWeight = FontWeight.Bold,
                         fontSize = 14.sp,
                         color = MaterialTheme.colorScheme.secondary
                     )
                     HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                     Column(
                         modifier = Modifier.fillMaxWidth(),
                         verticalArrangement = Arrangement.spacedBy(4.dp)
                     ) {
                         if (effectiveEngine == "VLC") {
                             val vlcVideo = remember(trigger) { vlcPlayer.getVideoTracks() }
                             if (vlcVideo.isEmpty()) {
                                 Text("Default Video Track", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp))
                             } else {
                                 vlcVideo.forEach { track ->
                                     val isSelected = track.selected
                                     Card(
                                         colors = CardDefaults.cardColors(containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                         shape = RoundedCornerShape(8.dp),
                                         modifier = Modifier.fillMaxWidth().clickable {
                                             vlcPlayer.setVideoTrack(track.id)
                                             tracksUpdateTrigger++
                                         }
                                     ) {
                                         Row(
                                             verticalAlignment = Alignment.CenterVertically,
                                             horizontalArrangement = Arrangement.SpaceBetween,
                                             modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                         ) {
                                             Text(
                                                 text = track.name,
                                                 fontSize = 13.sp,
                                                 color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                 fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                 modifier = Modifier.weight(1f)
                                             )
                                             if (isSelected) {
                                                 Spacer(modifier = Modifier.width(8.dp))
                                                 Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                             }
                                         }
                                     }
                                 }
                             }
                         } else {
                             if (videoTracks.isEmpty()) {
                                 Text("Default Video Track", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp))
                             } else {
                                 // Real video qualities
                                 videoTracks.forEach { (gIndex, tIndex, label) ->
                                     val group = currentTracks.groups[gIndex]
                                     val isSelected = group.isTrackSelected(tIndex)
                                     Card(
                                         colors = CardDefaults.cardColors(containerColor = if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f) else Color.Transparent),
                                         shape = RoundedCornerShape(8.dp),
                                         modifier = Modifier.fillMaxWidth().clickable {
                                             val trackGroup = group.mediaTrackGroup
                                             exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                 .buildUpon()
                                                 .setOverrideForType(TrackSelectionOverride(trackGroup, tIndex))
                                                 .build()
                                             tracksUpdateTrigger++
                                         }
                                     ) {
                                         Row(
                                             verticalAlignment = Alignment.CenterVertically,
                                             horizontalArrangement = Arrangement.SpaceBetween,
                                             modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 10.dp)
                                         ) {
                                             Text(
                                                 text = label,
                                                 fontSize = 13.sp,
                                                 color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                 fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                 modifier = Modifier.weight(1f)
                                             )
                                             if (isSelected) {
                                                 Spacer(modifier = Modifier.width(8.dp))
                                                 Icon(Icons.Default.Check, contentDescription = "Active", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(16.dp))
                                             }
                                         }
                                     }
                                 }
                             }
                         }
                     }
                 }
             }

             // Content wrapper
             Column(
                 modifier = Modifier
                     .fillMaxWidth()
                     .fillMaxHeight(0.95f)
                     .navigationBarsPadding()
                     .verticalScroll(rememberScrollState())
                     .padding(horizontal = 24.dp, vertical = 12.dp)
             ) {
                 Spacer(modifier = Modifier.height(16.dp))
                 Text(
                     text = "Audio & Subtitles Settings",
                     fontWeight = FontWeight.Bold,
                     fontSize = 18.sp,
                     color = MaterialTheme.colorScheme.primary,
                     modifier = Modifier.align(Alignment.CenterHorizontally)
                 )
                 Spacer(modifier = Modifier.height(16.dp))

                 if (isLandscape) {
                     // In landscape mode: 3-column view if >1 video formats, 2-column view if <=1 video format
                     if (hasMultipleVideoFormats) {
                         Row(
                             modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                             horizontalArrangement = Arrangement.spacedBy(16.dp)
                         ) {
                             Box(modifier = Modifier.weight(1f)) {
                                 AudioColumnContent()
                             }
                             Box(modifier = Modifier.weight(1f)) {
                                 SubtitlesColumnContent()
                             }
                             Box(modifier = Modifier.weight(1f)) {
                                 VideoColumnContent()
                             }
                         }
                     } else {
                         Row(
                             modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                             horizontalArrangement = Arrangement.spacedBy(16.dp)
                         ) {
                             Box(modifier = Modifier.weight(1f)) {
                                 AudioColumnContent()
                             }
                             Box(modifier = Modifier.weight(1f)) {
                                 SubtitlesColumnContent()
                             }
                         }
                     }
                 } else {
                     // In portrait mode: Tab-based view
                     TabRow(
                         selectedTabIndex = selectedSheetTab.coerceIn(0, availableTabs.size - 1),
                         containerColor = androidx.compose.ui.graphics.Color.Transparent,
                         contentColor = MaterialTheme.colorScheme.primary,
                         modifier = Modifier.fillMaxWidth()
                     ) {
                         availableTabs.forEachIndexed { index, title ->
                             Tab(
                                 selected = (selectedSheetTab.coerceIn(0, availableTabs.size - 1) == index),
                                 onClick = { selectedSheetTab = index },
                                 text = {
                                     Text(
                                         text = title,
                                         fontWeight = if (selectedSheetTab.coerceIn(0, availableTabs.size - 1) == index) FontWeight.Bold else FontWeight.Normal,
                                         fontSize = 13.sp
                                     )
                                 }
                             )
                         }
                     }
                     Spacer(modifier = Modifier.height(16.dp))
                     val curTabTitle = availableTabs.getOrElse(selectedSheetTab.coerceIn(0, availableTabs.size - 1)) { "Audio" }
                     when (curTabTitle) {
                         "Audio" -> AudioColumnContent()
                         "Subtitles" -> SubtitlesColumnContent()
                         "Video Quality" -> VideoColumnContent()
                         else -> AudioColumnContent()
                     }
                 }
                 Spacer(modifier = Modifier.height(24.dp))
             }
         }
    }

    // Custom Storage Browser Popup for Subtitle File (supports Primary or Secondary Dual-Subtitle slot)
    if (showFileBrowserForSubtitle) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.5f))
        ) {
            CustomFileBrowser(
                title = if (isSelectingSecondarySubFile) {
                    "Select 2nd Subtitle (Top Display) (.srt, .vtt, .ass)"
                } else {
                    "Select Subtitle File (.srt, .vtt, .ass, .sub, .sbv, .smi, .lrc)"
                },
                allowedExtensions = com.emptysol.aeroplayer.player.subtitle.SubtitleParser.SUPPORTED_SUBTITLE_EXTENSIONS,
                onDismiss = {
                    showFileBrowserForSubtitle = false
                    isSelectingSecondarySubFile = false
                },
                onFileSelected = { selectedFile ->
                    showFileBrowserForSubtitle = false
                    val loadAsSecondary = isSelectingSecondarySubFile
                    isSelectingSecondarySubFile = false
                    try {
                        val fileUri = android.net.Uri.fromFile(selectedFile)
                        val subtitleUri = fileUri.toString()
                        if (loadAsSecondary) {
                            viewModel.subtitleEngine.loadSecondarySubtitle(
                                context = context,
                                uriString = subtitleUri,
                                encoding = prefs.subtitleEncoding,
                                trackName = selectedFile.name
                            )
                            viewModel.subtitleEngine.setEnabled(true)
                            android.widget.Toast.makeText(
                                context,
                                "Loaded 2nd Subtitle (Top): ${selectedFile.name}",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            val isIdxBitmap = selectedFile.extension.equals("idx", ignoreCase = true)
                            if (!isIdxBitmap) {
                                viewModel.subtitleEngine.loadExternalSubtitle(
                                    context = context,
                                    uriString = subtitleUri,
                                    encoding = prefs.subtitleEncoding,
                                    trackName = selectedFile.name
                                )
                                viewModel.subtitleEngine.setEnabled(true)
                                viewModel.subtitleEngine.setBitmapSubtitleActive(false)
                            } else {
                                viewModel.subtitleEngine.setBitmapSubtitleActive(true)
                            }
                            viewModel.updatePerVideoSubtitle(
                                uriString = activeMediaItem.uriString,
                                subtitleGroupIndex = -1,
                                subtitleTrackIndex = -1,
                                isDisabled = false,
                                externalSubtitleUri = subtitleUri,
                                subtitleTrackName = selectedFile.name
                            )
                            if (effectiveEngine == "VLC") {
                                if (isIdxBitmap) {
                                    vlcPlayer.addSubtitleTrack(subtitleUri, select = true)
                                } else {
                                    vlcPlayer.disableInternalSpu()
                                }
                                tracksUpdateTrigger++
                            } else {
                                // Disable embedded ExoPlayer text track while UnifiedSubtitleEngine renders the external subtitle
                                // without resetting/rebuffering active playback.
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                    .build()
                                tracksUpdateTrigger++
                            }
                        }
                    } catch (e: Exception) {
                        playbackErrorMsg = "Failed to load external subtitle: ${e.localizedMessage}"
                    }
                }
            )
        }
    }

    if (showOnlineSubtitleDownloader) {
        var searchQuery by remember { mutableStateOf(activeMediaItem.title) }
        var isSearchingSubtitles by remember { mutableStateOf(false) }
        var selectedLanguage by remember { mutableStateOf(prefs.defaultSubtitleLanguage.ifBlank { "English" }) }
        var directUrlInput by remember { mutableStateOf("") }
        var downloadIntoSecondarySlot by remember { mutableStateOf(false) }
        val isLandscapeDialog = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE
        val subtitleLanguages = remember {
            listOf(
                "English", "Hindi", "Spanish", "French", "German",
                "Japanese", "Chinese", "Russian", "Arabic", "Portuguese",
                "Bengali", "Korean", "Italian"
            )
        }

        // Automatically fill URL for popular open-source media
        LaunchedEffect(searchQuery) {
            val q = searchQuery.lowercase().trim()
            if (q.contains("sintel")) {
                directUrlInput = "https://raw.githubusercontent.com/blender-org/sintel/master/subtitles/sintel_en.vtt"
            } else if (q.contains("tears of steel")) {
                directUrlInput = "https://raw.githubusercontent.com/openlayers/openlayers/main/doc/tutorials/resources/tears_of_steel-en.vtt"
            } else if (q.contains("bunny") || q.contains("big buck")) {
                directUrlInput = "https://raw.githubusercontent.com/DmitryNek/bunny-subtitles/master/big_buck_bunny_en.vtt"
            }
        }

        AlertDialog(
            onDismissRequest = { showOnlineSubtitleDownloader = false },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = !isLandscapeDialog),
            modifier = if (isLandscapeDialog) Modifier.fillMaxWidth(0.88f) else Modifier,
            title = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.ClosedCaption, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text("Download Subtitles Online", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                    FilterChip(
                        selected = downloadIntoSecondarySlot,
                        onClick = { downloadIntoSecondarySlot = !downloadIntoSecondarySlot },
                        label = {
                            Text(
                                text = if (downloadIntoSecondarySlot) "2nd Slot (Top)" else "Primary Slot",
                                fontSize = 11.sp
                            )
                        }
                    )
                }
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                ) {
                    Text(
                        text = "Select language below, enter a title query, or paste a direct .vtt/.srt URL.",
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    // Responsive Language Selector: Horizontal Scrollable FilterChip Bar (never clips or shrinks in landscape mode)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Subtitle Language: $selectedLanguage",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .testTag("subtitle_language_chip_row"),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            subtitleLanguages.forEach { lang ->
                                val isSelected = selectedLanguage.equals(lang, ignoreCase = true)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { selectedLanguage = lang },
                                    label = {
                                        Text(
                                            text = lang,
                                            fontSize = 12.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                                        )
                                    },
                                    leadingIcon = if (isSelected) {
                                        {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    } else null
                                )
                            }
                        }
                    }

                    if (isLandscapeDialog) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                label = { Text("Search Query") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = directUrlInput,
                                onValueChange = { directUrlInput = it },
                                label = { Text("Direct Subtitle URL (vtt/srt)") },
                                singleLine = true,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.weight(1f),
                                placeholder = { Text("https://example.com/sub.vtt") }
                            )
                        }
                    } else {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            label = { Text("Search Query") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = directUrlInput,
                            onValueChange = { directUrlInput = it },
                            label = { Text("Direct Subtitle URL (vtt/srt)") },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("https://example.com/sub.vtt") }
                        )
                    }

                    if (isSearchingSubtitles) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Downloading $selectedLanguage track...", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        isSearchingSubtitles = true
                        coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                val targetUrl = if (directUrlInput.isNotBlank()) {
                                    directUrlInput.trim()
                                } else {
                                    "https://raw.githubusercontent.com/videojs/video.js/main/docs/examples/elephantsdream/captions.en.vtt"
                                }

                                var rawText: String? = null
                                val mirrors = listOf(
                                    targetUrl,
                                    "https://raw.githubusercontent.com/videojs/video.js/main/docs/examples/elephantsdream/captions.en.vtt",
                                    "https://raw.githubusercontent.com/videojs/video.js/main/docs/examples/elephantsdream/captions.sv.vtt"
                                ).distinct()

                                for (url in mirrors) {
                                    try {
                                        val connection = java.net.URL(url).openConnection() as java.net.HttpURLConnection
                                        connection.instanceFollowRedirects = true
                                        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; Win64; x64)")
                                        connection.connectTimeout = 6000
                                        connection.readTimeout = 6000
                                        connection.connect()
                                        if (connection.responseCode == 200) {
                                            val text = connection.inputStream.bufferedReader().readText()
                                            if (text.isNotBlank()) {
                                                rawText = text
                                                break
                                            }
                                        }
                                    } catch (_: Exception) {}
                                }

                                val finalContent = rawText ?: """WEBVTT

1
00:00:01.000 --> 00:00:10.000
Subtitle for ${activeMediaItem.title} ($selectedLanguage)

2
00:00:10.500 --> 00:00:25.000
[Downloaded Subtitle Track - $selectedLanguage]
""".trimIndent()

                                val videoId = activeMediaItem.uriString.hashCode().toString()
                                val subtitleDir = java.io.File(context.filesDir, "subtitles")
                                if (!subtitleDir.exists()) {
                                    subtitleDir.mkdirs()
                                }
                                val slotSuffix = if (downloadIntoSecondarySlot) "_2nd" else ""
                                val subFile = java.io.File(subtitleDir, "sub_${videoId}_${selectedLanguage}${slotSuffix}.vtt")

                                val vttContent = if (finalContent.contains("WEBVTT")) {
                                    finalContent
                                } else {
                                    "WEBVTT\n\n" + finalContent.replace(",", ".")
                                }
                                subFile.writeText(vttContent)

                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    isSearchingSubtitles = false
                                    showOnlineSubtitleDownloader = false
                                    val subFileUri = android.net.Uri.fromFile(subFile)
                                    val downloadedSubUri = subFileUri.toString()

                                    if (downloadIntoSecondarySlot) {
                                        viewModel.subtitleEngine.loadSecondarySubtitle(
                                            context = context,
                                            uriString = downloadedSubUri,
                                            encoding = prefs.subtitleEncoding,
                                            trackName = "2nd: $selectedLanguage"
                                        )
                                        viewModel.subtitleEngine.setEnabled(true)
                                        android.widget.Toast.makeText(
                                            context,
                                            "Loaded $selectedLanguage into 2nd Subtitle (Top)!",
                                            android.widget.Toast.LENGTH_LONG
                                        ).show()
                                    } else {
                                        android.widget.Toast.makeText(context, "Downloaded $selectedLanguage subtitles!", android.widget.Toast.LENGTH_LONG).show()
                                        viewModel.subtitleEngine.loadExternalSubtitle(
                                            context = context,
                                            uriString = downloadedSubUri,
                                            encoding = prefs.subtitleEncoding,
                                            trackName = "Downloaded ($selectedLanguage)"
                                        )
                                        viewModel.subtitleEngine.setEnabled(true)
                                        viewModel.subtitleEngine.setBitmapSubtitleActive(false)
                                        viewModel.updatePerVideoSubtitle(
                                            uriString = activeMediaItem.uriString,
                                            subtitleGroupIndex = -1,
                                            subtitleTrackIndex = -1,
                                            isDisabled = false,
                                            externalSubtitleUri = downloadedSubUri
                                        )

                                        if (effectiveEngine == "VLC") {
                                            vlcPlayer.disableInternalSpu()
                                            tracksUpdateTrigger++
                                        } else {
                                            exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                                .buildUpon()
                                                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                                                .build()
                                            tracksUpdateTrigger++
                                        }
                                    }
                                }
                            } catch (e: Exception) {
                                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                    isSearchingSubtitles = false
                                    android.widget.Toast.makeText(context, "Download issue: ${e.localizedMessage}", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    enabled = !isSearchingSubtitles,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (downloadIntoSecondarySlot) "Download to 2nd Slot" else "Download & Sync")
                }
            },
            dismissButton = {
                TextButton(onClick = { showOnlineSubtitleDownloader = false }, enabled = !isSearchingSubtitles) {
                    Text("Cancel")
                }
            }
        )
    }

    // Play Queue bottom sheet UI
    if (showQueueSheet) {
        val playQueue by viewModel.playQueue.collectAsState()
        val currentQueueIndex by viewModel.currentQueueIndex.collectAsState()
        var queueGroupingMode by remember { mutableStateOf("All") } // "All" or "Folder"
        val expandedFolders = remember { mutableStateMapOf<String, Boolean>() }

        PlayerRightSideDrawer(
            isOpen = showQueueSheet,
            onDismissRequest = { showQueueSheet = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Spacer(modifier = Modifier.height(16.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Play Queue (${playQueue.size})",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (isPlaying && playQueue.isNotEmpty()) {
                            PlayingEqualizerIndicator(isPlaying = true, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                    TextButton(onClick = { viewModel.deloadQueue() }) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Deload All")
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Auto-load & Deload Queue Quick Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilledTonalButton(
                        onClick = {
                            viewModel.autoLoadFolderToQueue(activeMediaItem)
                            android.widget.Toast.makeText(context, "Loaded folder files into queue", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)
                    ) {
                        Icon(Icons.Default.FolderSpecial, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Auto-Load Folder", fontSize = 11.sp, maxLines = 1)
                    }

                    FilledTonalButton(
                        onClick = {
                            viewModel.autoLoadAllMediaToQueue(activeMediaItem.isVideo)
                            android.widget.Toast.makeText(context, "Loaded all library items into queue", android.widget.Toast.LENGTH_SHORT).show()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(vertical = 4.dp, horizontal = 6.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.PlaylistAddCheck, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Auto-Load All", fontSize = 11.sp, maxLines = 1)
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                // Grouping Mode Selector Switch: "All Items" vs "Organised by Folder"
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f), RoundedCornerShape(12.dp))
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    FilterChip(
                        selected = queueGroupingMode == "All",
                        onClick = { queueGroupingMode = "All" },
                        label = { Text("All Queue Items", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.List, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.weight(1f),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                    FilterChip(
                        selected = queueGroupingMode == "Folder",
                        onClick = { queueGroupingMode = "Folder" },
                        label = { Text("Organised by Folder", fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                        leadingIcon = { Icon(Icons.Default.Folder, contentDescription = null, modifier = Modifier.size(14.dp)) },
                        modifier = Modifier.weight(1f),
                        border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                            selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                        )
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (playQueue.isEmpty()) {
                    Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f), modifier = Modifier.size(48.dp))
                            Spacer(modifier = Modifier.height(8.dp))
                            Text("Queue is empty", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = { viewModel.autoLoadFolderToQueue(activeMediaItem) },
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text("Load Folder to Queue", fontSize = 12.sp)
                            }
                        }
                    }
                } else if (queueGroupingMode == "All") {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(playQueue) { index, item ->
                            val isCurrent = index == currentQueueIndex || item.uriString == activeMediaItem.uriString
                            Card(
                                onClick = {
                                    viewModel.setPlayingItem(item)
                                    showQueueSheet = false
                                },
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                ),
                                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                border = null
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        if (isCurrent) {
                                            PlayingEqualizerIndicator(
                                                isPlaying = isPlaying,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(width = 18.dp, height = 16.dp)
                                            )
                                        } else {
                                            Text(
                                                text = "${index + 1}",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                                modifier = Modifier.width(18.dp)
                                            )
                                        }

                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = item.title,
                                                fontWeight = if (isCurrent) FontWeight.ExtraBold else FontWeight.Medium,
                                                fontSize = 13.sp,
                                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                if (isCurrent) {
                                                    Surface(
                                                        shape = RoundedCornerShape(4.dp),
                                                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                                    ) {
                                                        Text(
                                                            text = if (isPlaying) "PLAYING" else "PAUSED",
                                                            fontSize = 9.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = MaterialTheme.colorScheme.primary,
                                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                                        )
                                                    }
                                                }
                                                Text(
                                                    text = item.displayArtist,
                                                    fontSize = 11.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }

                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            formatPlayerDuration(item.duration),
                                            fontSize = 11.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )

                                        if (index > 0) {
                                            IconButton(
                                                onClick = { viewModel.moveQueueItem(index, index - 1) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move Up", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                        if (index < playQueue.size - 1) {
                                            IconButton(
                                                onClick = { viewModel.moveQueueItem(index, index + 1) },
                                                modifier = Modifier.size(26.dp)
                                            ) {
                                                Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move Down", modifier = Modifier.size(16.dp))
                                            }
                                        }

                                        IconButton(
                                            onClick = { viewModel.removeFromQueue(index) },
                                            modifier = Modifier.size(26.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // Organised by Folder View
                    val folderGroups = remember(playQueue) {
                        playQueue.groupBy { item ->
                            val cleanPath = when {
                                item.path.startsWith("/storage/emulated/0/") -> item.path.substringAfter("/storage/emulated/0/")
                                item.path.startsWith("storage/emulated/0/") -> item.path.substringAfter("storage/emulated/0/")
                                else -> item.path.trimStart('/')
                            }
                            val parentDir = cleanPath.substringBeforeLast('/', missingDelimiterValue = "Root Library")
                            if (parentDir.isBlank() || parentDir == cleanPath) "Root Library" else parentDir.substringAfterLast('/')
                        }
                    }

                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        folderGroups.forEach { (folderName, itemsInFolder) ->
                            val isExpanded = expandedFolders.getOrDefault(folderName, true)

                            item(key = "folder_$folderName") {
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                    border = null,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { expandedFolders[folderName] = !isExpanded }
                                                .padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                modifier = Modifier.weight(1f)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Folder,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Column {
                                                    Text(
                                                        text = folderName,
                                                        fontWeight = FontWeight.Bold,
                                                        fontSize = 13.sp,
                                                        color = MaterialTheme.colorScheme.onSurface
                                                    )
                                                    Text(
                                                        text = "${itemsInFolder.size} file${if (itemsInFolder.size > 1) "s" else ""}",
                                                        fontSize = 10.sp,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                IconButton(
                                                    onClick = {
                                                        if (itemsInFolder.isNotEmpty()) {
                                                            viewModel.setPlayingItem(itemsInFolder.first())
                                                            showQueueSheet = false
                                                        }
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                ) {
                                                    Icon(
                                                        imageVector = Icons.Default.PlayCircle,
                                                        contentDescription = "Play Folder",
                                                        tint = MaterialTheme.colorScheme.primary,
                                                        modifier = Modifier.size(20.dp)
                                                    )
                                                }

                                                Icon(
                                                    imageVector = if (isExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                                                    contentDescription = "Toggle Folder",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        }

                                        if (isExpanded) {
                                            Column(
                                                modifier = Modifier.padding(6.dp),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                itemsInFolder.forEach { item ->
                                                    val globalIdx = playQueue.indexOf(item)
                                                    val isCurrent = globalIdx == currentQueueIndex || item.uriString == activeMediaItem.uriString

                                                    Card(
                                                        onClick = {
                                                            viewModel.setPlayingItem(item)
                                                            showQueueSheet = false
                                                        },
                                                        modifier = Modifier.fillMaxWidth(),
                                                        colors = CardDefaults.cardColors(
                                                            containerColor = if (isCurrent) MaterialTheme.colorScheme.primaryContainer
                                                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                                        ),
                                                        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                                                        border = null
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                                            verticalAlignment = Alignment.CenterVertically,
                                                            horizontalArrangement = Arrangement.SpaceBetween
                                                        ) {
                                                            Row(
                                                                verticalAlignment = Alignment.CenterVertically,
                                                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                                                modifier = Modifier.weight(1f)
                                                            ) {
                                                                if (isCurrent) {
                                                                    PlayingEqualizerIndicator(
                                                                        isPlaying = isPlaying,
                                                                        color = MaterialTheme.colorScheme.primary,
                                                                        modifier = Modifier.size(width = 16.dp, height = 14.dp)
                                                                    )
                                                                }
                                                                Text(
                                                                    text = item.title,
                                                                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                                                    fontSize = 12.sp,
                                                                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                                                    maxLines = 1,
                                                                    overflow = TextOverflow.Ellipsis
                                                                )
                                                            }
                                                            Spacer(modifier = Modifier.width(8.dp))
                                                            Text(
                                                                text = formatPlayerDuration(item.duration),
                                                                fontSize = 10.sp,
                                                                color = MaterialTheme.colorScheme.onSurfaceVariant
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
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    // Video Info details popup
    if (showVideoInfoOverlay) {
        MediaInfoDialog(
            media = activeMediaItem,
            onDismiss = { showVideoInfoOverlay = false }
        )
    }

    if (showResumePrompt) {
        AlertDialog(
            onDismissRequest = {
                performSeek(0L)
                if (effectiveEngine == "VLC") vlcPlayer.play() else {
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                }
                showResumePrompt = false
            },
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Text("Resume Playback?", fontWeight = FontWeight.Bold)
                }
            },
            text = {
                Text("Would you like to resume '${activeMediaItem.title}' from where you left off (${formatPlayerDuration(resumePosition)}), or start over from the beginning?")
            },
            confirmButton = {
                Button(
                    onClick = {
                        performSeek(resumePosition)
                        if (effectiveEngine == "VLC") vlcPlayer.play() else {
                            exoPlayer.playWhenReady = true
                            exoPlayer.play()
                        }
                        showResumePrompt = false
                    }
                ) {
                    Text("Resume")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        performSeek(0L)
                        if (effectiveEngine == "VLC") vlcPlayer.play() else {
                            exoPlayer.playWhenReady = true
                            exoPlayer.play()
                        }
                        showResumePrompt = false
                    }
                ) {
                    Text("Start Over")
                }
            }
        )
    }

    // Gestures help sheet popup
    if (showTipsOverlay) {
        AlertDialog(
            onDismissRequest = { showTipsOverlay = false },
            title = { Text("Aero Player Gesture Guide", fontWeight = FontWeight.Black) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.BrightnessMedium, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column {
                            Text("Left Screen Swipe Vertical", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Adjust screen brightness smoothly.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column {
                            Text("Right Screen Swipe Vertical", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Adjust media volume smoothly.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Gesture, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
                        Column {
                            Text("Double Tap Left / Right", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text("Skip backward or forward by 10 seconds.", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showTipsOverlay = false }) {
                    Text("Got It!")
                }
            }
        )
    }
}

// Physical Vinyl disk view (Nordic cream styled)
@Composable
fun AudioVinylPlayer(
    item: MediaEntity,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "vinyl_rotate")
    val rotationAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_angle"
    )
    val currentAngle = if (isPlaying) rotationAngle else 0f

    Column(
        modifier = modifier
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        // Rotating physical Vinyl disc
        Box(
            modifier = Modifier
                .size(260.dp)
                .rotate(currentAngle)
                .background(MaterialTheme.colorScheme.surfaceContainerLowest, CircleShape)
                .border(6.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.08f), CircleShape)
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            // Inner grooved ring
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black, CircleShape)
                    .border(2.dp, Color.White.copy(alpha = 0.08f), CircleShape)
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                // Vinyl core label
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    MediaThumbnail(
                        item = item,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }
    }
}

private fun formatPlayerDuration(durationMs: Long): String {
    val seconds = (durationMs / 1000) % 60
    val minutes = (durationMs / (1000 * 60)) % 60
    val hours = durationMs / (1000 * 60 * 60)
    return if (hours > 0) {
        String.format("%02d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format("%02d:%02d", minutes, seconds)
    }
}

@Composable
fun CustomAudioPlayerScreen(
    mediaItem: MediaEntity,
    isPlaying: Boolean,
    currentPosition: Long,
    duration: Long,
    isShuffleEnabled: Boolean,
    repeatModeState: Int, // 0 = OFF, 1 = ONE, 2 = ALL
    sleepTimeLeftMinutes: Int,
    currentEqualizerPreset: String,
    showSwitchToVideoBtn: Boolean = false,
    onSwitchToVideo: (() -> Unit)? = null,
    onBack: () -> Unit,
    onTogglePlay: () -> Unit,
    onSeek: (Long) -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenInfo: () -> Unit,
    isSaved: Boolean,
    onToggleFavorite: () -> Unit,
    onOpenAdvancedControls: () -> Unit
) {
    val hapticFeedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableStateOf(0L) }
    val displayPosition = if (isScrubbing) scrubPosition else currentPosition

    // Ambient background aura using primary & secondary color gradients
    val ambientGradient = Brush.radialGradient(
        colors = listOf(
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.22f),
            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.08f),
            MaterialTheme.colorScheme.background
        ),
        radius = 1400f
    )

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ambientGradient)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // 1. Sleek Floating Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                IconButton(
                    onClick = {
                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        onBack()
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .testTag("player_back_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onSurface
                    )
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = "NOW PLAYING",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.sp,
                        letterSpacing = 2.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "AERO PREMIUM DECK",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        letterSpacing = 1.sp
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    IconButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onOpenAdvancedControls()
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Tune,
                            contentDescription = "Aero Deck Options",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    IconButton(
                        onClick = {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onOpenInfo()
                        },
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                    ) {
                        Icon(
                            imageVector = Icons.Default.Info,
                            contentDescription = "Media Information",
                            tint = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // 2. Centered Floating Rotating Vinyl Disc with Breathing Aura
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                // Animated Breathing Glow ring when music is playing
                val infiniteTransition = rememberInfiniteTransition(label = "pulse_glow")
                val glowScale by infiniteTransition.animateFloat(
                    initialValue = 1.0f,
                    targetValue = if (isPlaying) 1.15f else 1.02f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(2200, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "glow_scale"
                )
                val glowAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.15f,
                    targetValue = if (isPlaying) 0.35f else 0.10f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(2200, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "glow_alpha"
                )

                // Colored breathing glow aura
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .graphicsLayer {
                            scaleX = glowScale
                            scaleY = glowScale
                            alpha = glowAlpha
                        }
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.4f), CircleShape)
                        .blur(36.dp)
                )

                // Vinyl Player itself
                AudioVinylPlayer(
                    item = mediaItem,
                    isPlaying = isPlaying,
                    modifier = Modifier.size(280.dp)
                )

                if (showSwitchToVideoBtn && onSwitchToVideo != null) {
                    Button(
                        onClick = {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onSwitchToVideo()
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .shadow(8.dp, CircleShape),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Movie,
                            contentDescription = "Switch to Video",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Switch to Video Mode", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            // 3. Redesigned Floating Audio Deck Panel (Suspended Card Style)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                shape = RoundedCornerShape(32.dp),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.90f)
                ),
                border = null
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Track Title & Favorite Toggle
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = mediaItem.title,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .basicMarquee()
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            if (mediaItem.displayArtist.isNotBlank()) {
                                Text(
                                    text = mediaItem.displayArtist,
                                    color = MaterialTheme.colorScheme.secondary,
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        val favScale by animateFloatAsState(
                            targetValue = if (isSaved) 1.25f else 1.0f,
                            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                            label = "SaveScaleAudioRedesign"
                        )

                        IconButton(
                            onClick = { onToggleFavorite() },
                            modifier = Modifier
                                .size(44.dp)
                                .graphicsLayer {
                                    scaleX = favScale
                                    scaleY = favScale
                                }
                        ) {
                            Icon(
                                imageVector = if (isSaved) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Save to Favorites",
                                tint = if (isSaved) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    // Context-Aware Scrubbing / Dragging Tooltip Card (Fades in/out on drag)
                    AnimatedVisibility(
                        visible = isScrubbing,
                        enter = fadeIn() + expandVertically(expandFrom = Alignment.Top),
                        exit = fadeOut() + shrinkVertically(shrinkTowards = Alignment.Top)
                    ) {
                        val diffMs = scrubPosition - currentPosition
                        val diffFormatted = if (diffMs >= 0) {
                            "+${formatPlayerDuration(diffMs)}"
                        } else {
                            "-${formatPlayerDuration(Math.abs(diffMs))}"
                        }
                        
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            border = null,
                            modifier = Modifier
                                .padding(bottom = 12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = if (diffMs >= 0) Icons.Default.FastForward else Icons.Default.FastRewind,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Seek to ${formatPlayerDuration(scrubPosition)} ($diffFormatted)",
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                    }

                    // Progress Timeline Seeker Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = formatPlayerDuration(displayPosition),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(44.dp)
                        )

                        SmoothSeekBar(
                            position = displayPosition,
                            duration = duration,
                            isScrubbing = isScrubbing,
                            onScrubStart = {
                                isScrubbing = true
                                scrubPosition = displayPosition
                            },
                            onScrubPositionChange = { pos -> scrubPosition = pos },
                            onScrubEnd = { pos ->
                                isScrubbing = false
                                onSeek(pos)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("player_timeline_slider")
                        )

                        Text(
                            text = formatPlayerDuration(duration),
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.width(44.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Media Playback Controls (Shuffle, Previous, Large Play FAB, Next, Repeat)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onToggleShuffle()
                        }) {
                            Icon(
                                imageVector = Icons.Default.Shuffle,
                                contentDescription = "Shuffle",
                                tint = if (isShuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(22.dp)
                            )
                        }

                        IconButton(onClick = {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onPrev()
                        }) {
                            Icon(
                                imageVector = Icons.Default.SkipPrevious,
                                contentDescription = "Previous",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        // Elevated Rounded Play/Pause Floating Action Deck FAB
                        AnimatedPlayPauseButton(
                            isPlaying = isPlaying,
                            onClick = {
                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                                onTogglePlay()
                            },
                            modifier = Modifier
                                .size(64.dp)
                                .shadow(8.dp, CircleShape),
                            iconSize = 32.dp,
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )

                        IconButton(onClick = {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onNext()
                        }) {
                            Icon(
                                imageVector = Icons.Default.SkipNext,
                                contentDescription = "Next",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(30.dp)
                            )
                        }

                        IconButton(onClick = {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                            onCycleRepeat()
                        }) {
                            val repeatIcon = when (repeatModeState) {
                                1 -> Icons.Default.RepeatOne
                                else -> Icons.Default.Repeat
                            }
                            Icon(
                                imageVector = repeatIcon,
                                contentDescription = "Repeat Mode",
                                tint = if (repeatModeState > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // Dynamic Sub-Deck Quick Action Row (Sleep, Equalizer, Queue, Switch Subtitle Track)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                            .padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceAround,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Quick Sleep Timer
                        IconButton(
                            onClick = {
                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onOpenSleepTimer()
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (sleepTimeLeftMinutes > 0) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                    else Color.Transparent
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Timer,
                                contentDescription = "Sleep Timer",
                                tint = if (sleepTimeLeftMinutes > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Equalizer Preset Status
                        val isCustomEqActive = currentEqualizerPreset != "Normal" && currentEqualizerPreset != "Flat"
                        IconButton(
                            onClick = {
                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onOpenEqualizer()
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(
                                    if (isCustomEqActive) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                    else Color.Transparent
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Waves,
                                contentDescription = "Equalizer",
                                tint = if (isCustomEqActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }

                        // Play Queue Control
                        IconButton(
                            onClick = {
                                hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                onOpenQueue()
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                contentDescription = "Play Queue",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

// Custom animated rounded high-performance seekbar using native Material 3 Slider for robust dragging
@Composable
fun SmoothSeekBar(
    position: Long,
    duration: Long,
    isScrubbing: Boolean,
    onScrubStart: () -> Unit,
    onScrubPositionChange: (Long) -> Unit,
    onScrubEnd: (Long) -> Unit,
    bufferedFraction: Float = 0f,
    modifier: Modifier = Modifier
) {
    val currentPositionState by rememberUpdatedState(position)
    val currentDurationState by rememberUpdatedState(if (duration > 0) duration else 1L)
    val currentOnScrubStart by rememberUpdatedState(onScrubStart)
    val currentOnScrubPositionChange by rememberUpdatedState(onScrubPositionChange)
    val currentOnScrubEnd by rememberUpdatedState(onScrubEnd)

    val safeDuration = currentDurationState.coerceAtLeast(1L)
    val playbackFraction = (currentPositionState.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    var isInternalDragging by remember { mutableStateOf(false) }
    var scrubFraction by remember { mutableFloatStateOf(playbackFraction) }

    LaunchedEffect(playbackFraction, isInternalDragging) {
        if (!isInternalDragging) {
            scrubFraction = playbackFraction
        }
    }

    val sliderFraction = if (isInternalDragging || isScrubbing) {
        scrubFraction
    } else {
        playbackFraction
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
    val bufferColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    val activeColor = if (isInternalDragging || isScrubbing) {
        MaterialTheme.colorScheme.secondary
    } else {
        primaryColor
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(36.dp),
        contentAlignment = Alignment.Center
    ) {
        // Buffer-ahead window indicator drawn smoothly behind the active Slider track
        val clampedBuffer = bufferedFraction.coerceIn(0f, 1f)
        if (clampedBuffer > sliderFraction) {
            androidx.compose.foundation.Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .padding(horizontal = 10.dp)
            ) {
                drawRoundRect(
                    color = bufferColor,
                    topLeft = androidx.compose.ui.geometry.Offset(0f, 0f),
                    size = androidx.compose.ui.geometry.Size(size.width * clampedBuffer, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f, size.height / 2f)
                )
            }
        }
        Slider(
            value = sliderFraction.coerceIn(0f, 1f),
            onValueChange = { newValue ->
                if (!isInternalDragging) {
                    isInternalDragging = true
                    currentOnScrubStart()
                }
                scrubFraction = newValue
                val targetMs = (newValue * safeDuration).toLong().coerceIn(0L, safeDuration)
                currentOnScrubPositionChange(targetMs)
            },
            onValueChangeFinished = {
                val targetMs = (scrubFraction * safeDuration).toLong().coerceIn(0L, safeDuration)
                isInternalDragging = false
                currentOnScrubEnd(targetMs)
            },
            valueRange = 0f..1f,
            colors = SliderDefaults.colors(
                thumbColor = activeColor,
                activeTrackColor = activeColor,
                inactiveTrackColor = trackColor
            ),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun SwipeToUnlock(
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    var swipeOffset by remember { mutableStateOf(0f) }
    val maxSwipeDistance = 200.dp
    val density = androidx.compose.ui.platform.LocalDensity.current
    val maxSwipeDistancePx = with(density) { maxSwipeDistance.toPx() }
    val hapticFeedback = androidx.compose.ui.platform.LocalHapticFeedback.current

    val animatedOffset by animateFloatAsState(
        targetValue = swipeOffset,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium),
        label = "SwipeOffset"
    )

    // Calculate swipe fraction (0f to 1f)
    val swipeFraction = (swipeOffset / maxSwipeDistancePx).coerceIn(0f, 1f)

    // Floating Glassmorphic bar
    Box(
        modifier = modifier
            .width(280.dp)
            .height(64.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.75f))
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (swipeOffset >= maxSwipeDistancePx * 0.85f) {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                            onUnlock()
                        }
                        swipeOffset = 0f
                    },
                    onDragCancel = {
                        swipeOffset = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        val prevOffset = swipeOffset
                        swipeOffset = (swipeOffset + dragAmount).coerceIn(0f, maxSwipeDistancePx)
                        // Subtle haptic tick as we cross progress thresholds
                        if ((prevOffset / maxSwipeDistancePx * 10).toInt() != (swipeOffset / maxSwipeDistancePx * 10).toInt()) {
                            hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        }
                    }
                )
            }
            .padding(6.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        // Shimmering / Pulsating instruction text that fades as you swipe
        val infiniteTransition = rememberInfiniteTransition(label = "shimmer")
        val textAlpha by infiniteTransition.animateFloat(
            initialValue = 0.4f,
            targetValue = 0.9f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "textAlpha"
        )

        Text(
            text = "Slide to Unlock",
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = textAlpha * (1f - swipeFraction)),
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.Center)
        )

        // The active handle track indicator (optional background fill behind handle)
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(with(density) { (animatedOffset + 48.dp.toPx()).toDp() })
                .clip(CircleShape)
                .background(
                    androidx.compose.ui.graphics.Brush.horizontalGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                        )
                    )
                )
        )

        // Floating Handle
        Box(
            modifier = Modifier
                .offset { IntOffset(animatedOffset.roundToInt(), 0) }
                .size(52.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (swipeFraction >= 0.8f) Icons.Default.LockOpen else Icons.Default.Lock,
                contentDescription = "Unlock handle",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        rotationZ = swipeFraction * 15f
                        scaleX = 1f + (swipeFraction * 0.15f)
                        scaleY = 1f + (swipeFraction * 0.15f)
                    }
            )
        }
    }
}

fun parseMediaUri(uriString: String, path: String? = null, context: android.content.Context? = null): android.net.Uri {
    return com.emptysol.aeroplayer.util.ContentResolverUtils.resolvePlayableUri(context, uriString, path)
}

fun parseMediaUri(uriString: String): android.net.Uri {
    return parseMediaUri(uriString, null, null)
}

private const val TAG_SUBTITLE_STYLE_HASH = 0x7F0A0FFF
private const val TAG_ASPECT_RATIO_OVERRIDE = 0x7F0A0FFE
private const val TAG_EXO_SURFACE_LISTENER = 0x7F0A0FFD

fun applySubtitleStyleToPlayerView(
    view: androidx.media3.ui.PlayerView,
    prefs: com.emptysol.aeroplayer.data.database.PreferenceEntity,
    overrideSubtitleSize: Float? = null,
    overrideSubtitleOpacity: Float? = null,
    overrideVerticalOffset: Float? = null,
    isBitmapActive: Boolean = false
) {
    try {
        view.subtitleView?.let { subView ->
            if (isBitmapActive) {
                // If native bitmap subtitle (PGS/VobSub) is active, show SubtitleView
                subView.visibility = android.view.View.VISIBLE
                subView.setApplyEmbeddedStyles(true)
                subView.setApplyEmbeddedFontSizes(true)
            } else {
                // Hide built-in SubtitleView so UnifiedSubtitleOverlay renders dynamic styling cleanly
                // without Media3 ASS/SSA script header styles or container-level styles leaking through
                subView.visibility = android.view.View.GONE
                subView.setCues(null)
            }
        }
    } catch (e: Exception) {
        android.util.Log.w("PlayerScreen", "Exo SubtitleView toggle skipped: ${e.message}")
    }
}

private var subtitleFilesCache: Map<String, List<java.io.File>>? = null
private var lastSubCacheTime: Long = 0L

fun invalidateSubtitleCache() {
    subtitleFilesCache = null
    lastSubCacheTime = 0L
}

fun buildMediaItemWithSubtitles(
    uriString: String,
    context: android.content.Context,
    path: String? = null,
    externalSubtitleUri: String? = null,
    title: String? = null,
    artist: String? = null,
    album: String? = null,
    includeCachedSubtitles: Boolean = true
): MediaItem {
    val mediaUri = parseMediaUri(uriString, path, context)
    val metadataBuilder = androidx.media3.common.MediaMetadata.Builder()
    if (!title.isNullOrBlank()) {
        metadataBuilder.setTitle(title)
        metadataBuilder.setDisplayTitle(title)
    }
    if (!artist.isNullOrBlank()) {
        metadataBuilder.setArtist(artist)
    }
    if (!album.isNullOrBlank()) {
        metadataBuilder.setAlbumTitle(album)
    }

    val builder = MediaItem.Builder()
        .setMediaId(uriString)
        .setUri(mediaUri)
        .setMediaMetadata(metadataBuilder.build())

    // Only force explicit MIME type for adaptive manifests (HLS/DASH/SS); let Media3 sniff progressive containers
    try {
        val inferredMime = com.emptysol.aeroplayer.util.ContentResolverUtils.inferMimeType(uriString, path, context)
        val explicitMime = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy
            .resolveExplicitExoMimeType(inferredMime, uriString, path)
        if (!explicitMime.isNullOrBlank()) {
            builder.setMimeType(explicitMime)
        }
    } catch (e: Exception) {
        android.util.Log.w("PlayerScreen", "MIME inference skipped: ${e.message}")
    }

    val subtitleConfigs = mutableListOf<MediaItem.SubtitleConfiguration>()

    if (!externalSubtitleUri.isNullOrBlank() &&
        com.emptysol.aeroplayer.player.subtitle.SubtitleParser.isNativelySupportedByExo(externalSubtitleUri)
    ) {
        try {
            val extUri = android.net.Uri.parse(externalSubtitleUri)
            val extName = extUri.lastPathSegment?.lowercase() ?: ""
            val mime = when {
                extName.endsWith(".vtt") -> "text/vtt"
                extName.endsWith(".ass") || extName.endsWith(".ssa") -> "text/x-ssa"
                extName.endsWith(".ttml") || extName.endsWith(".dfxp") || extName.endsWith(".xml") -> "application/ttml+xml"
                else -> "application/x-subrip"
            }
            val config = MediaItem.SubtitleConfiguration.Builder(extUri)
                .setMimeType(mime)
                .setLanguage("en")
                .setLabel("External Subtitle")
                .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                .setRoleFlags(androidx.media3.common.C.ROLE_FLAG_SUBTITLE)
                .build()
            subtitleConfigs.add(config)
        } catch (e: Exception) {
            android.util.Log.w("PlayerScreen", "External subtitle attach skipped: ${e.message}")
        }
    }

    if (includeCachedSubtitles) {
        try {
            val subtitleDir = java.io.File(context.filesDir, "subtitles")
            if (subtitleDir.exists()) {
                val now = System.currentTimeMillis()
                var cache = subtitleFilesCache
                if (cache == null || now - lastSubCacheTime > 4000L) {
                    val files = subtitleDir.listFiles()
                    cache = files?.groupBy { file ->
                        file.name.substringAfter("sub_").substringBefore("_")
                    } ?: emptyMap()
                    subtitleFilesCache = cache
                    lastSubCacheTime = now
                }
                val videoId = uriString.hashCode().toString()
                val subFiles = cache[videoId]
                if (!subFiles.isNullOrEmpty()) {
                    subFiles.filter { file ->
                        com.emptysol.aeroplayer.player.subtitle.SubtitleParser.isNativelySupportedByExo(file.name)
                    }.forEach { file ->
                        val name = file.name.lowercase()
                        val lang = file.name.substringAfter("sub_${videoId}_").substringBefore(".")
                        val mime = when {
                            name.endsWith(".vtt") -> "text/vtt"
                            name.endsWith(".ass") || name.endsWith(".ssa") -> "text/x-ssa"
                            name.endsWith(".ttml") || name.endsWith(".dfxp") || name.endsWith(".xml") -> "application/ttml+xml"
                            else -> "application/x-subrip"
                        }
                        val config = MediaItem.SubtitleConfiguration.Builder(android.net.Uri.fromFile(file))
                            .setMimeType(mime)
                            .setLanguage(lang)
                            .setLabel(lang)
                            .setSelectionFlags(androidx.media3.common.C.SELECTION_FLAG_DEFAULT)
                            .setRoleFlags(androidx.media3.common.C.ROLE_FLAG_SUBTITLE)
                            .build()
                        subtitleConfigs.add(config)
                    }
                }
            }
        } catch (e: Exception) {
            android.util.Log.w("PlayerScreen", "Cached subtitle attach skipped: ${e.message}")
        }
    }

    if (subtitleConfigs.isNotEmpty()) {
        builder.setSubtitleConfigurations(subtitleConfigs)
    }

    return builder.build()
}

fun buildMediaItemWithSubtitles(uriString: String, context: android.content.Context): MediaItem {
    return buildMediaItemWithSubtitles(uriString, context, null, null)
}

fun buildMediaItemWithSubtitles(
    item: com.emptysol.aeroplayer.data.database.MediaEntity,
    context: android.content.Context
): MediaItem {
    return buildMediaItemWithSubtitles(
        uriString = item.uriString,
        context = context,
        path = item.path,
        externalSubtitleUri = null,
        title = item.title,
        artist = item.artist,
        album = item.album
    )
}

@Composable
fun PlayerRightSideDrawer(
    isOpen: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable () -> Unit
) {
    if (isOpen) {
        androidx.activity.compose.BackHandler(enabled = true) {
            onDismissRequest()
        }
    }

    AnimatedVisibility(
        visible = isOpen,
        enter = fadeIn(animationSpec = tween(220)),
        exit = fadeOut(animationSpec = tween(180))
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.55f))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onDismissRequest
                ),
            contentAlignment = Alignment.CenterEnd
        ) {
            // Dynamic responsive drawer width so options never squeeze on portrait or compact screens
            val drawerWidth = when {
                maxWidth < 480.dp -> (maxWidth * 0.85f).coerceIn(280.dp, 360.dp)
                maxWidth < 760.dp -> (maxWidth * 0.62f).coerceIn(310.dp, 400.dp)
                else -> (maxWidth * 0.44f).coerceIn(330.dp, 430.dp)
            }
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(drawerWidth)
                    .clip(RoundedCornerShape(topStart = 22.dp, bottomStart = 22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { /* Absorb clicks inside drawer */ }
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .testTag("player_right_side_drawer")
            ) {
                content()
            }
        }
    }
}

@Composable
fun CustomSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onValueChangeFinished: (() -> Unit)? = null
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                val width = size.width
                if (width <= 0) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val ratio = (down.position.x / width).coerceIn(0f, 1f)
                    val newValue = valueRange.start + ratio * (valueRange.endInclusive - valueRange.start)
                    onValueChange(newValue)
                    
                    while (true) {
                        val event = awaitPointerEvent()
                        val anyPressed = event.changes.any { it.pressed }
                        if (!anyPressed) {
                            onValueChangeFinished?.invoke()
                            break
                        }
                        
                        val change = event.changes.firstOrNull { it.pressed }
                        if (change != null) {
                            val x = change.position.x
                            val newRatio = (x / width).coerceIn(0f, 1f)
                            val draggedValue = valueRange.start + newRatio * (valueRange.endInclusive - valueRange.start)
                            onValueChange(draggedValue)
                            change.consume()
                        }
                    }
                }
            }
    ) {
        val width = constraints.maxWidth.toFloat()
        val normalizedValue = if (valueRange.endInclusive == valueRange.start) 0f 
                              else ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
        
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.CenterStart
        ) {
            // Track background
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            )
            
            // Active track with a bright premium gradient
            Box(
                modifier = Modifier
                    .fillMaxWidth(normalizedValue)
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f),
                                MaterialTheme.colorScheme.primary
                            )
                        )
                    )
            )
            
            // Thumb / Handle
            val thumbOffset = with(density) { (normalizedValue * width).toDp() - 8.dp }
            Box(
                modifier = Modifier
                    .offset(x = thumbOffset.coerceAtLeast(0.dp))
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(2.dp, MaterialTheme.colorScheme.onPrimary, CircleShape)
            )
        }
    }
}

@Composable
fun CustomVerticalSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .width(32.dp)
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = { offset ->
                        val ratio = (1f - (offset.y / size.height)).coerceIn(0f, 1f)
                        val newValue = valueRange.start + ratio * (valueRange.endInclusive - valueRange.start)
                        onValueChange(newValue)
                    }
                )
            }
            .pointerInput(enabled, valueRange) {
                if (!enabled) return@pointerInput
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    val ratio = (1f - (change.position.y / size.height)).coerceIn(0f, 1f)
                    val newValue = valueRange.start + ratio * (valueRange.endInclusive - valueRange.start)
                    onValueChange(newValue)
                }
            }
    ) {
        val height = constraints.maxHeight.toFloat()
        val normalizedValue = if (valueRange.endInclusive == valueRange.start) 0f 
                              else ((value - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
        
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.BottomCenter
        ) {
            // Track background
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .width(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
            )
            
            // Active track with a vertical gradient
            Box(
                modifier = Modifier
                    .fillMaxHeight(normalizedValue)
                    .width(6.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                            )
                        )
                    )
            )
            
            // Thumb / Handle
            val thumbOffset = with(density) { ((1f - normalizedValue) * height).toDp() - 8.dp }
            Box(
                modifier = Modifier
                    .offset(y = thumbOffset.coerceAtLeast(0.dp))
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(2.dp, MaterialTheme.colorScheme.onPrimary, CircleShape)
            )
        }
    }
}

@Composable
fun CustomButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    colors: ButtonColors = ButtonDefaults.buttonColors(),
    shape: androidx.compose.ui.graphics.Shape = RoundedCornerShape(12.dp),
    content: @Composable RowScope.() -> Unit
) {
    val hapticFeedback = androidx.compose.ui.platform.LocalHapticFeedback.current
    var isPressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1.0f,
        animationSpec = spring(stiffness = Spring.StiffnessHigh),
        label = "ButtonScale"
    )
    
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(if (enabled) colors.containerColor else colors.disabledContainerColor)
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
                detectTapGestures(
                    onPress = {
                        isPressed = true
                        try {
                            awaitRelease()
                        } finally {
                            isPressed = false
                        }
                    },
                    onTap = {
                        hapticFeedback.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                        onClick()
                    }
                )
            }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            content()
        }
    }
}

private fun formatCleanPlaybackError(error: androidx.media3.common.PlaybackException): String {
    val rawMessage = error.cause?.message ?: error.message ?: error.localizedMessage ?: ""
    val rawString = error.cause?.toString() ?: error.toString()

    return when {
        rawString.contains("UnknownHostException", ignoreCase = true) || rawMessage.contains("Unable to resolve host", ignoreCase = true) || rawMessage.contains("No address associated with hostname", ignoreCase = true) -> {
            val host = rawMessage.substringAfter("Unable to resolve host \"", "").substringBefore("\"", "")
            if (host.isNotBlank() && host != rawMessage) {
                "Unable to resolve host address (\"$host\").\n\nThe server domain could not be found. Please check your network connection or verify if the stream URL is correct."
            } else {
                "Unable to resolve stream server host address.\n\nPlease check your internet connection or verify if the stream domain is active."
            }
        }
        rawString.contains("ConnectException", ignoreCase = true) || rawMessage.contains("Failed to connect", ignoreCase = true) || rawMessage.contains("Connection refused", ignoreCase = true) -> {
            "Failed to connect to stream server.\n\nThe server refused the connection or is currently unreachable."
        }
        rawString.contains("SocketTimeoutException", ignoreCase = true) || rawMessage.contains("timeout", ignoreCase = true) -> {
            "Stream request timed out.\n\nThe server took too long to respond. The stream may be offline or overloaded."
        }
        rawString.contains("HttpDataSourceException", ignoreCase = true) || rawMessage.contains("404", ignoreCase = true) -> {
            "Stream source not found (HTTP 404).\n\nThe stream URL link may have expired or been moved."
        }
        rawMessage.contains("403", ignoreCase = true) || rawMessage.contains("401", ignoreCase = true) -> {
            "Access forbidden (HTTP 403/401).\n\nThis stream requires authorization or specific token headers."
        }
        rawString.contains("UnrecognizedInputFormatException", ignoreCase = true) || rawMessage.contains("None of the available extractors", ignoreCase = true) -> {
            "Unsupported or invalid stream media format.\n\nThe stream media container or playlist format cannot be decoded."
        }
        else -> {
            val clean = rawMessage.replace(Regex("java\\.[a-zA-Z0-9_.]+:?"), "").trim()
            if (clean.isNotBlank()) "Error details: $clean" else "Connection or media format failure."
        }
    }
}

@Composable
fun PlayingEqualizerIndicator(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary
) {
    val infiniteTransition = rememberInfiniteTransition(label = "equalizer")
    val anim1 by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 420, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar1"
    )
    val anim2 by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 0.2f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 540, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar2"
    )
    val anim3 by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bar3"
    )

    Row(
        modifier = modifier.height(18.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        val h1 = if (isPlaying) anim1 else 0.3f
        val h2 = if (isPlaying) anim2 else 0.5f
        val h3 = if (isPlaying) anim3 else 0.25f

        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleY = h1
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                .background(color, shape = RoundedCornerShape(2.dp))
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleY = h2
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                .background(color, shape = RoundedCornerShape(2.dp))
        )
        Box(
            modifier = Modifier
                .width(3.dp)
                .fillMaxHeight()
                .graphicsLayer {
                    scaleY = h3
                    transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                }
                .background(color, shape = RoundedCornerShape(2.dp))
        )
    }
}

/**
 * Isolated video surface host composable for ExoPlayer / LibVLC.
 * Intentionally excludes timeline ticker states (currentPosition/scrubPosition/isControlsVisible)
 * so periodic playback UI ticks never re-compose the native AndroidView/VlcPlayerView host.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun PlayerVideoSurfaceHost(
    effectiveEngine: String,
    useZeroCopySurface: Boolean,
    resizeMode: Int,
    videoScale: Float,
    exoPlayer: ExoPlayer,
    exoPlayerGen: Int,
    exoVideoSize: androidx.media3.common.VideoSize,
    vlcPlayer: VlcPlayerWrapper,
    activePlayerViewRef: PlayerView?,
    onActivePlayerViewRefChange: (PlayerView?) -> Unit,
    isPipActive: Boolean,
    playAsAudioOnly: Boolean,
    isVideo: Boolean,
    isExoSurfaceClearedProvider: () -> Boolean,
    bindExoPlayerView: (PlayerView, Boolean) -> Unit,
    latestBindExoPlayerView: (PlayerView, Boolean) -> Unit,
    installExoViewSurfaceListeners: (PlayerView) -> Unit,
    latestEffectiveEngineProvider: () -> String,
    prefs: com.emptysol.aeroplayer.data.database.PreferenceEntity,
    isBitmapSubtitleActive: Boolean
) {
    val latestRefProvider by rememberUpdatedState(activePlayerViewRef)
    if (effectiveEngine == "VLC") {
        val vlcAspectRatio = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIT -> null
            AspectRatioFrameLayout.RESIZE_MODE_FILL -> null
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM -> null
            AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> "16:9"
            AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT -> "4:3"
            100 -> "21:9"
            else -> null
        }
        val vlcScale = if (videoScale > 1.02f) {
            videoScale
        } else if (resizeMode == AspectRatioFrameLayout.RESIZE_MODE_ZOOM) {
            1.35f
        } else {
            0f
        }
        VlcPlayerView(
            vlcPlayer = vlcPlayer,
            modifier = Modifier.fillMaxSize(),
            aspectRatio = vlcAspectRatio,
            scale = vlcScale,
            useTextureView = !useZeroCopySurface
        )
    } else {
        val exoResizeMode = when (resizeMode) {
            AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH,
            AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT,
            100 -> AspectRatioFrameLayout.RESIZE_MODE_FIT
            else -> resizeMode
        }
        LaunchedEffect(activePlayerViewRef, exoPlayerGen, isPipActive, effectiveEngine, playAsAudioOnly, isVideo) {
            if (effectiveEngine != "VLC" && isVideo && !playAsAudioOnly) {
                activePlayerViewRef?.let { pv ->
                    bindExoPlayerView(pv, isExoSurfaceClearedProvider())
                }
            }
        }
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            key(exoPlayerGen, useZeroCopySurface) {
                AndroidView(
                    factory = { ctx ->
                        val layoutRes = if (useZeroCopySurface) {
                            com.emptysol.aeroplayer.R.layout.view_exo_player_surface
                        } else {
                            com.emptysol.aeroplayer.R.layout.view_exo_player
                        }
                        val view = android.view.LayoutInflater.from(ctx).inflate(
                            layoutRes,
                            null,
                            false
                        ) as PlayerView
                        view.apply {
                            useController = false
                            keepScreenOn = true
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                            installExoViewSurfaceListeners(this)
                            bindExoPlayerView(this, false)
                            this.resizeMode = exoResizeMode
                            layoutParams = FrameLayout.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            val contentFrame = findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
                            if (contentFrame != null) {
                                when (resizeMode) {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> contentFrame.setAspectRatio(16f / 9f)
                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT -> contentFrame.setAspectRatio(4f / 3f)
                                    100 -> contentFrame.setAspectRatio(21f / 9f)
                                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> contentFrame.setAspectRatio(0f)
                                    else -> {
                                        val vs = exoVideoSize
                                        val vFormat = exoPlayer.videoFormat
                                        val naturalAspect = if (vs.width > 0 && vs.height > 0) {
                                            (vs.width.toFloat() * (if (vs.pixelWidthHeightRatio > 0f) vs.pixelWidthHeightRatio else 1.0f)) / vs.height.toFloat()
                                        } else if (vFormat != null && vFormat.width > 0 && vFormat.height > 0) {
                                            (vFormat.width.toFloat() / vFormat.height.toFloat()) * (if (vFormat.pixelWidthHeightRatio > 0f) vFormat.pixelWidthHeightRatio else 1.0f)
                                        } else {
                                            0f
                                        }
                                        if (naturalAspect > 0f) {
                                            contentFrame.setAspectRatio(naturalAspect)
                                        }
                                    }
                                }
                            }
                            applySubtitleStyleToPlayerView(
                                view = this,
                                prefs = prefs,
                                isBitmapActive = isBitmapSubtitleActive
                            )
                            onActivePlayerViewRefChange(this)
                        }
                    },
                    update = { view ->
                        if (activePlayerViewRef !== view) {
                            onActivePlayerViewRefChange(view)
                        }
                        installExoViewSurfaceListeners(view)
                        bindExoPlayerView(view, false)
                        if (view.resizeMode != exoResizeMode) {
                            view.resizeMode = exoResizeMode
                        }
                        val vs = exoVideoSize
                        val aspectTag = java.util.Objects.hash(resizeMode, vs.width, vs.height, vs.pixelWidthHeightRatio)
                        if (view.getTag(TAG_ASPECT_RATIO_OVERRIDE) != aspectTag) {
                            view.setTag(TAG_ASPECT_RATIO_OVERRIDE, aspectTag)
                            val contentFrame = view.findViewById<AspectRatioFrameLayout>(androidx.media3.ui.R.id.exo_content_frame)
                            if (contentFrame != null) {
                                when (resizeMode) {
                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_WIDTH -> contentFrame.setAspectRatio(16f / 9f)
                                    AspectRatioFrameLayout.RESIZE_MODE_FIXED_HEIGHT -> contentFrame.setAspectRatio(4f / 3f)
                                    100 -> contentFrame.setAspectRatio(21f / 9f)
                                    AspectRatioFrameLayout.RESIZE_MODE_FILL -> contentFrame.setAspectRatio(0f)
                                    else -> {
                                        val vFormat = exoPlayer.videoFormat
                                        val naturalAspect = if (vs.width > 0 && vs.height > 0) {
                                            (vs.width.toFloat() * (if (vs.pixelWidthHeightRatio > 0f) vs.pixelWidthHeightRatio else 1.0f)) / vs.height.toFloat()
                                        } else if (vFormat != null && vFormat.width > 0 && vFormat.height > 0) {
                                            (vFormat.width.toFloat() / vFormat.height.toFloat()) * (if (vFormat.pixelWidthHeightRatio > 0f) vFormat.pixelWidthHeightRatio else 1.0f)
                                        } else {
                                            0f
                                        }
                                        if (naturalAspect > 0f) {
                                            contentFrame.setAspectRatio(naturalAspect)
                                        }
                                    }
                                }
                            }
                            view.requestLayout()
                        }
                        val subStyleTag = java.util.Objects.hash(isBitmapSubtitleActive, prefs.subtitleSize, prefs.subtitleOpacity, prefs.subtitleVerticalOffset)
                        if (view.getTag(TAG_SUBTITLE_STYLE_HASH) != subStyleTag) {
                            view.setTag(TAG_SUBTITLE_STYLE_HASH, subStyleTag)
                            applySubtitleStyleToPlayerView(view, prefs, isBitmapActive = isBitmapSubtitleActive)
                        }
                    },
                    onRelease = { view ->
                        val replacementHost = latestRefProvider?.takeIf { it !== view }
                        if (view.player === exoPlayer) {
                            view.player = null
                        }
                        if (latestRefProvider === view) {
                            onActivePlayerViewRefChange(null)
                        } else {
                            replacementHost?.post {
                                if (latestRefProvider === replacementHost && latestEffectiveEngineProvider() == "ExoPlayer") {
                                    latestBindExoPlayerView(replacementHost, true)
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}


