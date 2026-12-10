package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.torrent.api.TorrentTransferPhase
import com.emptysol.aeroplayer.torrent.transport.AuthorizedTorrentTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase5TorrentTransportTest {

    @Test
    fun parseAndImportAuthorizedMagnet_normalizesInfoHashAndLazyInitializesCleanly() = runBlocking {
        val transport = AuthorizedTorrentTransport(
            appContext = null,
            dispatcher = Dispatchers.Unconfined,
            delegateToNativeEngine = false
        )

        // Ensure engine is NOT initialized at construction time
        assertFalse(transport.isEngineInitialized())

        val rawMagnet = "magnet:?xt=urn:btih:08ADA5A7A6183AAE1E09D831DF6748D566095A10&dn=Sintel+2010+4K+Open+Movie&tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337&xl=104857600"
        val parsed = transport.parseMagnetUri(rawMagnet)
        assertEquals("08ada5a7a6183aae1e09d831df6748d566095a10", parsed.infoHashHex)
        assertEquals("Sintel 2010 4K Open Movie", parsed.displayName)
        assertEquals(104_857_600L, parsed.exactLengthBytes)

        val snapshot = transport.importAuthorizedMagnet(rawMagnet, sequentialPriority = true)
        assertEquals("08ada5a7a6183aae1e09d831df6748d566095a10", snapshot.infoHashHex)
        assertEquals(TorrentTransferPhase.STREAMING_SEQUENTIAL, snapshot.phase)
        assertTrue(snapshot.sequentialPiecePriority)

        val manifest = transport.fetchMetadata(snapshot.infoHashHex)
        assertNotNull(manifest)
        assertEquals(1, manifest?.files?.size)
        assertEquals(104_857_600L, manifest?.totalLengthBytes)
    }

    @Test
    fun transferLifecycleAndProgressiveReadHandle_tracksBufferReadinessAndCleanlyReleases() = runBlocking {
        val transport = AuthorizedTorrentTransport(
            appContext = null,
            dispatcher = Dispatchers.Unconfined,
            delegateToNativeEngine = false
        )
        val magnet = "magnet:?xt=urn:btih:D2474E86C95B19B8BCFDB92BC12C9D44667CFA36&dn=Tears+of+Steel+1080p&xl=52428800"
        val snap = transport.importAuthorizedMagnet(magnet, sequentialPriority = true)
        val hash = snap.infoHashHex

        // Before 2 MB buffer is reached, progressive handle is not ready for playback start
        transport.updateBufferedProgress(hash, contiguousBufferedBytes = 512 * 1024L)
        val earlyHandle = transport.openProgressiveReadHandle(hash, minStartBufferBytes = 2L * 1024L * 1024L)
        assertNotNull(earlyHandle)
        assertFalse(earlyHandle!!.isReadyForPlaybackStart)
        assertFalse(transport.isRangeBuffered(hash, byteOffset = 1024 * 1024L, byteLength = 512 * 1024L))

        // Once 4 MB is buffered sequentially, progressive handle becomes ready and range check passes
        transport.updateBufferedProgress(hash, contiguousBufferedBytes = 4L * 1024L * 1024L)
        val readyHandle = transport.openProgressiveReadHandle(hash, minStartBufferBytes = 2L * 1024L * 1024L)
        assertTrue(readyHandle!!.isReadyForPlaybackStart)
        assertTrue(transport.isRangeBuffered(hash, byteOffset = 1024 * 1024L, byteLength = 2L * 1024L * 1024L))

        // Pause / Resume / Sequential toggle / Cancel lifecycle
        assertTrue(transport.pauseTransfer(hash))
        assertEquals(TorrentTransferPhase.PAUSED, transport.observeTransferStates().value[hash]?.phase)

        assertTrue(transport.setSequentialPiecePriority(hash, enabled = false))
        assertTrue(transport.resumeTransfer(hash))
        assertEquals(TorrentTransferPhase.DOWNLOADING, transport.observeTransferStates().value[hash]?.phase)

        transport.closeResources()
        assertEquals(TorrentTransferPhase.PAUSED, transport.observeTransferStates().value[hash]?.phase)

        assertTrue(transport.cancelTransfer(hash, deleteFiles = true))
        assertNull(transport.observeTransferStates().value[hash])
    }
}
