package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.resolver.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SeanimeWorkspaceAndFilenameParserTest {

    private val seanimeConfig = SelfHostedServerConfig(
        id = "sea_1",
        displayName = "Aero Anime Server",
        serverType = SelfHostedServerType.SEANIME,
        baseUrl = "http://192.168.1.75:43211",
        accessToken = "bearer_sea_tok"
    )

    @Test
    fun parseStatusAndMissingEpisodes_extractsServerDetailsAndMissingCounts() {
        val statusJson = """
            {
              "data": {
                "version": "3.10.4",
                "os": "linux",
                "isOfflineMode": false,
                "user": { "name": "AeroWatcher" },
                "settings": {
                  "library": {
                    "libraryPath": "/media/Anime",
                    "libraryPaths": ["/media/AnimeMovies"]
                  }
                }
              }
            }
        """.trimIndent()
        val status = SeanimeJsonParsers.parseStatusJson(statusJson)
        assertNotNull(status)
        assertEquals("3.10.4", status?.version)
        assertEquals("AeroWatcher", status?.aniListUsername)
        assertEquals(listOf("/media/Anime", "/media/AnimeMovies"), status?.libraryPaths)

        val missingJson = """
            {
              "data": {
                "episodes": [
                  {
                    "mediaId": 154587,
                    "baseMedia": {
                      "id": 154587,
                      "title": { "english": "Frieren: Beyond Journey's End" },
                      "coverImage": { "large": "https://cdn.example.com/frieren.jpg" }
                    },
                    "episodes": [
                      { "episodeNumber": 12 },
                      { "episodeNumber": 13 },
                      { "episodeNumber": 14 }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()
        val missing = SeanimeJsonParsers.parseMissingEpisodesJson(missingJson)
        assertEquals(1, missing.size)
        assertEquals(154587, missing[0].mediaId)
        assertEquals(3, missing[0].totalMissingCount)
        assertEquals(listOf(12, 13, 14), missing[0].missingEpisodeNumbers)
        assertEquals(14, missing[0].latestEpisodeNumber)
    }

    @Test
    fun parseMediastreamTorrentQueueAndRules_mapsAllFields() {
        val mediaStreamJson = """
            {
              "data": {
                "filePath": "/media/Anime/Frieren/ep12.mkv",
                "streamType": "direct",
                "streamUrl": "/api/v1/mediastream/file?id=99",
                "hlsUrl": "/api/v1/mediastream/hls/master.m3u8",
                "mediaInfo": { "duration": 1440 },
                "subtitles": [
                  { "language": "eng", "title": "English Signs", "url": "/api/v1/mediastream/sub/0.ass" }
                ]
              }
            }
        """.trimIndent()
        val ms = SeanimeJsonParsers.parseMediastreamStartJson(
            baseUrl = seanimeConfig.baseUrl,
            mediaId = 154587,
            episodeNumber = 12,
            rawJson = mediaStreamJson
        )
        assertNotNull(ms)
        assertEquals("http://192.168.1.75:43211/api/v1/mediastream/file?id=99", ms?.streamUrl)
        assertEquals("http://192.168.1.75:43211/api/v1/mediastream/hls/master.m3u8", ms?.hlsUrl)
        assertEquals(1, ms?.subtitles?.size)
        assertEquals("http://192.168.1.75:43211/api/v1/mediastream/sub/0.ass", ms?.subtitles?.first()?.url)

        val torrentsJson = """
            {
              "data": [
                { "hash": "abc123", "name": "[SubsPlease] Dandadan - 08 (1080p).mkv", "progress": 0.65, "status": "downloading", "seeds": 142 }
              ]
            }
        """.trimIndent()
        val torrents = SeanimeJsonParsers.parseTorrentListJson(torrentsJson)
        assertEquals(1, torrents.size)
        assertEquals(65, torrents[0].progressPercent)
        assertEquals(142, torrents[0].seeds)

        val rulesJson = """
            {
              "data": [
                { "dbId": 7, "mediaId": 171018, "comparisonTitle": "Dandadan", "enabled": true, "resolution": "1080p", "releaseGroups": ["SubsPlease", "Erai-raws"] }
              ]
            }
        """.trimIndent()
        val rules = SeanimeJsonParsers.parseAutoDownloaderRulesJson(rulesJson)
        assertEquals(1, rules.size)
        assertEquals("Dandadan", rules[0].title)
        assertEquals(listOf("SubsPlease", "Erai-raws"), rules[0].releaseGroups)
    }

    @Test
    fun parseSeanimeCollectionJson_resolvesLocalFilePathsAndIds() {
        val raw = """
            {
              "data": {
                "lists": [
                  {
                    "entries": [
                      {
                        "mediaId": 154587,
                        "listData": { "status": "CURRENT", "progress": 10 },
                        "media": {
                          "id": 154587,
                          "title": { "english": "Frieren" }
                        },
                        "episodes": [
                          {
                            "episodeNumber": 11,
                            "displayTitle": "Winter in the Northern Lands",
                            "localFile": { "path": "/media/Anime/Frieren/ep11.mkv" }
                          }
                        ]
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val items = JellyfinJsonParsers.parseSeanimeCollectionJson(seanimeConfig, raw)
        assertEquals(1, items.size)
        assertTrue(items[0].licenseLabel.contains("Watching"))
        assertTrue(items[0].licenseLabel.contains("Ep 10"))
        val epUrl = items[0].seasons.first().episodes.first().streamUrl.orEmpty()
        assertTrue(epUrl.startsWith("http://192.168.1.75:43211/api/v1/mediastream/direct?path="))

        val ids = SelfHostedServerClient.extractSeanimeIds(items[0].id)
        assertEquals("sea_1" to 154587, ids)
        assertEquals("Bearer bearer_sea_tok", SelfHostedServerClient.buildSeanimeHeaders(seanimeConfig)["Authorization"])
    }

    @Test
    fun animeFilenameParser_parsesReleaseGroupsSeasonEpisodeCodecsAndMatchesCatalog() {
        val parsedSub = SeanimeAnimeFilenameParser.parse("[SubsPlease] Sousou no Frieren - 14v2 (1080p) [9A3F1B2C].mkv")
        assertEquals("SubsPlease", parsedSub.releaseGroup)
        assertEquals("Sousou no Frieren", parsedSub.animeTitle)
        assertEquals(1, parsedSub.seasonNumber)
        assertEquals(14, parsedSub.episodeNumber)
        assertEquals("1080p", parsedSub.resolution)
        assertEquals("9A3F1B2C", parsedSub.crc32Hash)
        assertEquals("mkv", parsedSub.extension)

        val parsedSxe = SeanimeAnimeFilenameParser.parse("Attack.on.Titan.S04E28.4K.HEVC.FLAC-Judas.mp4")
        assertEquals("Attack on Titan", parsedSxe.animeTitle)
        assertEquals(4, parsedSxe.seasonNumber)
        assertEquals(28, parsedSxe.episodeNumber)
        assertEquals("2160p", parsedSxe.resolution)
        assertEquals("HEVC", parsedSxe.videoCodec)
        assertEquals("FLAC", parsedSxe.audioCodec)
        assertEquals("mp4", parsedSxe.extension)

        val matched = SeanimeAnimeFilenameParser.matchToDiscoverCatalog(
            parsed = parsedSub,
            catalog = listOf(
                DiscoverItem(
                    id = "ani_1",
                    canonicalKey = "ani_1",
                    title = "Sousou no Frieren",
                    category = DiscoverCategory.ANIME
                )
            )
        )
        assertNotNull(matched)
        assertEquals("ani_1", matched?.id)
    }
}
