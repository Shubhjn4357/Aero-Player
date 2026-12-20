package com.emptysol.aeroplayer.player

import androidx.media3.common.MimeTypes

/**
 * Shared playback reliability rules for both Media3 ExoPlayer and LibVLC.
 * Eliminates common black-screen, stuck-loading, encoding, and silent-audio pitfalls.
 */
object PlaybackReliabilityPolicy {

    /**
     * Sanitizes a restored player volume level.
     * LibVLC returns -1 when stopped/uninitialized (which used to become -0.01f -> 0f and
     * permanently mute both engines on subsequent opens). Any non-positive or NaN value
     * falls back to 1.0f unless the caller explicitly tracks a user mute.
     */
    fun sanitizeRestoredVolume(rawVolume: Float, fallback: Float = 1.0f): Float {
        if (!rawVolume.isFinite() || rawVolume <= 0.01f) {
            return fallback.coerceIn(0.05f, 1.0f)
        }
        return rawVolume.coerceIn(0.05f, 1.0f)
    }

    /**
     * Returns true only when a volume reading from an engine is valid to persist to preferences.
     * Prevents transient uninitialized readings (-0.01f / 0f) from overwriting saved volume.
     */
    fun isPersistableVolume(volume: Float): Boolean {
        return volume.isFinite() && volume >= 0.05f && volume <= 2.0f
    }

    /**
     * Maps user-facing audio output preference to the exact LibVLC Android aout module name.
     * Returns null for "Automatic" so LibVLC uses its native auto-probed working Android output
     * instead of forcing an incompatible module name (e.g. "audiotrack" instead of "android_audiotrack").
     */
    fun mapVlcAudioOutputModule(preference: String?): String? {
        val norm = preference?.trim().orEmpty()
        return when {
            norm.isEmpty() || norm.equals("Automatic", ignoreCase = true) || norm.equals("Auto", ignoreCase = true) -> null
            norm.contains("OpenSL", ignoreCase = true) -> "opensles_android"
            norm.contains("AAudio", ignoreCase = true) -> "aaudio"
            norm.contains("AudioTrack", ignoreCase = true) -> "android_audiotrack"
            else -> null
        }
    }

    /**
     * Builds resilient LibVLC startup options without frame-freeze flags
     * (--no-drop-late-frames / --no-skip-frames) or aggressive --clock-jitter=0
     * that cause black screens, decoder stalls, and audio dropouts.
     */
    fun buildResilientLibVlcOptions(
        forceSoftwareDecoder: Boolean,
        subtitleEncoding: String,
        disableDirectRendering: Boolean = forceSoftwareDecoder
    ): ArrayList<String> {
        val options = ArrayList<String>()
        options.add("--drop-late-frames")
        options.add("--skip-frames")
        options.add("--audio-time-stretch")
        options.add("--http-reconnect")
        options.add("--network-caching=2500")
        options.add("--file-caching=1500")
        options.add("--avcodec-threads=0")
        if (forceSoftwareDecoder) {
            options.add("--codec=avcodec,all")
        }
        if (disableDirectRendering) {
            options.add("--no-mediacodec-dr")
        }
        options.add("--no-sub-autodetect-file")
        val encoding = if (subtitleEncoding.isBlank()) "UTF-8" else subtitleEncoding
        options.add("--subsdec-encoding=$encoding")
        return options
    }

    /**
     * Only adaptive streaming manifests should have an explicit MIME type forced on Media3's MediaItem.
     * For progressive containers (MKV, MP4, AVI, WebM, FLV, TS, etc.), letting Media3's extractors
     * sniff the container bytes prevents black screens & playback failures on misnamed or extensionless URLs.
     */
    fun resolveExplicitExoMimeType(inferredMimeType: String?, uriString: String, path: String?): String? {
        val lowerCandidate = (path?.takeIf { it.isNotBlank() } ?: uriString)
            .substringBefore('?')
            .substringBefore('#')
            .lowercase()
        val normMime = inferredMimeType?.trim()?.lowercase().orEmpty()

        return when {
            normMime == MimeTypes.APPLICATION_M3U8.lowercase() ||
                normMime == "application/vnd.apple.mpegurl" ||
                lowerCandidate.endsWith(".m3u8") ||
                lowerCandidate.endsWith(".m3u") -> MimeTypes.APPLICATION_M3U8

            normMime == MimeTypes.APPLICATION_MPD.lowercase() ||
                lowerCandidate.endsWith(".mpd") -> MimeTypes.APPLICATION_MPD

            normMime == MimeTypes.APPLICATION_SS.lowercase() ||
                lowerCandidate.endsWith(".ism") ||
                lowerCandidate.endsWith(".isml") -> MimeTypes.APPLICATION_SS

            else -> null
        }
    }

    /**
     * Resolves whether ExoPlayer should prefer software video decoders based on user preference
     * and dynamic fallback state.
     */
    fun shouldPreferSoftwareVideoDecoder(hwAccelerationPref: String?, forceFallback: Boolean): Boolean {
        if (forceFallback) return true
        val norm = hwAccelerationPref?.trim().orEmpty()
        return norm.equals("Disabled", ignoreCase = true) ||
            norm.equals("Software", ignoreCase = true) ||
            norm.equals("SW", ignoreCase = true)
    }

    /**
     * Resolves whether LibVLC should enable MediaCodec hardware acceleration.
     */
    fun shouldUseVlcHardwareDecoding(hwAccelerationPref: String?, forceSoftwareFallback: Boolean = false): Boolean {
        return !shouldPreferSoftwareVideoDecoder(hwAccelerationPref, forceSoftwareFallback)
    }

    enum class SurfaceRecoveryAction {
        NONE,
        REBIND_SURFACE,
        RESET_ENGINE_SOFTWARE,
        SWITCH_FALLBACK_ENGINE
    }

    /**
     * Tracks mid-playback frame progression so frozen frames (audio/position advancing while
     * rendered video frames stay stuck) are caught even after frame 1 originally painted.
     */
    data class VideoFrameFreezeState(
        val lastSampleWallMs: Long = 0L,
        val lastPositionMs: Long = -1L,
        val lastRenderedFrameCount: Long = -1L,
        val frozenTickCount: Int = 0
    )

    data class FrameFreezeEvaluation(
        val isFrozen: Boolean,
        val hasLiveFrameProgress: Boolean,
        val nextState: VideoFrameFreezeState
    )

    fun evaluateMidPlaybackFrameFreeze(
        state: VideoFrameFreezeState,
        isVideo: Boolean,
        playAsAudioOnly: Boolean,
        isPlaying: Boolean,
        isBuffering: Boolean,
        hasActiveVideoTrack: Boolean,
        isSurfaceAttachedAndValid: Boolean,
        positionMs: Long,
        renderedFrameCount: Long,
        nowWallMs: Long,
        requiredFrozenTicks: Int = 2
    ): FrameFreezeEvaluation {
        if (!isVideo || playAsAudioOnly || !isPlaying || isBuffering || !hasActiveVideoTrack) {
            return FrameFreezeEvaluation(
                isFrozen = false,
                hasLiveFrameProgress = false,
                nextState = VideoFrameFreezeState()
            )
        }

        if (state.lastSampleWallMs <= 0L || state.lastPositionMs < 0L || renderedFrameCount < state.lastRenderedFrameCount) {
            return FrameFreezeEvaluation(
                isFrozen = false,
                hasLiveFrameProgress = renderedFrameCount > 0L && isSurfaceAttachedAndValid,
                nextState = VideoFrameFreezeState(
                    lastSampleWallMs = nowWallMs,
                    lastPositionMs = positionMs,
                    lastRenderedFrameCount = renderedFrameCount,
                    frozenTickCount = 0
                )
            )
        }

        // If position jumped backwards (user scrubbed/looped), reset baseline cleanly
        if (positionMs + 250L < state.lastPositionMs) {
            return FrameFreezeEvaluation(
                isFrozen = false,
                hasLiveFrameProgress = false,
                nextState = VideoFrameFreezeState(
                    lastSampleWallMs = nowWallMs,
                    lastPositionMs = positionMs,
                    lastRenderedFrameCount = renderedFrameCount,
                    frozenTickCount = 0
                )
            )
        }

        if (renderedFrameCount > state.lastRenderedFrameCount && isSurfaceAttachedAndValid) {
            return FrameFreezeEvaluation(
                isFrozen = false,
                hasLiveFrameProgress = true,
                nextState = VideoFrameFreezeState(
                    lastSampleWallMs = nowWallMs,
                    lastPositionMs = positionMs,
                    lastRenderedFrameCount = renderedFrameCount,
                    frozenTickCount = 0
                )
            )
        }

        val wallDelta = nowWallMs - state.lastSampleWallMs
        val posDelta = positionMs - state.lastPositionMs

        // If playback clock is not advancing yet (still buffering/seeking), wait without counting as frozen
        if (wallDelta < 1200L || posDelta < 800L) {
            return FrameFreezeEvaluation(
                isFrozen = false,
                hasLiveFrameProgress = false,
                nextState = state
            )
        }

        val newStreak = state.frozenTickCount + 1
        val effectiveThreshold = if (!isSurfaceAttachedAndValid) 1 else requiredFrozenTicks.coerceAtLeast(1)
        val frozen = newStreak >= effectiveThreshold
        return FrameFreezeEvaluation(
            isFrozen = frozen,
            hasLiveFrameProgress = false,
            nextState = VideoFrameFreezeState(
                lastSampleWallMs = nowWallMs,
                lastPositionMs = positionMs,
                lastRenderedFrameCount = renderedFrameCount,
                frozenTickCount = newStreak
            )
        )
    }

    /**
     * Escalates black-screen recovery cleanly when video audio/timer advances or playback stalls
     * without rendered video frames / active vout / valid attached surface:
     * Stage 0 -> Fast surface rebind + keyframe nudge
     * Stage 1 -> Full engine reset prioritizing software video decoder
     * Stage 2 -> Switch to the alternate playback engine in software mode
     */
    fun decideBlackScreenRecovery(
        isVideo: Boolean,
        playAsAudioOnly: Boolean,
        hasRenderedFirstFrame: Boolean,
        isSurfaceAttachedAndValid: Boolean,
        hasActiveRendererOutput: Boolean,
        currentStage: Int
    ): SurfaceRecoveryAction {
        if (!isVideo || playAsAudioOnly) return SurfaceRecoveryAction.NONE
        val healthy = hasRenderedFirstFrame && isSurfaceAttachedAndValid && hasActiveRendererOutput
        if (healthy) return SurfaceRecoveryAction.NONE
        return when {
            currentStage <= 0 -> SurfaceRecoveryAction.REBIND_SURFACE
            currentStage == 1 -> SurfaceRecoveryAction.RESET_ENGINE_SOFTWARE
            currentStage == 2 -> SurfaceRecoveryAction.SWITCH_FALLBACK_ENGINE
            else -> SurfaceRecoveryAction.NONE
        }
    }

    /**
     * Computes conservative startup/recovery grace windows so normal 4K/HEVC decoding
     * or slow network buffering is never interrupted by premature surface rebinds or seeks.
     */
    fun computeBlackScreenWatchdogDelayMs(stage: Int, isRemote: Boolean): Long {
        return when {
            stage <= 0 && isRemote -> 7_500L
            stage <= 0 -> 4_000L
            isRemote -> 9_500L
            else -> 5_500L
        }
    }

    /**
     * Returns whether a media file or MIME type requires LibVLC fallback in Auto mode
     * (legacy containers, MPEG-TS transport streams, 10-bit anime profiles, or TrueHD audio).
     */
    fun isVlcRequiredFormat(pathOrUri: String?, mimeType: String? = null): Boolean {
        val targetPath = pathOrUri?.lowercase().orEmpty()
        val targetMime = mimeType?.lowercase().orEmpty()
        if (targetPath.isEmpty() && targetMime.isEmpty()) return false
        return targetPath.endsWith(".avi") ||
            targetPath.endsWith(".flv") || targetPath.endsWith(".wmv") ||
            targetPath.endsWith(".vob") || targetPath.endsWith(".ogv") || targetPath.endsWith(".divx") ||
            targetPath.endsWith(".rmvb") || targetPath.endsWith(".rm") || targetPath.endsWith(".iso") ||
            targetPath.endsWith(".ts") || targetPath.endsWith(".m2ts") || targetPath.endsWith(".asf") ||
            targetPath.endsWith(".mpg") || targetPath.endsWith(".mpeg") || targetPath.endsWith(".3g2") ||
            targetPath.contains("10bit") || targetPath.contains("hi10p") || targetPath.contains("truehd") ||
            targetMime.contains("avi") || targetMime.contains("rmvb") || targetMime.contains("wmv") ||
            targetMime.contains("divx") || targetMime.contains("mpeg2") || targetMime.contains("truehd")
    }

    /**
     * Computes a Picture-in-Picture aspect ratio Pair(numerator, denominator) strictly inside
     * Android's enforced [1/2.39 .. 2.39/1] window so Rational(...) never throws IllegalArgumentException
     * on ultra-wide (21:9 / 32:9) or vertical videos. Returns null if dimensions are not ready.
     */
    fun computeSafePipAspectRatio(
        width: Int,
        height: Int,
        pixelWidthHeightRatio: Float = 1.0f
    ): Pair<Int, Int>? {
        if (width <= 0 || height <= 0) return null
        val safeSar = if (pixelWidthHeightRatio.isFinite() && pixelWidthHeightRatio > 0f) {
            pixelWidthHeightRatio
        } else {
            1.0f
        }
        val rawRatio = (width.toFloat() * safeSar) / height.toFloat()
        if (!rawRatio.isFinite() || rawRatio <= 0f) return null
        // Android mandates [0.418410..2.390000]; keep inside [0.425..2.38] to stay safe across integer rounding.
        val clampedRatio = rawRatio.coerceIn(0.425f, 2.38f)
        val base = 1000
        return if (clampedRatio >= 1.0f) {
            val w = kotlin.math.round(clampedRatio * base).toInt().coerceIn(base, 2380)
            w to base
        } else {
            val h = kotlin.math.round(base.toFloat() / clampedRatio).toInt().coerceIn(base, 2352)
            base to h
        }
    }

    data class ThumbnailDiskEntry(
        val name: String,
        val sizeBytes: Long,
        val lastModifiedMs: Long
    )

    /**
     * Plans LRU disk eviction for cached thumbnails when total size or file count exceeds limits.
     * Evicts oldest entries first until totals fit comfortably under [targetMaxBytes] and [targetMaxFileCount].
     */
    fun selectThumbnailFilesToEvict(
        entries: List<ThumbnailDiskEntry>,
        triggerMaxBytes: Long,
        triggerMaxFileCount: Int,
        targetMaxBytes: Long = triggerMaxBytes,
        targetMaxFileCount: Int = triggerMaxFileCount
    ): List<String> {
        if (entries.isEmpty()) return emptyList()
        var totalBytes = 0L
        for (entry in entries) {
            totalBytes += entry.sizeBytes.coerceAtLeast(0L)
        }
        var remainingCount = entries.size
        if (totalBytes <= triggerMaxBytes && remainingCount <= triggerMaxFileCount) {
            return emptyList()
        }
        val sortedOldestFirst = entries.sortedWith(
            compareBy<ThumbnailDiskEntry> { it.lastModifiedMs }.thenBy { it.name }
        )
        val toEvict = ArrayList<String>()
        for (entry in sortedOldestFirst) {
            if (totalBytes <= targetMaxBytes && remainingCount <= targetMaxFileCount) break
            toEvict.add(entry.name)
            totalBytes = (totalBytes - entry.sizeBytes.coerceAtLeast(0L)).coerceAtLeast(0L)
            remainingCount = (remainingCount - 1).coerceAtLeast(0)
        }
        return toEvict
    }
}
