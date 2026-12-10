package com.emptysol.aeroplayer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.data.sources.*
import com.emptysol.aeroplayer.domain.model.MediaType
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicInteger

/**
 * Phase 3 Unit & Integration Tests:
 * 1. `DiscoverySource` contract & authorized source adapters (Blender Studio 4K, Public-Domain Cinema,
 *    Torznab/RSS XML feed, User-Imported Magnets).
 * 2. Concurrent search orchestration with per-source error isolation & timeout resilience
 *    (a failing or hanging source NEVER breaks the discovery response).
 * 3. Retry with backoff, per-source rate limiting, TTL caching, source attribution,
 *    cross-source deduplication, and automatic Room `CatalogueRepository` persistence.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase3DiscoveryAdaptersTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var catalogueRepository: CatalogueRepository
    private lateinit var orchestrator: DiscoverySourceOrchestrator

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        catalogueRepository = CatalogueRepository(database.catalogueDao())
        orchestrator = DiscoverySourceOrchestrator(catalogueRepository = catalogueRepository)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun orchestrator_isolatesFailingAndTimedOutSourcesWithoutBreakingSearch() = runBlocking {
        val blenderSource = BlenderStudioDiscoverySource()
        val failingSource = object : DiscoverySource {
            override val sourceId: String = "broken_source"
            override val displayName: String = "Broken Source"
            override suspend fun search(query: String, filters: SearchFilters): SourceResult {
                throw IllegalStateException("Simulated HTTP 503 outage")
            }
            override suspend fun getDetails(itemId: String): SourceItem? = null
            override suspend fun healthCheck(): SourceHealth =
                SourceHealth(sourceId, displayName, false, 10L, "Down")
        }
        val slowHangingSource = object : DiscoverySource {
            override val sourceId: String = "hanging_source"
            override val displayName: String = "Hanging Source"
            override suspend fun search(query: String, filters: SearchFilters): SourceResult {
                delay(5_000L)
                return SourceResult(sourceId, displayName, emptyList())
            }
            override suspend fun getDetails(itemId: String): SourceItem? = null
            override suspend fun healthCheck(): SourceHealth =
                SourceHealth(sourceId, displayName, false, 5_000L, "Timeout")
        }

        orchestrator.registerSource(blenderSource)
        orchestrator.registerSource(
            failingSource,
            SourceRegistrationConfig(sourceId = "broken_source", maxRetries = 0)
        )
        orchestrator.registerSource(
            slowHangingSource,
            SourceRegistrationConfig(sourceId = "hanging_source", timeoutMs = 120L, maxRetries = 0)
        )

        val response = orchestrator.searchAll("Sintel")
        assertTrue("Healthy source must succeed even when two sibling sources fail/timeout", response.mergedCatalogueItems.isNotEmpty())
        assertEquals("Sintel", response.mergedCatalogueItems.first().title)

        val healthMap = response.sourceHealthSnapshot
        assertEquals(true, healthMap["blender_studio"]?.isHealthy)
        assertEquals(false, healthMap["broken_source"]?.isHealthy)
        assertEquals(false, healthMap["hanging_source"]?.isHealthy)
    }

    @Test
    fun orchestrator_deduplicatesAcrossSourcesRetriesAndPersistsToRoomCatalogue() = runBlocking {
        val attempts = AtomicInteger(0)
        val flakyTorznabXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <rss version="2.0" xmlns:torznab="http://torznab.com/schemas/2015/feed">
              <channel>
                <item>
                  <title>[OpenFeed] Sintel (2010) 1080p x265 FLAC.mkv</title>
                  <link>magnet:?xt=urn:btih:9999888877776666555544443333222211110000&amp;dn=Sintel1080p</link>
                  <torznab:attr name="seeders" value="310"/>
                  <torznab:attr name="size" value="890000000"/>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val torznabSource = TorznabRssDiscoverySource(
            sourceId = "open_torznab",
            displayName = "Open Torznab Indexer",
            endpointUrl = "https://example.org/torznab?q={query}",
            xmlFetcherOverride = {
                if (attempts.incrementAndGet() == 1) {
                    throw RuntimeException("Transient network reset")
                }
                flakyTorznabXml
            }
        )

        val userMagnetSource = UserMagnetImportDiscoverySource().apply {
            importMagnetOrTorrent(
                magnetOrTorrentUri = "magnet:?xt=urn:btih:9999888877776666555544443333222211110000&dn=Sintel.2010.1080p.x265.FLAC.mkv",
                fileSizeBytes = 890_000_000L
            )
        }

        orchestrator.registerSource(BlenderStudioDiscoverySource())
        orchestrator.registerSource(
            torznabSource,
            SourceRegistrationConfig(sourceId = "open_torznab", maxRetries = 1, initialBackoffMs = 20L)
        )
        orchestrator.registerSource(userMagnetSource)

        val response = orchestrator.searchAll("Sintel")
        assertEquals("Flaky Torznab source should succeed on retry #2", 2, attempts.get())
        assertEquals("Sintel from 3 sources must merge into 1 canonical MediaItem", 1, response.mergedCatalogueItems.size)

        val sintelMedia = response.mergedCatalogueItems.first()
        val releases = response.releasesByMediaId[sintelMedia.id].orEmpty()
        assertEquals(
            "Exact infoHash duplicate between Torznab and User Import must merge, while Blender Studio release stays distinct",
            2,
            releases.size
        )

        // Verify persisted into Room CatalogueRepository
        val persistedMedia = catalogueRepository.observeCatalogueMedia(MediaType.MOVIE).first()
        assertEquals(1, persistedMedia.size)
        assertEquals("Sintel", persistedMedia.first().title)
    }

    @Test
    fun orchestrator_enforcesRateLimitsAndEnableDisableToggle() = runBlocking {
        val publicDomainSource = PublicDomainCatalogDiscoverySource()
        orchestrator.registerSource(
            publicDomainSource,
            SourceRegistrationConfig(
                sourceId = publicDomainSource.sourceId,
                enabled = true,
                rateLimitPerMinute = 1
            )
        )

        // First uncached query succeeds
        val first = orchestrator.searchAll("Night", bypassCache = true)
        assertTrue(first.sourceResults.first().isSuccess)

        // Second uncached query within 1 minute hits rate limit
        val second = orchestrator.searchAll("Charade", bypassCache = true)
        assertFalse(second.sourceResults.first().isSuccess)
        assertTrue(second.sourceResults.first().errorMessage!!.contains("Rate limit"))

        // Disabling the source excludes it from active orchestration
        orchestrator.setSourceEnabled(publicDomainSource.sourceId, false)
        val third = orchestrator.searchAll("Night", bypassCache = true)
        assertTrue(third.sourceResults.isEmpty())
    }
}
