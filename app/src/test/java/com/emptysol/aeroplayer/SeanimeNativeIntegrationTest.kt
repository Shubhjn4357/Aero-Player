package com.emptysol.aeroplayer

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.seanime.*
import com.emptysol.aeroplayer.ui.components.seanime.*
import com.emptysol.aeroplayer.ui.theme.MyApplicationTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeanimeNativeIntegrationTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun titleNormalizerAndMatcher_handlesMacronsRomansSeasonsAndFormats() {
        val norm = SeanimeTitleNormalizer.normalize("Shingeki no Kyojin: The Final Season Part 2 (2022)")
        assertEquals(2, norm.part)
        assertEquals(2022, norm.year)
        assertTrue(norm.tokens.contains("shingeki"))

        val diceSame = EfficientDice.compare("Sousou no Frieren", "sousou no frieren")
        assertEquals(1.0, diceSame, 0.001)

        val candidates = listOf(
            SeanimeMatchCandidate(id = "s1", title = "Kaguya-sama: Love Is War", season = 1, year = 2019),
            SeanimeMatchCandidate(id = "s3", title = "Kaguya-sama: Love Is War -Ultra Romantic- Season 3", season = 3, year = 2022)
        )
        val best = SeanimeMediaMatcher.findBestMatch(
            queryTitle = "Kaguya-sama Love Is War Season 3 (2022)",
            candidates = candidates
        )
        assertNotNull(best)
        assertEquals("s3", best?.candidate?.id)
    }

    @Test
    fun autoSelectEngine_scoresResolutionsGroupsDebridAndFiltersBlocked() {
        assertEquals(1_610_612_736L, SeanimeAutoSelectEngine.parseHumanByteSize("1.5 GB"))
        val profile = SeanimeAutoSelectProfile(
            resolutions = listOf("1080p", "720p"),
            releaseGroups = listOf("SubsPlease", "Erai-raws"),
            excludeTerms = listOf("CAM", "TS"),
            minSeeders = 5,
            conditions = listOf(
                SeanimeRuleCondition(id = "c1", term = "HEVC", action = SeanimeConditionAction.SCORE, score = 12),
                SeanimeRuleCondition(id = "c2", term = "dub-only", action = SeanimeConditionAction.BLOCK)
            )
        )
        val candidates = listOf(
            SeanimeTorrentCandidate(
                name = "[Horrible] Frieren - 10 (720p).mkv",
                seeders = 20,
                sizeBytes = 500_000_000L
            ),
            SeanimeTorrentCandidate(
                name = "[SubsPlease] Frieren - 10 (1080p) HEVC.mkv",
                seeders = 120,
                sizeBytes = 1_400_000_000L,
                isInstantDebridCached = true
            ),
            SeanimeTorrentCandidate(
                name = "[Bad] Frieren - 10 CAM dub-only.mkv",
                seeders = 90,
                sizeBytes = 200_000_000L
            )
        )
        val ranked = SeanimeAutoSelectEngine.scoreAndRank(candidates, profile)
        assertEquals(3, ranked.size)
        assertTrue(ranked[0].passedFilters)
        assertEquals("[SubsPlease] Frieren - 10 (1080p) HEVC.mkv", ranked[0].candidate.name)
        assertFalse(ranked[2].passedFilters)
    }

    @Test
    fun libraryAndStatsParsers_parseContinuityPlaylistsUpcomingSequelsStatsTreeAndInsight() {
        val contJson = """
            {
              "data": {
                "154587": {
                  "mediaId": 154587,
                  "kind": "mediastream",
                  "filepath": "/anime/frieren/14.mkv",
                  "episodeNumber": 14,
                  "currentTime": 625.5,
                  "duration": 1440.0,
                  "timeUpdated": "2026-12-10T12:00:00Z"
                }
              }
            }
        """.trimIndent()
        val cont = SeanimeLibraryAndStatsParsers.parseContinuityHistoryJson(contJson)
        assertEquals(1, cont.size)
        assertEquals(14, cont[0].episodeNumber)
        assertTrue(cont[0].progressFraction > 0.4f)

        val playlistsJson = """
            {
              "data": [
                {
                  "dbId": 3,
                  "name": "Weekend Binge",
                  "episodes": [
                    {
                      "isCompleted": false,
                      "watchType": "localfile",
                      "episode": {
                        "episodeNumber": 5,
                        "displayTitle": "Episode 5",
                        "localFile": { "path": "/anime/ep5.mkv" },
                        "baseMedia": { "id": 100, "title": { "english": "Dandadan" } }
                      }
                    }
                  ]
                }
              ]
            }
        """.trimIndent()
        val playlists = SeanimeLibraryAndStatsParsers.parsePlaylistsJson(playlistsJson)
        assertEquals(1, playlists.size)
        assertEquals("Weekend Binge", playlists[0].name)
        assertEquals("Dandadan", playlists[0].episodes[0].mediaTitle)

        val statsJson = """
            {
              "data": {
                "animeStats": {
                  "count": 48,
                  "minutesWatched": 18000,
                  "episodesWatched": 750,
                  "meanScore": 84.5,
                  "genres": [{ "genre": "Action", "count": 20, "minutesWatched": 7000, "meanScore": 85.0 }]
                },
                "mangaStats": { "count": 12, "chaptersRead": 420 }
              }
            }
        """.trimIndent()
        val stats = SeanimeLibraryAndStatsParsers.parseAniListStatsJson(statsJson)
        assertNotNull(stats)
        assertEquals(48, stats?.animeCount)
        assertEquals(420, stats?.chaptersRead)
        assertEquals("Action", stats?.topGenres?.firstOrNull()?.label)

        val treeJson = """
            {
              "data": {
                "root": {
                  "name": "root",
                  "path": ".",
                  "kind": "directory",
                  "children": [
                    { "name": "Frieren", "path": "/anime/Frieren", "kind": "directory", "children": [] }
                  ]
                }
              }
            }
        """.trimIndent()
        val tree = SeanimeLibraryAndStatsParsers.parseFileTreeJson(treeJson)
        assertNotNull(tree)
        assertEquals("Frieren", tree?.children?.firstOrNull()?.name)

        val insightJson = """
            {
              "data": {
                "mal_id": 199,
                "name": "Frieren",
                "name_kanji": "フリーレン",
                "nicknames": ["Frieren the Slayer"],
                "favorites": 12000,
                "about": "Elven mage."
              }
            }
        """.trimIndent()
        val charInfo = SeanimeLibraryAndStatsParsers.parseInSightCharacterDetailsJson(insightJson)
        assertEquals("Frieren", charInfo?.name)
        assertEquals(12000, charInfo?.favorites)
    }

    @Test
    fun streamingAndEventParsers_parseOnlineStreamsTorrentsAndWebSocketEvents() {
        val epJson = """
            {
              "data": {
                "episodes": [
                  { "number": 1, "title": "Journey's End", "isFiller": false },
                  { "number": 2, "title": "Recap", "isFiller": true }
                ]
              }
            }
        """.trimIndent()
        val eps = SeanimeStreamingAndEventParsers.parseOnlineStreamEpisodesJson(epJson)
        assertEquals(2, eps.size)
        assertTrue(eps[1].isFiller)

        val srcJson = """
            {
              "data": {
                "videoSources": [
                  {
                    "server": "Vidstreaming",
                    "quality": "1080p",
                    "type": "m3u8",
                    "url": "https://cdn.example.org/master.m3u8",
                    "headers": { "Referer": "https://example.org" },
                    "subtitles": [{ "url": "https://cdn.example.org/en.vtt", "language": "en" }]
                  }
                ]
              }
            }
        """.trimIndent()
        val sources = SeanimeStreamingAndEventParsers.parseOnlineStreamSourcesJson(srcJson)
        assertEquals(1, sources.size)
        assertTrue(sources[0].isM3u8)
        assertEquals("https://example.org", sources[0].headers["Referer"])

        val wsClient = SeanimeWebSocketClient()
        val scanEvt = SeanimeStreamingAndEventParsers.parseWebSocketEventJson(
            """{"type":"scan-progress","payload":{"progress":60,"message":"Matching episodes..."}}"""
        )
        assertTrue(scanEvt is SeanimeServerEvent.ScanProgress)
        wsClient.applyEvent(scanEvt!!)
        assertEquals(60, wsClient.liveState.value.scanProgressPercent)

        val chatEvt = SeanimeStreamingAndEventParsers.parseWebSocketEventJson(
            """{"type":"nakama-watch-party-chat-message","payload":{"username":"Shubh","message":"Ready!"}}"""
        )
        assertTrue(chatEvt is SeanimeServerEvent.WatchPartyChat)
        wsClient.applyEvent(chatEvt!!)
        assertEquals("Ready!", wsClient.liveState.value.chatMessages.first().message)
    }

    @Test
    fun seanimeComposeComponents_renderCleanlyAndRespond() {
        val sampleItem = DiscoverItem(
            id = "seanime:srv1:anilist_154587",
            canonicalKey = "seanime_srv1_154587",
            title = "Frieren",
            category = DiscoverCategory.ANIME,
            isSeries = true,
            isAnime = true
        )
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                AeroSeanimeContinuityStrip(
                    continuityItems = listOf(
                        SeanimeContinuityItem(mediaId = 154587, episodeNumber = 14, currentTimeSec = 320.0, durationSec = 1440.0)
                    ),
                    serverLibraryItems = listOf(sampleItem),
                    onResumeItem = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithTag("aero_seanime_continuity_strip").assertIsDisplayed()
        composeRule.onNodeWithText("Frieren").assertIsDisplayed()
        composeRule.onNodeWithText("Episode 14 • 5m 20s").assertIsDisplayed()
    }
}
