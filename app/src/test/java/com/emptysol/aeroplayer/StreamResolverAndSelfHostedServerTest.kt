package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.core.security.PlaybackSourcePolicy
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.player.StreamHeaderRegistry
import com.emptysol.aeroplayer.resolver.*
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamResolverAndSelfHostedServerTest {

    @After
    fun tearDown() {
        StreamHeaderRegistry.clearAll()
    }

    @Test
    fun selfHostedUrlValidator_allowsLanJellyfinAndPublicHttps_blocksMetadataAndUnsafeSchemes() {
        val lanJellyfin = SourceUrlValidator.validateSelfHostedServerUrl("http://192.168.1.40:8096/")
        assertTrue(lanJellyfin.isValid)
        assertEquals("http://192.168.1.40:8096", lanJellyfin.normalizedUrl)

        val publicHttps = SourceUrlValidator.validateSelfHostedServerUrl("https://media.example.com")
        assertTrue(publicHttps.isValid)

        // Cloud metadata & wildcard hosts MUST be blocked
        assertFalse(SourceUrlValidator.validateSelfHostedServerUrl("http://169.254.169.254/latest/meta-data").isValid)
        assertFalse(SourceUrlValidator.validateSelfHostedServerUrl("http://metadata.google.internal/computeMetadata/v1/").isValid)
        assertFalse(SourceUrlValidator.validateSelfHostedServerUrl("http://0.0.0.0:8096").isValid)

        // Unsafe schemes & embedded credentials MUST be blocked
        assertFalse(SourceUrlValidator.validateSelfHostedServerUrl("javascript:alert(1)").isValid)
        assertFalse(SourceUrlValidator.validateSelfHostedServerUrl("file:///etc/passwd").isValid)
        assertFalse(SourceUrlValidator.validateSelfHostedServerUrl("http://user:pass@192.168.1.40:8096").isValid)
    }

    @Test
    fun playbackSourcePolicy_gatesSelfHostedLanStreamsExplicitly() {
        val lanStream = "http://192.168.1.40:8096/Videos/abc123/stream.mp4?static=true"
        assertFalse(PlaybackSourcePolicy.validatePlaybackUri(lanStream, allowSelfHostedLan = false).allowed)
        assertTrue(PlaybackSourcePolicy.validatePlaybackUri(lanStream, allowSelfHostedLan = true).allowed)

        // Metadata endpoints remain blocked even with allowSelfHostedLan = true
        assertFalse(
            PlaybackSourcePolicy.validatePlaybackUri(
                "http://169.254.169.254/latest/meta-data",
                allowSelfHostedLan = true
            ).allowed
        )
    }

    @Test
    fun streamHeaderRegistry_sanitizesCrlfBlocksHostHeaderAndStoresPerUrl() {
        val url = "http://192.168.1.40:8096/Videos/101/stream.mp4?static=true"
        val sanitized = StreamHeaderRegistry.sanitizeHeaders(
            mapOf(
                "X-Emby-Token" to "tok_abc123\r\nEvil: injected",
                "Referer" to "https://media.example.com/watch",
                "Host" to "spoofed.example.com",
                "Content-Length" to "999",
                "Invalid Header!" to "value"
            )
        )

        assertEquals("tok_abc123Evil: injected", sanitized["X-Emby-Token"])
        assertEquals("https://media.example.com/watch", sanitized["Referer"])
        assertFalse(sanitized.containsKey("Host"))
        assertFalse(sanitized.containsKey("Content-Length"))
        assertFalse(sanitized.containsKey("Invalid Header!"))

        StreamHeaderRegistry.registerHeaders(url, sanitized)
        val retrieved = StreamHeaderRegistry.getHeadersForUrl(url)
        assertEquals("tok_abc123Evil: injected", retrieved["X-Emby-Token"])
        assertEquals("https://media.example.com/watch", StreamHeaderRegistry.findHeaderIgnoreCase(retrieved, "referer"))
    }

    @Test
    fun jellyfinParsers_parseMoviesSeriesEpisodesAndExternalSubtitles() {
        val config = SelfHostedServerConfig(
            id = "srv_home",
            displayName = "Living Room Jellyfin",
            serverType = SelfHostedServerType.JELLYFIN,
            baseUrl = "http://192.168.1.40:8096",
            userId = "u1",
            accessToken = "secret_token_123"
        )

        val itemsJson = """
            {
              "Items": [
                {
                  "Id": "mov1",
                  "Name": "Big Buck Bunny",
                  "Type": "Movie",
                  "ProductionYear": 2008,
                  "CommunityRating": 8.2,
                  "RunTimeTicks": 6000000000,
                  "Genres": ["Animation", "Comedy"],
                  "Overview": "An open-source short film.",
                  "MediaSources": [
                    {
                      "Id": "src1",
                      "Container": "mkv",
                      "Size": 104857600,
                      "MediaStreams": [
                        { "Type": "Video", "Height": 2160 },
                        { "Type": "Subtitle", "Index": 2, "Language": "eng", "DisplayTitle": "English", "Codec": "subrip" }
                      ]
                    }
                  ]
                }
              ]
            }
        """.trimIndent()

        val items = SelfHostedServerClient.parseJellyfinItemsJson(config, itemsJson)
        assertEquals(1, items.size)
        val movie = items.first()
        assertEquals("jellyfin:srv_home:mov1", movie.id)
        assertEquals("Big Buck Bunny", movie.title)
        assertEquals(2008, movie.year)
        assertEquals("10m", movie.durationLabel)
        assertEquals("http://192.168.1.40:8096/Items/mov1/Images/Primary?maxWidth=400&quality=88", movie.posterUrl)
        assertEquals(1, movie.sources.size)
        assertEquals("4K Direct", movie.sources.first().qualityLabel)
        assertEquals(
            "http://192.168.1.40:8096/Videos/mov1/stream.mkv?static=true&mediaSourceId=src1",
            movie.sources.first().streamUrl
        )
        assertEquals(1, movie.sources.first().subtitles.size)
        assertEquals(
            "http://192.168.1.40:8096/Videos/mov1/src1/Subtitles/2/Stream.srt",
            movie.sources.first().subtitles.first().url
        )

        val episodesJson = """
            {
              "Items": [
                {
                  "Id": "ep2",
                  "Name": "Second Contact",
                  "ParentIndexNumber": 1,
                  "IndexNumber": 2,
                  "RunTimeTicks": 14400000000,
                  "MediaSources": [
                    { "Id": "ep2src", "Container": "mp4", "MediaStreams": [{ "Type": "Video", "Height": 1080 }] }
                  ]
                },
                {
                  "Id": "ep1",
                  "Name": "Pilot",
                  "ParentIndexNumber": 1,
                  "IndexNumber": 1,
                  "RunTimeTicks": 15000000000
                }
              ]
            }
        """.trimIndent()

        val seasons = SelfHostedServerClient.parseJellyfinEpisodesJson(config, episodesJson)
        assertEquals(1, seasons.size)
        assertEquals(2, seasons.first().episodes.size)
        assertEquals(1, seasons.first().episodes[0].episodeNumber)
        assertEquals("Pilot", seasons.first().episodes[0].title)
        assertEquals(2, seasons.first().episodes[1].episodeNumber)
        assertEquals("24m", seasons.first().episodes[1].durationLabel)
    }

    @Test
    fun seanimeParser_parsesAnimeCollectionEntries() {
        val config = SelfHostedServerConfig(
            id = "srv_sea",
            displayName = "My Seanime",
            serverType = SelfHostedServerType.SEANIME,
            baseUrl = "http://192.168.1.50:43211"
        )
        val raw = """
            {
              "data": {
                "lists": [
                  {
                    "entries": [
                      {
                        "mediaId": 154587,
                        "media": {
                          "id": 154587,
                          "title": { "english": "Frieren: Beyond Journey's End", "romaji": "Sousou no Frieren" },
                          "coverImage": { "large": "https://cdn.example.com/frieren.jpg" },
                          "seasonYear": 2023,
                          "averageScore": 91,
                          "genres": ["Adventure", "Fantasy"]
                        },
                        "episodes": [
                          { "episodeNumber": 1, "displayTitle": "The Journey's End" }
                        ]
                      }
                    ]
                  }
                ]
              }
            }
        """.trimIndent()

        val items = SelfHostedServerClient.parseSeanimeCollectionJson(config, raw)
        assertEquals(1, items.size)
        assertEquals("Frieren: Beyond Journey's End", items.first().title)
        assertTrue(items.first().isAnime)
        assertEquals(9.1f, items.first().rating!!, 0.01f)
        assertEquals(1, items.first().seasons.first().episodes.size)
    }

    @Test
    fun jsonManifestProvider_parsesDeclarativeManifestAndStreamsWithHeadersAndSubtitles() {
        val manifestJson = """
            {
              "id": "org.example.openstreams",
              "name": "Open Archive Resolver",
              "version": "1.2.0",
              "description": "Declarative public-domain JSON stream catalog",
              "types": ["movie", "series"]
            }
        """.trimIndent()

        val addon = JsonManifestStreamProvider.parseManifestJson(
            manifestUrl = "https://streams.example.com/addon/manifest.json",
            rawJson = manifestJson
        )
        assertNotNull(addon)
        assertEquals("Open Archive Resolver", addon!!.name)
        assertEquals("https://streams.example.com/addon", addon.baseUrl)
        assertEquals(listOf("movie", "series"), addon.supportedTypes)

        val streamRespJson = """
            {
              "streams": [
                {
                  "name": "CDN 1080p",
                  "title": "Sintel Open Movie 1080p",
                  "url": "https://cdn.example.com/sintel/master.m3u8",
                  "behaviorHints": {
                    "proxyHeaders": {
                      "request": {
                        "Referer": "https://cdn.example.com/",
                        "User-Agent": "AeroCustom/1.0",
                        "Host": "blocked.evil.com"
                      }
                    }
                  },
                  "subtitles": [
                    { "lang": "en", "label": "English", "url": "https://cdn.example.com/sintel/en.vtt" }
                  ]
                },
                {
                  "name": "Blocked SSRF",
                  "url": "http://169.254.169.254/secret.mp4"
                }
              ]
            }
        """.trimIndent()

        val resolved = JsonManifestStreamProvider.parseStreamsResponseJson(
            providerId = addon.id,
            providerName = addon.name,
            rawJson = streamRespJson,
            allowSelfHostedLan = false
        )
        assertEquals(1, resolved.size)
        val first = resolved.first()
        assertEquals("1080p", first.qualityLabel)
        assertEquals("HLS", first.transportLabel)
        assertEquals("https://cdn.example.com/", first.httpHeaders["Referer"])
        assertEquals("AeroCustom/1.0", first.httpHeaders["User-Agent"])
        assertFalse(first.httpHeaders.containsKey("Host"))
        assertEquals(1, first.subtitles.size)
        assertEquals("https://cdn.example.com/sintel/en.vtt", first.subtitles.first().url)
    }

    @Test
    fun localLibraryStreamProvider_matchesLocalMovieAndEpisodeFiles() {
        val localFiles = listOf(
            MediaEntity(
                uriString = "content://media/external/video/media/10",
                title = "Sintel 2010 4K",
                artist = null,
                album = "Movies",
                duration = 888_000L,
                size = 500_000_000L,
                dateAdded = 1L,
                isVideo = true,
                path = "/storage/emulated/0/Movies/Sintel.2010.2160p.mkv",
                mimeType = "video/x-matroska",
                subtitleUri = "content://media/external/file/11"
            ),
            MediaEntity(
                uriString = "content://media/external/video/media/20",
                title = "Cosmos S01E03",
                artist = null,
                album = "Series",
                duration = 2_400_000L,
                size = 700_000_000L,
                dateAdded = 2L,
                isVideo = true,
                path = "/storage/emulated/0/TV/Cosmos.S01E03.1080p.mp4",
                mimeType = "video/mp4"
            )
        )

        val movieMatches = LocalLibraryStreamProvider.matchLocalMedia(
            candidates = localFiles,
            request = StreamResolveRequest(itemId = "m1", title = "Sintel", mediaType = "movie")
        )
        assertEquals(1, movieMatches.size)
        assertTrue(movieMatches.first().isLocalFile)
        assertEquals(1, movieMatches.first().subtitles.size)

        val epMatches = LocalLibraryStreamProvider.matchLocalMedia(
            candidates = localFiles,
            request = StreamResolveRequest(
                itemId = "s1",
                title = "Cosmos",
                mediaType = "series",
                seasonNumber = 1,
                episodeNumber = 3
            )
        )
        assertEquals(1, epMatches.size)
        assertEquals("content://media/external/video/media/20", epMatches.first().streamUrl)

        val wrongEpMatches = LocalLibraryStreamProvider.matchLocalMedia(
            candidates = localFiles,
            request = StreamResolveRequest(
                itemId = "s1",
                title = "Cosmos",
                mediaType = "series",
                seasonNumber = 1,
                episodeNumber = 9
            )
        )
        assertTrue(wrongEpMatches.isEmpty())
    }
}
