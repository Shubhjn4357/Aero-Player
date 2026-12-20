package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy
import com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.SurfaceRecoveryAction
import org.junit.Assert.assertEquals
import org.junit.Test

class SurfaceRecoveryPolicyTest {

    @Test
    fun decideBlackScreenRecovery_returnsNoneForAudioOrHealthyVideo() {
        assertEquals(
            SurfaceRecoveryAction.NONE,
            PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = false,
                playAsAudioOnly = false,
                hasRenderedFirstFrame = false,
                isSurfaceAttachedAndValid = false,
                hasActiveRendererOutput = false,
                currentStage = 0
            )
        )
        assertEquals(
            SurfaceRecoveryAction.NONE,
            PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = true,
                playAsAudioOnly = true,
                hasRenderedFirstFrame = false,
                isSurfaceAttachedAndValid = false,
                hasActiveRendererOutput = false,
                currentStage = 0
            )
        )
        assertEquals(
            SurfaceRecoveryAction.NONE,
            PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = true,
                playAsAudioOnly = false,
                hasRenderedFirstFrame = true,
                isSurfaceAttachedAndValid = true,
                hasActiveRendererOutput = true,
                currentStage = 0
            )
        )
    }

    @Test
    fun decideBlackScreenRecovery_escalatesWhenDetachedOrZeroRenderedFrames() {
        // Video playing audio/timer but surface detached or vout missing
        assertEquals(
            SurfaceRecoveryAction.REBIND_SURFACE,
            PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = true,
                playAsAudioOnly = false,
                hasRenderedFirstFrame = true,
                isSurfaceAttachedAndValid = false,
                hasActiveRendererOutput = false,
                currentStage = 0
            )
        )
        assertEquals(
            SurfaceRecoveryAction.RESET_ENGINE_SOFTWARE,
            PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = true,
                playAsAudioOnly = false,
                hasRenderedFirstFrame = false,
                isSurfaceAttachedAndValid = true,
                hasActiveRendererOutput = false,
                currentStage = 1
            )
        )
        assertEquals(
            SurfaceRecoveryAction.SWITCH_FALLBACK_ENGINE,
            PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = true,
                playAsAudioOnly = false,
                hasRenderedFirstFrame = false,
                isSurfaceAttachedAndValid = true,
                hasActiveRendererOutput = false,
                currentStage = 2
            )
        )
        assertEquals(
            SurfaceRecoveryAction.NONE,
            PlaybackReliabilityPolicy.decideBlackScreenRecovery(
                isVideo = true,
                playAsAudioOnly = false,
                hasRenderedFirstFrame = false,
                isSurfaceAttachedAndValid = false,
                hasActiveRendererOutput = false,
                currentStage = 3
            )
        )
    }

    @Test
    fun evaluateMidPlaybackFrameFreeze_detectsFrozenFramesWhileClockAdvances() {
        var state = PlaybackReliabilityPolicy.VideoFrameFreezeState()

        // Baseline sample at 10s with 240 rendered frames
        val t0 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state,
            isVideo = true,
            playAsAudioOnly = false,
            isPlaying = true,
            isBuffering = false,
            hasActiveVideoTrack = true,
            isSurfaceAttachedAndValid = true,
            positionMs = 10_000L,
            renderedFrameCount = 240L,
            nowWallMs = 1_000L
        )
        org.junit.Assert.assertFalse(t0.isFrozen)
        state = t0.nextState

        // Healthy frame advance -> clears freeze streak and confirms live progress
        val t1 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state,
            isVideo = true,
            playAsAudioOnly = false,
            isPlaying = true,
            isBuffering = false,
            hasActiveVideoTrack = true,
            isSurfaceAttachedAndValid = true,
            positionMs = 11_500L,
            renderedFrameCount = 276L,
            nowWallMs = 2_500L
        )
        org.junit.Assert.assertFalse(t1.isFrozen)
        org.junit.Assert.assertTrue(t1.hasLiveFrameProgress)
        state = t1.nextState

        // Tick 1 of freeze: clock advances to 13.0s, renderedFrameCount stays 276
        val freezeTick1 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state,
            isVideo = true,
            playAsAudioOnly = false,
            isPlaying = true,
            isBuffering = false,
            hasActiveVideoTrack = true,
            isSurfaceAttachedAndValid = true,
            positionMs = 13_000L,
            renderedFrameCount = 276L,
            nowWallMs = 4_000L
        )
        org.junit.Assert.assertFalse(freezeTick1.isFrozen)
        state = freezeTick1.nextState

        // Tick 2 of freeze: clock advances to 14.5s, renderedFrameCount still 276 -> frozen!
        val freezeTick2 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state,
            isVideo = true,
            playAsAudioOnly = false,
            isPlaying = true,
            isBuffering = false,
            hasActiveVideoTrack = true,
            isSurfaceAttachedAndValid = true,
            positionMs = 14_500L,
            renderedFrameCount = 276L,
            nowWallMs = 5_500L
        )
        org.junit.Assert.assertTrue(freezeTick2.isFrozen)
    }

    @Test
    fun evaluateMidPlaybackFrameFreeze_resetsOnPauseBufferingAndBackwardSeek() {
        val frozenTick1 = PlaybackReliabilityPolicy.VideoFrameFreezeState(
            lastSampleWallMs = 4_000L,
            lastPositionMs = 13_000L,
            lastRenderedFrameCount = 276L,
            frozenTickCount = 1
        )

        val paused = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = frozenTick1,
            isVideo = true,
            playAsAudioOnly = false,
            isPlaying = false,
            isBuffering = false,
            hasActiveVideoTrack = true,
            isSurfaceAttachedAndValid = true,
            positionMs = 13_000L,
            renderedFrameCount = 276L,
            nowWallMs = 5_500L
        )
        org.junit.Assert.assertFalse(paused.isFrozen)
        assertEquals(0, paused.nextState.frozenTickCount)

        val backwardSeek = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = frozenTick1,
            isVideo = true,
            playAsAudioOnly = false,
            isPlaying = true,
            isBuffering = false,
            hasActiveVideoTrack = true,
            isSurfaceAttachedAndValid = true,
            positionMs = 5_000L,
            renderedFrameCount = 276L,
            nowWallMs = 5_500L
        )
        org.junit.Assert.assertFalse(backwardSeek.isFrozen)
        assertEquals(0, backwardSeek.nextState.frozenTickCount)
    }

    @Test
    fun buildResilientLibVlcOptions_andForceSoftwareFlag_workTogether() {
        val swOpts = PlaybackReliabilityPolicy.buildResilientLibVlcOptions(
            forceSoftwareDecoder = true,
            subtitleEncoding = "UTF-8"
        )
        org.junit.Assert.assertTrue(swOpts.contains("--codec=avcodec,all"))
        org.junit.Assert.assertTrue(swOpts.contains("--no-mediacodec-dr"))
        org.junit.Assert.assertFalse(
            PlaybackReliabilityPolicy.shouldUseVlcHardwareDecoding(
                hwAccelerationPref = "Auto",
                forceSoftwareFallback = true
            )
        )
    }

    @Test
    fun zeroCopySurfaceHysteresis_preventsSurfaceViewThrashingDuringZoom() {
        // Active zoom drops immediately to TextureView
        val scaled = com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy.shouldUseZeroCopySurfaceWithHysteresis(
            preferenceEnabled = true,
            videoScale = 1.05f,
            rotateAngle = 0f,
            hasActiveColorGrading = false,
            isPipOrPopup = false,
            isZoomGestureActive = true,
            currentlyUsingZeroCopy = true
        )
        org.junit.Assert.assertFalse(scaled)

        // Slight return near 1.01f while zoom gesture is still active stays on TextureView (no thrash)
        val jitterDuringZoom = com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy.shouldUseZeroCopySurfaceWithHysteresis(
            preferenceEnabled = true,
            videoScale = 1.01f,
            rotateAngle = 0f,
            hasActiveColorGrading = false,
            isPipOrPopup = false,
            isZoomGestureActive = true,
            currentlyUsingZeroCopy = false
        )
        org.junit.Assert.assertFalse(jitterDuringZoom)

        // Only restores zero-copy SurfaceView once gesture finishes cleanly near 1.0x
        val settled = com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy.shouldUseZeroCopySurfaceWithHysteresis(
            preferenceEnabled = true,
            videoScale = 1.0f,
            rotateAngle = 0f,
            hasActiveColorGrading = false,
            isPipOrPopup = false,
            isZoomGestureActive = false,
            currentlyUsingZeroCopy = false
        )
        org.junit.Assert.assertTrue(settled)
    }

    @Test
    fun aeroStreamHttpClientHolder_reusesSingletonPool() {
        val c1 = com.emptysol.aeroplayer.player.AeroStreamHttpClientHolder.client
        val c2 = com.emptysol.aeroplayer.player.AeroStreamHttpClientHolder.client
        org.junit.Assert.assertSame(c1, c2)
        org.junit.Assert.assertSame(c1.connectionPool, c2.connectionPool)
    }

    @Test
    fun computeSafePipAspectRatio_clampsWithinAndroidBoundsAndAppliesSar() {
        org.junit.Assert.assertNull(PlaybackReliabilityPolicy.computeSafePipAspectRatio(0, 1080))
        org.junit.Assert.assertNull(PlaybackReliabilityPolicy.computeSafePipAspectRatio(1920, -1))

        val hd = PlaybackReliabilityPolicy.computeSafePipAspectRatio(1920, 1080)!!
        assertEquals(1778, hd.first)
        assertEquals(1000, hd.second)

        // Anamorphic SAR scaling: 720x480 with 1.333 SAR -> ~2:1 ratio
        val anamorphic = PlaybackReliabilityPolicy.computeSafePipAspectRatio(720, 480, 1.3333334f)!!
        assertEquals(2000, anamorphic.first)
        assertEquals(1000, anamorphic.second)

        // Ultrawide 32:9 (3.55) clamps cleanly to <= 2.38
        val ultraWide = PlaybackReliabilityPolicy.computeSafePipAspectRatio(3840, 1080)!!
        val ultraRatio = ultraWide.first.toFloat() / ultraWide.second.toFloat()
        org.junit.Assert.assertTrue("Ratio $ultraRatio must be <= 2.38f", ultraRatio <= 2.381f)

        // Tall vertical 9:21 (0.428) or 9:32 (0.281) clamps cleanly to >= 0.425
        val superTall = PlaybackReliabilityPolicy.computeSafePipAspectRatio(900, 3200)!!
        val tallRatio = superTall.first.toFloat() / superTall.second.toFloat()
        org.junit.Assert.assertTrue("Ratio $tallRatio must be >= 0.425f", tallRatio >= 0.424f && tallRatio <= 0.43f)
    }

    @Test
    fun isVlcRequiredFormat_identifiesLegacyAnd10BitContainers() {
        org.junit.Assert.assertTrue(PlaybackReliabilityPolicy.isVlcRequiredFormat("/movies/clip.avi"))
        org.junit.Assert.assertTrue(PlaybackReliabilityPolicy.isVlcRequiredFormat("/streams/live.ts"))
        org.junit.Assert.assertTrue(PlaybackReliabilityPolicy.isVlcRequiredFormat("/anime/ep01_10bit.mkv"))
        org.junit.Assert.assertTrue(PlaybackReliabilityPolicy.isVlcRequiredFormat("/movies/demo.mkv", "audio/truehd"))
        org.junit.Assert.assertFalse(PlaybackReliabilityPolicy.isVlcRequiredFormat("/movies/standard.mp4", "video/mp4"))
        org.junit.Assert.assertFalse(PlaybackReliabilityPolicy.isVlcRequiredFormat("/movies/standard.mkv", "video/x-matroska"))
    }

    @Test
    fun selectThumbnailFilesToEvict_evictsOldestUntilWithinTargetLimits() {
        val withinLimits = listOf(
            PlaybackReliabilityPolicy.ThumbnailDiskEntry("a.webp", 100L, 10L),
            PlaybackReliabilityPolicy.ThumbnailDiskEntry("b.webp", 100L, 20L)
        )
        assertEquals(
            emptyList<String>(),
            PlaybackReliabilityPolicy.selectThumbnailFilesToEvict(
                entries = withinLimits,
                triggerMaxBytes = 500L,
                triggerMaxFileCount = 5,
                targetMaxBytes = 300L,
                targetMaxFileCount = 3
            )
        )

        val oversized = listOf(
            PlaybackReliabilityPolicy.ThumbnailDiskEntry("newest.webp", 200L, 300L),
            PlaybackReliabilityPolicy.ThumbnailDiskEntry("oldest.webp", 200L, 100L),
            PlaybackReliabilityPolicy.ThumbnailDiskEntry("middle.webp", 200L, 200L),
            PlaybackReliabilityPolicy.ThumbnailDiskEntry("second.webp", 200L, 150L)
        )
        // Total = 800 bytes, 4 files -> exceeds trigger (600B / 3 files), prunes down to <= 400B and <= 2 files
        val evicted = PlaybackReliabilityPolicy.selectThumbnailFilesToEvict(
            entries = oversized,
            triggerMaxBytes = 600L,
            triggerMaxFileCount = 3,
            targetMaxBytes = 400L,
            targetMaxFileCount = 2
        )
        assertEquals(listOf("oldest.webp", "second.webp"), evicted)
    }

    @Test
    fun shouldEnterPipOnUserLeave_supportsCaseInsensitivePipAliases() {
        org.junit.Assert.assertTrue(
            com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
                currentRoute = com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER,
                isAudioOnly = false,
                hasPlayingItem = true,
                isVideo = true,
                isPlaying = true,
                backgroundMode = "PiP"
            )
        )
        org.junit.Assert.assertTrue(
            com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
                currentRoute = com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER,
                isAudioOnly = false,
                hasPlayingItem = true,
                isVideo = true,
                isPlaying = true,
                backgroundMode = "launch_pip_mode"
            )
        )
        org.junit.Assert.assertFalse(
            com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
                currentRoute = com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER,
                isAudioOnly = false,
                hasPlayingItem = true,
                isVideo = true,
                isPlaying = true,
                backgroundMode = "STOP_PLAYBACK"
            )
        )
    }

    @Test
    fun computeBlackScreenWatchdogDelayMs_usesConservativeGraceWindows() {
        assertEquals(4_000L, PlaybackReliabilityPolicy.computeBlackScreenWatchdogDelayMs(stage = 0, isRemote = false))
        assertEquals(7_500L, PlaybackReliabilityPolicy.computeBlackScreenWatchdogDelayMs(stage = 0, isRemote = true))
        assertEquals(5_500L, PlaybackReliabilityPolicy.computeBlackScreenWatchdogDelayMs(stage = 1, isRemote = false))
        assertEquals(9_500L, PlaybackReliabilityPolicy.computeBlackScreenWatchdogDelayMs(stage = 2, isRemote = true))
    }

    @Test
    fun evaluateMidPlaybackFrameFreeze_respectsThreeTickThreshold() {
        var state = PlaybackReliabilityPolicy.VideoFrameFreezeState()
        val s0 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state, isVideo = true, playAsAudioOnly = false, isPlaying = true, isBuffering = false,
            hasActiveVideoTrack = true, isSurfaceAttachedAndValid = true,
            positionMs = 1_000L, renderedFrameCount = 30L, nowWallMs = 1_000L, requiredFrozenTicks = 3
        )
        state = s0.nextState

        val s1 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state, isVideo = true, playAsAudioOnly = false, isPlaying = true, isBuffering = false,
            hasActiveVideoTrack = true, isSurfaceAttachedAndValid = true,
            positionMs = 2_500L, renderedFrameCount = 30L, nowWallMs = 2_500L, requiredFrozenTicks = 3
        )
        org.junit.Assert.assertFalse(s1.isFrozen)
        state = s1.nextState

        val s2 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state, isVideo = true, playAsAudioOnly = false, isPlaying = true, isBuffering = false,
            hasActiveVideoTrack = true, isSurfaceAttachedAndValid = true,
            positionMs = 4_000L, renderedFrameCount = 30L, nowWallMs = 4_000L, requiredFrozenTicks = 3
        )
        org.junit.Assert.assertFalse(s2.isFrozen)
        state = s2.nextState

        val s3 = PlaybackReliabilityPolicy.evaluateMidPlaybackFrameFreeze(
            state = state, isVideo = true, playAsAudioOnly = false, isPlaying = true, isBuffering = false,
            hasActiveVideoTrack = true, isSurfaceAttachedAndValid = true,
            positionMs = 5_500L, renderedFrameCount = 30L, nowWallMs = 5_500L, requiredFrozenTicks = 3
        )
        org.junit.Assert.assertTrue(s3.isFrozen)
    }

    @Test
    fun buildResilientLibVlcOptions_togglesNoMediaCodecDrIndependently() {
        val hwWithDr = PlaybackReliabilityPolicy.buildResilientLibVlcOptions(
            forceSoftwareDecoder = false,
            subtitleEncoding = "UTF-8"
        )
        org.junit.Assert.assertFalse(hwWithDr.contains("--no-mediacodec-dr"))
        org.junit.Assert.assertFalse(hwWithDr.contains("--codec=avcodec,all"))

        val hwNoDr = PlaybackReliabilityPolicy.buildResilientLibVlcOptions(
            forceSoftwareDecoder = false,
            subtitleEncoding = "UTF-8",
            disableDirectRendering = true
        )
        org.junit.Assert.assertTrue(hwNoDr.contains("--no-mediacodec-dr"))
        org.junit.Assert.assertFalse(hwNoDr.contains("--codec=avcodec,all"))
    }
}


