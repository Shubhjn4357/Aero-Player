package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverEpisode
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.*
import com.emptysol.aeroplayer.resolver.JellyfinJsonParsers.toDiscoverItem
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class JellyfinEcosystemAndAniFinTest {

    private val sampleJellyfinConfig = SelfHostedServerConfig(
        id = "jf_home",
        displayName = "Home Jellyfin",
        serverType = SelfHostedServerType.JELLYFIN,
        baseUrl = "http://192.168.1.50:8096",
        userId = "user_42",
        accessToken = "tok_live_abc"
    )

    private val sampleSeerrConfig = SelfHostedServerConfig(
        id = "seerr_home",
        displayName = "My Jellyseerr",
        serverType = SelfHostedServerType.JELLYSEERR,
        baseUrl = "https://requests.example.com",
        accessToken = "seerr_key_xyz"
    )

    @After
    fun tearDown() {
        JellyfinPlaybackSessionRegistry.clearAll()
    }

    @Test
    fun parseQuickConnectAndViewsJson_extractsPinSecretAndLibraries() {
        val qcJson = """{"Secret":"sec_9911","Code":"482910","Authenticated":true}"""
        val qc = JellyfinJsonParsers.parseQuickConnectJson(qcJson)
        assertNotNull(qc)
        assertEquals("sec_9911", qc?.secret)
        assertEquals("482910", qc?.code)
        assertTrue(qc?.authenticated == true)

        val viewsJson = """
            {
              "Items": [
                {"Id":"v_mov","Name":"Movies 4K","CollectionType":"movies"},
                {"Id":"v_ani","Name":"Anime","CollectionType":"tvshows"}
              ]
            }
        """.trimIndent()
        val views = JellyfinJsonParsers.parseJellyfinViewsJson(viewsJson)
        assertEquals(2, views.size)
        assertEquals("Movies 4K", views[0].name)
        assertEquals("movies", views[0].collectionType)
        assertEquals("v_ani", views[1].id)
    }

    @Test
    fun parseJellyfinItemsJson_handlesResumeEpisodeArraysAndProgressHint() {
        val nextUpJson = """
            [
              {
                "Id": "ep_305",
                "Name": "The Turning Point",
                "Type": "Episode",
                "SeriesName": "Frieren",
                "SeriesId": "ser_99",
                "ParentIndexNumber": 1,
                "IndexNumber": 5,
                "ProductionYear": 2023,
                "RunTimeTicks": 14400000000,
                "Genres": ["Anime", "Fantasy"],
                "UserData": { "PlaybackPositionTicks": 7200000000 }
              }
            ]
        """.trimIndent()

        val parsed = JellyfinJsonParsers.parseJellyfinItemsJson(sampleJellyfinConfig, nextUpJson)
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("Frieren • S01E05 The Turning Point", item.title)
        assertEquals(DiscoverCategory.ANIME, item.category)
        assertTrue(item.isAnime)
        assertTrue(item.licenseLabel.contains("50% watched"))
        assertTrue(item.posterUrl!!.contains("/Items/ser_99/Images/Primary"))
        assertTrue(item.bestStreamUrl!!.contains("/Videos/ep_305/stream"))
    }

    @Test
    fun parseMediaSegments_supportsNativeMediaSegmentsAndIntroSkipperFallback() {
        val nativeSegmentsJson = """
            {
              "Items": [
                {"Id":"s2","ItemId":"ep_1","Type":"Outro","StartTicks":13200000000,"EndTicks":14100000000},
                {"Id":"s1","ItemId":"ep_1","Type":"Intro","StartTicks":600000000,"EndTicks":1500000000},
                {"Id":"s0","ItemId":"ep_1","Type":"Recap","StartTicks":100000000,"EndTicks":400000000}
              ]
            }
        """.trimIndent()
        val segments = JellyfinJsonParsers.parseJellyfinMediaSegmentsJson("ep_1", nativeSegmentsJson)
        assertEquals(3, segments.size)
        // Sorted chronologically by startMs
        assertEquals(JellyfinSegmentType.RECAP, segments[0].type)
        assertEquals(10_000L, segments[0].startMs)
        assertEquals(40_000L, segments[0].endMs)
        assertEquals(JellyfinSegmentType.INTRO, segments[1].type)
        assertEquals(60_000L, segments[1].startMs)
        assertEquals(150_000L, segments[1].endMs)
        assertEquals(JellyfinSegmentType.OUTRO, segments[2].type)

        val introSkipperJson = """{"EpisodeId":"ep_2","IntroStart":82.5,"IntroEnd":172.5}"""
        val fallbackSegs = JellyfinJsonParsers.parseJellyfinMediaSegmentsJson("ep_2", introSkipperJson)
        assertEquals(1, fallbackSegs.size)
        assertEquals(JellyfinSegmentType.INTRO, fallbackSegs[0].type)
        assertEquals(82_500L, fallbackSegs[0].startMs)
        assertEquals(172_500L, fallbackSegs[0].endMs)
    }

    @Test
    fun parsePlaybackInfoAndTrickplay_buildsHlsUrlAndTileCoordinates() {
        val playbackInfoJson = """
            {
              "PlaySessionId": "ps_7788",
              "MediaSources": [
                {
                  "Id": "ms_1",
                  "Container": "mkv",
                  "SupportsDirectPlay": false,
                  "TranscodingUrl": "/Videos/ep_10/master.m3u8?MediaSourceId=ms_1&PlaySessionId=ps_7788"
                }
              ],
              "Trickplay": {
                "ms_1": {
                  "320": {
                    "Width": 320,
                    "Height": 180,
                    "TileWidth": 10,
                    "TileHeight": 10,
                    "ThumbnailCount": 240,
                    "Interval": 10000
                  }
                }
              }
            }
        """.trimIndent()

        val info = JellyfinJsonParsers.parseJellyfinPlaybackInfoJson(
            baseUrl = sampleJellyfinConfig.baseUrl,
            itemId = "ep_10",
            rawJson = playbackInfoJson
        )
        assertNotNull(info)
        assertEquals("ps_7788", info?.playSessionId)
        assertFalse(info?.supportsDirectPlay == true)
        assertEquals(
            "http://192.168.1.50:8096/Videos/ep_10/master.m3u8?MediaSourceId=ms_1&PlaySessionId=ps_7788",
            info?.hlsTranscodeUrl
        )
        val tp = info?.trickplay
        assertNotNull(tp)
        assertEquals(3, tp?.tileCount())
        // 100 thumbnails per tile at 10s interval -> 1,050,000ms is index 105 -> tile 1, frame 5
        val (tileIdx, frameIdx) = tp!!.computeTileAndFrameForPosition(1_050_000L)
        assertEquals(1, tileIdx)
        assertEquals(5, frameIdx)
        assertEquals(
            "http://192.168.1.50:8096/Videos/ep_10/Trickplay/320/1.jpg",
            tp.buildTileUrl(sampleJellyfinConfig.baseUrl, "ep_10", tileIdx)
        )
    }

    @Test
    fun parseSessionsAndSeerrJson_mapsActiveDevicesAndMediaRequests() {
        val sessionsJson = """
            [
              {
                "Id": "sess_1",
                "DeviceName": "Pixel 8 Pro",
                "Client": "Aero Player",
                "UserName": "Alex",
                "NowPlayingItem": { "Name": "Episode 4", "SeriesName": "Dandadan", "Type": "Episode", "RunTimeTicks": 10000000000 },
                "PlayState": { "PositionTicks": 2500000000, "IsPaused": false }
              }
            ]
        """.trimIndent()
        val sessions = JellyfinJsonParsers.parseJellyfinSessionsJson(sessionsJson)
        assertEquals(1, sessions.size)
        assertEquals("Dandadan • Episode 4", sessions[0].nowPlayingTitle)
        assertEquals(0.25f, sessions[0].progressFraction, 0.01f)
        assertFalse(sessions[0].isPaused)

        val seerrDiscoverJson = """
            {
              "results": [
                {
                  "id": 550,
                  "mediaType": "movie",
                  "title": "Fight Club",
                  "releaseDate": "1999-10-15",
                  "overview": "Insomniac office worker.",
                  "posterPath": "/pB8BM7pdSp6B6Ih7QZ4DrQ3PmJK.jpg",
                  "voteAverage": 8.4,
                  "mediaInfo": { "status": 5 }
                }
              ]
            }
        """.trimIndent()
        val seerrItems = JellyfinJsonParsers.parseSeerrDiscoverJson(seerrDiscoverJson)
        assertEquals(1, seerrItems.size)
        assertEquals("Available", seerrItems[0].statusBadge)
        val mapped = seerrItems[0].toDiscoverItem(sampleSeerrConfig)
        assertEquals("seerr:seerr_home:movie:550", mapped.id)
        assertEquals(DiscoverCategory.MOVIES, mapped.category)

        val seerrReqJson = """{"id":88,"type":"movie","status":2,"media":{"tmdbId":550}}"""
        val reqRes = JellyfinJsonParsers.parseSeerrRequestJson(seerrReqJson)
        assertEquals("Approved", reqRes?.statusLabel)
        assertEquals(550, reqRes?.mediaId)
    }

    @Test
    fun aniFinOrganizerAndQueueStore_sanitizesBuildsNfoSyncsAndExports() {
        val folder = AniFinOrganizerEngine.buildJellyfinAnimeFolder(
            animeTitle = "Re:ZERO -Starting Life? <Demo>",
            year = 2016,
            seasonNumber = 2
        )
        assertEquals("Anime/Re ZERO -Starting Life Demo (2016)/Season 02", folder)

        val filename = AniFinOrganizerEngine.buildJellyfinEpisodeFilename(
            animeTitle = "Frieren: Beyond",
            seasonNumber = 1,
            episodeNumber = 7,
            episodeTitle = "Like a Fairy Tale & More",
            extension = "mkv"
        )
        assertEquals("Frieren Beyond - S01E07 - Like a Fairy Tale & More.mkv", filename)

        val nfo = AniFinOrganizerEngine.buildJellyfinEpisodeNfo(
            animeTitle = "Frieren & Friends",
            seasonNumber = 1,
            episodeNumber = 1,
            episodeTitle = "Journey's <End>",
            synopsis = "First quest \"test\"",
            year = 2023
        )
        assertTrue(nfo.contains("<showtitle>Frieren &amp; Friends</showtitle>"))
        assertTrue(nfo.contains("<title>Journey&apos;s &lt;End&gt;</title>"))
        assertTrue(nfo.contains("<plot>First quest &quot;test&quot;</plot>"))

        val context = RuntimeEnvironment.getApplication()
        val store = AniFinQueueStore(context)
        val discoverItem = DiscoverItem(
            id = "ani_1",
            canonicalKey = "ani_1",
            title = "Dungeon Meshi",
            year = 2024,
            category = DiscoverCategory.ANIME,
            isSeries = true,
            isAnime = true
        )
        val ep = DiscoverEpisode(
            episodeNumber = 3,
            seasonNumber = 1,
            title = "Living Armor",
            streamUrl = "https://cdn.example.com/dm_03.mkv?token=1"
        )
        val queued = store.enqueueFromDiscoverEpisode(discoverItem, ep, "SUB")
        assertEquals("Anime/Dungeon Meshi (2024)/Season 01", queued.relativeFolderPath)
        assertEquals("Dungeon Meshi - S01E03 - Living Armor.mkv", queued.compliantFilename)
        assertEquals(AniFinQueueStatus.READY_FOR_JELLYFIN, queued.status)

        val syncedCount = store.syncAgainstLibraryItems(
            listOf(
                DiscoverItem(
                    id = "jf_dm",
                    canonicalKey = "jf_dm",
                    title = "Dungeon Meshi",
                    category = DiscoverCategory.ANIME
                )
            )
        )
        assertEquals(1, syncedCount)
        assertEquals(AniFinQueueStatus.SYNCED, store.queue.value.first().status)

        val manifestJson = store.exportManifestJson()
        assertTrue(manifestJson.contains("anifin-jellyfin-organizer-v1"))
        assertTrue(manifestJson.contains("Dungeon Meshi - S01E03 - Living Armor.mkv"))
    }

    @Test
    fun jellyfinPlaybackSessionRegistry_matchesExactAndStrippedUrls() {
        val ctx = JellyfinPlaybackSessionContext(
            server = sampleJellyfinConfig,
            itemId = "ep_44",
            playSessionId = "ps_1",
            segments = listOf(
                JellyfinMediaSegment("s1", "ep_44", JellyfinSegmentType.INTRO, 5_000L, 95_000L)
            )
        )
        val streamUrl = "http://192.168.1.50:8096/Videos/ep_44/stream.mp4?static=true&mediaSourceId=ms1"
        JellyfinPlaybackSessionRegistry.register(streamUrl, ctx)

        val exact = JellyfinPlaybackSessionRegistry.getForUrl(streamUrl)
        assertNotNull(exact)
        assertEquals("ep_44", exact?.itemId)
        assertEquals(1, exact?.segments?.size)

        val stripped = JellyfinPlaybackSessionRegistry.getForUrl("http://192.168.1.50:8096/Videos/ep_44/stream.mp4")
        assertNotNull(stripped)
        assertEquals("ps_1", stripped?.playSessionId)
    }
}
