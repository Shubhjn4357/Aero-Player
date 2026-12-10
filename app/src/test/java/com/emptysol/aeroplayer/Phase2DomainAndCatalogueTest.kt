package com.emptysol.aeroplayer

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.catalogue.CatalogueDatabaseMigrations
import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Phase 2 Comprehensive Test Suite:
 * 1. Technical filename parsing (Specification Section 3.A: S02E04, anime absolute numbering,
 *    multi-episode ranges, season packs, resolution, codec, container, audio, edition, HDR, confidence).
 * 2. 4-Level Deduplication Engine (Level 1 InfoHash, Level 2 Metadata identity, Level 3 Release similarity
 *    preserving distinct qualities/editions, Level 4 Content fingerprint).
 * 3. Room Catalogue Database, FTS4 full-text search, relational Season -> Episode -> Release trees,
 *    and explicit `MIGRATION_26_27` verification.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase2DomainAndCatalogueTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: CatalogueRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = CatalogueRepository(database.catalogueDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun filenameParser_matchesSpecExampleAndTechnicalAttributes() {
        val specExample = ReleaseFilenameParser.parse("Example.Show.S02E04.1080p.WEB-DL.x265.mkv")
        assertEquals("Example Show", specExample.title)
        assertEquals(2, specExample.season)
        assertEquals(4, specExample.episode)
        assertEquals("1080p", specExample.resolution)
        assertEquals("H.265", specExample.codec)
        assertEquals("MKV", specExample.container)
        assertEquals("WEB-DL", specExample.sourceType)
        assertEquals("Example.Show.S02E04.1080p.WEB-DL.x265.mkv", specExample.originalFilename)
        assertTrue("Confidence should be high (>= 0.85)", specExample.extractionConfidence >= 0.85f)

        val movieEditionHdr = ReleaseFilenameParser.parse(
            "Sintel.2010.Director's.Cut.2160p.UHD.BluRay.HDR10+.AV1.FLAC-BLENDER.mp4"
        )
        assertEquals("Sintel", movieEditionHdr.title)
        assertEquals(2010, movieEditionHdr.year)
        assertEquals("2160p", movieEditionHdr.resolution)
        assertEquals("AV1", movieEditionHdr.codec)
        assertEquals("MP4", movieEditionHdr.container)
        assertEquals("FLAC", movieEditionHdr.audio)
        assertEquals("Director's Cut", movieEditionHdr.edition)
        assertEquals("HDR10+", movieEditionHdr.hdrFormat)
        assertEquals("BLENDER", movieEditionHdr.releaseGroup)

        val animeAbsolute = ReleaseFilenameParser.parse("[OpenAnime] Pioneer Spirit - 14 (1080p) [H.265][Opus].mkv")
        assertEquals("Pioneer Spirit", animeAbsolute.title)
        assertEquals("OpenAnime", animeAbsolute.releaseGroup)
        assertEquals(14, animeAbsolute.episode)
        assertEquals(14, animeAbsolute.absoluteEpisode)
        assertEquals("1080p", animeAbsolute.resolution)
        assertEquals("Opus", animeAbsolute.audio)

        val multiEpisode = ReleaseFilenameParser.parse("Cosmos.Odyssey.S01E01-E03.720p.H264.AAC.mp4")
        assertEquals("Cosmos Odyssey", multiEpisode.title)
        assertEquals(1, multiEpisode.season)
        assertEquals(1, multiEpisode.episode)
        assertEquals(listOf(2, 3), multiEpisode.additionalEpisodes)
    }

    @Test
    fun deduplicator_mergesExactInfoHashesAndPreservesAlternativeQualitiesAndEditions() {
        val sameHashSourceA = ReleaseItem(
            id = "r1",
            mediaId = "movie_sintel_2010",
            infoHash = "0123456789ABCDEF0123456789ABCDEF01234567",
            sourceId = "internet_archive",
            title = "Sintel",
            season = null,
            episode = null,
            quality = "1080p",
            codec = "H.264",
            fileSize = 850_000_000L,
            seeders = 40
        )
        val sameHashSourceB = ReleaseItem(
            id = "r2",
            mediaId = "movie_sintel_2010",
            infoHash = null,
            magnetOrTorrentUrl = "magnet:?xt=urn:btih:0123456789abcdef0123456789abcdef01234567&dn=Sintel",
            sourceId = "blender_studio",
            title = "Sintel (2010)",
            season = null,
            episode = null,
            quality = "1080p",
            codec = "H.264",
            fileSize = 850_000_000L,
            seeders = 120
        )
        val fourKRelease = ReleaseItem(
            id = "r3",
            mediaId = "movie_sintel_2010",
            infoHash = "fedcba9876543210fedcba9876543210fedcba98",
            sourceId = "blender_studio",
            title = "Sintel 4K",
            season = null,
            episode = null,
            quality = "2160p",
            codec = "AV1",
            hdrFormat = "HDR10",
            fileSize = 3_200_000_000L,
            seeders = 95
        )
        val directorsCutRelease = ReleaseItem(
            id = "r4",
            mediaId = "movie_sintel_2010",
            infoHash = "1111222233334444555566667777888899990000",
            sourceId = "internet_archive",
            title = "Sintel Director's Cut",
            season = null,
            episode = null,
            quality = "1080p",
            codec = "H.264",
            edition = "Director's Cut",
            fileSize = 980_000_000L,
            seeders = 30
        )

        assertEquals(
            CatalogueDeduplicator.DeduplicationRelation.EXACT_TORRENT_IDENTITY,
            CatalogueDeduplicator.classifyReleaseRelation(sameHashSourceA, sameHashSourceB)
        )
        assertEquals(
            CatalogueDeduplicator.DeduplicationRelation.SAME_MEDIA_DIFFERENT_RELEASE,
            CatalogueDeduplicator.classifyReleaseRelation(sameHashSourceA, fourKRelease)
        )
        assertEquals(
            CatalogueDeduplicator.DeduplicationRelation.SAME_MEDIA_DIFFERENT_RELEASE,
            CatalogueDeduplicator.classifyReleaseRelation(sameHashSourceA, directorsCutRelease)
        )

        val deduplicated = CatalogueDeduplicator.deduplicateReleases(
            listOf(sameHashSourceA, sameHashSourceB, fourKRelease, directorsCutRelease)
        )
        assertEquals(
            "Level 1 duplicate must merge, while 4K and Director's Cut releases must be preserved",
            3,
            deduplicated.size
        )
        assertEquals("2160p HDR release should rank first", "2160p", deduplicated[0].quality)
        val merged1080 = deduplicated.first { it.infoHash == "0123456789abcdef0123456789abcdef01234567" }
        assertEquals("Merged Level 1 release must keep highest seeder count", 120, merged1080.seeders)
    }

    @Test
    fun catalogueRepository_persistsSeriesHierarchySupportsFtsSearchAndCollections() = runBlocking {
        // Ingest two different quality releases of the same TV episode + a movie
        repository.ingestRawRelease(
            rawTitleOrFilename = "Blender.Chronicles.S02E01.1080p.WEB-DL.x265.mkv",
            sourceId = "blender_studio",
            infoHash = "aaaa1111bbbb2222cccc3333dddd4444eeee5555",
            fileSize = 750_000_000L,
            seeders = 85
        )
        repository.ingestRawRelease(
            rawTitleOrFilename = "Blender.Chronicles.S02E01.2160p.WEB-DL.AV1.FLAC.mkv",
            sourceId = "internet_archive",
            infoHash = "ffff6666eeee7777dddd8888cccc9999bbbb0000",
            fileSize = 2_100_000_000L,
            seeders = 150
        )
        val (movieMedia, _) = repository.ingestRawRelease(
            rawTitleOrFilename = "Tears.of.Steel.2012.2160p.UHD.H265.FLAC.mp4",
            sourceId = "blender_studio",
            infoHash = "1234123412341234123412341234123412341234",
            fileSize = 1_800_000_000L,
            seeders = 210
        )

        // Verify FTS4 full-text search finds both items by prefix token
        val ftsSeriesResults = repository.searchCatalogueFts("Chronicles")
        assertEquals(1, ftsSeriesResults.size)
        val seriesMediaId = ftsSeriesResults.first().id

        val ftsMovieResults = repository.searchCatalogueFts("Tears Steel", mediaType = MediaType.MOVIE)
        assertEquals(1, ftsMovieResults.size)
        assertEquals(movieMedia.id, ftsMovieResults.first().id)

        // Verify Series -> Season 2 -> Episode 1 -> 2 preserved alternative releases (2160p & 1080p)
        val aggregate = repository.getMediaAggregate(seriesMediaId)
        assertNotNull(aggregate)
        assertEquals(MediaType.TV_SERIES, aggregate!!.media.mediaType)
        assertEquals(1, aggregate.seasons.size)
        val season2 = aggregate.seasons.first()
        assertEquals(2, season2.season.seasonNumber)
        assertEquals(1, season2.episodes.size)
        val ep1 = season2.episodes.first()
        assertEquals(1, ep1.episode.episodeNumber)
        assertEquals("Both 2160p and 1080p releases must be attached to S02E01", 2, ep1.releases.size)
        assertEquals("2160p", ep1.releases[0].quality)
        assertEquals("1080p", ep1.releases[1].quality)

        // Verify User Collection (Watchlist) flow
        repository.toggleCollectionEntry(movieMedia.id, CollectionType.WATCHLIST, userRating = 9, notes = "Sci-Fi 4K")
        val watchlist = repository.observeCollection(CollectionType.WATCHLIST).first()
        assertEquals(1, watchlist.size)
        assertEquals("Tears of Steel", watchlist.first().title)
    }

    @Test
    fun migration26To27_createsAllCatalogueTablesAndFtsTriggersCleanly() {
        val config = SupportSQLiteOpenHelper.Configuration.builder(context)
            .name(null) // in-memory SQLite database for migration verification
            .callback(object : SupportSQLiteOpenHelper.Callback(26) {
                override fun onCreate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
                    db.execSQL("CREATE TABLE IF NOT EXISTS `media_items` (`uriString` TEXT NOT NULL, PRIMARY KEY(`uriString`))")
                }
                override fun onUpgrade(
                    db: androidx.sqlite.db.SupportSQLiteDatabase,
                    oldVersion: Int,
                    newVersion: Int
                ) = Unit
            })
            .build()

        val helper = FrameworkSQLiteOpenHelperFactory().create(config)
        val db = helper.writableDatabase
        CatalogueDatabaseMigrations.MIGRATION_26_27.migrate(db)

        // Insert a row into catalogue_media_items and verify FTS trigger populates catalogue_media_fts
        db.execSQL(
            """
            INSERT INTO `catalogue_media_items`
            (`id`, `metadataId`, `metadataProvider`, `title`, `normalizedTitle`, `mediaType`, `year`,
             `posterUrl`, `backdropUrl`, `overview`, `genresCsv`, `rating`, `runtimeMinutes`,
             `studioOrNetwork`, `matchConfidence`, `isAmbiguousMatch`, `updatedAtMs`)
            VALUES ('movie_charge_2022', 'tmdb_1', 'TMDB', 'Charge', 'charge', 'SHORT_FILM', 2022,
                    NULL, NULL, 'Blender open movie cyberpunk short', 'Sci-Fi,Animation', 8.4, 4,
                    'Blender Studio', 1.0, 0, 1700000000)
            """.trimIndent()
        )

        val cursor = db.query("SELECT `title` FROM `catalogue_media_fts` WHERE `catalogue_media_fts` MATCH 'cyberpunk*'")
        assertTrue("FTS4 trigger must index inserted catalogue_media_items row", cursor.moveToFirst())
        assertEquals("Charge", cursor.getString(0))
        cursor.close()
        db.close()
    }
}
