package com.emptysol.aeroplayer.player

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.annotation.OptIn
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.PlayerView
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class VideoColorPreset(val label: String, val subtitle: String) {
    NATURAL("Natural", "Reference neutral"),
    CINEMA_WARM("Cinema Warm", "24fps film amber tone"),
    ANIME_VIVID("Anime Vivid", "Crisp saturation pop"),
    NOIR_CONTRAST("Noir Contrast", "Deep theater shadows"),
    NIGHT_EYE_CARE("Night Eye-Care", "Low blue light comfort")
}

enum class SubtitleColorPreset(
    val label: String,
    val textHex: String,
    val outlineHex: String,
    val bgHex: String
) {
    CINEMA_WHITE("Cinema White", "#FFFFFF", "#000000", "#88000000"),
    BROADCAST_YELLOW("Broadcast Yellow", "#FFE066", "#1A1200", "#99000000"),
    CYAN_NEON("Cyan Neon", "#7CE8FF", "#001F29", "#99001018"),
    SOFT_AMBER("Soft Amber", "#FFD6A5", "#241300", "#88140C00")
}

data class CinemaProHudState(
    val loopPointAMs: Long? = null,
    val loopPointBMs: Long? = null,
    val isAbLoopActive: Boolean = false,
    val skipIntroSeconds: Int = 85,
    val loudnessBoostDb: Float = 0f,
    val videoColorPreset: VideoColorPreset = VideoColorPreset.NATURAL,
    val brightnessOffset: Float = 0f, // -0.35f..0.35f
    val warmthTint: Float = 0f,       // 0f..0.35f
    val dualSubtitleHighlight: Boolean = false
) {
    val hasActiveVideoGrade: Boolean
        get() = videoColorPreset != VideoColorPreset.NATURAL ||
            kotlin.math.abs(brightnessOffset) > 0.02f ||
            warmthTint > 0.02f
}

data class CinemaColorGradeVisual(
    val tintColor: Color,
    val blendMode: BlendMode,
    val dimAlpha: Float,
    val brightenAlpha: Float
)

object CinemaProLogic {

    fun markPointA(state: CinemaProHudState, positionMs: Long): CinemaProHudState {
        val safePos = positionMs.coerceAtLeast(0L)
        val existingB = state.loopPointBMs
        val validLoop = existingB != null && existingB > safePos + 500L
        return state.copy(
            loopPointAMs = safePos,
            loopPointBMs = if (validLoop) existingB else null,
            isAbLoopActive = validLoop
        )
    }

    fun markPointB(state: CinemaProHudState, positionMs: Long): CinemaProHudState {
        val safePos = positionMs.coerceAtLeast(0L)
        val pointA = state.loopPointAMs ?: (safePos - 10_000L).coerceAtLeast(0L)
        val normalizedA = minOf(pointA, safePos)
        val normalizedB = maxOf(pointA, safePos)
        if (normalizedB - normalizedA < 500L) {
            return state.copy(loopPointAMs = normalizedA, loopPointBMs = null, isAbLoopActive = false)
        }
        return state.copy(
            loopPointAMs = normalizedA,
            loopPointBMs = normalizedB,
            isAbLoopActive = true
        )
    }

    fun clearLoop(state: CinemaProHudState): CinemaProHudState {
        return state.copy(loopPointAMs = null, loopPointBMs = null, isAbLoopActive = false)
    }

    /**
     * Returns Point A timestamp when playback reaches or passes Point B during an active A-B loop.
     */
    fun shouldLoopBackToA(state: CinemaProHudState, currentPositionMs: Long): Long? {
        if (!state.isAbLoopActive) return null
        val a = state.loopPointAMs ?: return null
        val b = state.loopPointBMs ?: return null
        if (b <= a + 500L) return null
        return if (currentPositionMs >= b) a else null
    }

    fun computeSkipIntroTarget(currentPositionMs: Long, durationMs: Long, skipSeconds: Int): Long {
        val jumpMs = skipSeconds.coerceIn(10, 180) * 1000L
        val target = currentPositionMs.coerceAtLeast(0L) + jumpMs
        return if (durationMs > 0L) target.coerceAtMost((durationMs - 1000L).coerceAtLeast(0L)) else target
    }

    fun computeLoudnessGainMilliBel(loudnessBoostDb: Float, nightBoostEnabled: Boolean): Int {
        val sliderMb = (loudnessBoostDb.coerceIn(0f, 12f) * 100f).toInt()
        val nightMb = if (nightBoostEnabled) 450 else 0
        return maxOf(sliderMb, nightMb)
    }

    fun computeVisualGrade(state: CinemaProHudState): CinemaColorGradeVisual {
        val baseTint = when (state.videoColorPreset) {
            VideoColorPreset.NATURAL -> Color.Transparent
            VideoColorPreset.CINEMA_WARM -> Color(0xFFFFB26B).copy(alpha = 0.14f)
            VideoColorPreset.ANIME_VIVID -> Color(0xFF4CC9F0).copy(alpha = 0.08f)
            VideoColorPreset.NOIR_CONTRAST -> Color(0xFF0A0D14).copy(alpha = 0.24f)
            VideoColorPreset.NIGHT_EYE_CARE -> Color(0xFFFF9E3D).copy(alpha = 0.22f)
        }
        val extraWarmthAlpha = state.warmthTint.coerceIn(0f, 0.35f)
        val mergedTint = if (extraWarmthAlpha > 0.02f) {
            Color(0xFFFFA84C).copy(alpha = (baseTint.alpha + extraWarmthAlpha).coerceAtMost(0.45f))
        } else {
            baseTint
        }
        val dimAlpha = if (state.brightnessOffset < -0.01f) (-state.brightnessOffset).coerceIn(0f, 0.55f) else 0f
        val brightenAlpha = if (state.brightnessOffset > 0.01f) (state.brightnessOffset * 0.45f).coerceIn(0f, 0.25f) else 0f
        return CinemaColorGradeVisual(
            tintColor = mergedTint,
            blendMode = BlendMode.SrcOver,
            dimAlpha = dimAlpha,
            brightenAlpha = brightenAlpha
        )
    }

    fun formatTimestamp(ms: Long): String {
        val totalSec = (ms.coerceAtLeast(0L) / 1000L)
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }
}

/**
 * Zero-permission Frame Snapshot Capture using PixelCopy (API 24+) and MediaStore Scoped Storage (API 29+).
 */
object CinemaFrameSnapshotter {

    @OptIn(UnstableApi::class)
    fun captureSnapshot(
        context: Context,
        playerView: PlayerView?,
        title: String,
        onResult: (Result<String>) -> Unit
    ) {
        val surfaceView = playerView?.videoSurfaceView as? SurfaceView
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N && surfaceView != null && surfaceView.holder.surface.isValid && surfaceView.width > 0 && surfaceView.height > 0) {
            val bitmap = Bitmap.createBitmap(
                surfaceView.width.coerceAtMost(1920),
                surfaceView.height.coerceAtMost(1080),
                Bitmap.Config.ARGB_8888
            )
            try {
                PixelCopy.request(
                    surfaceView,
                    bitmap,
                    { copyResult ->
                        if (copyResult == PixelCopy.SUCCESS) {
                            onResult(saveBitmapScoped(context, bitmap, title))
                        } else {
                            bitmap.recycle()
                            onResult(Result.failure(IllegalStateException("Frame copy unavailable for this stream surface")))
                        }
                    },
                    Handler(Looper.getMainLooper())
                )
            } catch (e: Exception) {
                bitmap.recycle()
                onResult(Result.failure(e))
            }
        } else {
            onResult(Result.failure(IllegalStateException("Snapshot capture requires an active ExoPlayer video frame")))
        }
    }

    private fun saveBitmapScoped(context: Context, bitmap: Bitmap, title: String): Result<String> {
        val safeTitle = title.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "AeroFrame" }
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        val fileName = "${safeTitle}_$stamp.png"

        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/AeroPlayer")
                }
                val uri = context.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Failed to create MediaStore entry")
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                bitmap.recycle()
                "Saved to Pictures/AeroPlayer/$fileName"
            } else {
                val dir = File(context.cacheDir, "snapshots").apply { mkdirs() }
                val file = File(dir, fileName)
                FileOutputStream(file).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
                bitmap.recycle()
                "Saved snapshot: ${file.name}"
            }
        }
    }
}
