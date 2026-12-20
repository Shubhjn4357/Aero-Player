package com.emptysol.aeroplayer.player

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.util.Log
import org.videolan.libvlc.LibVLC
import org.videolan.libvlc.Media
import org.videolan.libvlc.MediaPlayer
import org.videolan.libvlc.interfaces.IMedia
import org.videolan.libvlc.util.VLCVideoLayout
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import android.view.ViewGroup
import java.io.File
import com.emptysol.aeroplayer.core.LayerDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

data class VlcTrackInfo(
    val id: Int,
    val name: String,
    val selected: Boolean
)

/**
 * High-performance LibVLC engine wrapper for universal codec decoding (MKV, AVI, FLV, WMV, DTS, AC3, etc.)
 */
class VlcPlayerWrapper(private val context: Context) {

    companion object {
        private const val TAG = "VlcPlayerWrapper"
    }

    private var libVLC: LibVLC? = null
    var mediaPlayer: MediaPlayer? = null
        private set

    private var currentPfd: ParcelFileDescriptor? = null
    private var currentAfd: android.content.res.AssetFileDescriptor? = null

    @Volatile
    var currentPlayingUri: String? = null
        private set

    @Volatile
    var isPlaying: Boolean = false
        private set

    @Volatile
    var isBuffering: Boolean = false
        private set

    @Volatile
    var isEnded: Boolean = false
        private set

    @Volatile
    var currentPositionMs: Long = 0L
        private set

    @Volatile
    var durationMs: Long = 0L
        private set

    @Volatile
    var targetPlaybackSpeed: Float = 1.0f
        private set

    var playbackSpeed: Float
        get() = mediaPlayer?.rate ?: targetPlaybackSpeed
        set(value) {
            targetPlaybackSpeed = value
            try {
                mediaPlayer?.rate = value
            } catch (e: Exception) {
                Log.e(TAG, "Error setting speed in LibVLC", e)
            }
        }

    @Volatile
    var targetVolume: Float = 1.0f
        private set

    var volume: Float
        get() {
            val raw = try {
                mediaPlayer?.volume ?: -1
            } catch (_: Exception) {
                -1
            }
            return if (raw < 0) targetVolume else (raw / 100f).coerceIn(0f, 2f)
        }
        set(value) {
            val sanitized = if (value.isFinite()) value.coerceIn(0f, 2f) else 1.0f
            targetVolume = sanitized
            try {
                val volInt = (sanitized * 100).toInt().coerceIn(0, 200)
                mediaPlayer?.volume = volInt
            } catch (e: Exception) {
                Log.e(TAG, "Error setting volume in LibVLC", e)
            }
        }

    @Volatile
    private var targetAudioTrackId: Int = -1
    @Volatile
    private var targetSubtitleTrackId: Int = -2
    @Volatile
    private var pendingInitialSeekMs: Long = 0L
    @Volatile
    private var isSwitchingMedia: Boolean = false
    private val mediaSessionToken = java.util.concurrent.atomic.AtomicLong(0L)
    @Volatile
    private var activeEventSessionToken: Long = 0L
    @Volatile
    private var lastSeekTimestampMs: Long = 0L
    @Volatile
    private var lastSeekTargetMs: Long = -1L
    private var lastWindowWidth: Int = -1
    private var lastWindowHeight: Int = -1
    private var currentAspectRatio: String? = null
    private var currentScale: Float = 0f
    @Volatile
    private var needsWakeFrameFlush: Boolean = false
    @Volatile
    private var lastWakeRecoveryElapsedMs: Long = 0L
    @Volatile
    private var lastPlayStartElapsedMs: Long = 0L
    @Volatile
    private var usedNativeStartTimeOption: Boolean = false
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private inline fun runOnMain(crossinline block: () -> Unit) {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post { block() }
        }
    }

    /**
     * True during the initial post-load startup window while LibVLC is opening decoders
     * and negotiating its first VideoOutput (vout) frame.
     */
    fun isWithinStartupGraceWindow(graceMs: Long = 2500L): Boolean {
        val startedAt = lastPlayStartElapsedMs
        return isSwitchingMedia || (startedAt > 0L && (android.os.SystemClock.elapsedRealtime() - startedAt) < graceMs)
    }

    fun markWakeFrameFlushNeeded() {
        needsWakeFrameFlush = true
    }

    /**
     * Synchronously marks an outgoing track switch so any queued native LibVLC
     * EndReached/TimeChanged events from the previous track are dropped immediately.
     */
    fun markSwitchingMedia() {
        isSwitchingMedia = true
        isEnded = false
        mediaSessionToken.incrementAndGet()
    }

    private var currentSubtitleSizeSp: Float = 18f
    private var currentSubtitleTextColor: String = "#FFFFFFFF"
    private var currentSubtitleBgColor: String = "#00000000"
    private var currentSubtitleOutlineColor: String = "#00000000"
    private var currentSubtitleShadowColor: String = "#00000000"
    private var currentSubtitleEncoding: String = "UTF-8"
    private var currentSubtitleVerticalOffset: Float = 0.08f
    private var currentSubtitleOpacity: Float = 1.0f
    private var currentSubtitleBgOpacity: Float = 0.8f
    private var currentSubtitleFontStyle: String = "Normal"

    // Audio Focus & Earbuds Audio Becoming Noisy Management
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var isNoisyReceiverRegistered = false

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (isPlaying) {
                    resumeOnFocusGain = true
                    pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                try {
                    val currentVol = (targetVolume * 100).toInt()
                    mediaPlayer?.volume = (currentVol * 0.35f).toInt().coerceAtLeast(10)
                } catch (e: Exception) {}
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                try {
                    val volInt = (targetVolume * 100).toInt().coerceIn(0, 200)
                    mediaPlayer?.volume = volInt
                } catch (e: Exception) {}
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    play()
                }
            }
        }
    }

    private val audioBecomingNoisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                // Earbuds / Headphones disconnected
                pause()
            }
        }
    }

    private fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = audioFocusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_MOVIE)
                            .build()
                    )
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener(audioFocusChangeListener)
                    .build()
                    .also { audioFocusRequest = it }
                val res = am.requestAudioFocus(req)
                hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                hasAudioFocus
            } else {
                @Suppress("DEPRECATION")
                val res = am.requestAudioFocus(
                    audioFocusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN
                )
                hasAudioFocus = (res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
                hasAudioFocus
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error requesting audio focus in VLC", e)
            true
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(audioFocusChangeListener)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error abandoning audio focus in VLC", e)
        }
        hasAudioFocus = false
        resumeOnFocusGain = false
    }

    private fun registerNoisyReceiver() {
        if (!isNoisyReceiverRegistered) {
            try {
                val filter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                androidx.core.content.ContextCompat.registerReceiver(
                    context,
                    audioBecomingNoisyReceiver,
                    filter,
                    androidx.core.content.ContextCompat.RECEIVER_NOT_EXPORTED
                )
                isNoisyReceiverRegistered = true
            } catch (e: Exception) {}
        }
    }

    private fun unregisterNoisyReceiver() {
        if (isNoisyReceiverRegistered) {
            try {
                context.unregisterReceiver(audioBecomingNoisyReceiver)
            } catch (e: Exception) {}
            isNoisyReceiverRegistered = false
        }
    }

    var onIsPlayingChanged: ((Boolean) -> Unit)? = null
    var onBufferingChanged: ((Boolean) -> Unit)? = null
    var onDurationChanged: ((Long) -> Unit)? = null
    var onPositionChanged: ((Long) -> Unit)? = null
    var onPlaybackEnded: (() -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onTracksUpdated: (() -> Unit)? = null

    var onPlaybackStateChanged: ((isPlaying: Boolean, isBuffering: Boolean) -> Unit)? = null
    var onPositionUpdated: ((positionMs: Long, durationMs: Long) -> Unit)? = null
    var onCompletion: (() -> Unit)? = null
    var onErrorOccurred: ((errorMessage: String) -> Unit)? = null
    var onTracksChanged: (() -> Unit)? = null
    var onVoutChanged: ((voutCount: Int) -> Unit)? = null
    var onVideoSizeChanged: ((width: Int, height: Int) -> Unit)? = null

    @Volatile
    var activeVoutCount: Int = 0
        private set

    @Volatile
    private var forceSoftwareDecoderMode: Boolean = false

    val isSoftwareDecoderForced: Boolean
        get() = forceSoftwareDecoderMode

    @Volatile
    private var currentMediaPath: String? = null

    @Volatile
    private var lastAttachedUseTextureView: Boolean = true

    private var attachedLayout: VLCVideoLayout? = null
    private var attachedSurfaceView: SurfaceView? = null
    private var attachedSurfaceHolder: SurfaceHolder? = null

    private val playerScope = CoroutineScope(LayerDispatchers.playerIoDispatcher + SupervisorJob())
    private val isInitialized = AtomicBoolean(false)

    // Strictly lazy initialization: native LibVLC is only loaded when VLC playback is requested,
    // saving 40-60MB RAM and cold-start I/O when ExoPlayer handles playback.

    suspend fun ensureInitialized(): Unit = withContext(LayerDispatchers.playerIoDispatcher) {
        if (!isInitialized.get() || libVLC == null || mediaPlayer == null) {
            initLibVlcSync()
        }
    }

    fun ensureInitializedAsync(onInitialized: (() -> Unit)? = null) {
        if (isInitialized.get() && libVLC != null && mediaPlayer != null) {
            onInitialized?.invoke()
            return
        }
        playerScope.launch {
            initLibVlcSync()
            if (onInitialized != null) {
                withContext(Dispatchers.Main) {
                    onInitialized()
                }
            }
        }
    }

    private fun parseRgbColor(colorStr: String, defaultColor: Int): Int {
        return try {
            val clean = colorStr.trim().removePrefix("#")
            when (clean.length) {
                6 -> clean.toInt(16)
                8 -> clean.substring(2).toInt(16)
                else -> defaultColor
            }
        } catch (e: Exception) {
            defaultColor
        }
    }

    private var lastTrackNotifyTime: Long = 0L
    private var hasRetriedWithSoftwareDecoder: Boolean = false

    private fun buildLibVlcOptions(): ArrayList<String> {
        return PlaybackReliabilityPolicy.buildResilientLibVlcOptions(
            forceSoftwareDecoder = forceSoftwareDecoderMode,
            subtitleEncoding = currentSubtitleEncoding
        )
    }

    private fun initLibVlc() {
        initLibVlcSync()
    }

    @Synchronized
    private fun initLibVlcSync() {
        if (isInitialized.get() && libVLC != null && mediaPlayer != null) return
        if (Build.FINGERPRINT.equals("robolectric", ignoreCase = true)) {
            Log.w(TAG, "Skipping native LibVLC load in Robolectric environment")
            return
        }

        var vlc: LibVLC? = null
        try {
            val options = buildLibVlcOptions()
            vlc = LibVLC(context, options)
        } catch (e: Throwable) {
            Log.w(TAG, "LibVLC failed with configured options, falling back to standard safe options", e)
            try {
                val fallbackOptions = arrayListOf(
                    "--drop-late-frames",
                    "--skip-frames",
                    "--audio-time-stretch",
                    "--http-reconnect"
                )
                vlc = LibVLC(context, fallbackOptions)
            } catch (e2: Throwable) {
                Log.w(TAG, "LibVLC failed with fallback options, falling back to default constructor", e2)
                try {
                    vlc = LibVLC(context)
                } catch (e3: Throwable) {
                    Log.e(TAG, "LibVLC failed to instantiate completely", e3)
                }
            }
        }

        if (vlc != null) {
            try {
                val player = MediaPlayer(vlc)
                setupMediaPlayerListeners(player)
                libVLC = vlc
                mediaPlayer = player
                isInitialized.set(true)
                Log.i(TAG, "LibVLC engine initialized successfully")
            } catch (e: Throwable) {
                Log.e(TAG, "Failed to create MediaPlayer from LibVLC instance", e)
                try {
                    vlc.release()
                } catch (relEx: Exception) {
                    Log.w(TAG, "Error releasing unused LibVLC instance", relEx)
                }
            }
        }
    }

    private fun setupMediaPlayerListeners(player: MediaPlayer) {
        try {
            player.setEventListener { event ->
                when (event.type) {
                    MediaPlayer.Event.Playing -> {
                        if (isSwitchingMedia || activeEventSessionToken != mediaSessionToken.get()) {
                            return@setEventListener
                        }
                        android.util.Log.d("VLC_LOG", "LibVLC successfully started playing tracks")
                        isPlaying = true
                        isBuffering = false
                        isEnded = false
                        val dur = player.length
                        if (dur > 0L) {
                            durationMs = dur
                            runOnMain {
                                onDurationChanged?.invoke(dur)
                                onPositionUpdated?.invoke(currentPositionMs, dur)
                            }
                        }
                        try {
                            val desiredVol = (PlaybackReliabilityPolicy.sanitizeRestoredVolume(targetVolume) * 100)
                                .toInt()
                                .coerceIn(5, 200)
                            if (targetVolume > 0.01f && (player.volume <= 0 || kotlin.math.abs(player.volume - desiredVol) > 2)) {
                                player.volume = desiredVol
                            }
                            if (targetPlaybackSpeed != 1.0f && kotlin.math.abs(player.rate - targetPlaybackSpeed) > 0.01f) {
                                player.rate = targetPlaybackSpeed
                            }
                            if (targetAudioTrackId >= 0 && player.audioTrack != targetAudioTrackId) {
                                player.audioTrack = targetAudioTrackId
                            } else if (targetAudioTrackId == -1 && player.audioTrack == -1) {
                                val firstValidAudio = player.audioTracks?.firstOrNull { it.id >= 0 }
                                if (firstValidAudio != null) {
                                    player.audioTrack = firstValidAudio.id
                                }
                            }
                            if (targetSubtitleTrackId >= -1 && player.spuTrack != targetSubtitleTrackId) {
                                player.spuTrack = targetSubtitleTrackId
                            }
                            if (currentAspectRatio != null) {
                                player.aspectRatio = currentAspectRatio
                            }
                            if (currentScale > 0f) {
                                player.scale = currentScale
                            }
                            if (pendingInitialSeekMs > 0L) {
                                val seekTarget = pendingInitialSeekMs
                                pendingInitialSeekMs = 0L
                                val usedStartOpt = usedNativeStartTimeOption
                                usedNativeStartTimeOption = false
                                val livePos = player.time
                                val needsFallbackSeek = if (usedStartOpt) {
                                    // Only fire a fallback seek if LibVLC genuinely ignored :start-time
                                    livePos in 0L..1500L && seekTarget > 4000L
                                } else {
                                    livePos < 0L || kotlin.math.abs(livePos - seekTarget) > 2500L
                                }
                                if (needsFallbackSeek) {
                                    lastSeekTargetMs = seekTarget
                                    lastSeekTimestampMs = android.os.SystemClock.elapsedRealtime()
                                    currentPositionMs = seekTarget
                                    player.setTime(seekTarget, true)
                                }
                            }
                        } catch (_: Exception) {}
                        runOnMain {
                            onIsPlayingChanged?.invoke(true)
                            onBufferingChanged?.invoke(false)
                            onPlaybackStateChanged?.invoke(true, false)
                        }
                        try {
                            val chapters = getMediaChapters()
                            if (chapters.isNotEmpty()) {
                                runOnMain { onChaptersDiscovered?.invoke(chapters) }
                            }
                        } catch (_: Exception) {}
                    }
                    MediaPlayer.Event.Paused -> {
                        isPlaying = false
                        isBuffering = false
                        runOnMain {
                            onIsPlayingChanged?.invoke(false)
                            onBufferingChanged?.invoke(false)
                            onPlaybackStateChanged?.invoke(false, false)
                        }
                    }
                    MediaPlayer.Event.Stopped -> {
                        isPlaying = false
                        isBuffering = false
                        activeVoutCount = 0
                        runOnMain {
                            onIsPlayingChanged?.invoke(false)
                            onBufferingChanged?.invoke(false)
                            onPlaybackStateChanged?.invoke(false, false)
                        }
                    }
                    MediaPlayer.Event.Buffering -> {
                        val bufferPercent = event.buffering
                        android.util.Log.d("VLC_LOG", "Buffering: $bufferPercent%")
                        val bufferingNow = bufferPercent < 100f
                        isBuffering = bufferingNow
                        val playingSnapshot = isPlaying
                        runOnMain {
                            onBufferingChanged?.invoke(bufferingNow)
                            onPlaybackStateChanged?.invoke(playingSnapshot, bufferingNow)
                        }
                    }
                    MediaPlayer.Event.TimeChanged -> {
                        if (isSwitchingMedia || activeEventSessionToken != mediaSessionToken.get()) {
                            return@setEventListener
                        }
                        val reportedPos = event.timeChanged
                        val nowMs = android.os.SystemClock.elapsedRealtime()
                        val inSeekWindow = lastSeekTargetMs >= 0L && (nowMs - lastSeekTimestampMs) < 1200L
                        val effectivePos = if (inSeekWindow && kotlin.math.abs(reportedPos - lastSeekTargetMs) > 1800L) {
                            lastSeekTargetMs
                        } else {
                            if (inSeekWindow) lastSeekTargetMs = -1L
                            reportedPos
                        }
                        currentPositionMs = effectivePos
                        val dur = player.length
                        var durUpdated = false
                        if (dur > 0L && (durationMs <= 0L || durationMs != dur)) {
                            durationMs = dur
                            durUpdated = true
                        }
                        val curDur = durationMs
                        runOnMain {
                            if (durUpdated) onDurationChanged?.invoke(dur)
                            onPositionChanged?.invoke(effectivePos)
                            onPositionUpdated?.invoke(effectivePos, curDur)
                        }
                    }
                    MediaPlayer.Event.PositionChanged -> {
                        if (isSwitchingMedia || activeEventSessionToken != mediaSessionToken.get()) {
                            return@setEventListener
                        }
                        val dur = player.length
                        if (dur > 0L) {
                            var durUpdated = false
                            if (durationMs <= 0L || durationMs != dur) {
                                durationMs = dur
                                durUpdated = true
                            }
                            val computedPos = (event.positionChanged * dur).toLong()
                            val nowMs = android.os.SystemClock.elapsedRealtime()
                            val inSeekWindow = lastSeekTargetMs >= 0L && (nowMs - lastSeekTimestampMs) < 1200L
                            val shouldEmitPos = !inSeekWindow && kotlin.math.abs(computedPos - currentPositionMs) >= 180L
                            if (shouldEmitPos) {
                                currentPositionMs = computedPos
                            }
                            if (durUpdated || shouldEmitPos) {
                                runOnMain {
                                    if (durUpdated) onDurationChanged?.invoke(dur)
                                    if (shouldEmitPos) {
                                        onPositionChanged?.invoke(computedPos)
                                        onPositionUpdated?.invoke(computedPos, dur)
                                    }
                                }
                            }
                        }
                    }
                    MediaPlayer.Event.LengthChanged -> {
                        val len = event.lengthChanged
                        if (len > 0L) {
                            durationMs = len
                            val posSnapshot = currentPositionMs
                            runOnMain {
                                onDurationChanged?.invoke(len)
                                onPositionUpdated?.invoke(posSnapshot, len)
                            }
                        }
                    }
                    MediaPlayer.Event.Vout -> {
                        val voutCount = event.voutCount
                        activeVoutCount = voutCount
                        runOnMain {
                            var emittedDims: Pair<Int, Int>? = null
                            try {
                                val layout = attachedLayout
                                val canUpdateSurface = layout == null || (layout.isAttachedToWindow && layout.width > 0 && layout.height > 0)
                                if (voutCount > 0 && canUpdateSurface && player.vlcVout.areViewsAttached()) {
                                    player.updateVideoSurfaces()
                                }
                                if (voutCount > 0) {
                                    val vt = player.currentVideoTrack
                                    if (vt != null && vt.width > 0 && vt.height > 0) {
                                        val sar = if (vt.sarNum > 0 && vt.sarDen > 0) {
                                            vt.sarNum.toFloat() / vt.sarDen.toFloat()
                                        } else {
                                            1.0f
                                        }
                                        val displayWidth = kotlin.math.round(vt.width * sar).toInt().coerceAtLeast(1)
                                        emittedDims = displayWidth to vt.height
                                    }
                                }
                            } catch (_: Exception) {}
                            if (emittedDims != null) {
                                onVideoSizeChanged?.invoke(emittedDims.first, emittedDims.second)
                            }
                            onVoutChanged?.invoke(voutCount)
                        }
                    }
                    MediaPlayer.Event.EndReached -> {
                        isPlaying = false
                        isBuffering = false
                        activeVoutCount = 0
                        if (isSwitchingMedia || activeEventSessionToken != mediaSessionToken.get()) {
                            return@setEventListener
                        }
                        isEnded = true
                        runOnMain {
                            onIsPlayingChanged?.invoke(false)
                            onBufferingChanged?.invoke(false)
                            onPlaybackEnded?.invoke()
                            onCompletion?.invoke()
                            onPlaybackStateChanged?.invoke(false, false)
                        }
                    }
                    MediaPlayer.Event.EncounteredError -> {
                        android.util.Log.e("VLC_ERROR", "LibVLC encountered a critical playback error for uri: $currentPlayingUri")
                        isPlaying = false
                        isBuffering = false
                        activeVoutCount = 0
                        runOnMain {
                            onIsPlayingChanged?.invoke(false)
                            onBufferingChanged?.invoke(false)
                        }
                        val currentUri = currentPlayingUri
                        if (!hasRetriedWithSoftwareDecoder && currentUri != null) {
                            hasRetriedWithSoftwareDecoder = true
                            forceSoftwareDecoderMode = true
                            Log.w(TAG, "LibVLC encountered an error with hardware acceleration, falling back to software decoding")
                            val savedPath = currentMediaPath
                            playerScope.launch(Dispatchers.IO) {
                                playMediaUriInternal(
                                    uriString = currentUri,
                                    path = savedPath,
                                    hardwareAccelerated = false,
                                    initialSeekMs = currentPositionMs.coerceAtLeast(pendingInitialSeekMs),
                                    subtitleSizeSp = currentSubtitleSizeSp,
                                    subtitleTextColorHex = currentSubtitleTextColor,
                                    subtitleBgColorHex = currentSubtitleBgColor,
                                    subtitleOutlineColorHex = currentSubtitleOutlineColor,
                                    subtitleShadowColorHex = currentSubtitleShadowColor,
                                    subtitleEncoding = currentSubtitleEncoding,
                                    subtitleVerticalOffset = currentSubtitleVerticalOffset,
                                    subtitleOpacity = currentSubtitleOpacity,
                                    subtitleBgOpacity = currentSubtitleBgOpacity,
                                    subtitleFontStyle = currentSubtitleFontStyle,
                                    initialAudioTrackId = targetAudioTrackId,
                                    initialSubtitleTrackId = targetSubtitleTrackId
                                )
                            }
                            return@setEventListener
                        }
                        val msg = "VLC encountered an error during media playback"
                        runOnMain {
                            onError?.invoke(msg)
                            onErrorOccurred?.invoke(msg)
                            onPlaybackStateChanged?.invoke(false, false)
                        }
                    }
                    MediaPlayer.Event.ESAdded, MediaPlayer.Event.ESDeleted, MediaPlayer.Event.ESSelected -> {
                        try {
                            if (targetAudioTrackId >= 0 && player.audioTrack != targetAudioTrackId) {
                                player.audioTrack = targetAudioTrackId
                            } else if (targetAudioTrackId == -1 && player.audioTrack == -1) {
                                val firstValidAudio = player.audioTracks?.firstOrNull { it.id >= 0 }
                                if (firstValidAudio != null) {
                                    player.audioTrack = firstValidAudio.id
                                }
                            }
                            if (targetSubtitleTrackId >= -1 && player.spuTrack != targetSubtitleTrackId) {
                                player.spuTrack = targetSubtitleTrackId
                            }
                        } catch (e: Exception) {}
                        val now = System.currentTimeMillis()
                        if (now - lastTrackNotifyTime > 300L) {
                            lastTrackNotifyTime = now
                            runOnMain {
                                onTracksUpdated?.invoke()
                                onTracksChanged?.invoke()
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to setup LibVLC event listener", e)
        }
    }

    fun isSurfaceAttached(surfaceView: SurfaceView): Boolean {
        return try {
            attachedSurfaceView === surfaceView && mediaPlayer?.vlcVout?.areViewsAttached() == true
        } catch (_: Exception) {
            false
        }
    }

    fun attachSurface(surfaceView: SurfaceView, holder: SurfaceHolder) {
        try {
            val player = mediaPlayer ?: run {
                initLibVlcSync()
                mediaPlayer
            } ?: return

            val vlcVout = player.vlcVout
            if (attachedSurfaceView === surfaceView && vlcVout.areViewsAttached()) {
                attachedSurfaceHolder = holder
                val w = surfaceView.width
                val h = surfaceView.height
                if (w > 0 && h > 0 && (w != lastWindowWidth || h != lastWindowHeight)) {
                    lastWindowWidth = w
                    lastWindowHeight = h
                    vlcVout.setWindowSize(w, h)
                }
                try {
                    player.setVideoTrackEnabled(true)
                    player.updateVideoSurfaces()
                } catch (_: Exception) {}
                return
            }

            attachedSurfaceView = surfaceView
            attachedSurfaceHolder = holder
            if (vlcVout.areViewsAttached()) {
                player.detachViews()
                if (vlcVout.areViewsAttached()) {
                    vlcVout.detachViews()
                }
            }
            vlcVout.setVideoView(surfaceView)
            vlcVout.attachViews()
            try {
                player.setVideoTrackEnabled(true)
            } catch (_: Exception) {}
            if (surfaceView.width > 0 && surfaceView.height > 0) {
                lastWindowWidth = surfaceView.width
                lastWindowHeight = surfaceView.height
                vlcVout.setWindowSize(surfaceView.width, surfaceView.height)
            }
            try {
                player.updateVideoSurfaces()
            } catch (_: Exception) {}
        } catch (e: Exception) {
            Log.e(TAG, "Error attaching SurfaceView to LibVLC", e)
        }
    }

    private fun <T : View> findDescendantOfType(root: View, clazz: Class<T>): T? {
        if (clazz.isInstance(root)) return clazz.cast(root)
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val found = findDescendantOfType(root.getChildAt(i), clazz)
                if (found != null) return found
            }
        }
        return null
    }

    /**
     * Returns true when a real TextureView SurfaceTexture or SurfaceView Surface is attached,
     * valid, and laid out with non-zero dimensions.
     */
    fun isVideoSurfaceAttachedAndValid(): Boolean {
        val player = mediaPlayer ?: return false
        val attached = try {
            player.vlcVout.areViewsAttached()
        } catch (_: Exception) {
            false
        }
        if (!attached) return false

        val layout = attachedLayout
        if (layout != null) {
            if (!layout.isAttachedToWindow || layout.width <= 0 || layout.height <= 0) {
                return false
            }
            return if (lastAttachedUseTextureView) {
                val tv = findDescendantOfType(layout, TextureView::class.java)
                tv != null && tv.isAvailable && tv.width > 0 && tv.height > 0
            } else {
                val sv = findDescendantOfType(layout, SurfaceView::class.java)
                sv != null && sv.holder?.surface?.isValid == true && sv.width > 0 && sv.height > 0
            }
        }

        val surface = attachedSurfaceView
        if (surface != null) {
            return surface.isAttachedToWindow &&
                surface.holder?.surface?.isValid == true &&
                surface.width > 0 &&
                surface.height > 0
        }
        return false
    }

    fun hasActiveVideoTrack(): Boolean {
        val player = mediaPlayer ?: return false
        return try {
            player.videoTrack != -1 || player.videoTracksCount > 0
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Reads LibVLC's live displayed-picture / decoded-video progress counter safely,
     * releasing the acquired native IMedia reference on every call.
     */
    fun getRenderedVideoFrameCount(): Long {
        val player = mediaPlayer ?: return 0L
        return try {
            val media = player.media ?: return 0L
            try {
                val stats = media.stats ?: return 0L
                val displayed = stats.displayedPictures.toLong()
                if (displayed > 0L) displayed else stats.decodedVideo.toLong().coerceAtLeast(0L)
            } finally {
                media.release()
            }
        } catch (_: Throwable) {
            0L
        }
    }

    /**
     * Cleanly detaches both VLCVideoLayout and raw SurfaceView attachments and resets vout tracking.
     */
    fun detachAllViews() {
        try {
            val player = mediaPlayer
            if (player != null) {
                try {
                    player.detachViews()
                } catch (_: Exception) {}
                try {
                    if (player.vlcVout.areViewsAttached()) {
                        player.vlcVout.detachViews()
                    }
                } catch (_: Exception) {}
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error detaching all VLC views", e)
        } finally {
            attachedLayout = null
            attachedSurfaceView = null
            attachedSurfaceHolder = null
            lastWindowWidth = -1
            lastWindowHeight = -1
            activeVoutCount = 0
        }
    }

    /**
     * Cleanly resets the native LibVLC + MediaPlayer instance (optionally forcing software decoding)
     * so a stuck hardware decoder or stale vout recovers without requiring a phone reboot.
     */
    suspend fun resetEngine(forceSoftwareDecoding: Boolean = false) = withContext(Dispatchers.IO) {
        forceSoftwareDecoderMode = forceSoftwareDecoding
        activeVoutCount = 0
        val savedSurface = attachedSurfaceView
        val savedHolder = attachedSurfaceHolder
        val savedLayout = attachedLayout
        val savedUseTexture = lastAttachedUseTextureView
        try {
            mediaPlayer?.setEventListener(null)
            mediaPlayer?.stop()
        } catch (_: Exception) {}
        withContext(Dispatchers.Main) {
            detachAllViews()
        }
        try {
            mediaPlayer?.release()
        } catch (_: Exception) {}
        mediaPlayer = null
        try {
            libVLC?.release()
        } catch (_: Exception) {}
        libVLC = null
        isInitialized.set(false)
        initLibVlcSync()
        withContext(Dispatchers.Main) {
            if (savedSurface != null && savedHolder != null && savedHolder.surface.isValid) {
                attachSurface(savedSurface, savedHolder)
            } else if (savedLayout != null) {
                attachLayout(savedLayout, useTextureView = savedUseTexture)
            }
        }
    }

    fun onSurfaceSizeChanged(width: Int, height: Int) {
        try {
            val player = mediaPlayer ?: return
            if (attachedLayout == null && attachedSurfaceView != null && width > 0 && height > 0 &&
                (width != lastWindowWidth || height != lastWindowHeight)
            ) {
                lastWindowWidth = width
                lastWindowHeight = height
                player.vlcVout.setWindowSize(width, height)
            }
            player.updateVideoSurfaces()
        } catch (e: Exception) {
            Log.e(TAG, "Error updating window size on LibVLC vlcVout", e)
        }
    }

    fun detachSurface(surfaceView: SurfaceView? = null) {
        try {
            if (surfaceView != null && attachedSurfaceView !== surfaceView) {
                return
            }
            val player = mediaPlayer
            if (player != null && player.vlcVout.areViewsAttached()) {
                player.vlcVout.detachViews()
            }
            attachedSurfaceView = null
            attachedSurfaceHolder = null
            lastWindowWidth = -1
            lastWindowHeight = -1
        } catch (e: Exception) {
            Log.e(TAG, "Error detaching SurfaceView from LibVLC", e)
        }
    }

    fun isLayoutAttached(layout: VLCVideoLayout, useTextureView: Boolean = lastAttachedUseTextureView): Boolean {
        return try {
            attachedLayout === layout &&
                lastAttachedUseTextureView == useTextureView &&
                layout.isAttachedToWindow &&
                mediaPlayer?.vlcVout?.areViewsAttached() == true
        } catch (_: Exception) {
            false
        }
    }

    fun attachLayout(layout: VLCVideoLayout, useTextureView: Boolean = true) {
        try {
            val previousLayout = attachedLayout
            val previousUseTexture = lastAttachedUseTextureView
            attachedLayout = layout
            lastAttachedUseTextureView = useTextureView
            val player = mediaPlayer ?: run {
                initLibVlcSync()
                mediaPlayer
            } ?: return

            if (previousLayout === layout && previousUseTexture == useTextureView && player.vlcVout.areViewsAttached()) {
                try {
                    player.setVideoTrackEnabled(true)
                    player.updateVideoSurfaces()
                } catch (_: Exception) {}
                return
            }

            // Do not bind LibVLC's vlcVout to an unattached 0x0 VLCVideoLayout (onLayoutAttachedToWindow will attach once in Window)
            if (!layout.isAttachedToWindow) {
                if (previousLayout !== layout && player.vlcVout.areViewsAttached()) {
                    player.detachViews()
                    if (player.vlcVout.areViewsAttached()) {
                        player.vlcVout.detachViews()
                    }
                }
                return
            }

            val swappedHostWhilePlaying = isPlaying && previousLayout != null &&
                (previousLayout !== layout || previousUseTexture != useTextureView)
            if (player.vlcVout.areViewsAttached()) {
                player.detachViews()
                if (player.vlcVout.areViewsAttached()) {
                    player.vlcVout.detachViews()
                }
            }
            player.attachViews(layout, null, true, useTextureView)
            try {
                player.setVideoTrackEnabled(true)
                if (layout.width > 0 && layout.height > 0) {
                    player.updateVideoSurfaces()
                }
            } catch (_: Exception) {}
            if (swappedHostWhilePlaying && currentPositionMs > 0L && !isWithinStartupGraceWindow()) {
                layout.postDelayed({
                    if (attachedLayout === layout && isPlaying && hasActiveVideoTrack() && activeVoutCount <= 0 && !isWithinStartupGraceWindow()) {
                        refreshVideoSurfaceAndKickIfNeeded()
                    }
                }, 260L)
            }
            layout.post {
                layout.requestLayout()
                layout.invalidate()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error attaching VLCVideoLayout", e)
        }
    }

    fun onLayoutAttachedToWindow(layout: VLCVideoLayout, useTextureView: Boolean) {
        try {
            if (!layout.isAttachedToWindow) return
            val previousLayout = attachedLayout
            attachedLayout = layout
            lastAttachedUseTextureView = useTextureView
            val player = mediaPlayer ?: run {
                initLibVlcSync()
                mediaPlayer
            } ?: return

            val needsAttach = !player.vlcVout.areViewsAttached() ||
                previousLayout !== layout ||
                !isVideoSurfaceAttachedAndValid()
            if (needsAttach) {
                if (player.vlcVout.areViewsAttached()) {
                    player.detachViews()
                    if (player.vlcVout.areViewsAttached()) {
                        player.vlcVout.detachViews()
                    }
                }
                player.attachViews(layout, null, true, useTextureView)
            }
            player.setVideoTrackEnabled(true)
            if (layout.width > 0 && layout.height > 0) {
                player.updateVideoSurfaces()
            }
            if (isPlaying && activeVoutCount <= 0 && currentPositionMs > 1000L && !isWithinStartupGraceWindow()) {
                // Only nudge keyframe when already mid-playback past startup initialization
                seekTo(currentPositionMs, fast = true)
            }
            layout.requestLayout()
            layout.invalidate()
        } catch (e: Exception) {
            Log.w(TAG, "Error finalizing VLCVideoLayout attach: ${e.message}")
        }
    }

    fun detachLayout(layout: VLCVideoLayout? = null) {
        try {
            if (layout != null && attachedLayout !== layout) {
                return
            }
            val player = mediaPlayer
            if (player != null) {
                try {
                    player.detachViews()
                } catch (_: Exception) {}
                try {
                    if (player.vlcVout.areViewsAttached()) {
                        player.vlcVout.detachViews()
                    }
                } catch (_: Exception) {}
            }
            if (layout == null || attachedLayout === layout) {
                attachedLayout = null
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error detaching VLCVideoLayout", e)
        }
    }

    fun refreshVideoSurface() {
        refreshVideoSurfaceInternal(kickSeekOnResume = false, targetSeekMs = currentPositionMs)
    }

    fun refreshVideoSurfaceAndKickIfNeeded() {
        refreshVideoSurfaceInternal(kickSeekOnResume = true, targetSeekMs = currentPositionMs)
    }

    private fun attachAvailableSurfaceOnMain(player: MediaPlayer) {
        val layout = attachedLayout
        val surface = attachedSurfaceView
        val holder = attachedSurfaceHolder
        if (layout != null) {
            if (!layout.isAttachedToWindow) {
                return
            }
            val alreadyAttachedAndValid = player.vlcVout.areViewsAttached() &&
                isVideoSurfaceAttachedAndValid() &&
                activeVoutCount > 0
            if (!alreadyAttachedAndValid) {
                if (player.vlcVout.areViewsAttached()) {
                    player.detachViews()
                    if (player.vlcVout.areViewsAttached()) {
                        player.vlcVout.detachViews()
                    }
                }
                player.attachViews(layout, null, true, lastAttachedUseTextureView)
            }
            try {
                player.setVideoTrackEnabled(true)
            } catch (_: Exception) {}
            if (layout.width > 0 && layout.height > 0) {
                player.updateVideoSurfaces()
            }
            layout.requestLayout()
            layout.invalidate()
        } else if (surface != null && surface.isAttachedToWindow && (holder?.surface?.isValid == true || surface.holder.surface.isValid)) {
            val vlcVout = player.vlcVout
            val alreadyValid = vlcVout.areViewsAttached() && activeVoutCount > 0
            if (!alreadyValid) {
                if (vlcVout.areViewsAttached()) {
                    vlcVout.detachViews()
                }
                vlcVout.setVideoView(surface)
                vlcVout.attachViews()
            }
            try {
                player.setVideoTrackEnabled(true)
            } catch (_: Exception) {}
            if (surface.width > 0 && surface.height > 0) {
                lastWindowWidth = surface.width
                lastWindowHeight = surface.height
                vlcVout.setWindowSize(surface.width, surface.height)
            }
            player.updateVideoSurfaces()
        }
    }

    private fun refreshVideoSurfaceInternal(kickSeekOnResume: Boolean, targetSeekMs: Long) {
        val player = mediaPlayer ?: return
        playerScope.launch(Dispatchers.Main) {
            try {
                var waited = 0L
                while (!isVideoSurfaceAttachedAndValid() && waited < 550L) {
                    kotlinx.coroutines.delay(35L)
                    waited += 35L
                }
                attachAvailableSurfaceOnMain(player)
                if (kickSeekOnResume && !isWithinStartupGraceWindow(1800L)) {
                    val resumePos = SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                        currentPositionMs = targetSeekMs,
                        lastKnownValidPositionMs = currentPositionMs,
                        durationMs = durationMs
                    )
                    kotlinx.coroutines.delay(95L)
                    attachAvailableSurfaceOnMain(player)
                    if (resumePos > 0L) {
                        seekTo(resumePos, fast = true)
                    } else if (player.isPlaying) {
                        seekTo(0L, fast = true)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error refreshing video surface", e)
            }
        }
    }

    /**
     * Re-binds the LibVLC video surface before playback resumes after device sleep/unlock,
     * then forces a fast keyframe seek so the vout never freezes on a stale frame.
     */
    fun resumeAfterWake(shouldAutoPlay: Boolean, fallbackPosMs: Long = currentPositionMs) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - lastWakeRecoveryElapsedMs < 220L && !shouldAutoPlay) {
            return
        }
        lastWakeRecoveryElapsedMs = now
        playerScope.launch(Dispatchers.Main) {
            try {
                ensureInitialized()
                val player = mediaPlayer ?: return@launch
                var waited = 0L
                while (!isVideoSurfaceAttachedAndValid() && waited < 550L) {
                    kotlinx.coroutines.delay(35L)
                    waited += 35L
                }
                attachAvailableSurfaceOnMain(player)
                if (shouldAutoPlay) {
                    needsWakeFrameFlush = false
                    requestAudioFocus()
                    registerNoisyReceiver()
                    if (isEnded) {
                        seekTo(0L, fast = true)
                        isEnded = false
                    }
                    player.play()
                    isPlaying = true
                    onIsPlayingChanged?.invoke(true)
                    onPlaybackStateChanged?.invoke(true, false)
                    val resumePos = SleepPlaybackPolicy.computeWakeResumeSeekPositionMs(
                        currentPositionMs = fallbackPosMs,
                        lastKnownValidPositionMs = currentPositionMs,
                        durationMs = durationMs
                    )
                    kotlinx.coroutines.delay(85L)
                    attachAvailableSurfaceOnMain(player)
                    if (resumePos > 0L) {
                        seekTo(resumePos, fast = true)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error resuming LibVLC after wake", e)
            }
        }
    }

    fun isAlreadyPlayingUri(uri: Uri): Boolean {
        return currentPlayingUri == uri.toString() && mediaPlayer != null && (isPlaying || currentPositionMs > 0)
    }

    suspend fun loadMedia(
        uriString: String,
        path: String? = null,
        initialSeekMs: Long = 0L,
        initialAudioTrackId: Int = -1,
        initialSubtitleTrackId: Int = -2,
        subtitleSizeSp: Float = currentSubtitleSizeSp,
        subtitleTextColorHex: String = currentSubtitleTextColor,
        subtitleBgColorHex: String = currentSubtitleBgColor,
        subtitleOutlineColorHex: String = currentSubtitleOutlineColor,
        subtitleShadowColorHex: String = currentSubtitleShadowColor,
        subtitleEncoding: String = currentSubtitleEncoding,
        subtitleVerticalOffset: Float = currentSubtitleVerticalOffset,
        subtitleOpacity: Float = currentSubtitleOpacity,
        subtitleBgOpacity: Float = currentSubtitleBgOpacity,
        subtitleFontStyle: String = currentSubtitleFontStyle,
        hardwareAccelerated: Boolean = !forceSoftwareDecoderMode
    ) = withContext(Dispatchers.IO) {
        val isNewMediaUri = currentPlayingUri != uriString
        if (isNewMediaUri) {
            hasRetriedWithSoftwareDecoder = false
            forceSoftwareDecoderMode = false
        } else if (!hardwareAccelerated) {
            forceSoftwareDecoderMode = true
        }
        val effectiveHw = if (isNewMediaUri) hardwareAccelerated else (hardwareAccelerated && !forceSoftwareDecoderMode)
        ensureInitialized()
        targetAudioTrackId = initialAudioTrackId
        targetSubtitleTrackId = initialSubtitleTrackId
        playMediaUriInternal(
            uriString = uriString,
            path = path,
            hardwareAccelerated = effectiveHw,
            initialSeekMs = initialSeekMs,
            subtitleSizeSp = subtitleSizeSp,
            subtitleTextColorHex = subtitleTextColorHex,
            subtitleBgColorHex = subtitleBgColorHex,
            subtitleOutlineColorHex = subtitleOutlineColorHex,
            subtitleShadowColorHex = subtitleShadowColorHex,
            subtitleEncoding = subtitleEncoding,
            subtitleVerticalOffset = subtitleVerticalOffset,
            subtitleOpacity = subtitleOpacity,
            subtitleBgOpacity = subtitleBgOpacity,
            subtitleFontStyle = subtitleFontStyle,
            initialAudioTrackId = initialAudioTrackId,
            initialSubtitleTrackId = initialSubtitleTrackId
        )
    }

    fun playMediaUri(
        uri: Uri,
        hardwareAccelerated: Boolean = true,
        initialSeekMs: Long = 0L,
        subtitleSizeSp: Float = currentSubtitleSizeSp,
        subtitleTextColorHex: String = currentSubtitleTextColor,
        subtitleBgColorHex: String = currentSubtitleBgColor,
        subtitleOutlineColorHex: String = currentSubtitleOutlineColor,
        subtitleShadowColorHex: String = currentSubtitleShadowColor,
        subtitleEncoding: String = currentSubtitleEncoding,
        subtitleVerticalOffset: Float = currentSubtitleVerticalOffset,
        subtitleOpacity: Float = currentSubtitleOpacity,
        subtitleBgOpacity: Float = currentSubtitleBgOpacity,
        subtitleFontStyle: String = currentSubtitleFontStyle,
        initialAudioTrackId: Int = -1,
        initialSubtitleTrackId: Int = -2
    ) {
        playMediaUri(
            uriString = uri.toString(),
            path = if (uri.scheme == "file" || uri.scheme == null) uri.path else null,
            hardwareAccelerated = hardwareAccelerated,
            initialSeekMs = initialSeekMs,
            subtitleSizeSp = subtitleSizeSp,
            subtitleTextColorHex = subtitleTextColorHex,
            subtitleBgColorHex = subtitleBgColorHex,
            subtitleOutlineColorHex = subtitleOutlineColorHex,
            subtitleShadowColorHex = subtitleShadowColorHex,
            subtitleEncoding = subtitleEncoding,
            subtitleVerticalOffset = subtitleVerticalOffset,
            subtitleOpacity = subtitleOpacity,
            subtitleBgOpacity = subtitleBgOpacity,
            subtitleFontStyle = subtitleFontStyle,
            initialAudioTrackId = initialAudioTrackId,
            initialSubtitleTrackId = initialSubtitleTrackId
        )
    }

    fun playMediaUri(
        uriString: String,
        path: String? = null,
        hardwareAccelerated: Boolean = true,
        initialSeekMs: Long = 0L,
        subtitleSizeSp: Float = currentSubtitleSizeSp,
        subtitleTextColorHex: String = currentSubtitleTextColor,
        subtitleBgColorHex: String = currentSubtitleBgColor,
        subtitleOutlineColorHex: String = currentSubtitleOutlineColor,
        subtitleShadowColorHex: String = currentSubtitleShadowColor,
        subtitleEncoding: String = currentSubtitleEncoding,
        subtitleVerticalOffset: Float = currentSubtitleVerticalOffset,
        subtitleOpacity: Float = currentSubtitleOpacity,
        subtitleBgOpacity: Float = currentSubtitleBgOpacity,
        subtitleFontStyle: String = currentSubtitleFontStyle,
        initialAudioTrackId: Int = -1,
        initialSubtitleTrackId: Int = -2
    ) {
        playerScope.launch(Dispatchers.IO) {
            ensureInitialized()
            playMediaUriInternal(
                uriString = uriString,
                path = path,
                hardwareAccelerated = hardwareAccelerated,
                initialSeekMs = initialSeekMs,
                subtitleSizeSp = subtitleSizeSp,
                subtitleTextColorHex = subtitleTextColorHex,
                subtitleBgColorHex = subtitleBgColorHex,
                subtitleOutlineColorHex = subtitleOutlineColorHex,
                subtitleShadowColorHex = subtitleShadowColorHex,
                subtitleEncoding = subtitleEncoding,
                subtitleVerticalOffset = subtitleVerticalOffset,
                subtitleOpacity = subtitleOpacity,
                subtitleBgOpacity = subtitleBgOpacity,
                subtitleFontStyle = subtitleFontStyle,
                initialAudioTrackId = initialAudioTrackId,
                initialSubtitleTrackId = initialSubtitleTrackId
            )
        }
    }

    private suspend fun playMediaUriInternal(
        uriString: String,
        path: String? = null,
        hardwareAccelerated: Boolean = true,
        initialSeekMs: Long = 0L,
        subtitleSizeSp: Float = currentSubtitleSizeSp,
        subtitleTextColorHex: String = currentSubtitleTextColor,
        subtitleBgColorHex: String = currentSubtitleBgColor,
        subtitleOutlineColorHex: String = currentSubtitleOutlineColor,
        subtitleShadowColorHex: String = currentSubtitleShadowColor,
        subtitleEncoding: String = currentSubtitleEncoding,
        subtitleVerticalOffset: Float = currentSubtitleVerticalOffset,
        subtitleOpacity: Float = currentSubtitleOpacity,
        subtitleBgOpacity: Float = currentSubtitleBgOpacity,
        subtitleFontStyle: String = currentSubtitleFontStyle,
        initialAudioTrackId: Int = -1,
        initialSubtitleTrackId: Int = -2
    ) {
        val vlc = libVLC ?: run {
            initLibVlc()
            libVLC ?: return
        }
        val player = mediaPlayer ?: run {
            initLibVlc()
            mediaPlayer ?: return
        }

        try {
            val newToken = mediaSessionToken.incrementAndGet()
            activeEventSessionToken = newToken
            isSwitchingMedia = true
            isEnded = false
            currentPositionMs = initialSeekMs.coerceAtLeast(0L)
            durationMs = 0L
            lastSeekTargetMs = if (initialSeekMs > 0L) initialSeekMs else -1L
            lastSeekTimestampMs = if (initialSeekMs > 0L) android.os.SystemClock.elapsedRealtime() else 0L
            currentPlayingUri = uriString
            currentMediaPath = path
            pendingInitialSeekMs = initialSeekMs
            targetAudioTrackId = initialAudioTrackId
            targetSubtitleTrackId = initialSubtitleTrackId

            currentSubtitleSizeSp = subtitleSizeSp
            currentSubtitleTextColor = subtitleTextColorHex
            currentSubtitleBgColor = subtitleBgColorHex
            currentSubtitleOutlineColor = subtitleOutlineColorHex
            currentSubtitleShadowColor = subtitleShadowColorHex
            currentSubtitleEncoding = subtitleEncoding
            currentSubtitleVerticalOffset = subtitleVerticalOffset
            currentSubtitleOpacity = subtitleOpacity
            currentSubtitleBgOpacity = subtitleBgOpacity
            currentSubtitleFontStyle = subtitleFontStyle

            try {
                player.stop()
            } catch (e: Exception) {}

            // Clean up previous ParcelFileDescriptor or AssetFileDescriptor if any
            try {
                currentPfd?.close()
            } catch (_: Exception) {}
            currentPfd = null
            try {
                currentAfd?.close()
            } catch (_: Exception) {}
            currentAfd = null

            val parsedUri = try { Uri.parse(uriString) } catch (e: Exception) { Uri.EMPTY }
            val isRemote = uriString.startsWith("http://") || uriString.startsWith("https://") ||
                uriString.startsWith("rtsp://") || uriString.startsWith("rtmp://") || uriString.startsWith("mms://")
            val media: Media

            // Check if direct file path exists and is readable
            val directPath = path ?: (if (parsedUri.scheme == "file" || parsedUri.scheme == null) parsedUri.path else null)
            val directFile = if (!directPath.isNullOrBlank()) File(directPath) else null

            if (isRemote) {
                media = Media(vlc, Uri.parse(uriString))
            } else if (directFile != null && directFile.exists() && directFile.canRead()) {
                media = Media(vlc, directFile.absolutePath)
            } else if (parsedUri.scheme == "content") {
                // Priority 1: Resolve filesystem path via ContentResolver / MediaStore query
                var createdMedia: Media? = null
                var resolvedFilePath: String? = null
                try {
                    val projection = arrayOf(android.provider.MediaStore.MediaColumns.DATA)
                    context.contentResolver.query(parsedUri, projection, null, null, null)?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val dataIdx = cursor.getColumnIndex(android.provider.MediaStore.MediaColumns.DATA)
                            if (dataIdx >= 0) {
                                val d = cursor.getString(dataIdx)
                                if (!d.isNullOrBlank() && File(d).let { it.exists() && it.canRead() }) {
                                    resolvedFilePath = d
                                }
                            }
                        }
                    }
                } catch (e: Exception) {
                    Log.d(TAG, "ContentResolver DATA query skipped: ${e.message}")
                }

                if (!resolvedFilePath.isNullOrBlank()) {
                    try {
                        createdMedia = Media(vlc, resolvedFilePath)
                        Log.i(TAG, "VLC attached content URI via direct resolved path: $resolvedFilePath")
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed loading via resolvedFilePath: $resolvedFilePath", e)
                    }
                }

                // Priority 2: Open ParcelFileDescriptor and use procfs fd link or native file descriptor
                if (createdMedia == null) {
                    try {
                        val pfd = context.contentResolver.openFileDescriptor(parsedUri, "r")
                        if (pfd != null) {
                            currentPfd = pfd
                            val fdPath = "/proc/self/fd/${pfd.fd}"
                            val procFile = File(fdPath)
                            if (procFile.exists()) {
                                try {
                                    createdMedia = Media(vlc, fdPath)
                                    Log.i(TAG, "VLC attached content URI via procfs fd link: $fdPath")
                                } catch (e: Exception) {
                                    Log.w(TAG, "Failed creating Media from procfs fd link", e)
                                }
                            }
                            if (createdMedia == null) {
                                createdMedia = Media(vlc, pfd.fileDescriptor)
                                Log.i(TAG, "VLC attached content URI via ParcelFileDescriptor")
                            }
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed creating Media from ParcelFileDescriptor for $parsedUri", e)
                    }
                }

                // Priority 3: Try AssetFileDescriptor only if declared length is known (> 0)
                if (createdMedia == null) {
                    try {
                        val afd = context.contentResolver.openAssetFileDescriptor(parsedUri, "r")
                        if (afd != null) {
                            currentAfd = afd
                            if (afd.declaredLength > 0) {
                                createdMedia = Media(vlc, afd)
                            } else {
                                createdMedia = Media(vlc, afd.fileDescriptor)
                            }
                            Log.i(TAG, "VLC attached content URI via AssetFileDescriptor")
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed creating Media from AssetFileDescriptor for $parsedUri", e)
                    }
                }

                media = createdMedia ?: Media(vlc, parsedUri)
            } else {
                val filePath = parsedUri.path ?: uriString
                val f = File(filePath)
                if (f.exists() && f.canRead()) {
                    media = Media(vlc, f.absolutePath)
                } else {
                    var fallbackMedia: Media? = null
                    if (parsedUri.scheme == "content") {
                        try {
                            val afd = context.contentResolver.openAssetFileDescriptor(parsedUri, "r")
                            if (afd != null) {
                                currentAfd = afd
                                fallbackMedia = Media(vlc, afd)
                            }
                        } catch (ex: Exception) {}
                    }
                    media = fallbackMedia ?: Media(vlc, parsedUri)
                }
            }

            // Hardware decoding with genuine avcodec software fallback
            // (LibVLC's setHWDecoderEnabled(false, false) only emits :codec=all, so pass :codec=avcodec,all explicitly).
            if (hardwareAccelerated) {
                media.setHWDecoderEnabled(true, false)
            } else {
                media.setHWDecoderEnabled(false, false)
                media.addOption(":codec=avcodec,all")
                media.addOption(":no-mediacodec-dr")
            }

            val sizeInt = subtitleSizeSp.toInt().coerceIn(10, 60)
            val colorInt = parseRgbColor(subtitleTextColorHex, 0xFFFFFF)
            val opacityInt = (subtitleOpacity * 255).toInt().coerceIn(0, 255)

            val bufferProfile = AdaptiveBufferPolicy.resolveProfileForContext(context)
            media.addOption(":file-caching=${bufferProfile.vlcFileCachingMs}")
            media.addOption(":network-caching=${bufferProfile.vlcNetworkCachingMs}")
            media.addOption(":http-reconnect=true")
            if (isRemote) {
                val customHeaders = StreamHeaderRegistry.getHeadersForUrl(uriString)
                StreamHeaderRegistry.findHeaderIgnoreCase(customHeaders, "Referer")?.let { ref ->
                    media.addOption(":http-referrer=$ref")
                }
                StreamHeaderRegistry.findHeaderIgnoreCase(customHeaders, "User-Agent")?.let { ua ->
                    media.addOption(":http-user-agent=$ua")
                }
            }
            media.addOption(":video-fast-seek")
            media.addOption(":no-sub-autodetect-file")
            if (initialSubtitleTrackId == -1) {
                media.addOption(":sub-track=-1")
            }
            media.addOption(":subsdec-encoding=${if (subtitleEncoding.isBlank()) "UTF-8" else subtitleEncoding}")
            media.addOption(":freetype-fontsize=$sizeInt")
            media.addOption(":freetype-rel-fontsize=$sizeInt")
            media.addOption(":freetype-color=$colorInt")
            media.addOption(":freetype-opacity=$opacityInt")

            if (subtitleBgColorHex.isNotBlank() && subtitleBgColorHex != "#00000000" && subtitleBgOpacity > 0.01f) {
                val bgColorInt = parseRgbColor(subtitleBgColorHex, 0x000000)
                val bgOpacityInt = (subtitleBgOpacity * 255).toInt().coerceIn(0, 255)
                media.addOption(":freetype-background-color=$bgColorInt")
                media.addOption(":freetype-background-opacity=$bgOpacityInt")
            } else {
                media.addOption(":freetype-background-opacity=0")
            }

            if (subtitleOutlineColorHex.isNotBlank() && subtitleOutlineColorHex != "#00000000") {
                val outlineColorInt = parseRgbColor(subtitleOutlineColorHex, 0x000000)
                media.addOption(":freetype-outline-color=$outlineColorInt")
                media.addOption(":freetype-outline-thickness=2")
            } else {
                media.addOption(":freetype-outline-thickness=0")
            }

            if (subtitleShadowColorHex.isNotBlank() && subtitleShadowColorHex != "#00000000") {
                val shadowColorInt = parseRgbColor(subtitleShadowColorHex, 0x000000)
                media.addOption(":freetype-shadow-color=$shadowColorInt")
                media.addOption(":freetype-shadow-angle=45")
                media.addOption(":freetype-shadow-distance=2")
            }

            if (subtitleFontStyle == "Bold" || subtitleFontStyle == "Bold Italic") {
                media.addOption(":freetype-bold")
            }

            val marginPx = (subtitleVerticalOffset * 200).toInt().coerceIn(0, 400)
            media.addOption(":sub-margin=$marginPx")

            if (initialSeekMs > 0L) {
                val startSec = initialSeekMs / 1000.0
                media.addOption(":start-time=$startSec")
                usedNativeStartTimeOption = true
            } else {
                usedNativeStartTimeOption = false
            }

            activeVoutCount = 0
            player.media = media
            // Use non-blocking async parse so slow storage/streams never stall playback startup on a black screen
            try {
                media.parseAsync(
                    if (isRemote) org.videolan.libvlc.interfaces.IMedia.Parse.ParseNetwork
                    else org.videolan.libvlc.interfaces.IMedia.Parse.ParseLocal
                )
            } catch (_: Exception) {}
            media.release()

            // Wait briefly for Compose AndroidView to attach VLCVideoLayout AND create a valid TextureView/Surface
            // before starting playback so LibVLC initializes its video output on frame 0 (prevents black-screen race).
            var waitElapsed = 0L
            while (waitElapsed < 750L) {
                val readyOnMain = withContext(Dispatchers.Main) {
                    isVideoSurfaceAttachedAndValid()
                }
                if (readyOnMain) break
                kotlinx.coroutines.delay(25L)
                waitElapsed += 25L
            }

            // Ensure views attached on Main thread before player.play()
            val layout = attachedLayout
            val surface = attachedSurfaceView
            if (layout != null || surface != null) {
                withContext(Dispatchers.Main) {
                    try {
                        if (layout != null) {
                            if (!player.vlcVout.areViewsAttached()) {
                                player.attachViews(layout, null, true, lastAttachedUseTextureView)
                            }
                            player.setVideoTrackEnabled(true)
                            player.updateVideoSurfaces()
                        } else if (surface != null) {
                            val vlcVout = player.vlcVout
                            if (!vlcVout.areViewsAttached() && surface.holder.surface.isValid) {
                                vlcVout.setVideoView(surface)
                                vlcVout.attachViews()
                                if (surface.width > 0 && surface.height > 0) {
                                    vlcVout.setWindowSize(surface.width, surface.height)
                                }
                            }
                            player.setVideoTrackEnabled(true)
                            player.updateVideoSurfaces()
                        }
                    } catch (e: Exception) {
                        Log.w(TAG, "Failed attaching views on Main thread", e)
                    }
                }
            }

            requestAudioFocus()
            registerNoisyReceiver()
            isSwitchingMedia = false
            lastPlayStartElapsedMs = android.os.SystemClock.elapsedRealtime()
            try {
                val safeVol = (PlaybackReliabilityPolicy.sanitizeRestoredVolume(targetVolume) * 100)
                    .toInt()
                    .coerceIn(5, 200)
                if (targetVolume > 0.01f) {
                    player.volume = safeVol
                }
            } catch (_: Exception) {}
            player.play()
            if (initialSubtitleTrackId == -1) {
                try { player.spuTrack = -1 } catch (_: Exception) {}
            }
            isPlaying = true
            runOnMain {
                onIsPlayingChanged?.invoke(true)
                onPlaybackStateChanged?.invoke(true, false)
            }
        } catch (e: Exception) {
            isSwitchingMedia = false
            Log.e(TAG, "Error playing URI in LibVLC: $uriString", e)
            val errMsg = "VLC Error: ${e.localizedMessage ?: "Failed to open media"}"
            runOnMain {
                onError?.invoke(errMsg)
                onErrorOccurred?.invoke(errMsg)
            }
        }
    }

    fun isEndedState(): Boolean = isEnded

    fun play() {
        try {
            requestAudioFocus()
            registerNoisyReceiver()
            if (isEnded) {
                seekTo(0L, fast = true)
                isEnded = false
            }
            val shouldKickAfterWake = needsWakeFrameFlush
            needsWakeFrameFlush = false
            mediaPlayer?.play()
            isPlaying = true
            onIsPlayingChanged?.invoke(true)
            onPlaybackStateChanged?.invoke(true, false)
            if (shouldKickAfterWake) {
                refreshVideoSurfaceInternal(kickSeekOnResume = true, targetSeekMs = currentPositionMs)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error triggering play()", e)
        }
    }

    fun pause() {
        try {
            mediaPlayer?.pause()
            isPlaying = false
            // Retain audio focus and noisy receiver during pause so headset buttons and bluetooth media keys can resume
            onIsPlayingChanged?.invoke(false)
            onPlaybackStateChanged?.invoke(false, false)
        } catch (e: Exception) {
            Log.e(TAG, "Error triggering pause()", e)
        }
    }

    fun stop() {
        try {
            markSwitchingMedia()
            mediaPlayer?.stop()
            isPlaying = false
            isBuffering = false
            abandonAudioFocus()
            unregisterNoisyReceiver()
            onIsPlayingChanged?.invoke(false)
            onPlaybackStateChanged?.invoke(false, false)
        } catch (e: Exception) {
            Log.e(TAG, "Error triggering stop()", e)
        }
    }

    fun seekTo(positionMs: Long, fast: Boolean = true) {
        try {
            val dur = durationMs.takeIf { it > 0L } ?: (mediaPlayer?.length?.takeIf { it > 0L } ?: 0L)
            val clamped = if (dur > 0L) positionMs.coerceIn(0L, (dur - 250L).coerceAtLeast(0L)) else positionMs.coerceAtLeast(0L)
            lastSeekTargetMs = clamped
            lastSeekTimestampMs = android.os.SystemClock.elapsedRealtime()
            currentPositionMs = clamped
            isEnded = false
            val player = mediaPlayer ?: return
            val appliedTime = try {
                player.setTime(clamped, fast)
            } catch (_: Exception) {
                -1L
            }
            // Fallback to fractional position seek whenever setTime fails, while paused, or on content-FD/MKV streams
            if (dur > 0L && (appliedTime < 0L || !player.isPlaying)) {
                val frac = (clamped.toFloat() / dur.toFloat()).coerceIn(0f, 0.998f)
                try {
                    player.setPosition(frac, fast)
                } catch (_: Exception) {
                    try {
                        player.position = frac
                    } catch (_: Exception) {}
                }
            }
            onPositionChanged?.invoke(clamped)
            onPositionUpdated?.invoke(clamped, dur)
        } catch (e: Exception) {
            Log.e(TAG, "Error seeking in LibVLC", e)
        }
    }

    fun setSpeed(speed: Float) {
        playbackSpeed = speed
    }

    fun setVolumeLevel(volume0to100: Int) {
        try {
            mediaPlayer?.volume = volume0to100.coerceIn(0, 200)
        } catch (e: Exception) {
            Log.e(TAG, "Error setting volume in LibVLC", e)
        }
    }

    fun setAspectRatio(aspect: String?) {
        if (currentAspectRatio == aspect) return
        currentAspectRatio = aspect
        try {
            mediaPlayer?.aspectRatio = aspect
        } catch (e: Exception) {
            Log.e(TAG, "Error setting aspect ratio in LibVLC", e)
        }
    }

    fun setScale(scale: Float) {
        if (currentScale == scale) return
        currentScale = scale
        try {
            mediaPlayer?.scale = scale
        } catch (e: Exception) {
            Log.e(TAG, "Error setting scale in LibVLC", e)
        }
    }

    fun getAudioTracks(): List<VlcTrackInfo> {
        val tracks = mediaPlayer?.audioTracks ?: return emptyList()
        val currentTrack = mediaPlayer?.audioTrack ?: -1
        return tracks.map { track ->
            VlcTrackInfo(
                id = track.id,
                name = track.name ?: "Track ${track.id}",
                selected = (track.id == currentTrack)
            )
        }
    }

    fun getSelectedAudioTrack(): Int {
        return try {
            mediaPlayer?.audioTrack ?: -1
        } catch (e: Exception) {
            -1
        }
    }

    fun selectAudioTrack(trackId: Int): Boolean {
        targetAudioTrackId = trackId
        return try {
            mediaPlayer?.setAudioTrack(trackId) ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun setAudioTrack(trackId: Int): Boolean {
        return selectAudioTrack(trackId)
    }

    fun setAudioOutput(aout: String): Boolean {
        return try {
            val mappedAout = PlaybackReliabilityPolicy.mapVlcAudioOutputModule(aout)
            // When Automatic (null), let LibVLC use its native auto-probed Android output
            if (mappedAout == null) {
                return true
            }
            mediaPlayer?.setAudioOutput(mappedAout) ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun getSubtitleTracks(): List<VlcTrackInfo> {
        val tracks = mediaPlayer?.spuTracks ?: return emptyList()
        val currentTrack = mediaPlayer?.spuTrack ?: -1
        return tracks.map { track ->
            VlcTrackInfo(
                id = track.id,
                name = track.name ?: "Subtitle ${track.id}",
                selected = (track.id == currentTrack)
            )
        }
    }

    fun getSelectedSubtitleTrack(): Int {
        return try {
            mediaPlayer?.spuTrack ?: -1
        } catch (e: Exception) {
            -1
        }
    }

    fun selectSubtitleTrack(trackId: Int): Boolean {
        targetSubtitleTrackId = trackId
        return try {
            mediaPlayer?.setSpuTrack(trackId) ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun setSubtitleDelay(delayMs: Long): Boolean {
        return try {
            mediaPlayer?.setSpuDelay(delayMs * 1000L) ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun getSubtitleDelay(): Long {
        return try {
            (mediaPlayer?.spuDelay ?: 0L) / 1000L
        } catch (e: Exception) {
            0L
        }
    }

    fun setSubtitleTrack(trackId: Int): Boolean {
        return selectSubtitleTrack(trackId)
    }

    fun getVideoTracks(): List<VlcTrackInfo> {
        val tracks = mediaPlayer?.videoTracks ?: return emptyList()
        val currentTrack = mediaPlayer?.videoTrack ?: -1
        return tracks.filter { it.id != -1 }.map { track ->
            val trackName = if (track.name.isNullOrBlank() || track.name.equals("Track ${track.id}", ignoreCase = true)) {
                "Video Track ${track.id}"
            } else {
                track.name
            }
            VlcTrackInfo(
                id = track.id,
                name = trackName,
                selected = (track.id == currentTrack)
            )
        }
    }

    fun getSelectedVideoTrack(): Int {
        return try {
            mediaPlayer?.videoTrack ?: -1
        } catch (e: Exception) {
            -1
        }
    }

    fun selectVideoTrack(trackId: Int): Boolean {
        return try {
            mediaPlayer?.setVideoTrack(trackId) ?: false
        } catch (e: Exception) {
            false
        }
    }

    fun setVideoTrack(trackId: Int): Boolean {
        return selectVideoTrack(trackId)
    }

    fun loadSubtitle(subtitleUri: String): Boolean {
        return addSubtitleTrack(subtitleUri, select = true)
    }

    fun addSubtitleTrack(subtitleUri: String, select: Boolean = true): Boolean {
        val player = mediaPlayer ?: return false
        return try {
            val uri = Uri.parse(subtitleUri)
            val res: Boolean
            if (uri.scheme == "file") {
                res = player.addSlave(IMedia.Slave.Type.Subtitle, uri.path ?: subtitleUri, select)
            } else if (uri.scheme == "content") {
                // If content URI, copy to cached temp file so native LibVLC can demux and render it
                var tempSubFile: File? = null
                try {
                    val input = context.contentResolver.openInputStream(uri)
                    if (input != null) {
                        val cacheDir = File(context.cacheDir, "subtitles").apply { mkdirs() }
                        // Prune oldest temp files to prevent unbounded cache growth
                        cacheDir.listFiles()?.let { existing ->
                            if (existing.size > 15) {
                                existing.sortedBy { it.lastModified() }
                                    .take(existing.size - 15)
                                    .forEach { runCatching { it.delete() } }
                            }
                        }
                        val fileExt = uri.path?.substringAfterLast('.', "srt") ?: "srt"
                        val safeExt = if (fileExt.length in 2..5) fileExt else "srt"
                        val temp = File(cacheDir, "vlc_sub_${System.currentTimeMillis()}.$safeExt")
                        temp.outputStream().use { out -> input.copyTo(out) }
                        tempSubFile = temp
                    }
                } catch (ex: Exception) {
                    Log.w(TAG, "Failed caching content URI subtitle for LibVLC", ex)
                }

                if (tempSubFile != null && tempSubFile.exists()) {
                    res = player.addSlave(IMedia.Slave.Type.Subtitle, tempSubFile.absolutePath, select)
                } else {
                    res = player.addSlave(IMedia.Slave.Type.Subtitle, uri, select)
                }
            } else {
                res = player.addSlave(IMedia.Slave.Type.Subtitle, uri, select)
            }
            if (select) {
                targetSubtitleTrackId = -2
            }
            res
        } catch (e: Exception) {
            Log.e(TAG, "Error adding subtitle track in LibVLC", e)
            false
        }
    }

    fun addExternalSubtitle(subtitleUri: String): Boolean {
        return addSubtitleTrack(subtitleUri, select = true)
    }

    fun disableInternalSpu() {
        try {
            targetSubtitleTrackId = -1
            mediaPlayer?.spuTrack = -1
        } catch (_: Exception) {}
    }

    /**
     * Applies 5-band milliBel equalizer values interpolated onto LibVLC's 10-band ISO DSP equalizer.
     */
    fun applyEqualizer(enabled: Boolean, bandsMilliBel: List<Int>) {
        val player = mediaPlayer ?: return
        try {
            if (!enabled || bandsMilliBel.isEmpty()) {
                player.setEqualizer(null)
                return
            }
            val vlcEq = MediaPlayer.Equalizer.create()
            val vlcBandCount = MediaPlayer.Equalizer.getBandCount()
            // Map 5 UI bands (60Hz, 230Hz, 910Hz, 3.6kHz, 14kHz) cleanly across LibVLC 10 bands
            val b0 = (bandsMilliBel.getOrElse(0) { 0 } / 100f).coerceIn(-20f, 20f)
            val b1 = (bandsMilliBel.getOrElse(1) { 0 } / 100f).coerceIn(-20f, 20f)
            val b2 = (bandsMilliBel.getOrElse(2) { 0 } / 100f).coerceIn(-20f, 20f)
            val b3 = (bandsMilliBel.getOrElse(3) { 0 } / 100f).coerceIn(-20f, 20f)
            val b4 = (bandsMilliBel.getOrElse(4) { 0 } / 100f).coerceIn(-20f, 20f)
            val mapped10 = floatArrayOf(
                b0, (b0 + b1) * 0.5f,
                b1, (b1 + b2) * 0.5f,
                b2, (b2 + b3) * 0.5f,
                b3, (b3 + b4) * 0.5f,
                b4, b4
            )
            vlcEq.preAmp = 0f
            for (i in 0 until minOf(vlcBandCount, mapped10.size)) {
                vlcEq.setAmp(i, mapped10[i])
            }
            player.setEqualizer(vlcEq)
        } catch (e: Throwable) {
            Log.w(TAG, "LibVLC Equalizer application skipped: ${e.message}")
        }
    }

    fun setSubtitleSizeSp(sizeSp: Float) {
        currentSubtitleSizeSp = sizeSp
    }

    fun setSubtitleTextColor(colorHex: String) {
        currentSubtitleTextColor = colorHex
    }

    fun setSubtitleEncoding(encoding: String) {
        currentSubtitleEncoding = encoding
    }

    fun applySubtitlePreferences(
        subtitleSizeSp: Float,
        subtitleTextColorHex: String,
        subtitleBgColorHex: String = currentSubtitleBgColor,
        subtitleOutlineColorHex: String = currentSubtitleOutlineColor,
        subtitleShadowColorHex: String = currentSubtitleShadowColor,
        subtitleEncoding: String = currentSubtitleEncoding,
        subtitleVerticalOffset: Float = currentSubtitleVerticalOffset,
        subtitleOpacity: Float = currentSubtitleOpacity,
        subtitleBgOpacity: Float = currentSubtitleBgOpacity,
        subtitleFontStyle: String = currentSubtitleFontStyle
    ) {
        currentSubtitleSizeSp = subtitleSizeSp
        currentSubtitleTextColor = subtitleTextColorHex
        currentSubtitleBgColor = subtitleBgColorHex
        currentSubtitleOutlineColor = subtitleOutlineColorHex
        currentSubtitleShadowColor = subtitleShadowColorHex
        currentSubtitleEncoding = subtitleEncoding
        currentSubtitleVerticalOffset = subtitleVerticalOffset
        currentSubtitleOpacity = subtitleOpacity
        currentSubtitleBgOpacity = subtitleBgOpacity
        currentSubtitleFontStyle = subtitleFontStyle
    }

    fun updateSubtitleOptions(
        subtitleSizeSp: Float,
        subtitleTextColorHex: String,
        subtitleBgColorHex: String,
        subtitleOutlineColorHex: String,
        subtitleShadowColorHex: String,
        subtitleEncoding: String,
        subtitleVerticalOffset: Float
    ) {
        applySubtitlePreferences(
            subtitleSizeSp = subtitleSizeSp,
            subtitleTextColorHex = subtitleTextColorHex,
            subtitleBgColorHex = subtitleBgColorHex,
            subtitleOutlineColorHex = subtitleOutlineColorHex,
            subtitleShadowColorHex = subtitleShadowColorHex,
            subtitleEncoding = subtitleEncoding,
            subtitleVerticalOffset = subtitleVerticalOffset
        )
    }

    /**
     * Data holder representing a native media chapter parsed by LibVLC from MKV/MP4 files.
     */
    data class VlcChapter(
        val name: String,
        val timeOffsetMs: Long,
        val durationMs: Long
    )

    /**
     * Retrieves the native chapters from the current media if supported/embedded in the file (e.g. MKV/MP4).
     */
    fun getMediaChapters(): List<VlcChapter> {
        val player = mediaPlayer ?: return emptyList()
        return try {
            val titleIndex = player.title.coerceAtLeast(0)
            val chapters = player.getChapters(titleIndex)
            if (chapters != null && chapters.isNotEmpty()) {
                chapters.mapIndexed { idx, ch ->
                    val chapterName = if (ch.name.isNullOrBlank()) "Chapter ${idx + 1}" else ch.name
                    VlcChapter(
                        name = chapterName,
                        timeOffsetMs = ch.timeOffset,
                        durationMs = ch.duration
                    )
                }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to get native chapters from LibVLC", e)
            emptyList()
        }
    }

    var onChaptersDiscovered: ((List<VlcChapter>) -> Unit)? = null


    fun release() {
        try {
            playerScope.cancel()
            mainHandler.removeCallbacksAndMessages(null)
            abandonAudioFocus()
            unregisterNoisyReceiver()
            detachLayout()
            detachSurface()
            try {
                currentPfd?.close()
            } catch (e: Exception) {}
            currentPfd = null
            try {
                currentAfd?.close()
            } catch (e: Exception) {}
            currentAfd = null
            mediaPlayer?.setEventListener(null)
            mediaPlayer?.stop()
            mediaPlayer?.release()
            mediaPlayer = null
            libVLC?.release()
            libVLC = null
            isInitialized.set(false)
            activeVoutCount = 0
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing LibVLC resources", e)
        }
    }
}
