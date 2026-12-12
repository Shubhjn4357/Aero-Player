package com.emptysol.aeroplayer.player

import android.content.Context
import android.os.PowerManager
import android.support.v4.media.session.PlaybackStateCompat

/**
 * Pure policy governing sleep-mode headphone controls and wake-from-sleep video frame recovery.
 *
 * Rules:
 * 1. While the device is asleep / screen off, only audio files (!isVideo) in the audio player
 *    may play or be controlled to play/resume/skip via headphones or media buttons.
 * 2. Video playback (isVideo == true) must pause on sleep and must NOT start/resume via
 *    headphone buttons or headset insertion while the screen is off.
 * 3. Waking and resuming a video triggers surface re-attachment + keyframe sync flush so
 *    MediaCodec / LibVLC renders new frames immediately instead of freezing on a stale frame.
 */
object SleepPlaybackPolicy {

    enum class HeadphoneCommand {
        PLAY,
        PAUSE,
        PLAY_PAUSE,
        HEADSET_HOOK,
        HEADSET_PLUG_IN,
        NEXT,
        PREVIOUS,
        SEEK
    }

    fun isAudioFilePlayback(hasActiveMedia: Boolean, isVideo: Boolean): Boolean {
        return hasActiveMedia && !isVideo
    }

    fun isDeviceScreenAsleep(context: Context?, trackedScreenOff: Boolean): Boolean {
        if (trackedScreenOff) return true
        if (context == null) return false
        return try {
            val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm != null && !pm.isInteractive
        } catch (_: Throwable) {
            false
        }
    }

    fun canAllowHeadphoneCommand(
        command: HeadphoneCommand,
        isScreenAsleep: Boolean,
        hasActiveMedia: Boolean,
        isVideo: Boolean
    ): Boolean {
        if (command == HeadphoneCommand.PAUSE) return true
        if (!isScreenAsleep) return true
        return isAudioFilePlayback(hasActiveMedia = hasActiveMedia, isVideo = isVideo)
    }

    fun shouldPauseOnScreenSleep(
        isVideo: Boolean,
        isCastingActive: Boolean = false,
        keepCastingOnScreenSleep: Boolean = false
    ): Boolean {
        if (!isVideo) return false
        if (isCastingActive && keepCastingOnScreenSleep) return false
        return true
    }

    fun computeAllowedMediaSessionActions(
        isScreenAsleep: Boolean,
        hasActiveMedia: Boolean,
        isVideo: Boolean
    ): Long {
        if (isScreenAsleep && !isAudioFilePlayback(hasActiveMedia = hasActiveMedia, isVideo = isVideo)) {
            return PlaybackStateCompat.ACTION_PAUSE or PlaybackStateCompat.ACTION_STOP
        }
        return PlaybackStateCompat.ACTION_PLAY or
            PlaybackStateCompat.ACTION_PAUSE or
            PlaybackStateCompat.ACTION_PLAY_PAUSE or
            PlaybackStateCompat.ACTION_SKIP_TO_NEXT or
            PlaybackStateCompat.ACTION_SKIP_TO_PREVIOUS or
            PlaybackStateCompat.ACTION_SEEK_TO or
            PlaybackStateCompat.ACTION_FAST_FORWARD or
            PlaybackStateCompat.ACTION_REWIND or
            PlaybackStateCompat.ACTION_STOP
    }

    fun computeWakeResumeSeekPositionMs(
        currentPositionMs: Long,
        lastKnownValidPositionMs: Long,
        durationMs: Long
    ): Long {
        val candidate = maxOf(currentPositionMs, lastKnownValidPositionMs, 0L)
        return if (durationMs > 500L) {
            candidate.coerceIn(0L, (durationMs - 250L).coerceAtLeast(0L))
        } else {
            candidate
        }
    }

    fun shouldPerformWakeFrameFlush(
        isVideo: Boolean,
        playAsAudioOnly: Boolean,
        wasPlayingBeforeSleep: Boolean,
        needsPostWakeFrameFlush: Boolean
    ): Boolean {
        return isVideo && !playAsAudioOnly && (wasPlayingBeforeSleep || needsPostWakeFrameFlush)
    }
}
