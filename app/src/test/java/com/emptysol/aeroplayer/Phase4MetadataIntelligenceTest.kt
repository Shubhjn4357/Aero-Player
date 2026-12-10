package com.emptysol.aeroplayer

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.metadata.JikanMetadataProvider
import com.emptysol.aeroplayer.data.metadata.MetadataCandidate
import com.emptysol.aeroplayer.data.metadata.MetadataMatchStatus
import com.emptysol.aeroplayer.data.metadata.MetadataMatchingPipeline
import com.emptysol.aeroplayer.data.metadata.MetadataProvider
import com.emptysol.aeroplayer.data.metadata.MetadataSeasonCandidate
import com.emptysol.aeroplayer.data.metadata.TmdbMetadataProvider
import com.emptysol.aeroplayer.data.metadata.TvMazeMetadataProvider
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase4MetadataIntelligenceTest {

    private lateinit var database: AppDatabase
    private lateinit var repository: CatalogueRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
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
    fun highConfidenceMatch_autoAcceptsAndEnrichesCatalogueRecord() = runBlocking {
        repository.upsertDiscoveredBatch(
            mediaItems = listOf(
                MediaItem(
                    id = "media_sintel",
                    metadataId = null,
                    title = "Sintel",
                    normalizedTitle = com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser.normalizeTitleForMatching("Sintel"),
                    mediaType = MediaType.MOVIE,
                    year = null,
                    posterUrl = null,
                    overview = null
                )
            ),
            releases = emptyList()
        )

        val fakeTmdb = object : MetadataProvider {
            override val providerId: String = "tmdb"
            override val displayName: String = "TMDB"
            override suspend fun searchCandidates(
                normalizedTitle: String,
                year: Int?,
                mediaType: MediaType
            ): List<MetadataCandidate> = listOf(
                MetadataCandidate(
                    externalId = "tmdb_movie_45745",
                    providerId = "tmdb",
                    title = "Sintel",
                    releaseYear = 2010,
                    mediaType = MediaType.MOVIE,
                    posterUrl = "https://image.tmdb.org/t/p/w500/sintel.jpg",
                    synopsis = "A lonely young woman, Sintel, helps and befriends a dragon.",
                    rating = 7.5f,
                    runtimeMinutes = 15,
                    genres = listOf("Animation", "Fantasy")
                ),
                MetadataCandidate(
                    externalId = "tmdb_movie_99999",
                    providerId = "tmdb",
                    title = "Sinbad: Legend of the Seven Seas",
                    releaseYear = 2003,
                    mediaType = MediaType.MOVIE
                )
            )

            override suspend fun fetchFullMetadata(externalId: String, mediaType: MediaType): MetadataCandidate? = null
        }

        val pipeline = MetadataMatchingPipeline(
            providers = listOf(fakeTmdb),
            catalogueRepository = repository
        )

        val result = pipeline.resolveForRelease(
            rawTitleOrFilename = "Sintel.2010.2160p.UHD.BluRay.x265.10bit.HDR10.FLAC-BLENDER.mkv",
            targetMediaIdToEnrich = "media_sintel"
        )

        assertEquals(MetadataMatchStatus.AUTO_ACCEPTED, result.status)
        assertNotNull(result.selectedCandidate)
        assertEquals("tmdb_movie_45745", result.selectedCandidate?.candidate?.externalId)
        assertTrue((result.selectedCandidate?.finalConfidence ?: 0f) >= 0.80f)

        val enriched = repository.getMediaAggregate("media_sintel")
        assertNotNull(enriched)
        assertEquals("tmdb_movie_45745", enriched?.media?.metadataId)
        assertEquals(2010, enriched?.media?.year)
        assertEquals("https://image.tmdb.org/t/p/w500/sintel.jpg", enriched?.media?.posterUrl)
    }

    @Test
    fun ambiguousCandidates_returnsCandidateListAndSupportsManualUserSelection() = runBlocking {
        repository.upsertDiscoveredBatch(
            mediaItems = listOf(
                MediaItem(
                    id = "media_utopia",
                    metadataId = null,
                    title = "Utopia",
                    normalizedTitle = com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser.normalizeTitleForMatching("Utopia"),
                    mediaType = MediaType.TV_SERIES,
                    year = null,
                    posterUrl = null,
                    overview = null
                )
            ),
            releases = emptyList()
        )

        val fakeTvMaze = object : MetadataProvider {
            override val providerId: String = "tvmaze"
            override val displayName: String = "TVMaze"
            override suspend fun searchCandidates(
                normalizedTitle: String,
                year: Int?,
                mediaType: MediaType
            ): List<MetadataCandidate> = listOf(
                MetadataCandidate(
                    externalId = "tvmaze_101",
                    providerId = "tvmaze",
                    title = "Utopia",
                    releaseYear = 2013,
                    mediaType = MediaType.TV_SERIES,
                    synopsis = "UK conspiracy thriller series."
                ),
                MetadataCandidate(
                    externalId = "tvmaze_102",
                    providerId = "tvmaze",
                    title = "Utopia",
                    releaseYear = 2020,
                    mediaType = MediaType.TV_SERIES,
                    synopsis = "US remake series."
                )
            )

            override suspend fun fetchFullMetadata(externalId: String, mediaType: MediaType): MetadataCandidate? {
                return if (externalId == "tvmaze_101") {
                    MetadataCandidate(
                        externalId = "tvmaze_101",
                        providerId = "tvmaze",
                        title = "Utopia (UK)",
                        releaseYear = 2013,
                        mediaType = MediaType.TV_SERIES,
                        posterUrl = "https://static.tvmaze.com/uploads/images/original_untouched/utopia_uk.jpg",
                        totalEpisodes = 12,
                        seasons = listOf(
                            MetadataSeasonCandidate(seasonNumber = 1, title = "Season 1", episodeCount = 6),
                            MetadataSeasonCandidate(seasonNumber = 2, title = "Season 2", episodeCount = 6)
                        )
                    )
                } else null
            }
        }

        val pipeline = MetadataMatchingPipeline(
            providers = listOf(fakeTvMaze),
            catalogueRepository = repository
        )

        val result = pipeline.resolveForRelease(
            rawTitleOrFilename = "Utopia.S01E01.1080p.WEB-DL.x264.mkv",
            targetMediaIdToEnrich = "media_utopia"
        )

        assertEquals(MetadataMatchStatus.AMBIGUOUS_NEEDS_USER_SELECTION, result.status)
        assertEquals(2, result.candidates.size)

        val chosen = result.candidates.first { it.candidate.externalId == "tvmaze_101" }.candidate
        val manualUpdated = pipeline.applyManualMatch("media_utopia", chosen)
        assertNotNull(manualUpdated)
        assertEquals("tvmaze_101", manualUpdated?.media?.metadataId)
        assertEquals(2, manualUpdated?.seasons?.size)
        assertEquals(12, manualUpdated?.seriesDetail?.totalEpisodes)
    }

    @Test
    fun providerJsonParsers_parseTmdbTvMazeAndJikanResponsesCleanly() {
        val tmdbCandidates = TmdbMetadataProvider.parseTmdbSearchResults(
            """
            {
              "results": [
                {
                  "id": 10315,
                  "title": "Night of the Living Dead",
                  "original_title": "Night of the Living Dead",
                  "release_date": "1968-10-01",
                  "poster_path": "/notld.jpg",
                  "backdrop_path": "/notld_bg.jpg",
                  "overview": "Classic 1968 horror film.",
                  "vote_average": 7.6
                }
              ]
            }
            """.trimIndent(),
            MediaType.MOVIE
        )
        assertEquals(1, tmdbCandidates.size)
        assertEquals(1968, tmdbCandidates.first().releaseYear)

        val tvMazeCandidates = TvMazeMetadataProvider.parseTvMazeSearch(
            """
            [
              {
                "score": 0.9,
                "show": {
                  "id": 42,
                  "name": "Caminandes",
                  "premiered": "2013-01-01",
                  "genres": ["Comedy", "Animation"],
                  "rating": { "average": 8.4 },
                  "summary": "<p>Llama adventures in Patagonia.</p>"
                }
              }
            ]
            """.trimIndent()
        )
        assertEquals(1, tvMazeCandidates.size)
        assertEquals("Llama adventures in Patagonia.", tvMazeCandidates.first().synopsis)

        val jikanCandidates = JikanMetadataProvider.parseJikanSearch(
            """
            {
              "data": [
                {
                  "mal_id": 5114,
                  "title": "Hagane no Renkinjutsushi",
                  "title_english": "Fullmetal Alchemist: Brotherhood",
                  "year": 2009,
                  "episodes": 64,
                  "score": 9.1,
                  "synopsis": "Two brothers search for the Philosopher's Stone."
                }
              ]
            }
            """.trimIndent()
        )
        assertEquals(1, jikanCandidates.size)
        assertEquals(MediaType.ANIME, jikanCandidates.first().mediaType)
        assertEquals(64, jikanCandidates.first().totalEpisodes)
    }
}
