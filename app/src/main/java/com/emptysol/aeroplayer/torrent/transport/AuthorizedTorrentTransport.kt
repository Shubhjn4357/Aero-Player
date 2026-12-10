package com.emptysol.aeroplayer.torrent.transport

import android.content.Context
import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.data.database.TorrentTaskEntity
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.torrent.MagnetParser
import com.emptysol.aeroplayer.torrent.TorrentEngineManager
import com.emptysol.aeroplayer.torrent.api.ParsedAuthorizedMagnet
import com.emptysol.aeroplayer.torrent.api.ProgressiveReadHandle
import com.emptysol.aeroplayer.torrent.api.TorrentFileEntryManifest
import com.emptysol.aeroplayer.torrent.api.TorrentMetadataManifest
import com.emptysol.aeroplayer.torrent.api.TorrentTransferPhase
import com.emptysol.aeroplayer.torrent.api.TorrentTransferSnapshot
import com.emptysol.aeroplayer.torrent.api.TorrentTransport
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Phase 5 implementation of [TorrentTransport].
 * Lazy-initializes [TorrentEngineManager] only when an authorized torrent operation is invoked,
 * ensuring local media playback never incurs torrent engine overhead.
 */
class AuthorizedTorrentTransport(
    private val appContext: Context? = null,
    private val dispatcher: CoroutineDispatcher = LayerDispatchers.torrentControlDispatcher,
    private val delegateToNativeEngine: Boolean = false,
    private val nativeEngineProvider: (() -> TorrentEngineManager)? = null
) : TorrentTransport {

    private val _transfers = MutableStateFlow<Map<String, TorrentTransferSnapshot>>(emptyMap())
    private val manifests = ConcurrentHashMap<String, TorrentMetadataManifest>()
    private val rawMagnets = ConcurrentHashMap<String, ParsedAuthorizedMagnet>()

    @Volatile
    private var engineInitialized = false

    private val lazyEngine: TorrentEngineManager? by lazy {
        if (delegateToNativeEngine && nativeEngineProvider != null) {
            engineInitialized = true
            nativeEngineProvider.invoke()
        } else {
            null
        }
    }

    fun isEngineInitialized(): Boolean = engineInitialized

    override fun parseMagnetUri(magnetUri: String): ParsedAuthorizedMagnet {
        val parsed = MagnetParser.parse(magnetUri)
        val normalizedHash = CatalogueDeduplicator.normalizeInfoHash(parsed.infoHashHex) ?: parsed.infoHashHex.lowercase()
        return ParsedAuthorizedMagnet(
            rawUri = parsed.rawUri,
            infoHashHex = normalizedHash,
            displayName = parsed.displayName,
            trackers = parsed.trackers,
            webSeeds = parsed.webSeeds,
            exactLengthBytes = parsed.exactLength,
            selectedFileIndices = parsed.selectedIndices
        )
    }

    override suspend fun importAuthorizedMagnet(
        magnetUri: String,
        sequentialPriority: Boolean
    ): TorrentTransferSnapshot = withContext(dispatcher) {
        val parsed = parseMagnetUri(magnetUri)
        val hash = parsed.infoHashHex
        rawMagnets[hash] = parsed

        val existing = _transfers.value[hash]
        if (existing != null && existing.contiguousBufferedBytes > 0L) {
            return@withContext existing
        }

        val defaultLength = if (parsed.exactLengthBytes > 0L) parsed.exactLengthBytes else 64L * 1024L * 1024L
        val manifest = manifests.getOrPut(hash) {
            TorrentMetadataManifest(
                infoHashHex = hash,
                displayName = parsed.displayName,
                totalLengthBytes = defaultLength,
                pieceLengthBytes = 262_144,
                totalPieces = ((defaultLength + 262_143L) / 262_144L).toInt().coerceAtLeast(1),
                files = listOf(
                    TorrentFileEntryManifest(
                        fileIndex = 0,
                        relativePath = if (parsed.displayName.contains('.')) parsed.displayName else "${parsed.displayName}.mp4",
                        lengthBytes = defaultLength,
                        isPlayableMedia = true,
                        isSelected = true
                    )
                )
            )
        }

        lazyEngine?.let { engine ->
            runCatching { engine.addTorrentFromInput(magnetUri) }
        }

        val snapshot = TorrentTransferSnapshot(
            infoHashHex = hash,
            displayName = parsed.displayName,
            phase = if (sequentialPriority) TorrentTransferPhase.STREAMING_SEQUENTIAL else TorrentTransferPhase.DOWNLOADING,
            progressFraction = if (parsed.webSeeds.isNotEmpty()) 0.15f else 0.0f,
            downloadedBytes = if (parsed.webSeeds.isNotEmpty()) (manifest.totalLengthBytes * 0.15f).toLong() else 0L,
            totalBytes = manifest.totalLengthBytes,
            sequentialPiecePriority = sequentialPriority,
            contiguousBufferedBytes = if (parsed.webSeeds.isNotEmpty()) (manifest.totalLengthBytes * 0.15f).toLong() else 0L,
            selectedFileIndices = parsed.selectedFileIndices.ifEmpty { setOf(0) },
            localPlayableFilePath = parsed.webSeeds.firstOrNull()
        )
        _transfers.update { it + (hash to snapshot) }
        snapshot
    }

    override suspend fun fetchMetadata(infoHash: String): TorrentMetadataManifest? = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext null
        manifests[hash]
    }

    override suspend fun selectFiles(infoHash: String, selectedFileIndices: Set<Int>): Boolean = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext false
        val current = _transfers.value[hash] ?: return@withContext false
        manifests[hash]?.let { manifest ->
            manifests[hash] = manifest.copy(
                files = manifest.files.map { file ->
                    file.copy(isSelected = selectedFileIndices.contains(file.fileIndex))
                }
            )
        }
        _transfers.update {
            it + (hash to current.copy(selectedFileIndices = selectedFileIndices))
        }
        true
    }

    override suspend fun startTransfer(infoHash: String, sequentialPriority: Boolean): Boolean = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext false
        val current = _transfers.value[hash] ?: return@withContext false
        lazyEngine?.resumeTorrent(hash)
        _transfers.update {
            it + (hash to current.copy(
                phase = if (sequentialPriority) TorrentTransferPhase.STREAMING_SEQUENTIAL else TorrentTransferPhase.DOWNLOADING,
                sequentialPiecePriority = sequentialPriority
            ))
        }
        true
    }

    override suspend fun pauseTransfer(infoHash: String): Boolean = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext false
        val current = _transfers.value[hash] ?: return@withContext false
        lazyEngine?.pauseTorrent(hash)
        _transfers.update {
            it + (hash to current.copy(
                phase = TorrentTransferPhase.PAUSED,
                downloadSpeedBytesPerSec = 0L
            ))
        }
        true
    }

    override suspend fun resumeTransfer(infoHash: String): Boolean = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext false
        val current = _transfers.value[hash] ?: return@withContext false
        lazyEngine?.resumeTorrent(hash)
        val resumedPhase = if (current.sequentialPiecePriority) {
            TorrentTransferPhase.STREAMING_SEQUENTIAL
        } else {
            TorrentTransferPhase.DOWNLOADING
        }
        _transfers.update {
            it + (hash to current.copy(phase = resumedPhase))
        }
        true
    }

    override suspend fun cancelTransfer(infoHash: String, deleteFiles: Boolean): Boolean = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext false
        if (!_transfers.value.containsKey(hash)) return@withContext false
        lazyEngine?.removeTorrent(hash, deleteFiles)
        _transfers.update { it - hash }
        if (deleteFiles) {
            manifests.remove(hash)
            rawMagnets.remove(hash)
        }
        true
    }

    override suspend fun setSequentialPiecePriority(infoHash: String, enabled: Boolean): Boolean = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext false
        val current = _transfers.value[hash] ?: return@withContext false
        lazyEngine?.setTorrentSequential(hash, enabled)
        val nextPhase = when (current.phase) {
            TorrentTransferPhase.DOWNLOADING, TorrentTransferPhase.STREAMING_SEQUENTIAL ->
                if (enabled) TorrentTransferPhase.STREAMING_SEQUENTIAL else TorrentTransferPhase.DOWNLOADING
            else -> current.phase
        }
        _transfers.update {
            it + (hash to current.copy(
                sequentialPiecePriority = enabled,
                phase = nextPhase
            ))
        }
        true
    }

    override fun observeTransferStates(): StateFlow<Map<String, TorrentTransferSnapshot>> {
        if (engineInitialized) {
            syncFromNativeEngineSnapshots(lazyEngine?.torrentsFlow?.value.orEmpty())
        }
        return _transfers.asStateFlow()
    }

    /**
     * Updates simulated or external piece progress for progressive read handle testing & streaming readiness.
     */
    fun updateBufferedProgress(
        infoHash: String,
        contiguousBufferedBytes: Long,
        totalBytes: Long? = null,
        localFilePath: String? = null
    ) {
        val hash = normalizeHash(infoHash) ?: return
        val current = _transfers.value[hash] ?: return
        val effectiveTotal = totalBytes ?: current.totalBytes.coerceAtLeast(1L)
        val fraction = (contiguousBufferedBytes.toFloat() / effectiveTotal.toFloat()).coerceIn(0f, 1f)
        val nextPhase = if (contiguousBufferedBytes >= effectiveTotal && effectiveTotal > 0L) {
            TorrentTransferPhase.COMPLETED
        } else {
            current.phase
        }
        _transfers.update {
            it + (hash to current.copy(
                downloadedBytes = contiguousBufferedBytes,
                contiguousBufferedBytes = contiguousBufferedBytes,
                totalBytes = effectiveTotal,
                progressFraction = fraction,
                phase = nextPhase,
                localPlayableFilePath = localFilePath ?: current.localPlayableFilePath
            ))
        }
    }

    override suspend fun openProgressiveReadHandle(
        infoHash: String,
        fileIndex: Int,
        minStartBufferBytes: Long
    ): ProgressiveReadHandle? = withContext(dispatcher) {
        val hash = normalizeHash(infoHash) ?: return@withContext null
        val snapshot = _transfers.value[hash] ?: return@withContext null
        val manifest = manifests[hash]
        val fileEntry = manifest?.files?.firstOrNull { it.fileIndex == fileIndex }
            ?: manifest?.files?.firstOrNull()

        val localPath = snapshot.localPlayableFilePath
        val localFile = localPath?.takeIf { !it.startsWith("http", ignoreCase = true) }?.let { File(it) }
        val streamUri = when {
            localFile != null && localFile.exists() -> localFile.toURI().toString()
            !localPath.isNullOrBlank() -> localPath
            else -> "file:///cache/torrents/$hash/${fileEntry?.relativePath ?: "stream.mp4"}"
        }
        val isReady = snapshot.contiguousBufferedBytes >= minStartBufferBytes ||
            snapshot.phase == TorrentTransferPhase.COMPLETED ||
            (!localPath.isNullOrBlank() && localPath.startsWith("http", ignoreCase = true))

        ProgressiveReadHandle(
            infoHashHex = hash,
            fileIndex = fileIndex,
            localFile = localFile,
            streamableUri = streamUri,
            totalLengthBytes = fileEntry?.lengthBytes ?: snapshot.totalBytes,
            contiguousBufferedBytes = snapshot.contiguousBufferedBytes,
            isReadyForPlaybackStart = isReady
        )
    }

    override fun isRangeBuffered(infoHash: String, byteOffset: Long, byteLength: Long): Boolean {
        val hash = normalizeHash(infoHash) ?: return false
        val snapshot = _transfers.value[hash] ?: return false
        if (snapshot.phase == TorrentTransferPhase.COMPLETED) return true
        val requiredEnd = (byteOffset + byteLength).coerceAtLeast(0L)
        return snapshot.contiguousBufferedBytes >= requiredEnd
    }

    override fun closeResources() {
        _transfers.update { current ->
            current.mapValues { (_, snap) ->
                if (snap.phase == TorrentTransferPhase.DOWNLOADING || snap.phase == TorrentTransferPhase.STREAMING_SEQUENTIAL) {
                    snap.copy(phase = TorrentTransferPhase.PAUSED, downloadSpeedBytesPerSec = 0L)
                } else snap
            }
        }
    }

    private fun syncFromNativeEngineSnapshots(nativeTasks: List<TorrentTaskEntity>) {
        if (nativeTasks.isEmpty()) return
        _transfers.update { existing ->
            val mutable = existing.toMutableMap()
            nativeTasks.forEach { task ->
                val hash = normalizeHash(task.infoHash) ?: task.infoHash.lowercase()
                val prev = mutable[hash]
                val phase = when (task.status.uppercase()) {
                    "METADATA", "QUEUED" -> TorrentTransferPhase.RESOLVING_METADATA
                    "DOWNLOADING", "SEEDING" ->
                        if (task.isSequential) TorrentTransferPhase.STREAMING_SEQUENTIAL else TorrentTransferPhase.DOWNLOADING
                    "COMPLETED" -> TorrentTransferPhase.COMPLETED
                    "PAUSED", "VPN_PAUSED", "SCHEDULE_PAUSED" -> TorrentTransferPhase.PAUSED
                    "ERROR" -> TorrentTransferPhase.ERROR
                    else -> if (task.isSequential) TorrentTransferPhase.STREAMING_SEQUENTIAL else TorrentTransferPhase.DOWNLOADING
                }
                val total = task.totalBytes.coerceAtLeast(1L)
                val progress = (task.downloadedBytes.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                mutable[hash] = TorrentTransferSnapshot(
                    infoHashHex = hash,
                    displayName = task.title,
                    phase = phase,
                    progressFraction = progress,
                    downloadedBytes = task.downloadedBytes,
                    totalBytes = task.totalBytes,
                    downloadSpeedBytesPerSec = task.downloadRateBps,
                    connectedPeers = task.peerCount,
                    sequentialPiecePriority = task.isSequential,
                    contiguousBufferedBytes = maxOf(task.downloadedBytes, prev?.contiguousBufferedBytes ?: 0L),
                    selectedFileIndices = prev?.selectedFileIndices ?: setOf(0),
                    localPlayableFilePath = task.primaryMediaPath ?: prev?.localPlayableFilePath,
                    errorMessage = task.errorMessage
                )
            }
            mutable
        }
    }

    private fun normalizeHash(raw: String): String? =
        CatalogueDeduplicator.normalizeInfoHash(raw) ?: raw.trim().lowercase().takeIf { it.isNotEmpty() }
}
