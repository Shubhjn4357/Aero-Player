package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.domain.model.ReleaseItem
import com.emptysol.aeroplayer.playback.api.PlaybackEngineBackend
import com.emptysol.aeroplayer.playback.api.PlaybackSeekStatus
import com.emptysol.aeroplayer.playback.api.PlaybackTransportMode
import com.emptysol.aeroplayer.playback.router.PlaybackRouter
import com.emptysol.aeroplayer.torrent.transport.AuthorizedTorrentTransport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase6PlaybackRouterTest {

    @Test
    fun capabilityRouter_selectsMedia3ForStandardStreamsAndLibVlcForHeavyCodecsOrFallback() = runBlocking {
        val router = PlaybackRouter()

        val standardMp4 = ReleaseItem(
            id = "rel_mp4",
            mediaId = "media_sintel",
            infoHash = null,
            sourceId = "blender_studio",
            title = "Sintel.2010.1080p.MP4.H264.AAC",
            season = null,
            episode = null,
            quality = "1080p",
            container = "MP4",
            codec = "H.264",
            audio = "AAC",
            fileSize = null,
            streamUrl = "https://archive.org/download/Sintel/sintel-2048-surround.mp4"
        )
        val mp4Decision = router.resolveRoute("media_sintel", "Sintel", standardMp4)
        assertEquals(PlaybackEngineBackend.MEDIA3_EXOPLAYER, mp4Decision.backend)
        assertEquals(PlaybackTransportMode.DIRECT_HTTP_OR_HLS, mp4Decision.transportMode)

        val heavyTrueHdMkv = ReleaseItem(
            id = "rel_truehd",
            mediaId = "media_tos",
            infoHash = null,
            sourceId = "blender_studio",
            title = "Tears.of.Steel.2160p.MKV.HEVC.TrueHD.Atmos",
            season = null,
            episode = null,
            quality = "2160p",
            container = "MKV",
            codec = "H.265",
            audio = "TrueHD Atmos",
            fileSize = null,
            streamUrl = "https://archive.org/download/tears_of_steel/tos_2160p_truehd.mkv"
        )
        val vlcDecision = router.resolveRoute("media_tos", "Tears of Steel", heavyTrueHdMkv)
        assertEquals(PlaybackEngineBackend.LIBVLC_ENGINE, vlcDecision.backend)

        // Open on Media3, preserve resume position + audio/subtitle tracks, and test fallback to libVLC
        router.recordPlaybackHistory("media_sintel", positionMs = 45_000L, durationMs = 888_000L)
        assertTrue(router.openMedia(mp4Decision, durationHintMs = 888_000L))
        assertEquals(45_000L, router.observePlaybackSession().value.currentPositionMs)

        assertTrue(router.selectAudioTrack("audio_en_51"))
        assertTrue(router.selectSubtitleTrack("sub_en_srt"))
        assertEquals("audio_en_51", router.observePlaybackSession().value.selectedAudioTrackId)
        assertEquals("sub_en_srt", router.observePlaybackSession().value.selectedSubtitleTrackId)

        assertTrue(router.fallbackToLibVlcOnError())
        assertEquals(PlaybackEngineBackend.LIBVLC_ENGINE, router.observePlaybackSession().value.activeBackend)
    }

    @Test
    fun progressiveTorrentBridge_checksPieceBufferBeforeSeekingAndPreservesHistoryOnRelease() = runBlocking {
        val transport = AuthorizedTorrentTransport(
            appContext = null,
            dispatcher = Dispatchers.Unconfined,
            delegateToNativeEngine = false
        )
        val router = PlaybackRouter(torrentTransport = transport)

        val magnet = "magnet:?xt=urn:btih:08ADA5A7A6183AAE1E09D831DF6748D566095A10&dn=Sintel+4K&xl=100000000"
        val release = ReleaseItem(
            id = "rel_torrent",
            mediaId = "media_sintel_4k",
            infoHash = "08ada5a7a6183aae1e09d831df6748d566095a10",
            sourceId = "user_magnet_import",
            title = "Sintel.2010.2160p.AV1.FLAC.mkv",
            season = null,
            episode = null,
            quality = "2160p",
            magnetOrTorrentUrl = magnet,
            container = "MKV",
            codec = "AV1",
            audio = "FLAC",
            fileSize = 100_000_000L
        )

        val initialDecision = router.resolveRoute("media_sintel_4k", "Sintel 4K", release)
        assertEquals(PlaybackTransportMode.AUTHORIZED_TORRENT_PROGRESSIVE, initialDecision.transportMode)
        assertFalse(initialDecision.isReadyToStartImmediately)

        transport.updateBufferedProgress(
            infoHash = "08ada5a7a6183aae1e09d831df6748d566095a10",
            contiguousBufferedBytes = 20_000_000L,
            totalBytes = 100_000_000L
        )
        val readyDecision = router.resolveRoute("media_sintel_4k", "Sintel 4K", release)
        assertTrue(readyDecision.isReadyToStartImmediately)
        assertTrue(router.openMedia(readyDecision, durationHintMs = 1_000_000L))

        val bufferedSeek = router.seekTo(100_000L)
        assertEquals(PlaybackSeekStatus.SEEK_APPLIED, bufferedSeek.status)
        assertFalse(router.observePlaybackSession().value.isBufferingTorrentPieces)

        val unbufferedSeek = router.seekTo(800_000L)
        assertEquals(PlaybackSeekStatus.WAITING_FOR_TORRENT_PIECES, unbufferedSeek.status)
        assertTrue(router.observePlaybackSession().value.isBufferingTorrentPieces)

        router.release()
        assertEquals(800_000L, router.getSavedResumePosition("media_sintel_4k"))
    }
}
