package com.emptysol.aeroplayer

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.ui.viewmodel.MainViewModel
import com.emptysol.aeroplayer.util.VideoPointDetector
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PlayerStabilityTest {

    @Test
    fun resetExoPlayer_incrementsGenerationAndEnablesSoftwarePreference() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = MainViewModel(app)
        try {
            val initialGen = vm.exoPlayerGeneration.value
            vm.lastLoadedPlayerUri = "content://media/external/video/media/99"
            vm.lastLoadedEngineType = "ExoPlayer"

            vm.resetExoPlayer(preferSoftwareVideoDecoder = true)

            assertEquals(initialGen + 1, vm.exoPlayerGeneration.value)
            assertTrue(vm.preferSoftwareVideoDecoder.value)
            assertTrue(vm.isExoInitialized)
            assertNull(vm.lastLoadedPlayerUri)
            assertNull(vm.lastLoadedEngineType)

            vm.releaseVideoDecodersOnExit()
            assertFalse(vm.isPlaying.value)
        } finally {
            // Ensure background threads/players are released cleanly
            vm.releaseVideoDecodersOnExit()
        }
    }

    @Test
    fun probeVideoMetadataChapters_invalidSourceReturnsEmptyWithoutThrowing() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val chapters = VideoPointDetector.probeVideoMetadataChapters(
            context = app,
            uriString = "file:///nonexistent/path/video_missing.mp4",
            durationMs = 120_000L,
            path = "/nonexistent/path/video_missing.mp4"
        )
        assertTrue(chapters.isEmpty())
    }
}
