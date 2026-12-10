package com.emptysol.aeroplayer.torrent.api

import kotlinx.coroutines.flow.StateFlow
import java.io.File

enum class TorrentTransferPhase {
    RESOLVING_METADATA,
    READY,
    DOWNLOADING,
    STREAMING_SEQUENTIAL,
    PAUSED,
    COMPLETED,
    CANCELLED,
    ERROR
}

data class ParsedAuthorizedMagnet(
    val rawUri: String,
    val infoHashHex: String,
    val displayName: String,
    val trackers: List<String>,
    val webSeeds: List<String>,
    val exactLengthBytes: Long,
    val selectedFileIndices: Set<Int>
)

data class TorrentFileEntryManifest(
    val fileIndex: Int,
    val relativePath: String,
    val lengthBytes: Long,
    val isPlayableMedia: Boolean,
    val isSelected: Boolean = true
)

data class TorrentMetadataManifest(
    val infoHashHex: String,
    val displayName: String,
    val totalLengthBytes: Long,
    val pieceLengthBytes: Int,
    val totalPieces: Int,
    val files: List<TorrentFileEntryManifest>
)

data class TorrentTransferSnapshot(
    val infoHashHex: String,
    val displayName: String,
    val phase: TorrentTransferPhase,
    val progressFraction: Float = 0f,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val downloadSpeedBytesPerSec: Long = 0L,
    val connectedPeers: Int = 0,
    val sequentialPiecePriority: Boolean = true,
    val contiguousBufferedBytes: Long = 0L,
    val selectedFileIndices: Set<Int> = emptySet(),
    val localPlayableFilePath: String? = null,
    val errorMessage: String? = null
)

data class ProgressiveReadHandle(
    val infoHashHex: String,
    val fileIndex: Int,
    val localFile: File?,
    val streamableUri: String,
    val totalLengthBytes: Long,
    val contiguousBufferedBytes: Long,
    val isReadyForPlaybackStart: Boolean
)

/**
 * Phase 5: Independent Torrent Transport Contract.
 * Completely decoupled from Jetpack Compose UI and Player implementations.
 */
interface TorrentTransport {
    fun parseMagnetUri(magnetUri: String): ParsedAuthorizedMagnet

    suspend fun importAuthorizedMagnet(
        magnetUri: String,
        sequentialPriority: Boolean = true
    ): TorrentTransferSnapshot

    suspend fun fetchMetadata(infoHash: String): TorrentMetadataManifest?

    suspend fun selectFiles(infoHash: String, selectedFileIndices: Set<Int>): Boolean

    suspend fun startTransfer(infoHash: String, sequentialPriority: Boolean = true): Boolean

    suspend fun pauseTransfer(infoHash: String): Boolean

    suspend fun resumeTransfer(infoHash: String): Boolean

    suspend fun cancelTransfer(infoHash: String, deleteFiles: Boolean = false): Boolean

    suspend fun setSequentialPiecePriority(infoHash: String, enabled: Boolean): Boolean

    fun observeTransferStates(): StateFlow<Map<String, TorrentTransferSnapshot>>

    suspend fun openProgressiveReadHandle(
        infoHash: String,
        fileIndex: Int = 0,
        minStartBufferBytes: Long = 2L * 1024L * 1024L
    ): ProgressiveReadHandle?

    fun isRangeBuffered(infoHash: String, byteOffset: Long, byteLength: Long): Boolean

    fun closeResources()
}
