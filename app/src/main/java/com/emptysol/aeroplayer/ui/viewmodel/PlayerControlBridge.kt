package com.emptysol.aeroplayer.ui.viewmodel

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import androidx.media3.exoplayer.ExoPlayer
import com.emptysol.aeroplayer.player.SleepPlaybackPolicy
import com.emptysol.aeroplayer.player.VlcPlayerWrapper
import com.emptysol.aeroplayer.service.MediaPlaybackService
import java.lang.ref.WeakReference
import kotlinx.coroutines.*

object PlayerControlBridge {
    var vlcPlayerRef: WeakReference<VlcPlayerWrapper>? = null
    var exoPlayerRef: WeakReference<ExoPlayer>? = null
    var viewModelRef: WeakReference<MainViewModel>? = null
    var appContextRef: WeakReference<Context>? = null

    var activeEngineName: String = "Auto (Smart Format Detection)"
    var activeEngineType: String = "ExoPlayer" // "ExoPlayer" or "VLC"

    @Volatile
    var isScreenAsleep: Boolean = false
        private set

    @Volatile
    var hasActiveMedia: Boolean = false
        private set

    @Volatile
    var activeMediaIsVideo: Boolean = false
        private set

    @Volatile
    var activeMediaUri: String? = null
        private set

    var isPlayingListener: ((Boolean) -> Unit)? = null
    var onPlayPauseListener: (() -> Unit)? = null
    var onPlayListener: (() -> Unit)? = null
    var onPauseListener: (() -> Unit)? = null
    var onNextListener: (() -> Unit)? = null
    var onPrevListener: (() -> Unit)? = null
    var onSeekByListener: ((Long) -> Unit)? = null
    var onSeekToListener: ((Long) -> Unit)? = null
    var onVolumeKeyPressedListener: ((Boolean) -> Unit)? = null

    // Multi-click detection for earbud headset hook button
    private var hookClickCount = 0
    private var hookJob: Job? = null
    private var lastHookTimestamp: Long = 0L
    private var lastPlayPauseTimestamp: Long = 0L
    private var lastSkipTimestamp: Long = -1_000_000L
    private val bridgeScope = CoroutineScope(Dispatchers.Main + SupervisorJob())

    fun attachAppContext(context: Context?) {
        val appCtx = context?.applicationContext ?: return
        appContextRef = WeakReference(appCtx)
    }

    fun updateActiveMedia(hasMedia: Boolean, isVideo: Boolean, uri: String? = null) {
        hasActiveMedia = hasMedia
        activeMediaIsVideo = isVideo
        activeMediaUri = uri
        MediaPlaybackService.refreshMediaSessionActions(appContextRef?.get())
    }

    fun updateSleepState(asleep: Boolean, context: Context? = null) {
        if (context != null) attachAppContext(context)
        isScreenAsleep = asleep
        MediaPlaybackService.refreshMediaSessionActions(context ?: appContextRef?.get())
    }

    fun isEffectiveScreenAsleep(context: Context? = null): Boolean {
        return SleepPlaybackPolicy.isDeviceScreenAsleep(
            context = context ?: appContextRef?.get(),
            trackedScreenOff = isScreenAsleep
        )
    }

    private fun resolveMediaFlags(): Pair<Boolean, Boolean> {
        val vmItem = viewModelRef?.get()?.currentPlayingItem?.value
        if (vmItem != null) {
            return true to vmItem.isVideo
        }
        val serviceItem = MediaPlaybackService.currentMediaItem
        if (serviceItem != null) {
            return true to serviceItem.isVideo
        }
        return hasActiveMedia to activeMediaIsVideo
    }

    fun canAllowHeadphoneCommand(
        command: SleepPlaybackPolicy.HeadphoneCommand,
        context: Context? = null
    ): Boolean {
        val (hasMedia, isVideo) = resolveMediaFlags()
        return SleepPlaybackPolicy.canAllowHeadphoneCommand(
            command = command,
            isScreenAsleep = isEffectiveScreenAsleep(context),
            hasActiveMedia = hasMedia,
            isVideo = isVideo
        )
    }

    private val mainHandler = Handler(Looper.getMainLooper())

    private fun runOnMainThread(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    fun getCurrentPositionMs(): Long {
        return try {
            if (activeEngineType == "VLC") {
                vlcPlayerRef?.get()?.currentPositionMs?.takeIf { it >= 0L }
                    ?: android.support.v4.media.session.PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN
            } else if (Looper.myLooper() == Looper.getMainLooper()) {
                exoPlayerRef?.get()?.currentPosition?.takeIf { it >= 0L }
                    ?: android.support.v4.media.session.PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN
            } else {
                android.support.v4.media.session.PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN
            }
        } catch (_: Throwable) {
            android.support.v4.media.session.PlaybackStateCompat.PLAYBACK_POSITION_UNKNOWN
        }
    }

    fun isCurrentlyPlaying(): Boolean {
        return try {
            if (activeEngineType == "VLC") {
                vlcPlayerRef?.get()?.isPlaying == true
            } else if (Looper.myLooper() == Looper.getMainLooper()) {
                val exo = exoPlayerRef?.get()
                exo != null && (exo.isPlaying || exo.playWhenReady)
            } else {
                viewModelRef?.get()?.isPlaying?.value ?: MediaPlaybackService.isPlaybackActive
            }
        } catch (_: Throwable) {
            false
        }
    }

    fun onPlayerStateChanged(playing: Boolean) {
        isPlayingListener?.invoke(playing)
        MediaPlaybackService.syncPlaybackState(appContextRef?.get(), playing)
    }

    fun play(context: Context? = null) {
        if (context != null) attachAppContext(context)
        val now = System.currentTimeMillis()
        if (now - lastPlayPauseTimestamp < 250L) return
        lastPlayPauseTimestamp = now

        // Cancel any pending headset hook job to avoid double toggle
        hookJob?.cancel()
        hookClickCount = 0

        if (!canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.PLAY, context)) {
            return
        }

        if (onPlayListener != null) {
            onPlayListener?.invoke()
            return
        }
        if (activeEngineType == "VLC") {
            vlcPlayerRef?.get()?.let { player ->
                if (player.isEndedState()) {
                    player.seekTo(0)
                }
                if (!player.isPlaying) player.play()
                onPlayerStateChanged(true)
            }
        } else {
            runOnMainThread {
                exoPlayerRef?.get()?.let { player ->
                    if (player.playerError != null || player.playbackState == androidx.media3.common.Player.STATE_IDLE) {
                        player.prepare()
                    }
                    if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) {
                        player.seekTo(0)
                    } else {
                        val curPos = player.currentPosition
                        if (curPos > 0L) {
                            player.seekTo(curPos)
                        }
                    }
                    if (!player.isPlaying) player.play()
                    onPlayerStateChanged(true)
                }
            }
        }
    }

    fun pause(context: Context? = null) {
        if (context != null) attachAppContext(context)
        val now = System.currentTimeMillis()
        if (now - lastPlayPauseTimestamp < 250L) return
        lastPlayPauseTimestamp = now

        // Cancel any pending headset hook job to avoid double toggle
        hookJob?.cancel()
        hookClickCount = 0

        if (onPauseListener != null) {
            onPauseListener?.invoke()
            return
        }
        if (activeEngineType == "VLC") {
            vlcPlayerRef?.get()?.let { if (it.isPlaying) it.pause() }
            onPlayerStateChanged(false)
        } else {
            runOnMainThread {
                exoPlayerRef?.get()?.let { if (it.isPlaying || it.playWhenReady) it.pause() }
                onPlayerStateChanged(false)
            }
        }
    }

    fun playPause(context: Context? = null) {
        if (context != null) attachAppContext(context)
        val now = System.currentTimeMillis()
        if (now - lastPlayPauseTimestamp < 250L) return
        lastPlayPauseTimestamp = now

        // Cancel any pending headset hook job to avoid double toggle
        hookJob?.cancel()
        hookClickCount = 0

        val currentlyPlaying = isCurrentlyPlaying()
        if (!currentlyPlaying && !canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.PLAY_PAUSE, context)) {
            return
        }

        if (onPlayPauseListener != null) {
            onPlayPauseListener?.invoke()
            return
        }
        if (activeEngineType == "VLC") {
            vlcPlayerRef?.get()?.let { player ->
                if (player.isPlaying) {
                    player.pause()
                    onPlayerStateChanged(false)
                } else {
                    if (player.isEndedState()) {
                        player.seekTo(0)
                    }
                    player.play()
                    onPlayerStateChanged(true)
                }
            }
        } else {
            runOnMainThread {
                exoPlayerRef?.get()?.let { player ->
                    if (player.isPlaying || player.playWhenReady) {
                        player.pause()
                        onPlayerStateChanged(false)
                    } else {
                        if (player.playerError != null || player.playbackState == androidx.media3.common.Player.STATE_IDLE) {
                            player.prepare()
                        }
                        if (player.playbackState == androidx.media3.common.Player.STATE_ENDED) {
                            player.seekTo(0)
                        } else {
                            val curPos = player.currentPosition
                            if (curPos > 0L) {
                                player.seekTo(curPos)
                            }
                        }
                        player.play()
                        onPlayerStateChanged(true)
                    }
                }
            }
        }
    }

    fun next(context: Context? = null) {
        if (context != null) attachAppContext(context)
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSkipTimestamp < 450L) return
        lastSkipTimestamp = now
        if (!canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.NEXT, context)) {
            return
        }
        if (onNextListener != null) {
            onNextListener?.invoke()
            return
        }
        viewModelRef?.get()?.requestNextTrack()
    }

    fun prev(context: Context? = null) {
        if (context != null) attachAppContext(context)
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastSkipTimestamp < 450L) return
        lastSkipTimestamp = now
        if (!canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.PREVIOUS, context)) {
            return
        }
        if (onPrevListener != null) {
            onPrevListener?.invoke()
            return
        }
        viewModelRef?.get()?.requestPreviousTrack()
    }

    fun seekBy(offsetMs: Long, context: Context? = null) {
        if (context != null) attachAppContext(context)
        if (!canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.SEEK, context)) {
            return
        }
        if (onSeekByListener != null) {
            onSeekByListener?.invoke(offsetMs)
            return
        }
        if (activeEngineType == "VLC") {
            vlcPlayerRef?.get()?.let { player ->
                val target = (player.currentPositionMs + offsetMs).coerceAtLeast(0L)
                player.seekTo(target)
            }
        } else {
            runOnMainThread {
                exoPlayerRef?.get()?.let { player ->
                    val target = (player.currentPosition + offsetMs).coerceAtLeast(0L)
                    player.seekTo(target)
                }
            }
        }
    }

    fun seekTo(targetMs: Long, context: Context? = null) {
        if (context != null) attachAppContext(context)
        if (!canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.SEEK, context)) {
            return
        }
        if (onSeekToListener != null) {
            onSeekToListener?.invoke(targetMs)
            return
        }
        if (activeEngineType == "VLC") {
            vlcPlayerRef?.get()?.seekTo(targetMs.coerceAtLeast(0L))
        } else {
            runOnMainThread {
                exoPlayerRef?.get()?.seekTo(targetMs.coerceAtLeast(0L))
            }
        }
    }

    fun stop() {
        if (activeEngineType == "VLC") {
            vlcPlayerRef?.get()?.stop()
            onPlayerStateChanged(false)
        } else {
            runOnMainThread {
                exoPlayerRef?.get()?.stop()
                onPlayerStateChanged(false)
            }
        }
    }

    fun toggleSubtitles() {
        val vm = viewModelRef?.get()
        val hasExternalParsed = vm?.subtitleEngine?.hasParsedCues() == true
        if (vm != null) {
            val isEnabled = vm.subtitleEngine.state.value.isEnabled
            vm.subtitleEngine.setEnabled(!isEnabled)
        }
        val vlc = vlcPlayerRef?.get()
        if (vlc != null) {
            if (hasExternalParsed) {
                vlc.disableInternalSpu()
            } else {
                val currentSpu = vlc.getSelectedSubtitleTrack()
                if (currentSpu == -1) {
                    val tracks = vlc.getSubtitleTracks()
                    val firstValid = tracks.firstOrNull { it.id != -1 }
                    if (firstValid != null) vlc.selectSubtitleTrack(firstValid.id)
                } else {
                    vlc.selectSubtitleTrack(-1)
                }
            }
        }
    }

    fun adjustSubtitleDelay(offsetMs: Long) {
        val vm = viewModelRef?.get()
        if (vm != null) {
            val current = vm.subtitleEngine.state.value.subDelayMs
            vm.subtitleEngine.setSubtitleDelay(current + offsetMs)
        }
        val vlc = vlcPlayerRef?.get()
        if (vlc != null) {
            vlc.setSubtitleDelay(vlc.getSubtitleDelay() + offsetMs)
        }
    }

    fun setSubtitleEncoding(encoding: String) {
        val vm = viewModelRef?.get()
        if (vm != null) {
            vm.updateSubtitleEncoding(encoding)
        }
        val vlc = vlcPlayerRef?.get()
        if (vlc != null) {
            vlc.setSubtitleEncoding(encoding)
        }
    }

    fun loadUri(uriString: String) {
        val vm = viewModelRef?.get() ?: return
        bridgeScope.launch(Dispatchers.Main) {
            try {
                val item = com.emptysol.aeroplayer.data.database.MediaEntity(
                    uriString = uriString,
                    title = uriString.substringAfterLast("/"),
                    artist = null,
                    album = null,
                    duration = 0L,
                    size = 0L,
                    dateAdded = System.currentTimeMillis(),
                    isVideo = true,
                    path = uriString,
                    mimeType = null
                )
                vm.setPlayingItemWithQueue(item, listOf(item), 0)
            } catch (e: Exception) {
                android.util.Log.e("PlayerControlBridge", "Failed to load URI via CLI: $uriString", e)
            }
        }
    }

    fun onHeadsetHookClick(context: Context? = null) {
        if (context != null) attachAppContext(context)
        val now = System.currentTimeMillis()
        if (now - lastHookTimestamp < 75L) {
            // Deduplicate rapid dual dispatches of the same physical button press
            return
        }
        lastHookTimestamp = now

        val prefs = viewModelRef?.get()?.preferencesState?.value
        if (prefs != null && prefs.ignoreHeadsetButtons) {
            return
        }
        // In sleep mode, allow headset hook ONLY for audio files (or to pause if somehow currently playing)
        if (!isCurrentlyPlaying() && !canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.HEADSET_HOOK, context)) {
            return
        }

        val wakeLock = try {
            val pm = (context ?: appContextRef?.get())?.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "AeroPlayer:HeadsetHook")?.apply {
                setReferenceCounted(false)
                acquire(1000L)
            }
        } catch (_: Throwable) {
            null
        }

        hookClickCount++
        hookJob?.cancel()
        hookJob = bridgeScope.launch {
            try {
                delay(300L) // Wait to differentiate single, double, or triple click on earbuds
                val clicks = hookClickCount
                hookClickCount = 0
                when (clicks) {
                    1 -> playPause(context)
                    2 -> next(context)
                    3 -> prev(context)
                    else -> playPause(context)
                }
            } finally {
                try {
                    if (wakeLock?.isHeld == true) wakeLock.release()
                } catch (_: Throwable) {}
            }
        }
    }

    fun onHeadsetPluggedIn(context: Context? = null) {
        if (context != null) attachAppContext(context)
        val prefs = viewModelRef?.get()?.preferencesState?.value
        if ((prefs == null || prefs.resumeOnHeadsetInsertion) &&
            canAllowHeadphoneCommand(SleepPlaybackPolicy.HeadphoneCommand.HEADSET_PLUG_IN, context)
        ) {
            play(context)
        }
    }

    fun onVolumeKeyPressed(isUp: Boolean) {
        onVolumeKeyPressedListener?.invoke(isUp)
    }
}


