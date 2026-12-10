package com.emptysol.aeroplayer.playback.api

import kotlinx.coroutines.flow.StateFlow

enum class PlaybackEngineBackend {
    MEDIA3_EXOPLAYER,
    LIBVLC_ENGINE
}

enum class PlaybackTransportMode {
    LOCAL_FILE,
    DIRECT_HTTP_OR_HLS,
    AUTHORIZED_TORRENT_PROGRESSIVE
}

data class PlaybackRouteDecision(
    val mediaId: String,
    val releaseId: String,
    val title: String,
    val resolvedPlayableUri: String,
    val backend: PlaybackEngineBackend,
    val transportMode: PlaybackTransportMode,
    val infoHashHex: String? = null,
    val totalLengthBytes: Long = 0L,
    val isReadyToStartImmediately: Boolean = true,
    val routingReason: String = ""
)

enum class PlaybackSeekStatus {
    SEEK_APPLIED,
    WAITING_FOR_TORRENT_PIECES,
    REJECTED_NO_ACTIVE_SESSION
}

data class PlaybackSeekResult(
    val status: PlaybackSeekStatus,
    val targetPositionMs: Long,
    val requiredByteOffset: Long = 0L
)

data class PlaybackHistoryEntry(
    val mediaId: String,
    val lastPositionMs: Long,
    val durationMs: Long,
    val updatedAtMs: Long = System.currentTimeMillis()
)

data class PlaybackSessionSnapshot(
    val isActive: Boolean = false,
    val mediaId: String = "",
    val title: String = "",
    val playableUri: String = "",
    val activeBackend: PlaybackEngineBackend = PlaybackEngineBackend.MEDIA3_EXOPLAYER,
    val transportMode: PlaybackTransportMode = PlaybackTransportMode.DIRECT_HTTP_OR_HLS,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val selectedAudioTrackId: String? = null,
    val selectedSubtitleTrackId: String? = null,
    val isBufferingTorrentPieces: Boolean = false
)

/**
 * Phase 6 Playback Controller abstraction wrapping Media3 ExoPlayer and libVLC without duplicating player pipelines.
 */
interface PlaybackController {
    suspend fun openMedia(
        routeDecision: PlaybackRouteDecision,
        resumePositionMs: Long = 0L,
        durationHintMs: Long = 0L
    ): Boolean

    fun seekTo(positionMs: Long): PlaybackSeekResult

    fun selectAudioTrack(trackId: String): Boolean

    fun selectSubtitleTrack(trackId: String?): Boolean

    fun recordPlaybackHistory(mediaId: String, positionMs: Long, durationMs: Long)

    fun getSavedResumePosition(mediaId: String): Long

    fun observePlaybackSession(): StateFlow<PlaybackSessionSnapshot>

    fun fallbackToLibVlcOnError(): Boolean

    fun release()
}
