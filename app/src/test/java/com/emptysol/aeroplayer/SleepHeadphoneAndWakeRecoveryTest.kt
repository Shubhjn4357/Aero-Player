package com.emptysol.aeroplayer

import android.content.Context
import android.support.v4.media.session.PlaybackStateCompat
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.player.SleepPlaybackPolicy
import com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SleepHeadphoneAndWakeRecoveryTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        PlayerControlBridge.attachAppContext(context)
        PlayerControlBridge.viewModelRef = null
        PlayerControlBridge.onPlayListener = null
        PlayerControlBridge.onPauseListener = null
        PlayerControlBridge.onPlayPauseListener = null
        PlayerControlBridge.onNextListener = null
        PlayerControlBridge.onPrevListener = null
        PlayerControlBridge.onSeekByListener = null
        PlayerControlBridge.onSeekToListener = null
        PlayerControlBridge.updateSleepState(false, context)
        PlayerControlBridge.updateActiveMedia(hasMedia = false, isVideo = false, uri = null)
    }

    @After
    fun tearDown() {
        PlayerControlBridge.onPlayListener = null
        PlayerControlBridge.onPauseListener = null
        PlayerControlBridge.onPlayPauseListener = null
        PlayerControlBridge.onNextListener = null
        PlayerControlBridge.onPrevListener = null
        PlayerControlBridge.onSeekByListener = null
        PlayerControlBridge.onSeekToListener = null
        PlayerControlBridge.updateSleepState(false, context)
        PlayerControlBridge.updateActiveMedia(hasMedia = false, isVideo = false, uri = null)
    }

    @Test
    fun sleepPolicy_allowsHeadphonesForAudioFilesOnlyInSleepMode() {
        for (cmd in SleepPlaybackPolicy.HeadphoneCommand.entries) {
            assertTrue(
                "Audio file should allow $cmd in sleep mode",
                SleepPlaybackPolicy.canAllowHeadphoneCommand(
                    command = cmd,
                    isScreenAsleep = true,
                    hasActiveMedia = true,
                    isVideo = false
                )
            )
            val expectedForVideo = (cmd == SleepPlaybackPolicy.HeadphoneCommand.PAUSE)
            assertEquals(
                "Video file in sleep mode mismatch for $cmd",
                expectedForVideo,
                SleepPlaybackPolicy.canAllowHeadphoneCommand(
                    command = cmd,
                    isScreenAsleep = true,
                    hasActiveMedia = true,
                    isVideo = true
                )
            )
            assertTrue(
                "Video file when awake should allow $cmd",
                SleepPlaybackPolicy.canAllowHeadphoneCommand(
                    command = cmd,
                    isScreenAsleep = false,
                    hasActiveMedia = true,
                    isVideo = true
                )
            )
        }
    }

    @Test
    fun sleepPolicy_pausesVideosOnSleepWhileAllowingAudioFilesAndActiveCast() {
        assertFalse(
            SleepPlaybackPolicy.shouldPauseOnScreenSleep(
                isVideo = false,
                isCastingActive = false,
                keepCastingOnScreenSleep = false
            )
        )
        assertTrue(
            SleepPlaybackPolicy.shouldPauseOnScreenSleep(
                isVideo = true,
                isCastingActive = false,
                keepCastingOnScreenSleep = false
            )
        )
        assertFalse(
            SleepPlaybackPolicy.shouldPauseOnScreenSleep(
                isVideo = true,
                isCastingActive = true,
                keepCastingOnScreenSleep = true
            )
        )
    }

    @Test
    fun mediaSessionActions_stripPlayControlsWhenSleepingOnVideoAndKeepThemForAudio() {
        val videoSleepActions = SleepPlaybackPolicy.computeAllowedMediaSessionActions(
            isScreenAsleep = true,
            hasActiveMedia = true,
            isVideo = true
        )
        assertEquals(0L, videoSleepActions and PlaybackStateCompat.ACTION_PLAY)
        assertEquals(0L, videoSleepActions and PlaybackStateCompat.ACTION_PLAY_PAUSE)
        assertTrue((videoSleepActions and PlaybackStateCompat.ACTION_PAUSE) != 0L)

        val audioSleepActions = SleepPlaybackPolicy.computeAllowedMediaSessionActions(
            isScreenAsleep = true,
            hasActiveMedia = true,
            isVideo = false
        )
        assertTrue((audioSleepActions and PlaybackStateCompat.ACTION_PLAY) != 0L)
        assertTrue((audioSleepActions and PlaybackStateCompat.ACTION_PLAY_PAUSE) != 0L)
        assertTrue((audioSleepActions and PlaybackStateCompat.ACTION_SKIP_TO_NEXT) != 0L)
    }

    @Test
    fun playerControlBridge_blocksVideoHeadphonePlayInSleepButAllowsAudioFileHeadphones() {
        var playCalls = 0
        var playPauseCalls = 0
        var nextCalls = 0
        var pauseCalls = 0
        PlayerControlBridge.onPlayListener = { playCalls++ }
        PlayerControlBridge.onPlayPauseListener = { playPauseCalls++ }
        PlayerControlBridge.onNextListener = { nextCalls++ }
        PlayerControlBridge.onPauseListener = { pauseCalls++ }

        // Put device to sleep with an active VIDEO
        PlayerControlBridge.updateActiveMedia(hasMedia = true, isVideo = true, uri = "file:///movies/demo.mkv")
        PlayerControlBridge.updateSleepState(true, context)

        PlayerControlBridge.play(context)
        Thread.sleep(270L)
        PlayerControlBridge.playPause(context)
        Thread.sleep(270L)
        PlayerControlBridge.onHeadsetPluggedIn(context)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600L))
        PlayerControlBridge.next(context)
        assertEquals("Video play() must stay blocked in sleep mode", 0, playCalls)
        assertEquals("Video playPause() must stay blocked in sleep mode", 0, playPauseCalls)
        assertEquals("Video next() must stay blocked in sleep mode", 0, nextCalls)

        Thread.sleep(270L)
        PlayerControlBridge.pause(context)
        assertEquals("Pause must still work in sleep mode", 1, pauseCalls)

        // Switch active media to an AUDIO file in sleep mode
        PlayerControlBridge.updateActiveMedia(hasMedia = true, isVideo = false, uri = "file:///music/track.flac")
        Thread.sleep(270L)
        PlayerControlBridge.play(context)
        Thread.sleep(270L)
        PlayerControlBridge.playPause(context)
        Thread.sleep(270L)
        org.robolectric.shadows.ShadowSystemClock.advanceBy(java.time.Duration.ofMillis(600L))
        PlayerControlBridge.next(context)
        PlayerControlBridge.onHeadsetPluggedIn(context)

        assertEquals("Audio play() and headset plug-in should succeed in sleep mode", 2, playCalls)
        assertEquals("Audio playPause() should succeed in sleep mode", 1, playPauseCalls)
        assertEquals("Audio next() should succeed in sleep mode", 1, nextCalls)
    }

    @Test
    fun wakeRecoveryPolicy_computesSafeSyncFlushPositionAndFlags() {
        assertEquals(
            42_000L,
            SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                currentPositionMs = 42_000L,
                lastKnownValidPositionMs = 40_500L,
                durationMs = 120_000L
            )
        )
        assertEquals(
            119_750L,
            SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                currentPositionMs = 120_000L,
                lastKnownValidPositionMs = 119_900L,
                durationMs = 120_000L
            )
        )
        assertTrue(
            SleepPlaybackPolicy.shouldPerformWakeFrameFlush(
                isVideo = true,
                playAsAudioOnly = false,
                wasPlayingBeforeSleep = true,
                needsPostWakeFrameFlush = false
            )
        )
        assertTrue(
            SleepPlaybackPolicy.shouldPerformWakeFrameFlush(
                isVideo = true,
                playAsAudioOnly = false,
                wasPlayingBeforeSleep = false,
                needsPostWakeFrameFlush = true
            )
        )
        assertFalse(
            SleepPlaybackPolicy.shouldPerformWakeFrameFlush(
                isVideo = false,
                playAsAudioOnly = false,
                wasPlayingBeforeSleep = true,
                needsPostWakeFrameFlush = true
            )
        )
    }
}
