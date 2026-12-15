package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.player.subtitle.UnifiedSubtitleEngine
import com.emptysol.aeroplayer.service.AeroVpnService
import com.emptysol.aeroplayer.torrent.TorrentEngineManager
import com.emptysol.aeroplayer.ui.navigation.AeroRoute
import com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy
import com.emptysol.aeroplayer.util.sanitizeDownloadFileName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream

@OptIn(ExperimentalCoroutinesApi::class)
class SeniorAuditFixesTest {

    @Test
    fun notificationDeepLinksWorkEvenWhenIntentActionIsNull() {
        val torrentTarget = IntentDeepLinkPolicy.classify(
            action = null,
            dataUri = null,
            streamUri = null,
            mimeType = null,
            openTabExtra = "Torrents",
            openTorrentVpnExtra = false,
            navigateToPlayerExtra = false
        )
        assertEquals(
            IntentDeepLinkPolicy.DeepLinkTarget.OpenScreen(AeroRoute.TORRENTS, "DOWNLOADS"),
            torrentTarget
        )

        val vpnTarget = IntentDeepLinkPolicy.classify(
            action = null,
            dataUri = null,
            streamUri = null,
            mimeType = null,
            openTabExtra = null,
            openTorrentVpnExtra = true,
            navigateToPlayerExtra = false
        )
        assertEquals(
            IntentDeepLinkPolicy.DeepLinkTarget.OpenScreen(AeroRoute.VPN_MANAGER, null),
            vpnTarget
        )

        val playerTarget = IntentDeepLinkPolicy.classify(
            action = null,
            dataUri = null,
            streamUri = null,
            mimeType = null,
            openTabExtra = null,
            openTorrentVpnExtra = false,
            navigateToPlayerExtra = true
        )
        assertEquals(
            IntentDeepLinkPolicy.DeepLinkTarget.OpenScreen(AeroRoute.PLAYER, null),
            playerTarget
        )
    }

    @Test
    fun signedTorrentUrlsWithQueryStringRouteToTorrentEngine() {
        val target = IntentDeepLinkPolicy.classify(
            action = "android.intent.action.VIEW",
            dataUri = "https://example.org/files/bbb.torrent?token=abc123&dl=1",
            streamUri = null,
            mimeType = null,
            openTabExtra = null,
            openTorrentVpnExtra = false,
            navigateToPlayerExtra = false
        )
        assertTrue(target is IntentDeepLinkPolicy.DeepLinkTarget.OpenTorrentInput)
    }

    @Test
    fun pipEligibilityRequiresActivePlayerRouteAndVideoNotAudioOnly() {
        assertTrue(
            IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
                currentRoute = AeroRoute.PLAYER,
                isAudioOnly = false,
                hasPlayingItem = true,
                isVideo = true,
                isPlaying = true,
                backgroundMode = "LAUNCH_PIP_MODE"
            )
        )
        // Must not enter PiP after backing out of PlayerScreen
        assertFalse(
            IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
                currentRoute = AeroRoute.MAIN,
                isAudioOnly = false,
                hasPlayingItem = true,
                isVideo = true,
                isPlaying = true,
                backgroundMode = "LAUNCH_PIP_MODE"
            )
        )
        // Must not enter PiP in audio-only playback mode
        assertFalse(
            IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
                currentRoute = AeroRoute.PLAYER,
                isAudioOnly = true,
                hasPlayingItem = true,
                isVideo = true,
                isPlaying = true,
                backgroundMode = "LAUNCH_PIP_MODE"
            )
        )
    }

    @Test
    fun vpnTunnelOwnershipRejectsStaleTokensAcrossRestarts() {
        assertTrue(
            AeroVpnService.isSameActiveTunnel(
                serviceActive = true,
                activeToken = 2L,
                expectedToken = 2L,
                sameDescriptor = true
            )
        )
        assertFalse(
            AeroVpnService.isSameActiveTunnel(
                serviceActive = true,
                activeToken = 3L,
                expectedToken = 2L,
                sameDescriptor = true
            )
        )
        assertFalse(
            AeroVpnService.isSameActiveTunnel(
                serviceActive = true,
                activeToken = 0L,
                expectedToken = 2L,
                sameDescriptor = true
            )
        )
        assertFalse(
            AeroVpnService.isSameActiveTunnel(
                serviceActive = true,
                activeToken = 2L,
                expectedToken = 2L,
                sameDescriptor = false
            )
        )
    }

    @Test
    fun sanitizeDownloadFileNameNeutralizesTraversalQueryAndLongNames() {
        assertEquals(
            "episode_01.mkv",
            sanitizeDownloadFileName("https://cdn.example.com/media/episode_01.mkv?token=999#pos=10", 123L)
        )
        val traversal = sanitizeDownloadFileName("https://cdn.example.com/../../etc/passwd?a=1", 123L)
        assertFalse(traversal.contains("/"))
        assertFalse(traversal.contains(".."))

        val longName = sanitizeDownloadFileName(
            "https://cdn.example.com/" + "a".repeat(160) + ".mp4",
            123L
        )
        assertTrue(longName.length <= 120)
        assertTrue(longName.endsWith(".mp4"))

        assertEquals(
            "download_777",
            sanitizeDownloadFileName("https://cdn.example.com/", 777L)
        )
    }

    @Test
    fun torrentBoundedReaderAcceptsWithinLimitAndRejectsOversizedStreams() {
        val smallPayload = byteArrayOf(1, 2, 3, 4, 5)
        val read = TorrentEngineManager.readBoundedBytes(ByteArrayInputStream(smallPayload), maxBytes = 10)
        assertArrayEquals(smallPayload, read)

        var threw = false
        try {
            TorrentEngineManager.readBoundedBytes(ByteArrayInputStream(ByteArray(32)), maxBytes = 16)
        } catch (e: IllegalStateException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test
    fun unifiedSubtitleEngineClearsSecondaryAndGuardsGeneration() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val scope = CoroutineScope(dispatcher + SupervisorJob())
        val engine = UnifiedSubtitleEngine(scope = scope)
        try {
            val srt = """
                1
                00:00:01,000 --> 00:00:05,000
                Hello World
            """.trimIndent()
            engine.loadSecondarySubtitleText(srt, formatHint = "srt", trackName = "Sec 1")
            engine.clearSecondarySubtitle()
            advanceUntilIdle()

            assertFalse(engine.hasSecondaryCues())
            assertEquals(null, engine.state.value.secondaryTrack)
        } finally {
            scope.cancel()
        }
    }
}
