package com.emptysol.aeroplayer

import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.openscreen.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class OpenScreenNativePortTest {

    private lateinit var store: OpenScreenStateStore

    @Before
    fun setUp() {
        OpenScreenApiCache.clearAll()
        store = OpenScreenStateStore(ApplicationProvider.getApplicationContext())
    }

    @Test
    fun watchlistStateMachine_handlesAutoCompletionAndNewAiredEpisodes() {
        val anime = OpenScreenMediaItem(
            id = "52991",
            title = "Frieren: Beyond Journey's End",
            mediaType = OpenScreenMediaType.ANIME,
            totalEpisodes = 12
        )
        store.addOrUpdateWatchlist(anime, OpenScreenWatchStatus.PLAN_TO_WATCH)
        assertEquals(OpenScreenWatchStatus.PLAN_TO_WATCH, store.getWatchlistItem("52991", OpenScreenMediaType.ANIME)?.status)

        // Incrementing progress transitions Plan to Watch -> Watching
        store.updateWatchlistProgress("52991", OpenScreenMediaType.ANIME, 3)
        assertEquals(OpenScreenWatchStatus.WATCHING, store.getWatchlistItem("52991", OpenScreenMediaType.ANIME)?.status)
        assertEquals(3, store.getWatchlistItem("52991", OpenScreenMediaType.ANIME)?.progressEp)

        // Reaching totalEps auto-transitions to Completed
        store.updateWatchlistProgress("52991", OpenScreenMediaType.ANIME, 12)
        assertEquals(OpenScreenWatchStatus.COMPLETED, store.getWatchlistItem("52991", OpenScreenMediaType.ANIME)?.status)

        // New episode airs -> syncAiredTotal transitions Completed back to Watching
        store.syncAiredTotal("52991", OpenScreenMediaType.ANIME, 13)
        val updated = store.getWatchlistItem("52991", OpenScreenMediaType.ANIME)
        assertEquals(OpenScreenWatchStatus.WATCHING, updated?.status)
        assertEquals(13, updated?.totalEps)
    }

    @Test
    fun mediaTypeIsolation_andContinueWatchingEpisodeMap_workIndependently() {
        val anime = OpenScreenMediaItem(id = "100", title = "Spy x Family", mediaType = OpenScreenMediaType.ANIME, totalEpisodes = 25)
        val movie = OpenScreenMediaItem(id = "100", title = "Interstellar", mediaType = OpenScreenMediaType.MOVIE)

        store.saveContinueWatching(anime, seasonNumber = 1, epNumber = 4, epTitle = "Interview", streamType = "dub")
        store.addOrUpdateWatchlist(movie, OpenScreenWatchStatus.PLAN_TO_WATCH)

        // Same ID across Anime and Movie stays strictly isolated
        assertEquals(OpenScreenWatchStatus.WATCHING, store.getWatchlistItem("100", OpenScreenMediaType.ANIME)?.status)
        assertEquals(OpenScreenWatchStatus.PLAN_TO_WATCH, store.getWatchlistItem("100", OpenScreenMediaType.MOVIE)?.status)
        assertTrue(store.isEpisodeWatched("100", OpenScreenMediaType.ANIME, 1, 4))
        assertFalse(store.isEpisodeWatched("100", OpenScreenMediaType.ANIME, 1, 5))

        // Toggle episode watched off
        val nowWatched = store.toggleEpisodeWatched("100", OpenScreenMediaType.ANIME, 1, 4)
        assertFalse(nowWatched)
        assertFalse(store.isEpisodeWatched("100", OpenScreenMediaType.ANIME, 1, 4))

        // Per-media-type recent searches stay isolated
        store.addRecentSearch(OpenScreenMediaType.ANIME, "Frieren")
        store.addRecentSearch(OpenScreenMediaType.MOVIE, "Dune")
        assertEquals(listOf("Frieren"), store.recentSearches.value[OpenScreenMediaType.ANIME])
        assertEquals(listOf("Dune"), store.recentSearches.value[OpenScreenMediaType.MOVIE])
    }

    @Test
    fun apiCache_servesCachedValueWithinTtl() = runBlocking {
        var calls = 0
        var clock = 1_000L
        val first = OpenScreenApiCache.cachedFetch("k1", ttlMs = 5_000L, nowMs = { clock }) {
            calls++
            "payload_1"
        }
        val second = OpenScreenApiCache.cachedFetch("k1", ttlMs = 5_000L, nowMs = { clock + 2_000L }) {
            calls++
            "payload_2"
        }
        assertEquals("payload_1", first)
        assertEquals("payload_1", second)
        assertEquals(1, calls)

        // After TTL expires, refetches
        clock = 10_000L
        val third = OpenScreenApiCache.cachedFetch("k1", ttlMs = 5_000L, nowMs = { clock }) {
            calls++
            "payload_3"
        }
        assertEquals("payload_3", third)
        assertEquals(2, calls)
    }

    @Test
    fun catalogParsers_parseJikanAniListSubDubTmdbAndTvMazeJson() {
        val jikanDetailJson = """
            {
              "data": {
                "mal_id": 5114,
                "title": "Fullmetal Alchemist: Brotherhood",
                "title_english": "Fullmetal Alchemist: Brotherhood",
                "score": 9.1,
                "episodes": 64,
                "status": "Finished Airing",
                "duration": "24 min per ep",
                "genres": [{ "name": "Action" }, { "name": "Adventure" }],
                "studios": [{ "name": "Bones" }],
                "relations": [
                  {
                    "relation": "Side story",
                    "entry": [{ "mal_id": 6421, "type": "anime", "name": "FMA: Brotherhood Specials" }]
                  }
                ]
              }
            }
        """.trimIndent()
        val detail = OpenScreenCatalogClient.parseJikanAnimeDetail(jikanDetailJson)
        assertNotNull(detail)
        assertEquals("5114", detail!!.item.id)
        assertEquals(64, detail.totalEpisodes)
        assertEquals(24, detail.runtimeMinutes)
        assertEquals(1, detail.relations.size)
        assertEquals("6421", detail.relations.first().id)

        val anilistSubDubJson = """
            {
              "data": {
                "Media": {
                  "id": 5114,
                  "episodes": 64,
                  "countryOfOrigin": "JP",
                  "characters": {
                    "edges": [
                      { "voiceActors": [{ "languageV2": "Japanese" }, { "languageV2": "English" }] }
                    ]
                  }
                }
              }
            }
        """.trimIndent()
        val subDub = OpenScreenCatalogClient.parseAniListSubDubJson(anilistSubDubJson)
        assertTrue(subDub.hasSub)
        assertTrue(subDub.hasDub)
        assertTrue(subDub.isDubAvailable(12))

        val tmdbTvJson = """
            {
              "id": 1396,
              "name": "Breaking Bad",
              "tagline": "Change the equation.",
              "overview": "A chemistry teacher diagnosed with cancer.",
              "vote_average": 8.9,
              "number_of_seasons": 5,
              "number_of_episodes": 62,
              "genres": [{ "name": "Drama" }, { "name": "Crime" }],
              "seasons": [
                { "season_number": 0, "name": "Specials", "episode_count": 10 },
                { "season_number": 1, "name": "Season 1", "episode_count": 7 }
              ],
              "credits": {
                "cast": [{ "id": 17419, "name": "Bryan Cranston", "character": "Walter White", "profile_path": "/a.jpg" }]
              },
              "external_ids": { "imdb_id": "tt0903747" }
            }
        """.trimIndent()
        val tvDetail = OpenScreenCatalogClient.parseTmdbTvDetail(
            tmdbTvJson,
            OpenScreenMediaItem(id = "1396", title = "Breaking Bad", mediaType = OpenScreenMediaType.TV)
        )
        assertEquals("tt0903747", tvDetail.imdbId)
        assertEquals(1, tvDetail.seasons.size) // Specials (season 0) filtered out like openScreen
        assertEquals("Bryan Cranston", tvDetail.cast.first().name)

        val tvmazeJson = """
            [
              {
                "id": 82,
                "name": "Game of Thrones",
                "status": "Ended",
                "premiered": "2011-04-17",
                "rating": { "average": 8.9 },
                "genres": ["Drama", "Fantasy"],
                "summary": "<p>Seven noble families fight.</p>"
              }
            ]
        """.trimIndent()
        val tvMazeItems = OpenScreenCatalogClient.parseTvMazeShowsList(tvmazeJson)
        assertEquals(1, tvMazeItems.size)
        assertEquals("tvmaze_82", tvMazeItems.first().id)
        assertEquals("Seven noble families fight.", tvMazeItems.first().overview)
    }

    @Test
    fun apiCache_doesNotCacheEmptyCollection_andAllowsImmediateRetry() = runBlocking {
        var calls = 0
        val first = OpenScreenApiCache.cachedFetch("empty_retry_key", ttlMs = 60_000L) {
            calls++
            emptyList<String>()
        }
        assertTrue(first.isEmpty())
        assertEquals(1, calls)

        val second = OpenScreenApiCache.cachedFetch("empty_retry_key", ttlMs = 60_000L) {
            calls++
            listOf("recovered")
        }
        assertEquals(listOf("recovered"), second)
        assertEquals(2, calls)

        val third = OpenScreenApiCache.cachedFetch("empty_retry_key", ttlMs = 60_000L) {
            calls++
            listOf("should_not_refetch")
        }
        assertEquals(listOf("recovered"), third)
        assertEquals(2, calls)
    }

    @Test
    fun openScreenDiscoverMapper_preservesIdsAndMediaTypesAcrossRoundTrip() {
        val anime = OpenScreenMediaItem(id = "52991", title = "Frieren", mediaType = OpenScreenMediaType.ANIME, totalEpisodes = 28)
        val discoverAnime = anime.toDiscoverItem()
        assertEquals("jikan_52991", discoverAnime.id)
        assertTrue(discoverAnime.isAnime)
        assertEquals("52991", discoverAnime.toOpenScreenMediaItem().id)
        assertEquals(OpenScreenMediaType.ANIME, discoverAnime.toOpenScreenMediaItem().mediaType)

        val movie = OpenScreenMediaItem(id = "550", title = "Fight Club", mediaType = OpenScreenMediaType.MOVIE)
        val discoverMovie = movie.toDiscoverItem()
        assertEquals("tmdb_movie_550", discoverMovie.id)
        assertFalse(discoverMovie.isSeries)
        assertEquals("550", discoverMovie.toOpenScreenMediaItem().id)
        assertEquals(OpenScreenMediaType.MOVIE, discoverMovie.toOpenScreenMediaItem().mediaType)

        val tvMaze = OpenScreenMediaItem(id = "tvmaze_82", title = "Game of Thrones", mediaType = OpenScreenMediaType.TV)
        val discoverTv = tvMaze.toDiscoverItem()
        assertEquals("tvmaze_82", discoverTv.id)
        assertTrue(discoverTv.isSeries)
        assertEquals("tvmaze_82", discoverTv.toOpenScreenMediaItem().id)
        assertEquals(OpenScreenMediaType.TV, discoverTv.toOpenScreenMediaItem().mediaType)
    }
}
