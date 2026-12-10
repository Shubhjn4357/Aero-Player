package com.emptysol.aeroplayer.playback.router

import com.emptysol.aeroplayer.domain.model.ReleaseItem
import com.emptysol.aeroplayer.playback.api.PlaybackController
import com.emptysol.aeroplayer.playback.api.PlaybackEngineBackend
import com.emptysol.aeroplayer.playback.api.PlaybackHistoryEntry
import com.emptysol.aeroplayer.playback.api.PlaybackRouteDecision
import com.emptysol.aeroplayer.playback.api.PlaybackSeekResult
import com.emptysol.aeroplayer.playback.api.PlaybackSeekStatus
import com.emptysol.aeroplayer.playback.api.PlaybackSessionSnapshot
import com.emptysol.aeroplayer.playback.api.PlaybackTransportMode
import com.emptysol.aeroplayer.torrent.api.TorrentTransport
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

/**
 * Phase 6 Capability-Based Playback Router & Controller.
 * Inspects container format, video/audio codecs, and transport protocol to select
 * between Media3 ExoPlayer (with FFmpeg audio renderer) and libVLC, while checking
 * piece readiness via [TorrentTransport] for progressive torrent playback.
 */
class PlaybackRouter(
    private val torrentTransport: TorrentTransport? = null,
    private val onLaunchBackendPlayer: ((PlaybackRouteDecision, Long) -> Unit)? = null
) : PlaybackController {

    private val _session = MutableStateFlow(PlaybackSessionSnapshot())
    private val historyByMediaId = ConcurrentHashMap<String, PlaybackHistoryEntry>()
    private var currentDecision: PlaybackRouteDecision? = null

    /**
     * Evaluates a [ReleaseItem] and resolves the optimal backend ([PlaybackEngineBackend.MEDIA3_EXOPLAYER]
     * vs [PlaybackEngineBackend.LIBVLC_ENGINE]) and transport mode.
     */
    suspend fun resolveRoute(
        mediaId: String,
        title: String,
        release: ReleaseItem
    ): PlaybackRouteDecision {
        val directUrl = release.streamUrl?.trim().orEmpty()
        val magnet = release.magnetOrTorrentUrl?.trim().orEmpty()
        val hash = release.infoHash?.trim().orEmpty()

        val backend = selectOptimalBackend(
            containerFormat = release.container.orEmpty(),
            videoCodec = release.codec.orEmpty(),
            audioCodec = release.audio.orEmpty(),
            uriOrFilename = directUrl.ifBlank { release.rawFilename }
        )

        // 1. Local file or direct HTTP/HLS stream
        if (directUrl.isNotEmpty() && !directUrl.startsWith("magnet:?", ignoreCase = true)) {
            val isLocal = directUrl.startsWith("file://", ignoreCase = true) ||
                directUrl.startsWith("content://", ignoreCase = true) ||
                directUrl.startsWith("/")
            return PlaybackRouteDecision(
                mediaId = mediaId,
                releaseId = release.id,
                title = title,
                resolvedPlayableUri = directUrl,
                backend = backend,
                transportMode = if (isLocal) PlaybackTransportMode.LOCAL_FILE else PlaybackTransportMode.DIRECT_HTTP_OR_HLS,
                infoHashHex = hash.ifEmpty { null },
                isReadyToStartImmediately = true,
                routingReason = "Direct ${if (isLocal) "local" else "HTTP/HLS"} stream routed to $backend"
            )
        }

        // 2. Authorized torrent / magnet progressive bridge
        val transport = torrentTransport
        if (transport != null && (magnet.startsWith("magnet:?", ignoreCase = true) || hash.isNotEmpty())) {
            val snapshot = if (magnet.startsWith("magnet:?", ignoreCase = true)) {
                transport.importAuthorizedMagnet(magnet, sequentialPriority = true)
            } else {
                transport.observeTransferStates().value[hash]
            }
            val effectiveHash = snapshot?.infoHashHex ?: hash
            val handle = transport.openProgressiveReadHandle(effectiveHash, fileIndex = 0)
            if (handle != null) {
                return PlaybackRouteDecision(
                    mediaId = mediaId,
                    releaseId = release.id,
                    title = title,
                    resolvedPlayableUri = handle.streamableUri,
                    backend = backend,
                    transportMode = PlaybackTransportMode.AUTHORIZED_TORRENT_PROGRESSIVE,
                    infoHashHex = effectiveHash,
                    totalLengthBytes = handle.totalLengthBytes,
                    isReadyToStartImmediately = handle.isReadyForPlaybackStart,
                    routingReason = "Progressive torrent bridge (${handle.contiguousBufferedBytes} bytes buffered) routed to $backend"
                )
            }
        }

        // 3. Fallback when only magnet URI is present and no transport instance is attached
        return PlaybackRouteDecision(
            mediaId = mediaId,
            releaseId = release.id,
            title = title,
            resolvedPlayableUri = directUrl.ifEmpty { magnet },
            backend = backend,
            transportMode = PlaybackTransportMode.AUTHORIZED_TORRENT_PROGRESSIVE,
            infoHashHex = hash.ifEmpty { null },
            isReadyToStartImmediately = false,
            routingReason = "Queued for torrent piece buffering on $backend"
        )
    }

    override suspend fun openMedia(
        routeDecision: PlaybackRouteDecision,
        resumePositionMs: Long,
        durationHintMs: Long
    ): Boolean {
        currentDecision = routeDecision
        val savedResume = if (resumePositionMs > 0L) resumePositionMs else getSavedResumePosition(routeDecision.mediaId)

        val waitingForPieces = routeDecision.transportMode == PlaybackTransportMode.AUTHORIZED_TORRENT_PROGRESSIVE &&
            !routeDecision.isReadyToStartImmediately

        _session.value = PlaybackSessionSnapshot(
            isActive = true,
            mediaId = routeDecision.mediaId,
            title = routeDecision.title,
            playableUri = routeDecision.resolvedPlayableUri,
            activeBackend = routeDecision.backend,
            transportMode = routeDecision.transportMode,
            currentPositionMs = savedResume,
            durationMs = durationHintMs,
            isBufferingTorrentPieces = waitingForPieces
        )

        if (!waitingForPieces) {
            onLaunchBackendPlayer?.invoke(routeDecision, savedResume)
        }
        return !waitingForPieces
    }

    override fun seekTo(positionMs: Long): PlaybackSeekResult {
        val active = _session.value
        val decision = currentDecision
        if (!active.isActive || decision == null) {
            return PlaybackSeekResult(
                status = PlaybackSeekStatus.REJECTED_NO_ACTIVE_SESSION,
                targetPositionMs = positionMs
            )
        }

        val clampedPos = positionMs.coerceAtLeast(0L)
        if (decision.transportMode == PlaybackTransportMode.AUTHORIZED_TORRENT_PROGRESSIVE &&
            decision.infoHashHex != null &&
            decision.totalLengthBytes > 0L &&
            active.durationMs > 0L
        ) {
            val fraction = (clampedPos.toDouble() / active.durationMs.toDouble()).coerceIn(0.0, 1.0)
            val estimatedByteOffset = (decision.totalLengthBytes * fraction).toLong()
            val windowBytes = 512 * 1024L
            val isBuffered = torrentTransport?.isRangeBuffered(
                infoHash = decision.infoHashHex,
                byteOffset = estimatedByteOffset,
                byteLength = windowBytes
            ) ?: true

            if (!isBuffered) {
                _session.update {
                    it.copy(
                        currentPositionMs = clampedPos,
                        isBufferingTorrentPieces = true
                    )
                }
                return PlaybackSeekResult(
                    status = PlaybackSeekStatus.WAITING_FOR_TORRENT_PIECES,
                    targetPositionMs = clampedPos,
                    requiredByteOffset = estimatedByteOffset
                )
            }
        }

        _session.update {
            it.copy(
                currentPositionMs = clampedPos,
                isBufferingTorrentPieces = false
            )
        }
        if (active.durationMs > 0L) {
            recordPlaybackHistory(active.mediaId, clampedPos, active.durationMs)
        }
        return PlaybackSeekResult(
            status = PlaybackSeekStatus.SEEK_APPLIED,
            targetPositionMs = clampedPos
        )
    }

    override fun selectAudioTrack(trackId: String): Boolean {
        if (!_session.value.isActive) return false
        _session.update { it.copy(selectedAudioTrackId = trackId) }
        return true
    }

    override fun selectSubtitleTrack(trackId: String?): Boolean {
        if (!_session.value.isActive) return false
        _session.update { it.copy(selectedSubtitleTrackId = trackId) }
        return true
    }

    override fun recordPlaybackHistory(mediaId: String, positionMs: Long, durationMs: Long) {
        if (mediaId.isBlank()) return
        historyByMediaId[mediaId] = PlaybackHistoryEntry(
            mediaId = mediaId,
            lastPositionMs = positionMs.coerceAtLeast(0L),
            durationMs = durationMs.coerceAtLeast(0L)
        )
    }

    override fun getSavedResumePosition(mediaId: String): Long {
        return historyByMediaId[mediaId]?.lastPositionMs ?: 0L
    }

    override fun observePlaybackSession(): StateFlow<PlaybackSessionSnapshot> = _session.asStateFlow()

    override fun fallbackToLibVlcOnError(): Boolean {
        val active = _session.value
        if (!active.isActive || active.activeBackend == PlaybackEngineBackend.LIBVLC_ENGINE) return false
        _session.update { it.copy(activeBackend = PlaybackEngineBackend.LIBVLC_ENGINE) }
        currentDecision = currentDecision?.copy(
            backend = PlaybackEngineBackend.LIBVLC_ENGINE,
            routingReason = "Automatic fallback from Media3 to libVLC after decoder error"
        )
        return true
    }

    override fun release() {
        val active = _session.value
        if (active.isActive && active.mediaId.isNotBlank()) {
            recordPlaybackHistory(active.mediaId, active.currentPositionMs, active.durationMs)
        }
        _session.value = PlaybackSessionSnapshot()
        currentDecision = null
    }

    companion object {
        private val VLC_PREFERRED_CONTAINERS = setOf("avi", "wmv", "flv", "ts", "m2ts", "vob", "ogv", "rmvb")
        private val VLC_PREFERRED_AUDIO_CODECS = setOf("truehd", "truehd atmos", "dts-hd", "dts", "mlp", "wma", "pcm_bluray")
        private val VLC_PREFERRED_VIDEO_CODECS = setOf("mpeg2", "vc1", "wmv3", "rv40", "theora")

        /**
         * Determines whether Media3 ExoPlayer or libVLC is the optimal engine for a release.
         */
        fun selectOptimalBackend(
            containerFormat: String,
            videoCodec: String,
            audioCodec: String,
            uriOrFilename: String
        ): PlaybackEngineBackend {
            val cleanContainer = containerFormat.trim().lowercase()
            val cleanVideo = videoCodec.trim().lowercase()
            val cleanAudio = audioCodec.trim().lowercase()
            val ext = uriOrFilename.substringAfterLast('.', "").substringBefore('?').lowercase()

            if (cleanContainer in VLC_PREFERRED_CONTAINERS || ext in VLC_PREFERRED_CONTAINERS) {
                return PlaybackEngineBackend.LIBVLC_ENGINE
            }
            if (VLC_PREFERRED_AUDIO_CODECS.any { cleanAudio.contains(it) }) {
                return PlaybackEngineBackend.LIBVLC_ENGINE
            }
            if (VLC_PREFERRED_VIDEO_CODECS.any { cleanVideo.contains(it) }) {
                return PlaybackEngineBackend.LIBVLC_ENGINE
            }
            return PlaybackEngineBackend.MEDIA3_EXOPLAYER
        }
    }
}
