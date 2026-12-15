package com.emptysol.aeroplayer.ui.components

import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
 * Defaults to TextureView (useTextureView = true) for reliable Compose layering, scaling,
 * rotation, and PiP, with optional Zero-Copy SurfaceView support when enabled for HDR10/power savings.
 */
@Composable
fun VlcPlayerView(
    vlcPlayer: VlcPlayerWrapper,
    modifier: Modifier = Modifier,
    aspectRatio: String? = null,
    scale: Float = 0f,
    useTextureView: Boolean = true
) {
    val latestAspectRatio by rememberUpdatedState(aspectRatio)
    val latestScale by rememberUpdatedState(scale)
    val latestUseTextureView by rememberUpdatedState(useTextureView)

    LaunchedEffect(vlcPlayer, aspectRatio, scale) {
        vlcPlayer.setAspectRatio(aspectRatio)
        vlcPlayer.setScale(scale)
    }

    // Key by (vlcPlayer, useTextureView) so toggling between TextureView and SurfaceView
    // cleanly swaps in a fresh VLCVideoLayout instead of inflating both ViewStubs into one host.
    key(vlcPlayer, useTextureView) {
        var boundLayout by remember { mutableStateOf<VLCVideoLayout?>(null) }

        AndroidView(
            factory = { context ->
                VLCVideoLayout(context).apply {
                    keepScreenOn = true
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                    boundLayout = this
                    vlcPlayer.attachLayout(this, useTextureView = latestUseTextureView)
                    vlcPlayer.setAspectRatio(latestAspectRatio)
                    vlcPlayer.setScale(latestScale)

                    addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                        override fun onViewAttachedToWindow(v: View) {
                            v.post {
                                vlcPlayer.onLayoutAttachedToWindow(this@apply, latestUseTextureView)
                            }
                        }

                        override fun onViewDetachedFromWindow(v: View) = Unit
                    })

                    addOnLayoutChangeListener { _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                        val w = right - left
                        val h = bottom - top
                        val oldW = oldRight - oldLeft
                        val oldH = oldBottom - oldTop
                        if (w > 0 && h > 0 && (w != oldW || h != oldH)) {
                            if (oldW <= 0 || oldH <= 0 || vlcPlayer.activeVoutCount <= 0 || !vlcPlayer.isVideoSurfaceAttachedAndValid()) {
                                post {
                                    vlcPlayer.onLayoutAttachedToWindow(this@apply, latestUseTextureView)
                                }
                            } else {
                                vlcPlayer.onSurfaceSizeChanged(w, h)
                            }
                        }
                    }
                }
            },
            update = { layout ->
                if (boundLayout !== layout) {
                    boundLayout = layout
                }
                if (!vlcPlayer.isLayoutAttached(layout, useTextureView = latestUseTextureView)) {
                    vlcPlayer.attachLayout(layout, useTextureView = latestUseTextureView)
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

        DisposableEffect(vlcPlayer, useTextureView) {
            onDispose {
                val layoutToDetach = boundLayout
                if (layoutToDetach != null) {
                    vlcPlayer.detachLayout(layoutToDetach)
                    boundLayout = null
                }
            }
        }
    }
}
