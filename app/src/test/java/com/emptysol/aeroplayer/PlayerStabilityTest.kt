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

    @Test
    fun dualSubtitles_folderPlaybackMemory_andQrMatrixGenerator_workAccurately() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()

        // 1. Dual-Subtitle engine resolves primary + secondary cues simultaneously
        val subEngine = com.emptysol.aeroplayer.player.subtitle.UnifiedSubtitleEngine(
            scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)
        )
        subEngine.loadSubtitleText(
            content = "1\n00:00:01,000 --> 00:00:04,000\nPrimary Bottom English\n",
            formatHint = "primary_en.srt",
            trackName = "English"
        )
        subEngine.loadSecondarySubtitleText(
            content = "1\n00:00:01,000 --> 00:00:04,000\nSecondary Top Japanese\n",
            formatHint = "secondary_ja.srt",
            trackName = "Japanese"
        )
        // Wait for background parser coroutines
        for (i in 0 until 20) {
            if (subEngine.hasParsedCues() && subEngine.hasSecondaryCues()) break
            kotlinx.coroutines.delay(25)
        }
        subEngine.updatePosition(2_000L)
        val state = subEngine.state.value
        assertEquals(1, state.currentCues.size)
        assertEquals("Primary Bottom English", state.currentCues.first().text)
        assertEquals(1, state.secondaryCues.size)
        assertEquals("Secondary Top Japanese", state.secondaryCues.first().text)

        subEngine.clearSecondarySubtitle()
        assertTrue(subEngine.state.value.secondaryCues.isEmpty())

        // 2. Per-Folder Playback Memory persistence
        val sampleVideoPath = "/storage/emulated/0/Anime/AttackOnTitan/S01E01.mkv"
        com.emptysol.aeroplayer.util.FolderPlaybackMemoryManager.saveProfileForMedia(
            context = app,
            rawPathOrUri = sampleVideoPath,
            playbackSpeed = 1.25f,
            preferredAudioLanguage = "ja",
            subtitleDelayMs = -150L,
            nightBoostEnabled = true
        )
        val loadedProfile = com.emptysol.aeroplayer.util.FolderPlaybackMemoryManager.getProfileForMedia(
            context = app,
            pathOrUri = "/storage/emulated/0/Anime/AttackOnTitan/S01E02.mkv"
        )
        assertEquals(1.25f, loadedProfile?.playbackSpeed)
        assertEquals("ja", loadedProfile?.preferredAudioLanguage)
        assertEquals(-150L, loadedProfile?.subtitleDelayMs)
        assertEquals(true, loadedProfile?.nightBoostEnabled)

        // 3. QR Matrix Generator produces valid 29x29 grid with finder patterns
        val qrGrid = com.emptysol.aeroplayer.util.QrMatrixGenerator.generateMatrix(
            payload = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Aero",
            gridSize = 29
        )
        assertEquals(29, qrGrid.size)
        assertEquals(29, qrGrid[0].size)
        assertTrue(qrGrid[0][0]) // Top-left finder corner
        assertTrue(qrGrid[3][3]) // Top-left finder center
        assertTrue(qrGrid[0][28]) // Top-right finder corner
        assertTrue(qrGrid[28][0]) // Bottom-left finder corner
    }

    @Test
    fun subtitleDictionaryLookup_andNetworkMountListingParser_workAccurately() {
        // 1. Subtitle word tokenization & offline glossary lookup
        val tokens = com.emptysol.aeroplayer.util.SubtitleDictionaryLookup.tokenizeLine("An epic adventure awaits!")
        assertEquals(listOf("An", "epic", "adventure", "awaits!"), tokens)
        val def = com.emptysol.aeroplayer.util.SubtitleDictionaryLookup.lookupOffline("adventures,")
        assertEquals("adventures", def.word)
        assertEquals("noun", def.partOfSpeech)
        assertTrue(def.definition.contains("exciting"))

        // 2. NetworkMountManager parses both HTML Autoindex and WebDAV XML directory listings
        val sampleListing = """
            <html><body>
            <a href="../">Parent</a>
            <a href="Season%201/">Season 1/</a>
            <a href="Sintel.2010.1080p.mp4">Sintel.2010.1080p.mp4</a>
            <a href="ThemeSong.flac">ThemeSong.flac</a>
            <D:response><D:href>/movies/BigBuckBunny.mkv</D:href></D:response>
            </body></html>
        """.trimIndent()
        val entries = com.emptysol.aeroplayer.util.NetworkMountManager.parseRemoteDirectoryListing(
            baseUrl = "http://192.168.1.50:8080/media/",
            rawBody = sampleListing
        )
        assertEquals(4, entries.size)
        assertTrue(entries.first().isDirectory)
        assertEquals("Season 1", entries.first().name)
        assertTrue(entries.any { it.name == "Sintel.2010.1080p.mp4" && it.isVideo })
        assertTrue(entries.any { it.name == "BigBuckBunny.mkv" && it.isVideo })
        assertTrue(entries.any { it.name == "ThemeSong.flac" && it.isAudio })
    }
}


