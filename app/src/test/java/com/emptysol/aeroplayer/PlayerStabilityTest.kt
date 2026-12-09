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

    @Test
    fun openSubtitlesHasher_storageCleaner_andPrivateVault_workAccurately() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val tempDir = kotlin.io.path.createTempDirectory("aero_vault_hash_test").toFile()
        try {
            // 1. OpenSubtitles 64-bit movie hash & sibling subtitle matching
            val videoFile = java.io.File(tempDir, "BigBuckBunny.1080p.mp4")
            videoFile.writeBytes(ByteArray(140_000) { (it * 17 and 0xFF).toByte() })
            val subFile = java.io.File(tempDir, "BigBuckBunny.1080p.srt")
            subFile.writeText("1\n00:00:01,000 --> 00:00:03,000\nHello Aero Player\n")

            val hash = com.emptysol.aeroplayer.util.OpenSubtitlesHasher.computeHash(videoFile)
            assertEquals(16, hash?.length)
            val matchedSubs = com.emptysol.aeroplayer.util.OpenSubtitlesHasher.findMatchingLocalSubtitles(videoFile)
            assertEquals(1, matchedSubs.size)
            assertEquals(subFile.name, matchedSubs.first().name)

            // 2. Storage Cleaner duplicate & large file detection
            val sampleItems = listOf(
                com.emptysol.aeroplayer.data.database.MediaEntity(
                    uriString = "file:///storage/MovieA.mp4",
                    title = "MovieA.mp4",
                    artist = "Unknown",
                    album = "Videos",
                    duration = 60_000L,
                    size = 80L * 1024L * 1024L,
                    isVideo = true,
                    dateAdded = 100L,
                    path = "/storage/MovieA.mp4",
                    mimeType = "video/mp4"
                ),
                com.emptysol.aeroplayer.data.database.MediaEntity(
                    uriString = "file:///storage/MovieA (1).mp4",
                    title = "MovieA (1).mp4",
                    artist = "Unknown",
                    album = "Videos",
                    duration = 60_000L,
                    size = 80L * 1024L * 1024L,
                    isVideo = true,
                    dateAdded = 200L,
                    path = "/storage/MovieA (1).mp4",
                    mimeType = "video/mp4"
                )
            )
            val report = com.emptysol.aeroplayer.util.StorageCleanerAnalyzer.analyze(sampleItems)
            assertEquals(1, report.duplicateGroups.size)
            assertEquals(80L * 1024L * 1024L, report.totalDuplicateReclaimableBytes)
            assertEquals(2, report.largeFiles.size)

            // 3. Private PIN Vault
            assertTrue(com.emptysol.aeroplayer.util.PrivateVaultManager.verifyOrSetPin(app, "2619"))
            assertFalse(com.emptysol.aeroplayer.util.PrivateVaultManager.verifyOrSetPin(app, "0000"))
            val afterAdd = com.emptysol.aeroplayer.util.PrivateVaultManager.toggleVaultUri(app, "file:///storage/MovieA.mp4")
            assertTrue(afterAdd.contains("file:///storage/MovieA.mp4"))
        } finally {
            tempDir.deleteRecursively()
        }
    }
}
