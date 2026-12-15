package com.emptysol.aeroplayer.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.AudioManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.support.v4.media.session.MediaSessionCompat
import android.support.v4.media.session.PlaybackStateCompat
import android.view.KeyEvent
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.media.session.MediaButtonReceiver
import com.emptysol.aeroplayer.MainActivity
import com.emptysol.aeroplayer.R
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.player.SleepPlaybackPolicy
import com.emptysol.aeroplayer.receiver.PlayerActionReceiver
import com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge
import kotlinx.coroutines.*

class MediaPlaybackService : Service() {

    private var mediaSession: MediaSessionCompat? = null
    private val serviceScope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var sleepAndHeadsetReceiverRegistered = false

    private val sleepAndHeadsetReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val ctx = context ?: this@MediaPlaybackService
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> {
                    PlayerControlBridge.updateSleepState(true, ctx)
                    val item = currentMediaItem
                    val vm = PlayerControlBridge.viewModelRef?.get()
                    val effectiveIsVideo = item?.isVideo ?: PlayerControlBridge.activeMediaIsVideo
                    val isCasting = try {
                        com.emptysol.aeroplayer.cast.CastManager.getInstance(ctx).sessionState.value.let {
                            it.isConnected || it.isStreaming
                        }
                    } catch (_: Throwable) {
                        false
                    }
                    val keepCasting = vm?.preferencesState?.value?.keepCastingOnScreenSleep ?: false
                    if (SleepPlaybackPolicy.shouldPauseOnScreenSleep(
                            isVideo = effectiveIsVideo,
                            isCastingActive = isCasting,
                            keepCastingOnScreenSleep = keepCasting
                        ) && PlayerControlBridge.isCurrentlyPlaying()
                    ) {
                        PlayerControlBridge.pause(ctx)
                    }
                    refreshMediaSessionActions(ctx)
                }
                Intent.ACTION_SCREEN_ON,
                Intent.ACTION_USER_PRESENT -> {
                    PlayerControlBridge.updateSleepState(false, ctx)
                    refreshMediaSessionActions(ctx)
                }
                Intent.ACTION_HEADSET_PLUG -> {
                    val state = intent.getIntExtra("state", -1)
                    if (state == 0) {
                        PlayerControlBridge.pause(ctx)
                    } else if (state == 1) {
                        PlayerControlBridge.onHeadsetPluggedIn(ctx)
                    }
                }
                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> {
                    PlayerControlBridge.pause(ctx)
                }
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        PlayerControlBridge.attachAppContext(applicationContext)
        ensureNotificationChannel(this)
        initMediaSession()
        registerSleepAndHeadsetReceiver()
    }

    private fun registerSleepAndHeadsetReceiver() {
        if (sleepAndHeadsetReceiverRegistered) return
        try {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_HEADSET_PLUG)
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
            }
            ContextCompat.registerReceiver(
                this,
                sleepAndHeadsetReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
            sleepAndHeadsetReceiverRegistered = true
        } catch (_: Throwable) {
        }
    }

    private fun initMediaSession() {
        val mbrIntent = Intent(Intent.ACTION_MEDIA_BUTTON, null, this, MediaButtonReceiver::class.java)
        val mbrPendingIntent = PendingIntent.getBroadcast(
            this,
            0,
            mbrIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        mediaSession = MediaSessionCompat(
            this,
            "AeroPlayerSession",
            ComponentName(this, MediaButtonReceiver::class.java),
            mbrPendingIntent
        ).apply {
            setFlags(
                MediaSessionCompat.FLAG_HANDLES_MEDIA_BUTTONS or
                        MediaSessionCompat.FLAG_HANDLES_TRANSPORT_CONTROLS
            )
            setMediaButtonReceiver(mbrPendingIntent)
            setCallback(object : MediaSessionCompat.Callback() {
                override fun onPlay() {
                    PlayerControlBridge.play(this@MediaPlaybackService)
                }

                override fun onPause() {
                    PlayerControlBridge.pause(this@MediaPlaybackService)
                }

                override fun onSkipToNext() {
                    PlayerControlBridge.next(this@MediaPlaybackService)
                }

                override fun onSkipToPrevious() {
                    PlayerControlBridge.prev(this@MediaPlaybackService)
                }

                override fun onSeekTo(pos: Long) {
                    PlayerControlBridge.seekTo(pos, this@MediaPlaybackService)
                }

                override fun onFastForward() {
                    PlayerControlBridge.seekBy(10000L, this@MediaPlaybackService)
                }

                override fun onRewind() {
                    PlayerControlBridge.seekBy(-10000L, this@MediaPlaybackService)
                }

                override fun onStop() {
                    PlayerControlBridge.pause(this@MediaPlaybackService)
                    stopSelf()
                }

                override fun onMediaButtonEvent(mediaButtonIntent: Intent): Boolean {
                    val keyEvent = if (Build.VERSION.SDK_INT >= 33) {
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        mediaButtonIntent.getParcelableExtra(Intent.EXTRA_KEY_EVENT) as? KeyEvent
                    }

                    if (keyEvent != null) {
                        if (keyEvent.action == KeyEvent.ACTION_DOWN) {
                            when (keyEvent.keyCode) {
                                KeyEvent.KEYCODE_HEADSETHOOK -> {
                                    PlayerControlBridge.onHeadsetHookClick(this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                                    PlayerControlBridge.playPause(this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                                    PlayerControlBridge.play(this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                                    PlayerControlBridge.pause(this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_NEXT,
                                KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> {
                                    PlayerControlBridge.next(this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                                KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> {
                                    PlayerControlBridge.prev(this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_STOP -> {
                                    PlayerControlBridge.pause(this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                                    PlayerControlBridge.seekBy(10000L, this@MediaPlaybackService)
                                    return true
                                }
                                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                                    PlayerControlBridge.seekBy(-10000L, this@MediaPlaybackService)
                                    return true
                                }
                            }
                        } else if (keyEvent.action == KeyEvent.ACTION_UP) {
                            // Consume ACTION_UP for media keys to prevent super from triggering reverse actions
                            when (keyEvent.keyCode) {
                                KeyEvent.KEYCODE_HEADSETHOOK,
                                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                                KeyEvent.KEYCODE_MEDIA_PLAY,
                                KeyEvent.KEYCODE_MEDIA_PAUSE,
                                KeyEvent.KEYCODE_MEDIA_NEXT,
                                KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
                                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                                KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD,
                                KeyEvent.KEYCODE_MEDIA_STOP,
                                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                                KeyEvent.KEYCODE_MEDIA_REWIND -> {
                                    return true
                                }
                            }
                        }
                    }
                    return super.onMediaButtonEvent(mediaButtonIntent)
                }
            })
            isActive = true
        }
        activeSession = mediaSession
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        isServiceRunning = true
        PlayerControlBridge.attachAppContext(applicationContext)
        // Delegate media button intents from Bluetooth/earbuds to MediaSessionCompat
        MediaButtonReceiver.handleIntent(mediaSession, intent)

        val action = intent?.action
        if (action == ACTION_STOP_SERVICE) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        val item = currentMediaItem
        val isPlaying = if (action == Intent.ACTION_MEDIA_BUTTON) {
            PlayerControlBridge.isCurrentlyPlaying().also { isPlaybackActive = it }
        } else {
            isPlaybackActive
        }

        if (item != null) {
            updateMediaSessionState(isPlaying)
            val notification = buildLiveNotification(this, item, isPlaying, showSeekButtons, mediaSession)
            activeNotification = notification

            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        notification,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, notification)
                }
            } catch (e: Exception) {
                android.util.Log.w("MediaPlaybackService", "Foreground service start skipped: ${e.message}")
            }
        } else {
            val fallback = activeNotification ?: createFallbackNotification(this)
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    startForeground(
                        NOTIFICATION_ID,
                        fallback,
                        android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                    )
                } else {
                    startForeground(NOTIFICATION_ID, fallback)
                }
            } catch (e: Exception) {
                android.util.Log.w("MediaPlaybackService", "Fallback foreground service start skipped: ${e.message}")
            }
        }

        return START_STICKY
    }

    private fun updateMediaSessionState(isPlaying: Boolean) {
        val state = if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
        val item = currentMediaItem
        val actions = SleepPlaybackPolicy.computeAllowedMediaSessionActions(
            isScreenAsleep = PlayerControlBridge.isEffectiveScreenAsleep(this),
            hasActiveMedia = item != null || PlayerControlBridge.hasActiveMedia,
            isVideo = item?.isVideo ?: PlayerControlBridge.activeMediaIsVideo
        )

        val pos = PlayerControlBridge.getCurrentPositionMs()
        mediaSession?.setPlaybackState(
            PlaybackStateCompat.Builder()
                .setActions(actions)
                .setState(state, pos, 1.0f)
                .build()
        )

        currentMediaItem?.let { current ->
            val metaBuilder = android.support.v4.media.MediaMetadataCompat.Builder()
                .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_TITLE, current.title)
                .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ARTIST, current.artist ?: "Aero Player")
                .putString(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM, current.album ?: "")
                .putLong(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_DURATION, current.duration)

            cachedArtwork?.let { art ->
                metaBuilder.putBitmap(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ALBUM_ART, art)
                metaBuilder.putBitmap(android.support.v4.media.MediaMetadataCompat.METADATA_KEY_ART, art)
            }
            mediaSession?.setMetadata(metaBuilder.build())
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        if (sleepAndHeadsetReceiverRegistered) {
            try {
                unregisterReceiver(sleepAndHeadsetReceiver)
            } catch (_: Throwable) {
            }
            sleepAndHeadsetReceiverRegistered = false
        }
        serviceScope.cancel()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        activeSession = null
        activeNotification = null
        isServiceRunning = false
    }

    companion object {
        const val NOTIFICATION_ID = 201
        const val CHANNEL_ID = "aero_player_playback_channel"
        const val ACTION_STOP_SERVICE = "com.emptysol.aeroplayer.service.STOP_MEDIA_SERVICE"

        var activeNotification: Notification? = null
        var activeSession: MediaSessionCompat? = null
        var currentMediaItem: MediaEntity? = null
        var isPlaybackActive: Boolean = false
        var isServiceRunning: Boolean = false
        var showSeekButtons: Boolean = true
        var cachedArtwork: Bitmap? = null
        private var lastArtworkUri: String? = null

        fun ensureNotificationChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    "Live Media Controls",
                    NotificationManager.IMPORTANCE_LOW
                ).apply {
                    description = "Native live playback controls and progress for Aero Player"
                    setShowBadge(false)
                    lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                }
                notificationManager.createNotificationChannel(channel)
            }
        }

        fun refreshMediaSessionActions(context: Context?) {
            val session = activeSession ?: return
            val item = currentMediaItem
            val state = if (isPlaybackActive) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
            val actions = SleepPlaybackPolicy.computeAllowedMediaSessionActions(
                isScreenAsleep = PlayerControlBridge.isEffectiveScreenAsleep(context),
                hasActiveMedia = item != null || PlayerControlBridge.hasActiveMedia,
                isVideo = item?.isVideo ?: PlayerControlBridge.activeMediaIsVideo
            )
            val pos = PlayerControlBridge.getCurrentPositionMs()
            session.setPlaybackState(
                PlaybackStateCompat.Builder()
                    .setActions(actions)
                    .setState(state, pos, 1.0f)
                    .build()
            )
        }

        fun syncPlaybackState(context: Context?, isPlaying: Boolean) {
            val ctx = context ?: return
            val item = currentMediaItem ?: return
            if (isPlaybackActive == isPlaying && activeSession != null) {
                refreshMediaSessionActions(ctx)
                return
            }
            updateNotification(
                context = ctx,
                item = item,
                isPlaying = isPlaying,
                seekButtonsEnabled = showSeekButtons
            )
        }

        fun updateNotification(
            context: Context,
            item: MediaEntity?,
            isPlaying: Boolean,
            seekButtonsEnabled: Boolean = true
        ) {
            PlayerControlBridge.attachAppContext(context)
            currentMediaItem = item
            isPlaybackActive = isPlaying
            showSeekButtons = seekButtonsEnabled

            // Synchronize active MediaSession playback state with current playing/paused status
            activeSession?.let { session ->
                val state = if (isPlaying) PlaybackStateCompat.STATE_PLAYING else PlaybackStateCompat.STATE_PAUSED
                val actions = SleepPlaybackPolicy.computeAllowedMediaSessionActions(
                    isScreenAsleep = PlayerControlBridge.isEffectiveScreenAsleep(context),
                    hasActiveMedia = item != null || PlayerControlBridge.hasActiveMedia,
                    isVideo = item?.isVideo ?: PlayerControlBridge.activeMediaIsVideo
                )

                val pos = PlayerControlBridge.getCurrentPositionMs()
                session.setPlaybackState(
                    PlaybackStateCompat.Builder()
                        .setActions(actions)
                        .setState(state, pos, 1.0f)
                        .build()
                )
                session.isActive = true
            }

            if (item == null) {
                stopPlaybackService(context)
                return
            }

            ensureNotificationChannel(context)

            // Extract thumbnail asynchronously if changed
            if (lastArtworkUri != item.uriString) {
                lastArtworkUri = item.uriString
                cachedArtwork = extractArtworkBitmap(context, item)
            }

            if (!isServiceRunning) {
                val intent = Intent(context, MediaPlaybackService::class.java)
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        context.startForegroundService(intent)
                    } else {
                        context.startService(intent)
                    }
                } catch (e: Exception) {
                    // If direct start fails, post directly via notification manager
                    val notification = buildLiveNotification(context, item, isPlaying, seekButtonsEnabled, activeSession)
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIFICATION_ID, notification)
                }
            } else {
                try {
                    val notification = buildLiveNotification(context, item, isPlaying, seekButtonsEnabled, activeSession)
                    val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    nm.notify(NOTIFICATION_ID, notification)
                } catch (e: Exception) {
                    // Ignore transient notification update errors
                }
            }
        }

        fun stopPlaybackService(context: Context) {
            isServiceRunning = false
            try {
                context.stopService(Intent(context, MediaPlaybackService::class.java))
            } catch (_: Exception) {
            }
            try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(NOTIFICATION_ID)
            } catch (_: Exception) {
            }
            activeNotification = null
            currentMediaItem = null
            isPlaybackActive = false
        }

        fun buildLiveNotification(
            context: Context,
            item: MediaEntity,
            isPlaying: Boolean,
            seekButtons: Boolean,
            mediaSession: MediaSessionCompat?
        ): Notification {
            ensureNotificationChannel(context)

            // Tap notification -> open MainActivity with PlayerScreen
            val contentIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("NAVIGATE_TO_PLAYER", true)
                putExtra("MEDIA_URI", item.uriString)
            }
            val pendingContentIntent = PendingIntent.getActivity(
                context,
                0,
                contentIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            // Action Pending Intents
            fun createActionPendingIntent(action: String, requestCode: Int): PendingIntent {
                val intent = Intent(context, PlayerActionReceiver::class.java).apply {
                    this.action = action
                }
                return PendingIntent.getBroadcast(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
            }

            val prevIntent = createActionPendingIntent(PlayerActionReceiver.ACTION_PREV, 101)
            val rewindIntent = createActionPendingIntent(PlayerActionReceiver.ACTION_SEEK_BACKWARD, 102)
            val playPauseIntent = createActionPendingIntent(PlayerActionReceiver.ACTION_PLAY_PAUSE, 103)
            val forwardIntent = createActionPendingIntent(PlayerActionReceiver.ACTION_SEEK_FORWARD, 104)
            val nextIntent = createActionPendingIntent(PlayerActionReceiver.ACTION_NEXT, 105)
            val stopIntent = createActionPendingIntent(PlayerActionReceiver.ACTION_STOP, 106)

            val playPauseIcon = if (isPlaying) {
                android.R.drawable.ic_media_pause
            } else {
                android.R.drawable.ic_media_play
            }
            val playPauseTitle = if (isPlaying) "Pause" else "Play"

            val subtitleText = buildString {
                if (!item.artist.isNullOrBlank() && item.artist != "<unknown>") {
                    append(item.artist)
                }
                if (!item.album.isNullOrBlank() && item.album != "<unknown>") {
                    if (isNotEmpty()) append(" · ")
                    append(item.album)
                }
                if (isEmpty()) {
                    append(if (item.isVideo) "Video Playback" else "Audio Track")
                }
            }

            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(if (item.isVideo) android.R.drawable.ic_media_play else android.R.drawable.ic_media_play)
                .setContentTitle(item.title)
                .setContentText(subtitleText)
                .setSubText(if (item.isVideo) "Aero Video" else "Aero Audio")
                .setContentIntent(pendingContentIntent)
                .setDeleteIntent(stopIntent)
                .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setOngoing(isPlaying)
                .setShowWhen(false)
                .setOnlyAlertOnce(true)

            if (cachedArtwork != null) {
                builder.setLargeIcon(cachedArtwork)
            }

            // Always add Prev
            builder.addAction(android.R.drawable.ic_media_previous, "Previous", prevIntent)

            // Conditionally add -10s rewind
            if (seekButtons) {
                builder.addAction(android.R.drawable.ic_media_rew, "-10s", rewindIntent)
            }

            // Always add Play/Pause
            builder.addAction(playPauseIcon, playPauseTitle, playPauseIntent)

            // Conditionally add +10s forward
            if (seekButtons) {
                builder.addAction(android.R.drawable.ic_media_ff, "+10s", forwardIntent)
            }

            // Always add Next
            builder.addAction(android.R.drawable.ic_media_next, "Next", nextIntent)

            // MediaStyle styling
            val mediaStyle = androidx.media.app.NotificationCompat.MediaStyle()
                .setShowActionsInCompactView(if (seekButtons) 2 else 1) // Centers Play/Pause in compact view

            if (mediaSession != null) {
                mediaStyle.setMediaSession(mediaSession.sessionToken)
            }
            mediaStyle.setShowCancelButton(true)
            mediaStyle.setCancelButtonIntent(stopIntent)

            builder.setStyle(mediaStyle)

            return builder.build()
        }

        private fun extractArtworkBitmap(context: Context, item: MediaEntity): Bitmap? {
            return null
        }

        fun createFallbackNotification(context: Context): Notification {
            ensureNotificationChannel(context)
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setContentTitle("Aero Player")
                .setContentText("Media playback active")
                .setSmallIcon(android.R.drawable.ic_media_play)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .build()
        }
    }
}
