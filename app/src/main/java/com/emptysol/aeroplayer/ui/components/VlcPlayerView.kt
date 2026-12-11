package com.emptysol.aeroplayer.ui.components

import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.emptysol.aeroplayer.player.VlcPlayerWrapper
import org.videolan.libvlc.util.VLCVideoLayout

/**
 * Jetpack Compose host for LibVLC video rendering.
 * Uses VLCVideoLayout backed by TextureView (via attachLayout) so Compose graphicsLayer
 * transforms, overlays, PiP cards, and rotation composite cleanly without SurfaceView
 * black-screen hole-punching glitches.
 */
@Composable
fun VlcPlayerView(
    vlcPlayer: VlcPlayerWrapper,
    modifier: Modifier = Modifier,
    aspectRatio: String? = null,
    scale: Float = 0f
) {
    var boundLayout by remember { mutableStateOf<VLCVideoLayout?>(null) }
    val latestAspectRatio by rememberUpdatedState(aspectRatio)
    val latestScale by rememberUpdatedState(scale)

    LaunchedEffect(vlcPlayer, aspectRatio, scale) {
        vlcPlayer.setAspectRatio(aspectRatio)
        vlcPlayer.setScale(scale)
    }

    AndroidView(
        factory = { context ->
            VLCVideoLayout(context).apply {
                keepScreenOn = true
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                boundLayout = this
                vlcPlayer.attachLayout(this)
                vlcPlayer.setAspectRatio(latestAspectRatio)
                vlcPlayer.setScale(latestScale)
                addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                    val w = right - left
                    val h = bottom - top
                    val oldW = oldRight - oldLeft
                    val oldH = oldBottom - oldTop
                    if (w > 0 && h > 0 && (w != oldW || h != oldH)) {
                        vlcPlayer.onSurfaceSizeChanged(w, h)
                    }
                }
            }
        },
        update = { layout ->
            if (boundLayout !== layout) {
                boundLayout = layout
            }
            if (!vlcPlayer.isLayoutAttached(layout)) {
                vlcPlayer.attachLayout(layout)
                vlcPlayer.setAspectRatio(latestAspectRatio)
                vlcPlayer.setScale(latestScale)
            }
        },
        onRelease = { layout ->
            vlcPlayer.detachLayout(layout)
            if (boundLayout === layout) {
                boundLayout = null
            }
        },
        modifier = modifier
    )

    DisposableEffect(vlcPlayer) {
        onDispose {
            boundLayout?.let { vlcPlayer.detachLayout(it) }
        }
    }
}
