package com.emptysol.aeroplayer.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.view.KeyEvent
import com.emptysol.aeroplayer.ui.viewmodel.PlayerControlBridge

class PlayerActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        val action = intent?.action

        if (action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
            // Earbuds or headphones unplugged / Bluetooth disconnected
            PlayerControlBridge.pause(context)
            return
        }

        if (action == Intent.ACTION_HEADSET_PLUG) {
            val state = intent.getIntExtra("state", -1)
            if (state == 0) {
                // Headset unplugged
                PlayerControlBridge.pause(context)
            } else if (state == 1) {
                // Headset plugged in
                PlayerControlBridge.onHeadsetPluggedIn(context)
            }
            return
        }

        when (action) {
            ACTION_PLAY_PAUSE -> PlayerControlBridge.playPause(context)
            ACTION_PLAY -> PlayerControlBridge.play(context)
            ACTION_PAUSE -> PlayerControlBridge.pause(context)
            ACTION_PREV -> PlayerControlBridge.prev(context)
            ACTION_NEXT -> PlayerControlBridge.next(context)
            ACTION_SEEK_FORWARD -> PlayerControlBridge.seekBy(10000L, context)
            ACTION_SEEK_BACKWARD -> PlayerControlBridge.seekBy(-10000L, context)
            ACTION_STOP -> PlayerControlBridge.pause(context)
        }
    }

    companion object {
        const val ACTION_PLAY_PAUSE = "com.emptysol.aeroplayer.ACTION_PLAY_PAUSE"
        const val ACTION_PLAY = "com.emptysol.aeroplayer.ACTION_PLAY"
        const val ACTION_PAUSE = "com.emptysol.aeroplayer.ACTION_PAUSE"
        const val ACTION_PREV = "com.emptysol.aeroplayer.ACTION_PREV"
        const val ACTION_NEXT = "com.emptysol.aeroplayer.ACTION_NEXT"
        const val ACTION_SEEK_FORWARD = "com.emptysol.aeroplayer.ACTION_SEEK_FORWARD"
        const val ACTION_SEEK_BACKWARD = "com.emptysol.aeroplayer.ACTION_SEEK_BACKWARD"
        const val ACTION_STOP = "com.emptysol.aeroplayer.ACTION_STOP"
    }
}

