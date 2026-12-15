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
}
