package com.emptysol.aeroplayer

import androidx.media3.common.MimeTypes
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy
import com.emptysol.aeroplayer.torrent.VpnAndCyberGhostHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlaybackReliabilityAndNetworkLagTest {

    @Test
    fun sanitizeRestoredVolume_recoversFromStaleMuteOrLibVlcUninitializedMinusOne() {
        assertEquals(1.0f, PlaybackReliabilityPolicy.sanitizeRestoredVolume(-0.01f), 0.001f)
        assertEquals(1.0f, PlaybackReliabilityPolicy.sanitizeRestoredVolume(0f), 0.001f)
        assertEquals(1.0f, PlaybackReliabilityPolicy.sanitizeRestoredVolume(Float.NaN), 0.001f)
        assertEquals(0.75f, PlaybackReliabilityPolicy.sanitizeRestoredVolume(0.75f), 0.001f)
        assertEquals(1.0f, PlaybackReliabilityPolicy.sanitizeRestoredVolume(1.5f), 0.001f)
    }

    @Test
    fun isPersistableVolume_rejectsZeroAndNegativeTransientReadings() {
        assertFalse(PlaybackReliabilityPolicy.isPersistableVolume(-0.01f))
        assertFalse(PlaybackReliabilityPolicy.isPersistableVolume(0f))
        assertFalse(PlaybackReliabilityPolicy.isPersistableVolume(Float.NaN))
        assertTrue(PlaybackReliabilityPolicy.isPersistableVolume(0.5f))
        assertTrue(PlaybackReliabilityPolicy.isPersistableVolume(1.0f))
    }

    @Test
    fun mapVlcAudioOutputModule_usesAndroidAudioTrackAndSkipsOverrideForAutomatic() {
        assertNull(PlaybackReliabilityPolicy.mapVlcAudioOutputModule("Automatic"))
        assertNull(PlaybackReliabilityPolicy.mapVlcAudioOutputModule(""))
        assertEquals("android_audiotrack", PlaybackReliabilityPolicy.mapVlcAudioOutputModule("AudioTrack"))
        assertEquals("opensles_android", PlaybackReliabilityPolicy.mapVlcAudioOutputModule("OpenSL ES"))
        assertEquals("aaudio", PlaybackReliabilityPolicy.mapVlcAudioOutputModule("AAudio"))
    }

    @Test
    fun buildResilientLibVlcOptions_excludesFrameFreezeAndClockJitterZeroFlags() {
        val hwOptions = PlaybackReliabilityPolicy.buildResilientLibVlcOptions(
            forceSoftwareDecoder = false,
            subtitleEncoding = "UTF-8"
        )
        assertFalse(hwOptions.contains("--no-drop-late-frames"))
        assertFalse(hwOptions.contains("--no-skip-frames"))
        assertFalse(hwOptions.contains("--clock-jitter=0"))
        assertTrue(hwOptions.contains("--drop-late-frames"))
        assertTrue(hwOptions.contains("--skip-frames"))
        assertFalse(hwOptions.contains("--codec=avcodec,all"))

        val swOptions = PlaybackReliabilityPolicy.buildResilientLibVlcOptions(
            forceSoftwareDecoder = true,
            subtitleEncoding = ""
        )
        assertTrue(swOptions.contains("--codec=avcodec,all"))
        assertTrue(swOptions.contains("--subsdec-encoding=UTF-8"))
    }

    @Test
    fun resolveExplicitExoMimeType_onlyForcesAdaptiveManifests() {
        assertEquals(
            MimeTypes.APPLICATION_M3U8,
            PlaybackReliabilityPolicy.resolveExplicitExoMimeType(null, "https://cdn.example.com/live/master.m3u8?token=abc", null)
        )
        assertEquals(
            MimeTypes.APPLICATION_MPD,
            PlaybackReliabilityPolicy.resolveExplicitExoMimeType(null, "https://cdn.example.com/vod/stream.mpd", null)
        )
        assertEquals(
            MimeTypes.APPLICATION_SS,
            PlaybackReliabilityPolicy.resolveExplicitExoMimeType(null, "https://cdn.example.com/video.ism", null)
        )
        // Progressive containers must return null so Media3 extractors sniff container bytes accurately
        assertNull(PlaybackReliabilityPolicy.resolveExplicitExoMimeType("video/mp4", "https://cdn.example.com/movie.mkv", null))
        assertNull(PlaybackReliabilityPolicy.resolveExplicitExoMimeType("video/x-matroska", "content://media/external/video/12", "/storage/emulated/0/Movies/ep1.mkv"))
    }

    @Test
    fun hardwareAccelerationPreferences_correctlyControlSoftwareDecoderSelection() {
        assertTrue(PlaybackReliabilityPolicy.shouldPreferSoftwareVideoDecoder("Disabled", forceFallback = false))
        assertTrue(PlaybackReliabilityPolicy.shouldPreferSoftwareVideoDecoder("Automatic", forceFallback = true))
        assertFalse(PlaybackReliabilityPolicy.shouldPreferSoftwareVideoDecoder("Full", forceFallback = false))
        assertFalse(PlaybackReliabilityPolicy.shouldUseVlcHardwareDecoding("Disabled"))
        assertTrue(PlaybackReliabilityPolicy.shouldUseVlcHardwareDecoding("Automatic"))
    }

    @Test
    fun vpnAddOnCache_reusesResultWithinTtlAndInvalidatesOnReset() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        VpnAndCyberGhostHelper.invalidateAddOnCache()
        val first = VpnAndCyberGhostHelper.getAvailableAddOnVpns(context)
        val second = VpnAndCyberGhostHelper.getAvailableAddOnVpns(context)
        assertTrue("Expected cached list instance to be reused within TTL", first === second)

        VpnAndCyberGhostHelper.invalidateAddOnCache()
        val refreshed = VpnAndCyberGhostHelper.getAvailableAddOnVpns(context)
        assertEquals(first.size, refreshed.size)
    }
}
