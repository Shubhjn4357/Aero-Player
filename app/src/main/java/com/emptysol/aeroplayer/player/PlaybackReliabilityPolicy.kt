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
        subtitleEncoding: String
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
}
