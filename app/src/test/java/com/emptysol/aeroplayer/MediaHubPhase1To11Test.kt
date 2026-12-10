package com.emptysol.aeroplayer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.core.security.HttpStatusException
import com.emptysol.aeroplayer.core.security.PlaybackSourcePolicy
import com.emptysol.aeroplayer.core.security.RetryPolicy
import com.emptysol.aeroplayer.core.security.SourceRateLimiter
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueSourceObservationEntity
import com.emptysol.aeroplayer.data.library.BackupCollectionRecord
import com.emptysol.aeroplayer.data.library.LibraryBackupCodec
import com.emptysol.aeroplayer.data.library.LibraryBackupPayload
import com.emptysol.aeroplayer.data.library.LibraryBackupValidationException
import com.emptysol.aeroplayer.data.library.PersonalLibraryRepository
import com.emptysol.aeroplayer.data.library.RestoreConflictStrategy
import com.emptysol.aeroplayer.data.library.WatchStatus
import com.emptysol.aeroplayer.data.metadata.TmdbMetadataProvider
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.data.sources.AniListConnector
import com.emptysol.aeroplayer.data.sources.DiscoverySource
import com.emptysol.aeroplayer.data.sources.SearchFilters
import com.emptysol.aeroplayer.data.sources.SourceCategory
import com.emptysol.aeroplayer.data.sources.SourceHealth
import com.emptysol.aeroplayer.data.sources.SourceItem
import com.emptysol.aeroplayer.data.sources.SourceResult
import com.emptysol.aeroplayer.data.sync.SourceSyncCoordinator
import com.emptysol.aeroplayer.domain.identity.IdentityCandidate
import com.emptysol.aeroplayer.domain.identity.IdentityDecision
import com.emptysol.aeroplayer.domain.identity.IncomingIdentityRequest
import com.emptysol.aeroplayer.domain.identity.MediaIdentityResolver
import com.emptysol.aeroplayer.domain.identity.ReleaseFingerprint
import com.emptysol.aeroplayer.domain.identity.TitleNormalizer
import com.emptysol.aeroplayer.domain.identity.TitleSimilarity
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.model.ReleaseItem
import com.emptysol.aeroplayer.domain.release.ReleaseAvailabilitySummary
import com.emptysol.aeroplayer.domain.release.ReleaseProvenance
import com.emptysol.aeroplayer.domain.release.ReleaseQualityScorer
import com.emptysol.aeroplayer.domain.release.ReleaseSortOption
import com.emptysol.aeroplayer.domain.release.ReleaseSorter
import com.emptysol.aeroplayer.domain.release.SourceReleaseObservation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Comprehensive verification suite for Phases 1-11 MediaHub upgrades:
 * - Identity Resolution (NFKC normalization, similarity, fingerprints, exact external IDs, hard guards)
 * - Release Intelligence (non-summing per-source observations, logarithmic seeder score, multi-mode sorting)
 * - Security & Reliability (URL allowlisting/SSRF blocking, PlaybackSourcePolicy, RetryPolicy, RateLimiter)
 * - Authorized Adapters (AniList GraphQL JSON parsing with int vars, TMDB placeholder key guard)
 * - Versioned Backup Codec & Room v28 Personal Library, Collections SQL COUNT, Sync Coordinator & Merge Tx
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MediaHubPhase1To11Test {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var catalogueRepo: CatalogueRepository
    private lateinit var personalLibraryRepo: PersonalLibraryRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        catalogueRepo = CatalogueRepository(db.catalogueDao())
        personalLibraryRepo = PersonalLibraryRepository(
            catalogueDao = db.catalogueDao(),
            mediaHubDao = db.mediaHubDao(),
            catalogueRepository = catalogueRepo
        )
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun titleNormalizerAndSimilarity_handlesUnicodeDiacriticsAndRomanNumerals() {
        assertEquals("amelie 2", TitleNormalizer.normalize("Amélie II"))
        assertEquals("fast and furious 4", TitleNormalizer.normalize("Fast & Furious IV"))
        assertEquals("matrix", TitleNormalizer.normalizeWithoutLeadingArticle("The Matrix"))

        val simExact = TitleSimilarity.score("The Matrix", "Matrix")
        assertTrue("Leading article difference should score >= 0.95", simExact >= 0.95f)

        val simLow = TitleSimilarity.score("Sintel", "Night of the Living Dead")
        assertTrue("Unrelated titles should score low", simLow < 0.35f)
    }

    @Test
    fun mediaIdentityResolver_enforcesExternalIdHardGuardsAndManualReview() {
        val resolver = MediaIdentityResolver()
        val candidates = listOf(
            IdentityCandidate(
                mediaId = "m_sintel",
                title = "Sintel",
                aliases = listOf("Durian Open Movie"),
                mediaType = MediaType.MOVIE,
                year = 2010,
                externalIds = mapOf("tmdb" to "45745")
            ),
            IdentityCandidate(
                mediaId = "m_dune_1984",
                title = "Dune",
                mediaType = MediaType.MOVIE,
                year = 1984
            ),
            IdentityCandidate(
                mediaId = "m_dune_2021",
                title = "Dune",
                mediaType = MediaType.MOVIE,
                year = 2021
            )
        )

        // 1. Exact external ID wins immediately
        val exact = resolver.resolve(
            IncomingIdentityRequest(
                title = "Durian Project",
                mediaType = MediaType.MOVIE,
                externalIds = mapOf("TMDB" to "45745")
            ),
            candidates
        )
        assertTrue(exact is IdentityDecision.ExactExternalMatch)
        assertEquals("m_sintel", (exact as IdentityDecision.ExactExternalMatch).mediaId)

        // 2. Hard category guard rejects MOVIE vs TV_SERIES
        val wrongCat = resolver.resolve(
            IncomingIdentityRequest(
                title = "Sintel",
                mediaType = MediaType.TV_SERIES,
                year = 2010
            ),
            candidates
        )
        assertEquals(IdentityDecision.CreateNew, wrongCat)

        // 3. Hard year guard rejects > 2 years mismatch
        val wrongYear = resolver.resolve(
            IncomingIdentityRequest(
                title = "Sintel",
                mediaType = MediaType.MOVIE,
                year = 2024
            ),
            candidates
        )
        assertEquals(IdentityDecision.CreateNew, wrongYear)

        // 4. Close tie without year goes to NeedsManualReview rather than blind auto-merge
        val ambiguous = resolver.resolve(
            IncomingIdentityRequest(
                title = "Dune",
                mediaType = MediaType.MOVIE,
                year = null
            ),
            candidates
        )
        assertTrue("Tie between Dune 1984 and 2021 must require manual review", ambiguous is IdentityDecision.NeedsManualReview)
    }

    @Test
    fun releaseFingerprint_separatesSourceKeyFromComparisonKey() {
        val fpA = ReleaseFingerprint.compute(
            sourceId = "source_a",
            sourceItemId = "101",
            mediaId = "m_sintel",
            season = null,
            episode = null,
            isSeasonPack = false,
            resolution = "2160p",
            codec = "H.265",
            hdrFormat = "HDR10",
            audio = "FLAC",
            edition = null,
            infoHash = "abcdef123456"
        )
        val fpB = ReleaseFingerprint.compute(
            sourceId = "source_b",
            sourceItemId = "999",
            mediaId = "m_sintel",
            season = null,
            episode = null,
            isSeasonPack = false,
            resolution = "2160p",
            codec = "H.265",
            hdrFormat = "HDR10",
            audio = "FLAC",
            edition = null,
            infoHash = "ABCDEF123456"
        )
        assertNotEquals(fpA.sourceKey, fpB.sourceKey)
        assertEquals(fpA.comparisonKey, fpB.comparisonKey)
    }

    @Test
    fun releaseIntelligence_neverSumsSeedersAcrossSourcesAndRanksLogarithmically() {
        val observations = listOf(
            SourceReleaseObservation("r1", "src_a", seeders = 50, leechers = 5, observedAtMs = 1_000L),
            SourceReleaseObservation("r1", "src_a", seeders = 120, leechers = 8, observedAtMs = 2_000L), // newer for src_a
            SourceReleaseObservation("r1", "src_b", seeders = 110, leechers = 4, observedAtMs = 1_500L)
        )
        val summary = ReleaseAvailabilitySummary.fromObservations("r1", observations)
        // Must take MAX of latest per source (120), NEVER sum (120 + 110 = 230)!
        assertEquals(120, summary.bestObservedSeeders)
        assertEquals(2, summary.distinctSourceCount)
        assertTrue(summary.isAvailable)

        val rel4k = ReleaseItem(
            id = "r_4k",
            mediaId = "m1",
            infoHash = null,
            sourceId = "blender",
            title = "Sintel 4K",
            rawFilename = "Sintel.2010.2160p.AV1.HDR10.FLAC.mkv",
            season = null,
            episode = null,
            quality = "2160p",
            codec = "AV1",
            hdrFormat = "HDR10",
            audio = "FLAC",
            fileSize = 4_000_000_000L,
            seeders = 40,
            streamUrl = "https://media.example.org/sintel_4k.mp4"
        )
        val rel720 = ReleaseItem(
            id = "r_720",
            mediaId = "m1",
            infoHash = null,
            sourceId = "archive",
            title = "Sintel 720p",
            rawFilename = "Sintel.2010.720p.H264.mp4",
            season = null,
            episode = null,
            quality = "720p",
            codec = "H.264",
            fileSize = 500_000_000L,
            seeders = 500,
            streamUrl = "https://media.example.org/sintel_720.mp4"
        )

        val byRecommended = ReleaseSorter.sort(listOf(rel720, rel4k), ReleaseSortOption.RECOMMENDED)
        assertEquals("r_4k", byRecommended.first().release.id)

        val bySizeAsc = ReleaseSorter.sort(listOf(rel4k, rel720), ReleaseSortOption.SIZE_ASC)
        assertEquals("r_720", bySizeAsc.first().release.id)

        val bySeeders = ReleaseSorter.sort(listOf(rel4k, rel720), ReleaseSortOption.SEEDERS_DESC)
        assertEquals("r_720", bySeeders.first().release.id)

        val probeScore = ReleaseQualityScorer.score(rel4k, provenance = ReleaseProvenance.MEDIA_PROBE)
        val inferredScore = ReleaseQualityScorer.score(rel4k, provenance = ReleaseProvenance.TITLE_INFERENCE)
        assertTrue(probeScore.compositeScore > inferredScore.compositeScore)
    }

    @Test
    fun urlValidatorAndPlaybackPolicy_blocksSsrfPrivateIpsAndUnsafeSchemes() {
        assertTrue(SourceUrlValidator.validateRemoteSourceUrl("https://graphql.anilist.co").isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("http://graphql.anilist.co", requireHttps = true).isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("https://localhost/api").isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("https://127.0.0.1/api").isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("https://169.254.169.254/latest/meta-data/").isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("https://10.0.0.5/internal").isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("https://192.168.1.10/feed").isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("https://user:pass@example.org/feed").isValid)
        assertFalse(SourceUrlValidator.validateRemoteSourceUrl("https://example.org:8443/feed", requireStandardPort = true).isValid)

        assertTrue(PlaybackSourcePolicy.validatePlaybackUri("content://com.android.providers.media.documents/document/video%3A42").allowed)
        assertTrue(PlaybackSourcePolicy.validatePlaybackUri("https://cdn.example.org/video.mp4").allowed)
        assertFalse(PlaybackSourcePolicy.validatePlaybackUri("javascript:alert(1)").allowed)
        assertFalse(PlaybackSourcePolicy.validatePlaybackUri("file:///sdcard/../etc/passwd").allowed)
        assertFalse(PlaybackSourcePolicy.validatePlaybackUri("http://169.254.169.254/secret").allowed)
    }

    @Test
    fun retryPolicyAndRateLimiter_behavesSafelyOnCancellation4xxAnd429() = runBlocking {
        // 1. Must NOT retry HTTP 404
        var calls404 = 0
        var caught404 = false
        try {
            RetryPolicy.execute(maxAttempts = 3, delayFn = {}) {
                calls404++
                throw HttpStatusException(404, "Not found")
            }
        } catch (_: HttpStatusException) {
            caught404 = true
        }
        assertTrue(caught404)
        assertEquals(1, calls404)

        // 2. Must retry 429 and honor Retry-After delay
        var calls429 = 0
        val delays = mutableListOf<Long>()
        val result = RetryPolicy.execute(maxAttempts = 3, delayFn = { delays += it }) {
            calls429++
            if (calls429 == 1) throw HttpStatusException(429, "Too Many Requests", retryAfterSeconds = 2L)
            "ok"
        }
        assertEquals("ok", result)
        assertEquals(2, calls429)
        assertEquals(listOf(2_000L), delays)

        // 3. Must immediately rethrow CancellationException without retry
        var cancelCalls = 0
        var caughtCancel = false
        try {
            RetryPolicy.execute(maxAttempts = 3, delayFn = {}) {
                cancelCalls++
                throw CancellationException("job cancelled")
            }
        } catch (_: CancellationException) {
            caughtCancel = true
        }
        assertTrue(caughtCancel)
        assertEquals(1, cancelCalls)

        // 4. Rate limiter enforces sliding window and cooldown
        var fakeClock = 100_000L
        val limiter = SourceRateLimiter(nowMsProvider = { fakeClock })
        assertTrue(limiter.tryAcquire("s1", maxRequestsPerMinute = 2))
        assertTrue(limiter.tryAcquire("s1", maxRequestsPerMinute = 2))
        assertFalse(limiter.tryAcquire("s1", maxRequestsPerMinute = 2))
        fakeClock += 61_000L
        assertTrue(limiter.tryAcquire("s1", maxRequestsPerMinute = 2))
        limiter.recordRateLimitCooldown("s1", retryAfterSeconds = 10L)
        assertFalse(limiter.tryAcquire("s1", maxRequestsPerMinute = 10))
        fakeClock += 11_000L
        assertTrue(limiter.tryAcquire("s1", maxRequestsPerMinute = 10))
    }

    @Test
    fun anilistConnectorAndTmdbPlaceholderGuard_workDeterministically() = runBlocking {
        // TMDB placeholder key must report unavailable
        val tmdbPlaceholder = TmdbMetadataProvider(apiKeyOverride = "YOUR_TMDB_API_KEY")
        assertFalse(tmdbPlaceholder.isAvailable())

        // AniList GraphQL connector passes integer variables and parses response cleanly
        var capturedPageType: Any? = null
        val sampleJson = """
            {
              "data": {
                "Page": {
                  "pageInfo": { "total": 1, "currentPage": 1, "hasNextPage": true },
                  "media": [
                    {
                      "id": 154587,
                      "title": { "english": "Frieren: Beyond Journey's End", "romaji": "Sousou no Frieren", "native": "葬送のフリーレン" },
                      "synonyms": ["Frieren"],
                      "seasonYear": 2023,
                      "episodes": 28,
                      "duration": 24,
                      "averageScore": 91,
                      "description": "<b>An elf mage</b> journeys north.",
                      "genres": ["Adventure", "Fantasy"],
                      "coverImage": { "extraLarge": "https://s4.anilist.co/frieren.jpg" },
                      "bannerImage": "https://s4.anilist.co/frieren_banner.jpg",
                      "studios": { "nodes": [{ "name": "MADHOUSE" }] }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val connector = AniListConnector(graphqlExecutor = { _, vars ->
            capturedPageType = vars.get("page")
            sampleJson
        })
        val res = connector.search("Frieren", SearchFilters(mediaType = MediaType.ANIME, page = 2, pageSize = 10))
        assertTrue("GraphQL page variable must be JSON Int", capturedPageType is Int)
        assertEquals(2, capturedPageType)
        assertTrue(res.hasMore)
        assertEquals(1, res.items.size)
        assertEquals("Frieren: Beyond Journey's End", res.items.first().title)
        assertEquals(9.1f, res.items.first().rating ?: 0f, 0.01f)
    }

    @Test
    fun backupCodec_roundTripAndValidationRejections() {
        val payload = LibraryBackupPayload(
            profileId = "default",
            customCollections = listOf(
                BackupCollectionRecord(
                    id = "col_1",
                    name = "Sci-Fi Classics",
                    description = "Restored films",
                    mediaIds = listOf("movie_sintel_2010"),
                    createdAtMs = 1_000L,
                    updatedAtMs = 2_000L
                )
            )
        )
        val json = LibraryBackupCodec.encode(payload)
        val decoded = LibraryBackupCodec.decodeAndValidate(json)
        assertEquals(LibraryBackupPayload.CURRENT_SCHEMA_VERSION, decoded.schemaVersion)
        assertEquals(1, decoded.customCollections.size)
        assertEquals("Sci-Fi Classics", decoded.customCollections.first().name)

        // Unsupported schemaVersion must throw LibraryBackupValidationException
        var threwSchema = false
        try {
            LibraryBackupCodec.decodeAndValidate("""{"schemaVersion": 99}""")
        } catch (_: LibraryBackupValidationException) {
            threwSchema = true
        }
        assertTrue(threwSchema)

        // Negative timestamp in watchProgress must throw
        var threwNeg = false
        try {
            LibraryBackupCodec.decodeAndValidate(
                """{"schemaVersion": 2, "watchProgress": [{"mediaId":"m1","positionMs":-5,"durationMs":100}]}"""
            )
        } catch (_: LibraryBackupValidationException) {
            threwNeg = true
        }
        assertTrue(threwNeg)
    }

    @Test
    fun roomV28_collectionsSqlCountWatchProgressBackupRestoreAndMergeTx() = runBlocking {
        val sintel = MediaItem(
            id = "movie_sintel_2010",
            metadataId = "tmdb_45745",
            title = "Sintel",
            normalizedTitle = "sintel",
            mediaType = MediaType.MOVIE,
            year = 2010,
            posterUrl = "https://example.org/sintel.jpg",
            overview = "Open movie"
        )
        val sintelDup = MediaItem(
            id = "movie_sintel_dup",
            metadataId = null,
            title = "Sintel Duplicate",
            normalizedTitle = "sintel",
            mediaType = MediaType.MOVIE,
            year = 2010,
            posterUrl = null,
            overview = null
        )

        // 1. Custom collection with SQL COUNT
        val col = personalLibraryRepo.createCustomCollection("Weekend Picks", "4K open cinema")
        personalLibraryRepo.addMediaToCollection(col.id, sintel)
        val observedCols = personalLibraryRepo.observeCustomCollections().first()
        assertEquals(1, observedCols.size)
        assertEquals(1, observedCols.first().itemCount)

        // 2. Watch progress auto-completes at >= 92%
        personalLibraryRepo.saveWatchProgressCheckpoint(
            media = sintel,
            positionMs = 95_000L,
            durationMs = 100_000L,
            sourceUri = "https://example.org/sintel.mp4"
        )
        val libEntry = db.mediaHubDao().getLibraryEntry("default", sintel.id)
        assertNotNull(libEntry)
        assertEquals(WatchStatus.COMPLETED.name, libEntry?.watchStatus)

        // 3. Export & Restore REPLACE round-trip
        val exported = personalLibraryRepo.exportBackupJson()
        personalLibraryRepo.deleteCustomCollection(col.id)
        assertEquals(0, personalLibraryRepo.observeCustomCollections().first().size)

        val restoreRes = personalLibraryRepo.restoreBackupJson(exported, RestoreConflictStrategy.REPLACE)
        assertTrue(restoreRes.isSuccess)
        assertEquals(1, personalLibraryRepo.observeCustomCollections().first().size)

        // 4. Latest per-source SQL observation query
        val rel = ReleaseItem(
            id = "rel_sintel_1",
            mediaId = sintelDup.id,
            infoHash = null,
            sourceId = "src_a",
            title = "Sintel 1080p",
            rawFilename = "Sintel.2010.1080p.mp4",
            season = null,
            episode = null,
            quality = "1080p",
            fileSize = 850_000_000L,
            streamUrl = "https://example.org/sintel_1080p.mp4"
        )
        catalogueRepo.upsertDiscoveredBatch(listOf(sintelDup), listOf(rel))
        db.mediaHubDao().insertObservations(
            listOf(
                CatalogueSourceObservationEntity("o1", rel.id, "src_a", 15, 2, 1_000L, true),
                CatalogueSourceObservationEntity("o2", rel.id, "src_a", 45, 3, 2_000L, true),
                CatalogueSourceObservationEntity("o3", rel.id, "src_b", 30, 1, 1_500L, true)
            )
        )
        val latestObs = db.mediaHubDao().getLatestObservationsPerSourceForRelease(rel.id)
        assertEquals(2, latestObs.size)
        assertEquals(45, latestObs.first { it.sourceId == "src_a" }.seeders)

        // 5. Transactional mergeMediaRecordsTransaction re-parents releases & deletes duplicate
        db.mediaHubDao().mergeMediaRecordsTransaction(
            sourceMediaId = sintelDup.id,
            targetMediaId = sintel.id
        )
        assertEquals(null, db.catalogueDao().getMediaById(sintelDup.id))
        val targetAgg = catalogueRepo.getMediaAggregate(sintel.id)
        assertNotNull(targetAgg)
        assertTrue(targetAgg!!.directReleases.any { it.id == rel.id })
    }

    @Test
    fun sourceSyncCoordinator_persistsCursorAfterCommitAndIsolatesFailures() = runBlocking {
        val okSource = object : DiscoverySource {
            override val sourceId = "fake_ok_source"
            override val displayName = "Fake OK Source"
            override val category = SourceCategory.PUBLIC_DOMAIN_CATALOGUE
            override suspend fun search(query: String, filters: SearchFilters): SourceResult {
                return SourceResult(
                    sourceId = sourceId,
                    sourceDisplayName = displayName,
                    items = listOf(
                        SourceItem(
                            itemId = "item_${filters.page}",
                            sourceId = sourceId,
                            sourceDisplayName = displayName,
                            title = "Big Buck Bunny",
                            rawReleaseFilename = "Big.Buck.Bunny.2008.1080p.H264.mp4",
                            mediaType = MediaType.MOVIE,
                            year = 2008,
                            streamUrl = "https://cdn.example.org/bbb.mp4",
                            seeders = 75
                        )
                    ),
                    totalFound = 1,
                    page = filters.page,
                    hasMore = filters.page < 2
                )
            }
            override suspend fun getDetails(itemId: String): SourceItem? = null
            override suspend fun healthCheck(): SourceHealth = SourceHealth(sourceId, displayName, true, 1L, "OK")
        }

        val failingSource = object : DiscoverySource {
            override val sourceId = "fake_failing_source"
            override val displayName = "Fake Failing Source"
            override val category = SourceCategory.PUBLIC_DOMAIN_CATALOGUE
            override suspend fun search(query: String, filters: SearchFilters): SourceResult {
                throw IllegalStateException("Simulated upstream timeout")
            }
            override suspend fun getDetails(itemId: String): SourceItem? = null
            override suspend fun healthCheck(): SourceHealth = SourceHealth(sourceId, displayName, false, 1L, "Down")
        }

        val coordinator = SourceSyncCoordinator(
            sources = listOf(okSource, failingSource),
            catalogueRepository = catalogueRepo,
            mediaHubDao = db.mediaHubDao()
        )
        val summaries = coordinator.syncAllSources(
            categories = listOf(MediaType.MOVIE),
            maxPagesPerCategory = 2
        )

        val okSummary = summaries.first { it.sourceId == "fake_ok_source" }
        val failSummary = summaries.first { it.sourceId == "fake_failing_source" }
        assertEquals("SUCCESS", okSummary.status)
        assertEquals(2, okSummary.itemsIngested)
        assertEquals("FAILED", failSummary.status)

        val syncState = db.mediaHubDao().getSyncState("fake_ok_source", MediaType.MOVIE.name)
        assertNotNull(syncState)
        assertEquals("1", syncState?.cursorToken) // Wrapped back to 1 after hasMore became false on page 2
        assertEquals(0, syncState?.consecutiveFailures)

        val runs = db.mediaHubDao().observeRecentSyncRuns(10).first()
        assertEquals(2, runs.size)
    }
}
