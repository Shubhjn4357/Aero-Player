package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.discover.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test

class DiscoverAndIsolationTest {

    @Test
    fun layerDispatchers_runOnDedicatedIsolatedThreadPools() = runBlocking {
        val torrentNetThread = withContext(LayerDispatchers.torrentNetworkDispatcher) { Thread.currentThread().name }
        val torrentDiskThread = withContext(LayerDispatchers.torrentDiskDispatcher) { Thread.currentThread().name }
        val torrentCtrlThread = withContext(LayerDispatchers.torrentControlDispatcher) { Thread.currentThread().name }
        val settingsThread = withContext(LayerDispatchers.settingsDispatcher) { Thread.currentThread().name }
        val playerThread = withContext(LayerDispatchers.playerIoDispatcher) { Thread.currentThread().name }
        val discoverThread = withContext(LayerDispatchers.discoverNetworkDispatcher) { Thread.currentThread().name }
        val defaultIoThread = withContext(Dispatchers.IO) { Thread.currentThread().name }

        assertTrue("Expected aero-torrent-net-* thread, got $torrentNetThread", torrentNetThread.startsWith("aero-torrent-net-"))
        assertTrue("Expected aero-torrent-disk-* thread, got $torrentDiskThread", torrentDiskThread.startsWith("aero-torrent-disk-"))
        assertTrue("Expected aero-torrent-ctrl-* thread, got $torrentCtrlThread", torrentCtrlThread.startsWith("aero-torrent-ctrl-"))
        assertTrue("Expected aero-settings-* thread, got $settingsThread", settingsThread.startsWith("aero-settings-"))
        assertTrue("Expected aero-player-io-* thread, got $playerThread", playerThread.startsWith("aero-player-io-"))
        assertTrue("Expected aero-discover-* thread, got $discoverThread", discoverThread.startsWith("aero-discover-"))
        assertNotEquals(torrentNetThread, defaultIoThread)
        assertNotEquals(torrentNetThread, settingsThread)
        assertNotEquals(torrentNetThread, discoverThread)
    }

    @Test
    fun discoverDeduplicator_normalizesMergesDuplicatesAndPicksBestSource() {
        val normA = DiscoverDeduplicatorAndMatcher.normalizeTitle("[Blender] Sintel (2010) 1080p HEVC x265")
        val normB = DiscoverDeduplicatorAndMatcher.normalizeTitle("Sintel - 4K Remastered Open Movie")
        assertEquals("sintel", normA)
        assertEquals("sintel", normB)

        val lowQualityArchive = DiscoverItem(
            id = "ia_sintel_low",
            canonicalKey = normA,
            title = "Sintel (2010) 480p",
            year = 2010,
            category = DiscoverCategory.MOVIES,
            metadataSource = MetadataSourceType.NONE,
            sources = listOf(
                DiscoverStreamSource(
                    id = "s_480",
                    provider = DiscoverProviderId.INTERNET_ARCHIVE,
                    serverLabel = "Archive 480p",
                    qualityLabel = "480p SD",
                    resolutionRank = 480,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://archive.org/download/Sintel/sintel_480p.mp4",
                    healthScore = 80
                )
            )
        )

        val highQualityBlender = DiscoverItem(
            id = "blender_sintel_4k",
            canonicalKey = normB,
            title = "Sintel",
            year = 2010,
            category = DiscoverCategory.BLENDER_4K,
            synopsis = "A young woman searches for her baby dragon.",
            posterUrl = "https://example.org/sintel.jpg",
            metadataSource = MetadataSourceType.NATIVE,
            metadataConfidence = 1.0f,
            sources = listOf(
                DiscoverStreamSource(
                    id = "s_4k",
                    provider = DiscoverProviderId.BLENDER_STUDIO,
                    serverLabel = "Blender 4K CDN",
                    qualityLabel = "4K Master",
                    resolutionRank = 2160,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "https://cdn.example.org/sintel_4k.mp4",
                    directDownloadUrl = "https://cdn.example.org/sintel_4k.mp4",
                    torrentOrMagnetUrl = "https://archive.org/download/Sintel/Sintel_archive.torrent",
                    healthScore = 98
                )
            )
        )

        val merged = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(listOf(lowQualityArchive, highQualityBlender))
        assertEquals("Duplicates must auto-combine into 1 item", 1, merged.size)
        val combined = merged.first()
        assertEquals("Both unique sources must be preserved", 2, combined.sources.size)
        assertEquals("Intelligent best pick must rank 4K Blender first", "s_4k", combined.bestSource?.id)
        assertEquals("Verified poster must be preserved", "https://example.org/sintel.jpg", combined.posterUrl)
    }

    @Test
    fun discoverMatcher_strictlyGatesMetadataConfidence() {
        assertTrue(
            "Exact title & year match must pass strict gate",
            DiscoverDeduplicatorAndMatcher.isConfidentMatch(
                targetTitle = "Night of the Living Dead (1968)",
                targetYear = 1968,
                candidateTitle = "Night of the Living Dead",
                candidateYear = 1968
            )
        )

        assertFalse(
            "Unrelated title must be rejected so wrong metadata is never shown",
            DiscoverDeduplicatorAndMatcher.isConfidentMatch(
                targetTitle = "Night of the Living Dead",
                targetYear = 1968,
                candidateTitle = "Living in the City Documentary",
                candidateYear = 2021
            )
        )

        assertFalse(
            "Same title with distant conflicting year must be rejected",
            DiscoverDeduplicatorAndMatcher.isConfidentMatch(
                targetTitle = "Charade",
                targetYear = 1963,
                candidateTitle = "Charade",
                candidateYear = 2019
            )
        )
    }

    @Test
    fun catalogSeeds_haveReliableHttpsPostersAndDirectStreams() {
        val seeds = DiscoverCatalogSeeds.blenderStudioCatalog() + DiscoverCatalogSeeds.openCommonsCinemaSeeds()
        assertTrue("Expected curated open catalog seeds", seeds.size >= 8)
        for (item in seeds) {
            assertNotNull("Seed ${item.title} must have a poster URL", item.posterUrl)
            assertTrue("Seed ${item.title} poster must be HTTPS", item.posterUrl!!.startsWith("https://"))
            assertFalse(
                "Seed ${item.title} poster must not use brittle wikimedia /thumb/ path",
                item.posterUrl!!.contains("upload.wikimedia.org/wikipedia/commons/thumb/")
            )
            assertTrue(
                "Seed ${item.title} must have a stream or torrent source",
                !item.bestStreamUrl.isNullOrBlank() || !item.bestTorrentOrMagnet.isNullOrBlank()
            )
        }
        val titles = seeds.map { it.title.lowercase() }
        assertTrue("Expected Charge in Blender catalog", titles.any { it.contains("charge") })
        assertTrue("Expected Wing It! in Blender catalog", titles.any { it.contains("wing it") })
        assertTrue("Expected Coffee Run in Blender catalog", titles.any { it.contains("coffee run") })
        assertTrue("Expected Agent 327 in Blender catalog", titles.any { it.contains("agent 327") })
    }

    @Test
    fun torznabRssParser_extractsMagnetsSeedersSizesAndAutoCombinesDuplicates() {
        val sampleXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:torznab="http://torznab.com/schemas/2015/feed">
              <channel>
                <title>Open Torznab Feed</title>
                <item>
                  <title>[OpenSubs] Sintel (2010) 1080p HEVC</title>
                  <link>magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&amp;dn=Sintel1080p</link>
                  <torznab:attr name="seeders" value="420"/>
                  <torznab:attr name="size" value="950000000"/>
                </item>
                <item>
                  <title>Sintel 2010 720p x264</title>
                  <enclosure url="https://example.org/torrents/sintel_720p.torrent" length="420000000" type="application/x-bittorrent"/>
                  <torznab:attr name="seeders" value="45"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = DiscoverRepository.parseTorznabRssXml(
            xml = sampleXml,
            pluginId = "test_torznab",
            pluginName = "Open Torznab"
        )

        assertEquals("Expected 2 raw RSS items parsed", 2, parsed.size)
        assertTrue(parsed[0].bestTorrentOrMagnet?.startsWith("magnet:?xt=urn:btih:") == true)
        assertEquals(1080, parsed[0].bestSource?.resolutionRank)
        assertEquals(950000000L, parsed[0].bestSource?.fileSizeBytes)
        assertTrue(parsed[1].bestTorrentOrMagnet?.endsWith(".torrent") == true)

        val combined = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(parsed)
        assertEquals("Duplicate torrent releases for Sintel must merge into 1 entry", 1, combined.size)
        assertEquals("Both torrent mirrors must be attached", 2, combined.first().sources.size)
        assertEquals("Intelligent pick must prefer higher resolution/seeder 1080p release", 1080, combined.first().bestSource?.resolutionRank)
    }
}

