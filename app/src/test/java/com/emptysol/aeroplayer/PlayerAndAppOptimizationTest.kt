package com.emptysol.aeroplayer

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.player.AdaptiveBufferPolicy
import com.emptysol.aeroplayer.player.ExoStreamCacheHolder
import com.emptysol.aeroplayer.player.NetworkLinkTier
import com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy
import com.emptysol.aeroplayer.ui.viewmodel.MainViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PlayerAndAppOptimizationTest {

    @Test
    fun adaptiveBufferPolicy_scalesStartupAndCachingByNetworkTierAndBatterySaver() {
        val wifiProfile = AdaptiveBufferPolicy.resolveProfile(NetworkLinkTier.WIFI_UNMETERED, batterySaverEnabled = false)
        val cellProfile = AdaptiveBufferPolicy.resolveProfile(NetworkLinkTier.CELLULAR_STANDARD, batterySaverEnabled = false)
        val saverProfile = AdaptiveBufferPolicy.resolveProfile(NetworkLinkTier.WIFI_UNMETERED, batterySaverEnabled = true)

        assertTrue("Wi-Fi should start faster than Cellular", wifiProfile.bufferForPlaybackMs < cellProfile.bufferForPlaybackMs)
        assertTrue("Cellular should use larger VLC network cache than Wi-Fi", cellProfile.vlcNetworkCachingMs > wifiProfile.vlcNetworkCachingMs)
        assertTrue("Battery Saver should cap max buffer to save radio/RAM", saverProfile.maxBufferMs < wifiProfile.maxBufferMs)
        assertTrue("Battery Saver should cap adaptive resolution to 720p", saverProfile.capResolutionTo720p)
        assertFalse("Normal Wi-Fi should not cap adaptive resolution", wifiProfile.capResolutionTo720p)
    }

    @Test
    fun zeroCopySurfacePolicy_onlyActivatesWhenEnabledAndNoComposeTransformsActive() {
        assertFalse(
            ZeroCopySurfacePolicy.shouldUseZeroCopySurface(
                preferenceEnabled = false,
                videoScale = 1.0f,
                rotateAngle = 0f,
                hasActiveColorGrading = false,
                isPipOrPopup = false
            )
        )
        assertTrue(
            ZeroCopySurfacePolicy.shouldUseZeroCopySurface(
                preferenceEnabled = true,
                videoScale = 1.0f,
                rotateAngle = 0f,
                hasActiveColorGrading = false,
                isPipOrPopup = false
            )
        )
        assertFalse(
            "Pinch-zoom must fall back to TextureView",
            ZeroCopySurfacePolicy.shouldUseZeroCopySurface(
                preferenceEnabled = true,
                videoScale = 1.5f,
                rotateAngle = 0f,
                hasActiveColorGrading = false,
                isPipOrPopup = false
            )
        )
        assertFalse(
            "Rotation must fall back to TextureView",
            ZeroCopySurfacePolicy.shouldUseZeroCopySurface(
                preferenceEnabled = true,
                videoScale = 1.0f,
                rotateAngle = 90f,
                hasActiveColorGrading = false,
                isPipOrPopup = false
            )
        )
        assertFalse(
            "Cinema Pro color grading must fall back to TextureView",
            ZeroCopySurfacePolicy.shouldUseZeroCopySurface(
                preferenceEnabled = true,
                videoScale = 1.0f,
                rotateAngle = 0f,
                hasActiveColorGrading = true,
                isPipOrPopup = false
            )
        )
        assertFalse(
            "PiP/Popup must fall back to TextureView",
            ZeroCopySurfacePolicy.shouldUseZeroCopySurface(
                preferenceEnabled = true,
                videoScale = 1.0f,
                rotateAngle = 0f,
                hasActiveColorGrading = false,
                isPipOrPopup = true
            )
        )
    }

    @Test
    fun zeroCopySurfacePolicy_persistsToggleToSharedPreferences() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        ZeroCopySurfacePolicy.setEnabled(context, true)
        assertTrue(ZeroCopySurfacePolicy.isEnabledFlow.value)
        ZeroCopySurfacePolicy.setEnabled(context, false)
        assertFalse(ZeroCopySurfacePolicy.isEnabledFlow.value)
    }

    @Test
    fun exoStreamCacheHolder_buildsResilientDataSourceFactory() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val factory = ExoStreamCacheHolder.buildDataSourceFactory(context)
        assertNotNull(factory)
    }

    @Test
    fun cachedPreferenceJsonLookups_returnAccurateFavoritesAndPerVideoSettings() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)

        val playlistsJson = """{"Favorites":["content://video/1","content://video/2"]}"""
        val favs1 = vm.getCachedFavoriteUris(playlistsJson)
        val favs2 = vm.getCachedFavoriteUris(playlistsJson)
        assertTrue("Expected cached HashSet reuse for identical JSON", favs1 === favs2)
        assertTrue(favs1.contains("content://video/1"))
        assertFalse(favs1.contains("content://video/99"))

        val perVideoJson = """{"content://video/1":{"playerEngine":"VLC","speed":1.25}}"""
        val obj = vm.getCachedPerVideoSettingsObject("content://video/1", perVideoJson)
        assertNotNull(obj)
        assertEquals("VLC", obj?.optString("playerEngine"))
        assertEquals(1.25, obj?.optDouble("speed") ?: 0.0, 0.001)
    }
}
