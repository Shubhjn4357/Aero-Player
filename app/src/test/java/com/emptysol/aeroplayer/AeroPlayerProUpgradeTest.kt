package com.emptysol.aeroplayer

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.discover.AiringCountdownFormatter
import com.emptysol.aeroplayer.discover.AiringMediaFormat
import com.emptysol.aeroplayer.discover.AiringScheduleRepository
import com.emptysol.aeroplayer.discover.AiringTrackStore
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverUserReviewEntry
import com.emptysol.aeroplayer.discover.DiscoverWatchProgressEntry
import com.emptysol.aeroplayer.discover.MediaGraphRepository
import com.emptysol.aeroplayer.discover.MediaRelationType
import com.emptysol.aeroplayer.discover.TrackedAiringSubscription
import com.emptysol.aeroplayer.discover.WatchAnalyticsCalculator
import com.emptysol.aeroplayer.player.CinemaProHudState
import com.emptysol.aeroplayer.player.CinemaProLogic
import com.emptysol.aeroplayer.player.VideoColorPreset
import kotlinx.coroutines.runBlocking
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
 * Automated Verification Suite for Aero Player Pro Upgrades:
 * - Phase 1: AniList + TVMaze Weekly Airing Schedule, Countdowns & Auto-Track Store
 * - Phase 2: Media Graph Relations, Voice/Starring Cast & Local Similarity Engine
 * - Phase 3: Cinema Pro HUD A-B Loop, Skip OP, Loudness Gain & Real-Time Color Grading
 * - Phase 4: Watch Stats Analytics, Daily Streaks, Genre Radar & Milestone Badges
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AeroPlayerProUpgradeTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        context.getSharedPreferences("aero_airing_schedule_store", Context.MODE_PRIVATE).edit().clear().apply()
    }

    @Test
    fun airingScheduleRepository_parsesAniListAndTvMazeAndPersistsAutoTrack() = runBlocking {
        val nowMs = 1_765_400_000_000L
        val soonSec = (nowMs / 1000L) + 3600L // +1h

        val aniListJson = """
            {
              "data": {
                "Page": {
                  "airingSchedules": [
                    {
                      "id": 9001,
                      "episode": 8,
                      "airingAt": $soonSec,
                      "media": {
                        "id": 154587,
                        "isAdult": false,
                        "title": { "english": "Frieren: Beyond Journey's End", "romaji": "Sousou no Frieren" },
                        "coverImage": { "large": "https://s4.anilist.co/frieren.jpg" },
                        "averageScore": 91,
                        "genres": ["Adventure", "Fantasy"],
                        "studios": { "nodes": [{ "name": "MADHOUSE" }] }
                      }
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val tvMazeJson = """
            [
              {
                "id": 5002,
                "season": 2,
                "number": 4,
                "airstamp": "2026-12-10T21:00:00+00:00",
                "summary": "<p>High stakes investigation.</p>",
                "show": {
                  "id": 777,
                  "name": "Severance",
                  "genres": ["Drama", "Sci-Fi"],
                  "rating": { "average": 8.7 },
                  "network": { "name": "Apple TV+" },
                  "image": { "medium": "https://static.tvmaze.com/sev.jpg" }
                }
              }
            ]
        """.trimIndent()

        val store = AiringTrackStore(context)
        val repo = AiringScheduleRepository(
            trackStore = store,
            aniListPostOverride = { aniListJson },
            tvMazeGetOverride = { tvMazeJson }
        )

        val res = repo.loadWeeklySchedule(forceRefresh = true, nowMs = nowMs)
        assertFalse(res.fromCache)
        assertEquals(2, res.slots.size)

        val animeSlot = res.slots.first { it.format == AiringMediaFormat.ANIME }
        assertEquals("EP 8", animeSlot.episodeBadge)
        assertEquals("MADHOUSE", animeSlot.studioOrNetwork)
        assertTrue(AiringCountdownFormatter.isAiringSoon(animeSlot.airingAtEpochMs, nowMs))
        assertTrue(AiringCountdownFormatter.format(animeSlot.airingAtEpochMs, nowMs).startsWith("in 01h"))

        val tvSlot = res.slots.first { it.format == AiringMediaFormat.WEB_SERIES }
        assertEquals("S2 E4", tvSlot.episodeBadge)
        assertEquals("Severance", tvSlot.title)

        // Verify Auto-Track persistence and catalog matching
        assertTrue(store.toggleTrack(animeSlot))
        assertTrue(store.isTracked(animeSlot.canonicalKey))
        assertEquals(1, store.trackedSubscriptions.value.size)

        val catalog = listOf(
            DiscoverItem(
                id = "cat_1",
                canonicalKey = "frieren",
                title = "Frieren: Beyond Journey's End",
                category = DiscoverCategory.ANIME
            )
        )
        assertNotNull(repo.matchCatalogItemForSlot(animeSlot, catalog))
        assertEquals(2, store.loadCachedSchedule().size)
    }

    @Test
    fun mediaGraphRepository_parsesRelationsCastStudiosAndLocalSimilarity() = runBlocking {
        val aniListGraphJson = """
            {
              "data": {
                "Media": {
                  "id": 100,
                  "title": { "english": "Sintel" },
                  "genres": ["Fantasy", "Action"],
                  "studios": { "nodes": [{ "name": "Blender Studio" }] },
                  "relations": {
                    "edges": [
                      {
                        "relationType": "SEQUEL",
                        "node": {
                          "id": 101,
                          "title": { "english": "Tears of Steel" },
                          "format": "MOVIE",
                          "seasonYear": 2012,
                          "averageScore": 82,
                          "coverImage": { "large": "https://blender.org/tos.jpg" }
                        }
                      }
                    ]
                  },
                  "recommendations": {
                    "nodes": [
                      {
                        "mediaRecommendation": {
                          "id": 102,
                          "title": { "english": "Spring" },
                          "format": "SHORT",
                          "seasonYear": 2019,
                          "averageScore": 85
                        }
                      }
                    ]
                  },
                  "characters": {
                    "edges": [
                      {
                        "role": "MAIN",
                        "node": { "id": 501, "name": { "full": "Sintel" }, "image": { "medium": "https://img/sintel.jpg" } },
                        "voiceActors": [{ "name": { "full": "Halina Reijn" } }]
                      }
                    ]
                  }
                }
              }
            }
        """.trimIndent()

        val repo = MediaGraphRepository(
            aniListPostOverride = { aniListGraphJson },
            tvMazeGetOverride = { "{}" }
        )

        val target = DiscoverItem(
            id = "sintel_1",
            canonicalKey = "sintel",
            title = "Sintel",
            year = 2010,
            category = DiscoverCategory.ANIME,
            isAnime = true,
            genres = listOf("Fantasy", "Action")
        )
        val pool = listOf(
            target,
            DiscoverItem(
                id = "charge_1",
                canonicalKey = "charge",
                title = "Charge",
                year = 2022,
                category = DiscoverCategory.ANIME,
                genres = listOf("Action", "Sci-Fi")
            )
        )

        val graph = repo.loadGraphForItem(target, pool)
        assertTrue(graph.hasRichGraph)
        assertTrue("Blender Studio" in graph.studios)
        assertEquals(1, graph.relations.size)
        assertEquals(MediaRelationType.SEQUEL, graph.relations.first().relationType)
        assertEquals(1, graph.cast.size)
        assertEquals("Halina Reijn", graph.cast.first().actorName)
        assertTrue(graph.recommendations.any { it.title == "Spring" })
        assertTrue(graph.recommendations.any { it.title == "Charge" })
    }

    @Test
    fun cinemaProLogic_handlesAbLoopSkipOpLoudnessAndVideoColorGrade() {
        var state = CinemaProHudState()
        assertFalse(state.isAbLoopActive)

        state = CinemaProLogic.markPointA(state, 30_000L)
        assertEquals(30_000L, state.loopPointAMs)
        assertFalse(state.isAbLoopActive)

        state = CinemaProLogic.markPointB(state, 45_000L)
        assertTrue(state.isAbLoopActive)
        assertNull(CinemaProLogic.shouldLoopBackToA(state, 40_000L))
        assertEquals(30_000L, CinemaProLogic.shouldLoopBackToA(state, 45_100L))

        val cleared = CinemaProLogic.clearLoop(state)
        assertFalse(cleared.isAbLoopActive)
        assertNull(cleared.loopPointAMs)

        // Skip OP (+85s) clamped safely within duration
        assertEquals(95_000L, CinemaProLogic.computeSkipIntroTarget(10_000L, 1_200_000L, 85))
        assertEquals(99_000L, CinemaProLogic.computeSkipIntroTarget(80_000L, 100_000L, 85))

        // Loudness gain combines slider & night boost cleanly
        assertEquals(450, CinemaProLogic.computeLoudnessGainMilliBel(0f, nightBoostEnabled = true))
        assertEquals(800, CinemaProLogic.computeLoudnessGainMilliBel(8.0f, nightBoostEnabled = true))

        // Video color preset visual grade
        val warmState = state.copy(videoColorPreset = VideoColorPreset.CINEMA_WARM, brightnessOffset = -0.2f)
        assertTrue(warmState.hasActiveVideoGrade)
        val visual = CinemaProLogic.computeVisualGrade(warmState)
        assertTrue(visual.tintColor.alpha > 0.1f)
        assertEquals(0.2f, visual.dimAlpha, 0.01f)
    }

    @Test
    fun watchAnalyticsCalculator_computesHoursStreakGenreRadarAndMilestones() {
        val nowMs = 1_765_400_000_000L
        val dayMs = 86_400_000L

        val watchlist = (1..5).map { idx ->
            DiscoverItem(
                id = "w_$idx",
                canonicalKey = "w_$idx",
                title = "Open Film $idx",
                category = DiscoverCategory.MOVIES,
                genres = if (idx <= 3) listOf("Sci-Fi", "Action") else listOf("Fantasy")
            )
        }
        val progress = listOf(
            DiscoverWatchProgressEntry("w_1", "Open Film 1", "Movies", null, null, null, progressFraction = 1.0f, updatedAtMs = nowMs),
            DiscoverWatchProgressEntry("w_2", "Open Film 2", "Movies", null, null, null, progressFraction = 1.0f, updatedAtMs = nowMs - dayMs),
            DiscoverWatchProgressEntry("w_3", "Open Film 3", "Movies", null, null, null, progressFraction = 0.8f, updatedAtMs = nowMs - 2 * dayMs)
        )
        val reviews = mapOf(
            "w_1" to DiscoverUserReviewEntry("w_1", "Open Film 1", 9, listOf("Epic"), "", nowMs),
            "w_2" to DiscoverUserReviewEntry("w_2", "Open Film 2", 8, listOf("Action"), "", nowMs),
            "w_3" to DiscoverUserReviewEntry("w_3", "Open Film 3", 10, listOf("Mind-Blown"), "", nowMs)
        )
        val tracked = (1..3).map { idx ->
            TrackedAiringSubscription("anime:show_$idx", "Show $idx", AiringMediaFormat.ANIME, idx, nowMs + 3600_000L, trackedAtMs = nowMs)
        }

        val summary = WatchAnalyticsCalculator.compute(
            watchlistItems = watchlist,
            watchProgressList = progress,
            roomLibraryItems = emptyList(),
            userReviews = reviews,
            trackedSubscriptions = tracked,
            nowMs = nowMs
        )

        assertTrue("Expected > 3.0 watch hours, got ${summary.totalHoursWatched}", summary.totalHoursWatched >= 3.0f)
        assertEquals(5, summary.titlesSaved)
        assertEquals(3, summary.trackedAiringCount)
        assertEquals(3, summary.activeStreakDays)
        assertEquals(9.0f, summary.averageUserRating!!, 0.05f)
        assertEquals("Sci-Fi", summary.topGenres.first().genre)
        assertTrue(summary.milestones.all { it.unlocked })
    }
}
