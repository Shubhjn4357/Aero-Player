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
}
