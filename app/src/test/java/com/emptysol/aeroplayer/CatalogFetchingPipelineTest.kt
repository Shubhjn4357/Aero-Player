package com.emptysol.aeroplayer

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDatabaseMigrations
import com.emptysol.aeroplayer.data.metadata.MetadataCandidate
import com.emptysol.aeroplayer.data.metadata.MetadataMatchingPipeline
import com.emptysol.aeroplayer.data.metadata.MetadataProvider
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.data.source.dto.ArchiveDocument
import com.emptysol.aeroplayer.data.source.dto.ArchiveDtoParser
import com.emptysol.aeroplayer.data.source.dto.ArchiveFileDto
import com.emptysol.aeroplayer.data.source.dto.ArchiveItemMetadata
import com.emptysol.aeroplayer.data.source.dto.ArchiveMetadataResponse
import com.emptysol.aeroplayer.data.source.mapper.ArchiveMapper
import com.emptysol.aeroplayer.data.source.network.ArchiveApi
import com.emptysol.aeroplayer.data.source.repository.ArchiveCatalogRepository
import com.emptysol.aeroplayer.data.source.repository.MultiSourceCatalogRepository
import com.emptysol.aeroplayer.domain.model.CatalogFile
import com.emptysol.aeroplayer.domain.model.CatalogItem
import com.emptysol.aeroplayer.domain.model.LicenseStatus
import com.emptysol.aeroplayer.domain.model.MediaCategory
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.policy.RightsVerificationPolicy
import com.emptysol.aeroplayer.domain.repository.CatalogRepository
import com.emptysol.aeroplayer.domain.repository.CatalogSearchPage
import com.emptysol.aeroplayer.ui.viewmodel.CatalogDiscoveryViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 12 Automated Verification Suite:
 * - ArchiveApi identifier validation & URL safety
 * - ArchiveDtoParser polymorphic String/Array JSON parsing
 * - ArchiveMapper path-traversal blocking, RFC3986 encoding, strict HTTPS license checks, and deliberate unverified default
 * - ArchiveCatalogRepository search + getDetails + Room ingestion bridge
 * - CatalogDiscoveryViewModel search job cancellation, pagination, and detail inspection
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class CatalogFetchingPipelineTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var catalogueRepo: CatalogueRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        catalogueRepo = CatalogueRepository(db.catalogueDao())
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun archiveApi_rejectsInvalidIdentifiersBeforeNetworkCall() = runBlocking {
        var called = false
        val api = ArchiveApi(httpGetExecutor = {
            called = true
            "{}"
        })

        val badIds = listOf("../etc/passwd", "id with spaces", "bad/slash", "a".repeat(101), "")
        for (bad in badIds) {
            var threw = false
            try {
                api.getMetadata(bad)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected rejection for identifier '$bad'", threw)
        }
        assertFalse("Invalid identifiers must never trigger HTTP requests", called)
    }

    @Test
    fun archiveDtoParser_handlesPolymorphicStringAndArrayFields() {
        val searchJson = """
            {
              "response": {
                "numFound": 2,
                "start": 0,
                "docs": [
                  {
                    "identifier": "Sintel_2010",
                    "title": "Sintel",
                    "description": ["Part 1", "Open Movie"],
                    "creator": ["Blender Foundation", "Colin Levy"],
                    "year": "2010",
                    "mediatype": "movies",
                    "licenseurl": "https://creativecommons.org/licenses/by/3.0/"
                  }
                ]
              }
            }
        """.trimIndent()

        val parsed = ArchiveDtoParser.parseSearchResponse(searchJson)
        assertEquals(2, parsed.response.numFound)
        assertEquals(1, parsed.response.docs.size)
        val doc = parsed.response.docs.first()
        assertEquals("Sintel_2010", doc.identifier)
        assertEquals("Part 1, Open Movie", doc.description)
        assertEquals("Blender Foundation, Colin Levy", doc.creator)
    }

    @Test
    fun archiveMapper_enforcesPathTraversalHttpsLicenseAndUnverifiedRightsDefault() {
        // 1. Safe mapping with HTTPS license keeps isLicenseVerified = false & UNVERIFIED
        val item = ArchiveMapper.toCatalogItem(
            ArchiveDocument(
                identifier = "Sintel_2010",
                title = "Sintel",
                year = "2010",
                mediatype = "movies",
                licenseUrl = "https://creativecommons.org/licenses/by/3.0/"
            )
        )
        assertEquals("archive:Sintel_2010", item.id)
        assertEquals(MediaCategory.MOVIE, item.category)
        assertEquals("https://archive.org/details/Sintel_2010", item.detailUrl)
        assertEquals("https://creativecommons.org/licenses/by/3.0/", item.licenseUrl)
        assertFalse("Presence of licenseUrl must NOT auto-verify rights", item.isLicenseVerified)
        assertEquals(LicenseStatus.UNVERIFIED, item.licenseStatus)

        // 2. HTTP or credentialed license URLs are stripped
        val unsafeLicItem = ArchiveMapper.toCatalogItem(
            ArchiveDocument(
                identifier = "UnsafeLic",
                licenseUrl = "http://user:pass@example.com/license"
            )
        )
        assertNull(unsafeLicItem.licenseUrl)
        assertEquals(LicenseStatus.UNKNOWN, unsafeLicItem.licenseStatus)

        // 3. Path traversal & hidden files are rejected, spaces encoded as %20
        val enriched = ArchiveMapper.attachFiles(
            item,
            ArchiveMetadataResponse(
                metadata = ArchiveItemMetadata(identifier = "Sintel_2010", title = "Sintel"),
                files = listOf(
                    ArchiveFileDto(name = ".hidden_meta", size = "10", format = "Metadata"),
                    ArchiveFileDto(name = "../secret.mp4", size = "100", format = "MPEG4"),
                    ArchiveFileDto(name = "/etc/passwd", size = "100", format = "Text"),
                    ArchiveFileDto(name = "sub\\evil.mp4", size = "100", format = "MPEG4"),
                    ArchiveFileDto(name = "Sintel 2010 1080p.mp4", size = "104857600", format = "h.264"),
                    ArchiveFileDto(name = "Sintel.en.srt", size = "4096", format = "SubRip")
                )
            )
        )
        assertEquals(2, enriched.files.size)
        val mp4 = enriched.files.first { it.name == "Sintel 2010 1080p.mp4" }
        assertEquals(
            "https://archive.org/download/Sintel_2010/Sintel%202010%201080p.mp4",
            mp4.downloadUrl
        )
        assertEquals(mp4.downloadUrl, mp4.streamUrl)
        assertFalse(enriched.isLicenseVerified)
    }

    @Test
    fun archiveCatalogRepository_searchAndGetDetailsPersistToRoom() = runBlocking {
        val searchJson = """
            {
              "response": {
                "numFound": 1,
                "start": 0,
                "docs": [
                  {
                    "identifier": "BigBuckBunny_2008",
                    "title": "Big Buck Bunny",
                    "year": "2008",
                    "mediatype": "movies",
                    "licenseurl": "https://creativecommons.org/licenses/by/3.0/"
                  }
                ]
              }
            }
        """.trimIndent()
        val metadataJson = """
            {
              "metadata": {
                "identifier": "BigBuckBunny_2008",
                "title": "Big Buck Bunny",
                "description": "Open animated comedy",
                "year": "2008",
                "mediatype": "movies",
                "licenseurl": "https://creativecommons.org/licenses/by/3.0/"
              },
              "files": [
                { "name": "Big.Buck.Bunny.2008.1080p.x264.mp4", "size": "250000000", "format": "MPEG4" },
                { "name": "BigBuckBunny.en.srt", "size": "5000", "format": "SubRip" }
              ]
            }
        """.trimIndent()

        val api = ArchiveApi(httpGetExecutor = { url ->
            if (url.contains("advancedsearch.php")) searchJson else metadataJson
        })
        val repo = ArchiveCatalogRepository(api = api, catalogueRepository = catalogueRepo)

        val page = repo.search("Big Buck Bunny", page = 1)
        assertEquals(1, page.items.size)
        assertFalse(page.hasMore)

        val details = repo.getDetails("BigBuckBunny_2008")
        assertNotNull(details)
        assertEquals(2, details!!.files.size)
        assertTrue(details.streamUrl!!.endsWith("Big.Buck.Bunny.2008.1080p.x264.mp4"))

        // Verify automatic Room persistence & release ingestion
        val persistedMedia = db.catalogueDao().observeAllMedia().first().firstOrNull { it.title == "Big Buck Bunny" }
        assertNotNull("Fetched catalog item must be persisted into Room", persistedMedia)
        val persistedReleases = db.catalogueDao().getReleasesForMedia(persistedMedia!!.id)
        assertEquals(1, persistedReleases.size)
        assertEquals("1080p", persistedReleases.first().quality)
    }

    @Test
    fun catalogDiscoveryViewModel_supportsSearchPaginationAndDetailInspection() = runBlocking {
        val fakeRepo = object : CatalogRepository {
            override suspend fun search(query: String, page: Int, pageSize: Int): CatalogSearchPage {
                val item = CatalogItem(
                    id = "archive:item_${query}_p$page",
                    sourceId = "internet_archive",
                    sourceItemId = "item_${query}_p$page",
                    title = "$query Page $page",
                    category = MediaCategory.MOVIE
                )
                return CatalogSearchPage(
                    items = listOf(item),
                    totalFound = 2,
                    page = page,
                    pageSize = 1
                )
            }

            override suspend fun getDetails(sourceItemId: String): CatalogItem {
                return CatalogItem(
                    id = "archive:$sourceItemId",
                    sourceId = "internet_archive",
                    sourceItemId = sourceItemId,
                    title = "Detailed $sourceItemId",
                    detailUrl = "https://archive.org/details/$sourceItemId"
                )
            }
        }

        val vm = CatalogDiscoveryViewModel(fakeRepo, pageSize = 1)
        vm.search("Sintel")
        delay(120)
        assertEquals(1, vm.state.value.items.size)
        assertTrue(vm.state.value.hasMore)

        vm.loadNextPage()
        delay(120)
        assertEquals(2, vm.state.value.items.size)
        assertFalse(vm.state.value.hasMore)

        vm.inspectDetails(vm.state.value.items.first())
        delay(120)
        assertEquals("Detailed item_Sintel_p1", vm.state.value.selectedItemDetails?.title)
    }

    @Test
    fun rightsVerificationPolicy_classifiesOpenRestrictedAndUnverifiedLicenses() {
        // 1. Verified Creative Commons HTTPS license URL
        val ccBy = RightsVerificationPolicy.evaluate(
            CatalogItem(
                id = "archive:sintel",
                sourceId = "internet_archive",
                sourceItemId = "sintel",
                title = "Sintel",
                licenseUrl = "https://creativecommons.org/licenses/by/3.0/"
            )
        )
        assertEquals(LicenseStatus.VERIFIED, ccBy.status)
        assertTrue(ccBy.isLicenseVerified)
        assertTrue(ccBy.playbackPermitted)
        assertTrue(ccBy.downloadPermitted)

        // 2. Trusted open / user-owned SAF source
        val safItem = RightsVerificationPolicy.evaluate(
            CatalogItem(
                id = "local:home_video",
                sourceId = "local_saf_import",
                sourceItemId = "home_video",
                title = "Home Video"
            )
        )
        assertEquals(LicenseStatus.VERIFIED, safItem.status)
        assertTrue(safItem.playbackPermitted)

        // 3. Restricted license URL is blocked
        val restricted = RightsVerificationPolicy.evaluate(
            CatalogItem(
                id = "archive:locked",
                sourceId = "internet_archive",
                sourceItemId = "locked",
                title = "Locked Item",
                licenseUrl = "https://example.org/licenses/restricted-commercial"
            )
        )
        assertEquals(LicenseStatus.RESTRICTED, restricted.status)
        assertFalse(restricted.playbackPermitted)
        assertFalse(restricted.downloadPermitted)

        // 4. Unknown / custom license URL remains UNVERIFIED & blocked by default
        val unverified = RightsVerificationPolicy.evaluate(
            CatalogItem(
                id = "archive:custom",
                sourceId = "internet_archive",
                sourceItemId = "custom",
                title = "Custom Lic",
                licenseUrl = "https://example.org/custom-terms"
            )
        )
        assertEquals(LicenseStatus.UNVERIFIED, unverified.status)
        assertFalse(unverified.isLicenseVerified)
        assertFalse(unverified.playbackPermitted)

        // 5. Missing license URL yields UNKNOWN & blocked by default
        val missing = RightsVerificationPolicy.evaluate(
            CatalogItem(
                id = "archive:none",
                sourceId = "internet_archive",
                sourceItemId = "none",
                title = "No License"
            )
        )
        assertEquals(LicenseStatus.UNKNOWN, missing.status)
        assertFalse(missing.playbackPermitted)
    }

    @Test
    fun multiSourceCatalogRepository_aggregatesInParallelDeduplicatesIsolatesFailuresAndEnrichesMetadata() = runBlocking {
        val failingProvider = object : CatalogRepository {
            override suspend fun search(query: String, page: Int, pageSize: Int): CatalogSearchPage {
                throw IllegalStateException("Simulated upstream timeout")
            }
            override suspend fun getDetails(sourceItemId: String): CatalogItem? {
                throw IllegalStateException("Simulated upstream failure")
            }
        }

        val archiveProvider = object : CatalogRepository {
            override suspend fun search(query: String, page: Int, pageSize: Int): CatalogSearchPage {
                return CatalogSearchPage(
                    items = listOf(
                        CatalogItem(
                            id = "archive:sintel_2010",
                            sourceId = "internet_archive",
                            sourceItemId = "sintel_2010",
                            title = "Sintel",
                            year = 2010,
                            category = MediaCategory.MOVIE,
                            files = listOf(
                                CatalogFile(
                                    name = "Sintel_720p.mp4",
                                    downloadUrl = "https://archive.org/download/sintel_2010/Sintel_720p.mp4",
                                    streamUrl = "https://archive.org/download/sintel_2010/Sintel_720p.mp4"
                                )
                            )
                        )
                    ),
                    totalFound = 1,
                    page = page,
                    pageSize = pageSize
                )
            }
            override suspend fun getDetails(sourceItemId: String): CatalogItem? = null
        }

        val blenderProvider = object : CatalogRepository {
            override suspend fun search(query: String, page: Int, pageSize: Int): CatalogSearchPage {
                return CatalogSearchPage(
                    items = listOf(
                        CatalogItem(
                            id = "blender:sintel",
                            sourceId = "blender_studio",
                            sourceItemId = "sintel",
                            title = "Sintel",
                            year = 2010,
                            category = MediaCategory.MOVIE,
                            licenseUrl = "https://creativecommons.org/licenses/by/3.0/",
                            streamUrl = "https://download.blender.org/durian/movies/Sintel.2010.1080p.mkv",
                            files = listOf(
                                CatalogFile(
                                    name = "Sintel.2010.1080p.mkv",
                                    downloadUrl = "https://download.blender.org/durian/movies/Sintel.2010.1080p.mkv",
                                    streamUrl = "https://download.blender.org/durian/movies/Sintel.2010.1080p.mkv"
                                )
                            )
                        )
                    ),
                    totalFound = 1,
                    page = page,
                    pageSize = pageSize
                )
            }
            override suspend fun getDetails(sourceItemId: String): CatalogItem? {
                if (sourceItemId != "sintel") return null
                return CatalogItem(
                    id = "blender:sintel",
                    sourceId = "blender_studio",
                    sourceItemId = "sintel",
                    title = "Sintel",
                    year = 2010,
                    category = MediaCategory.MOVIE
                )
            }
        }

        val fakeMetadataProvider = object : MetadataProvider {
            override val providerId: String = "tmdb_stub"
            override val displayName: String = "TMDB Stub"
            override suspend fun searchCandidates(
                normalizedTitle: String,
                year: Int?,
                mediaType: MediaType
            ): List<MetadataCandidate> = listOf(
                MetadataCandidate(
                    externalId = "tmdb_45745",
                    providerId = providerId,
                    title = "Sintel",
                    releaseYear = 2010,
                    mediaType = MediaType.MOVIE,
                    posterUrl = "https://image.tmdb.org/t/p/w500/sintel.jpg",
                    synopsis = "A lonely young woman searches for her baby dragon."
                )
            )
            override suspend fun fetchFullMetadata(externalId: String, mediaType: MediaType): MetadataCandidate? = null
        }

        val multiRepo = MultiSourceCatalogRepository(
            providers = listOf(failingProvider, archiveProvider, blenderProvider),
            metadataPipeline = MetadataMatchingPipeline(providers = listOf(fakeMetadataProvider)),
            mediaHubDao = db.mediaHubDao()
        )

        // 1. Parallel aggregation isolates failingProvider and deduplicates Archive + Blender Sintel into 1 item with 2 merged files & verified status
        val searchPage = multiRepo.search("Sintel", page = 1, pageSize = 20)
        assertEquals(1, searchPage.items.size)
        val merged = searchPage.items.first()
        assertEquals("Sintel", merged.title)
        assertEquals(2, merged.files.size)
        assertTrue(merged.isLicenseVerified)
        assertEquals(LicenseStatus.VERIFIED, merged.licenseStatus)

        // 2. getDetails skips failingProvider, resolves Blender item, and enriches synopsis & poster via MetadataMatchingPipeline
        val details = multiRepo.getDetails("sintel")
        assertNotNull(details)
        assertEquals("https://image.tmdb.org/t/p/w500/sintel.jpg", details!!.thumbnailUrl)
        assertEquals("A lonely young woman searches for her baby dragon.", details.description)
        assertTrue(details.isLicenseVerified)
    }

    @Test
    fun migration27To28_upgradesV27SchemaPreservingExistingData() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null) // in-memory SQLite DB
            .callback(object : SupportSQLiteOpenHelper.Callback(26) {
                override fun onCreate(db: SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `media_items` (`uriString` TEXT NOT NULL, PRIMARY KEY(`uriString`))")
                }
                override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val sqliteDb = helper.writableDatabase
        // Bootstrap v27 schema first
        CatalogueDatabaseMigrations.MIGRATION_26_27.migrate(sqliteDb)

        // Insert a v27 media row before migrating to v28
        sqliteDb.execSQL(
            """
            INSERT INTO `catalogue_media_items`
            (`id`, `metadataId`, `metadataProvider`, `title`, `normalizedTitle`, `mediaType`, `year`,
             `posterUrl`, `backdropUrl`, `overview`, `genresCsv`, `rating`, `runtimeMinutes`,
             `studioOrNetwork`, `matchConfidence`, `isAmbiguousMatch`, `updatedAtMs`)
            VALUES ('movie_sintel_2010', 'tmdb_45745', 'TMDB', 'Sintel', 'sintel', 'MOVIE', 2010,
                    NULL, NULL, 'Open movie', 'Animation,Fantasy', 8.1, 15,
                    'Blender Studio', 1.0, 0, 1700000000)
            """.trimIndent()
        )

        // Run MIGRATION_27_28
        CatalogueDatabaseMigrations.MIGRATION_27_28.migrate(sqliteDb)

        // Verify all 12 new MediaHub v28 tables exist
        val expectedV28Tables = setOf(
            "catalogue_media_aliases",
            "catalogue_media_external_ids",
            "catalogue_source_observations",
            "catalogue_pending_identity_reviews",
            "catalogue_metadata_provenance",
            "catalogue_user_library",
            "catalogue_watch_progress",
            "catalogue_custom_collections",
            "catalogue_custom_collection_items",
            "catalogue_source_sync_states",
            "catalogue_source_sync_runs",
            "catalogue_search_history"
        )
        val existingTables = mutableSetOf<String>()
        sqliteDb.query("SELECT name FROM sqlite_master WHERE type='table'").use { cursor ->
            while (cursor.moveToNext()) {
                existingTables += cursor.getString(0)
            }
        }
        for (table in expectedV28Tables) {
            assertTrue("Expected v28 table '$table' to exist after MIGRATION_27_28", table in existingTables)
        }

        // Verify v27 data survived intact and FK insert into new v28 table succeeds
        sqliteDb.query("SELECT `title`, `year` FROM `catalogue_media_items` WHERE `id` = 'movie_sintel_2010'").use { cursor ->
            assertTrue("Existing v27 media item must survive MIGRATION_27_28", cursor.moveToFirst())
            assertEquals("Sintel", cursor.getString(0))
            assertEquals(2010, cursor.getInt(1))
        }

        sqliteDb.execSQL(
            """
            INSERT INTO `catalogue_user_library`
            (`id`, `profileId`, `mediaId`, `watchStatus`, `isFavorite`, `inWatchlist`, `userRating`, `notes`, `updatedAtMs`)
            VALUES ('lib_1', 'default', 'movie_sintel_2010', 'WATCHING', 1, 1, 9, 'Great short', 1700000001)
            """.trimIndent()
        )
        sqliteDb.query("SELECT `watchStatus` FROM `catalogue_user_library` WHERE `mediaId` = 'movie_sintel_2010'").use { cursor ->
            assertTrue(cursor.moveToFirst())
            assertEquals("WATCHING", cursor.getString(0))
        }
        sqliteDb.close()
    }
}
