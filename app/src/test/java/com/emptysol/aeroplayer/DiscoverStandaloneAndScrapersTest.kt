package com.emptysol.aeroplayer

import android.content.Context
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.seanime.SeanimeContinuityEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimePlaylistEntity
import com.emptysol.aeroplayer.data.database.seanime.SeanimePlaylistEpisodeEntity
import com.emptysol.aeroplayer.data.sources.ExtToDiscoverySource
import com.emptysol.aeroplayer.data.sources.IndexerTorrentRelease
import com.emptysol.aeroplayer.data.sources.NyaaRssDiscoverySource
import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverProviderId
import com.emptysol.aeroplayer.resolver.seanime.*
import com.emptysol.aeroplayer.ui.components.DiscoverAppTab
import com.emptysol.aeroplayer.ui.components.seanime.AeroDiscoverMinimalDrawer
import com.emptysol.aeroplayer.ui.components.seanime.AeroDiscoverUnifiedTopBar
import com.emptysol.aeroplayer.ui.components.seanime.AeroOrganizedSearchSections
import com.emptysol.aeroplayer.ui.components.seanime.AeroSeanimeAnimeStreamToolsPanel
import com.emptysol.aeroplayer.ui.theme.MyApplicationTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiscoverStandaloneAndScrapersTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun nyaaRssParser_extractsInfoHashSeedersSizeAndBuildsMagnet() {
        val sampleRss = """
            <rss xmlns:nyaa="https://nyaa.si/xmlns/nyaa" version="2.0">
              <channel>
                <item>
                  <title>[SubsPlease] Sousou no Frieren - 14 (1080p) [ABC12345].mkv</title>
                  <link>https://nyaa.si/download/12345.torrent</link>
                  <guid isPermaLink="true">https://nyaa.si/view/12345</guid>
                  <nyaa:seeders>145</nyaa:seeders>
                  <nyaa:leechers>12</nyaa:leechers>
                  <nyaa:downloads>3200</nyaa:downloads>
                  <nyaa:infoHash>ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b</nyaa:infoHash>
                  <nyaa:category>Anime - English-translated</nyaa:category>
                  <nyaa:size>1.4 GiB</nyaa:size>
                  <nyaa:trusted>Yes</nyaa:trusted>
                  <nyaa:remake>No</nyaa:remake>
                </item>
              </channel>
            </rss>
        """.trimIndent()

        val parsed = NyaaRssDiscoverySource.parseNyaaRssXml(sampleRss)
        assertEquals(1, parsed.size)
        val item = parsed.first()
        assertEquals("ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b", item.infoHash)
        assertEquals(145, item.seeders)
        assertEquals(12, item.leechers)
        assertTrue(item.trusted)
        assertTrue(item.magnetUrl.startsWith("magnet:?xt=urn:btih:ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b"))
        assertTrue(item.sizeBytes > 1_000_000_000L)
    }

    @Test
    fun extToHtmlParser_extractsReleasesAndDetectsAntiBotChallenge() {
        val sampleHtml = """
            <table>
              <tr>
                <td><a href="/torrent/frieren-14-1080p-99/">Frieren Beyond Journeys End E14 1080p</a></td>
                <td><a href="magnet:?xt=urn:btih:ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b&amp;tr=udp%3A%2F%2Ftracker.opentrackr.org%3A1337%2Fannounce">Magnet</a></td>
                <td><a href="/download/99.torrent">Torrent</a></td>
                <td>1.4 GB</td>
                <td class="seeders">42</td>
                <td class="leechers">3</td>
              </tr>
            </table>
        """.trimIndent()

        val releases = ExtToDiscoverySource.parseExtToHtmlTable(sampleHtml, "https://ext.to")
        assertEquals(1, releases.size)
        assertEquals("ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b", releases.first().infoHash)
        assertEquals("https://ext.to/download/99.torrent", releases.first().torrentUrl)
        assertEquals(42, releases.first().seeders)

        assertTrue(ExtToDiscoverySource.looksLikeAntiBotChallenge("<html><script src='/cdn-cgi/challenge-platform/h/b'></script>Just a moment... cf-browser-verification</html>"))
        assertFalse(ExtToDiscoverySource.looksLikeAntiBotChallenge(sampleHtml))
    }

    @Test
    fun torrentLinkMerger_deduplicatesInfoHashAndPreservesMaxSeedersAcrossMirrors() {
        val sharedHash = "ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b"
        val inputs = listOf(
            IndexerTorrentRelease(
                sourceId = "nyaa_si",
                sourceName = "Nyaa.si",
                title = "[SubsPlease] Sousou no Frieren - 14 (1080p).mkv",
                infoHash = sharedHash,
                torrentUrl = "https://nyaa.si/download/12345.torrent",
                magnetUrl = "magnet:?xt=urn:btih:$sharedHash&tr=http://nyaa.tracker.wf:7777/announce",
                sizeBytes = 1_500_000_000L,
                formattedSize = "1.4 GiB",
                seeders = 85,
                trusted = true
            ),
            IndexerTorrentRelease(
                sourceId = "ext_to",
                sourceName = "Ext.to",
                title = "[SubsPlease] Sousou no Frieren - 14 (1080p).mkv",
                infoHash = sharedHash,
                torrentUrl = "https://ext.to/download/99.torrent",
                magnetUrl = "magnet:?xt=urn:btih:$sharedHash&tr=udp://tracker.opentrackr.org:1337/announce",
                sizeBytes = 1_500_000_000L,
                formattedSize = "1.4 GB",
                seeders = 40
            ),
            IndexerTorrentRelease(
                sourceId = "nyaa_si",
                sourceName = "Nyaa.si",
                title = "[SubsPlease] Sousou no Frieren - 14 (720p).mkv",
                infoHash = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                torrentUrl = "https://nyaa.si/download/12346.torrent",
                magnetUrl = "magnet:?xt=urn:btih:aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa",
                sizeBytes = 750_000_000L,
                formattedSize = "700 MiB",
                seeders = 30
            )
        )

        val merged = TorrentLinkMergerEngine.mergeReleases(inputs, SeanimeAutoSelectProfile())
        assertEquals(2, merged.size)
        val top = merged.first()
        assertEquals(sharedHash, top.canonicalHash)
        // Crucial: seeders MUST NOT be summed across duplicate sources (85 max, not 125)
        assertEquals(85, top.bestSeeders)
        assertEquals(listOf("Nyaa.si", "Ext.to"), top.sources)
        assertEquals(2, top.torrentMirrorUrls.size)
        assertTrue(top.mergedMagnetUri.contains("nyaa.tracker.wf"))
        assertTrue(top.mergedMagnetUri.contains("tracker.opentrackr.org"))

        val grouped = TorrentLinkMergerEngine.organizeByCanonicalMedia(merged)
        assertEquals(1, grouped.size)
        assertEquals(2, grouped.first().releases.size)
    }

    @Test
    fun roomOfflineDaoAndSafScanner_persistContinuityPlaylistsSequelsAndLocalFiles() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val dao = db.seanimeOfflineDao()

        dao.upsertContinuity(
            SeanimeContinuityEntity(
                mediaId = 154587,
                title = "Sousou no Frieren",
                episodeNumber = 14,
                currentTimeSec = 420.0,
                durationSec = 1440.0
            )
        )
        val continuity = dao.observeContinuity().first()
        assertEquals(1, continuity.size)
        assertEquals(14, continuity.first().episodeNumber)

        dao.upsertPlaylist(SeanimePlaylistEntity(id = "pl1", name = "Weekend Binge"))
        dao.upsertPlaylistEpisodes(
            listOf(
                SeanimePlaylistEpisodeEntity(
                    id = "ep1",
                    playlistId = "pl1",
                    mediaId = 154587,
                    episodeNumber = 14,
                    displayTitle = "Frieren Ep 14",
                    sortOrder = 0
                )
            )
        )
        assertEquals(1, dao.observePlaylistsWithItems().first().first().items.size)
        dao.deletePlaylist("pl1")
        assertTrue(dao.observePlaylistsWithItems().first().isEmpty())

        val candidates = listOf(SeanimeMatchCandidate(id = "al_154587", title = "Sousou no Frieren", season = 1))
        val report = LocalSafLibraryScanner.scanDescriptors(
            descriptors = listOf(
                SafScannedFileDescriptor(
                    uriString = "content://tree/doc1",
                    displayName = "[SubsPlease] Sousou no Frieren - 14 (1080p) [ABC12345].mkv",
                    sizeBytes = 1_200_000_000L
                ),
                SafScannedFileDescriptor(
                    uriString = "content://tree/doc2",
                    displayName = "Sousou no Frieren Vol 01.cbz",
                    sizeBytes = 45_000_000L
                )
            ),
            rootLabel = "AnimeFolder",
            catalogCandidates = candidates
        )
        assertEquals(2, report.items.size)
        assertTrue(report.items.any { it.isMangaArchive })
        assertTrue(report.items.first { !it.isMangaArchive }.matchedMediaId == "al_154587")
        dao.upsertLocalLibraryItems(report.items)
        assertEquals(2, dao.observeLocalLibraryItems().first().size)
        db.close()
    }

    @Test
    fun directAniListAndJikanParsers_computeMissedSequelsStatsAndFiller() {
        val aniListJson = """
            {
              "data": {
                "User": {
                  "id": 42,
                  "name": "AeroUser",
                  "statistics": {
                    "anime": {
                      "count": 18,
                      "minutesWatched": 7200,
                      "episodesWatched": 300,
                      "meanScore": 84.5,
                      "genres": [{ "genre": "Fantasy", "count": 9, "minutesWatched": 3600, "meanScore": 88.0 }]
                    },
                    "manga": { "count": 5, "chaptersRead": 210, "volumesRead": 12 }
                  }
                },
                "MediaListCollection": {
                  "lists": [
                    {
                      "status": "COMPLETED",
                      "entries": [
                        {
                          "status": "COMPLETED",
                          "media": {
                            "id": 100,
                            "title": { "english": "Frieren" },
                            "relations": {
                              "edges": [
                                {
                                  "relationType": "SEQUEL",
                                  "node": {
                                    "id": 200,
                                    "type": "ANIME",
                                    "format": "TV",
                                    "status": "FINISHED",
                                    "episodes": 12,
                                    "title": { "english": "Frieren Season 2" }
                                  }
                                }
                              ]
                            }
                          }
                        }
                      ]
                    }
                  ]
                }
              }
            }
        """.trimIndent()

        val snap = SeanimeDirectAniListAndFillerService.parseUserSyncJson("AeroUser", aniListJson)
        assertNotNull(snap)
        assertEquals(300, snap?.stats?.episodesWatched)
        assertEquals(1, snap?.missedSequels?.size)
        assertEquals(200, snap?.missedSequels?.first()?.mediaId)

        val jikanFiller = """
            {
              "data": [
                { "mal_id": 1, "title": "Start", "filler": false, "recap": false },
                { "mal_id": 2, "title": "Hot Springs", "filler": true, "recap": false }
              ]
            }
        """.trimIndent()
        val eps = SeanimeDirectAniListAndFillerService.parseJikanEpisodesFillerJson(jikanFiller)
        assertEquals(2, eps.size)
        assertFalse(eps[0].isFiller)
        assertTrue(eps[1].isFiller)
    }

    @Test
    fun minimalDrawerAndStandaloneTools_renderCleanlyWithoutWatchParty() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                AeroDiscoverMinimalDrawer(
                    activeTab = DiscoverAppTab.HOME,
                    selectedProvider = DiscoverProviderId.ALL_SOURCES,
                    aniListUsername = "AeroUser",
                    localLibraryCount = 6,
                    continuityCount = 2,
                    playlistCount = 1,
                    autoRuleCount = 3,
                    onSelectTab = {},
                    onSelectIndexer = {},
                    onOpenOfflineSheet = {},
                    onOpenMangaReader = {},
                    onOpenCommandPalette = {},
                    onOpenTorrents = {},
                    onSwitchToPlayer = {}
                )
            }
        }
        composeRule.onNodeWithTag("aero_discover_menu_drawer").assertIsDisplayed()
        composeRule.onNodeWithText("Nyaa.si Anime & Manga").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Local Folder Scanner").performScrollTo().assertIsDisplayed()
        assertTrue(composeRule.onAllNodesWithText("Watch Party (Nakama)").fetchSemanticsNodes().isEmpty())
    }

    @Test
    fun standaloneReleaseFinder_rendersWithoutAnimeServer() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                AeroSeanimeAnimeStreamToolsPanel(
                    item = DiscoverItem(
                        id = "jikan_52991",
                        canonicalKey = "frieren",
                        title = "Sousou no Frieren",
                        category = DiscoverCategory.ANIME,
                        isSeries = true,
                        isAnime = true
                    ),
                    hasAnimeServer = false,
                    onlineProviders = emptyList(),
                    onlineEpisodes = emptyList(),
                    torrentResults = listOf(
                        SeanimeScoredCandidate(
                            candidate = SeanimeTorrentCandidate(
                                name = "[SubsPlease] Sousou no Frieren - 14 (1080p).mkv",
                                provider = "Nyaa.si",
                                resolution = "1080p",
                                seeders = 90
                            ),
                            score = 45,
                            passedFilters = true
                        )
                    ),
                    fillerEpisodes = mapOf(2 to true),
                    isLoadingTools = false,
                    onLoadOnlineProvidersAndEpisodes = { _, _ -> },
                    onPlayOnlineEpisode = { _, _, _ -> },
                    onSearchServerTorrents = { _, _ -> },
                    onStreamTorrentCandidate = {},
                    onDownloadTorrentCandidate = {},
                    onSmartPlayBestRelease = { _, _ -> }
                )
            }
        }
        composeRule.onNodeWithTag("aero_seanime_detail_tools_panel").assertIsDisplayed()
        composeRule.onNodeWithText("Smart Play").assertIsDisplayed()
        composeRule.onNodeWithText("Filler episodes: 2").assertIsDisplayed()
    }

    @Test
    fun unifiedTopBarAndOrganizedSearch_groupCategoriesCleanly() {
        val sampleItems = listOf(
            DiscoverItem(id = "jikan_1", canonicalKey = "frieren", title = "Frieren", category = DiscoverCategory.ANIME, isAnime = true),
            DiscoverItem(id = "jikan_manga_1", canonicalKey = "vagabond", title = "Vagabond", category = DiscoverCategory.MANGA),
            DiscoverItem(id = "tvmaze_1", canonicalKey = "severance", title = "Severance", category = DiscoverCategory.WEB_SERIES, isSeries = true),
            DiscoverItem(id = "ia_1", canonicalKey = "sintel", title = "Sintel", category = DiscoverCategory.MOVIES)
        )
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.verticalScroll(
                        rememberScrollState()
                    )
                ) {
                    AeroDiscoverUnifiedTopBar(
                        activeTab = DiscoverAppTab.EXPLORE,
                        aniListUsername = "Shubh",
                        isSearchVisible = true,
                        searchQuery = "frieren",
                        onOpenMenuDrawer = {},
                        onToggleSearch = {},
                        onSearchQueryChange = {},
                        onSubmitSearch = {},
                        onClearSearch = {},
                        onSwitchToLibrary = {}
                    )
                    AeroOrganizedSearchSections(
                        query = "frieren",
                        items = sampleItems,
                        mergedReleases = listOf(
                            MergedTorrentRelease(
                                canonicalHash = "ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b",
                                title = "[SubsPlease] Frieren - 14 (1080p).mkv",
                                parsedTitle = "Frieren",
                                resolution = "1080p",
                                releaseGroup = "SubsPlease",
                                episodeNumber = 14,
                                sizeBytes = 1_400_000_000L,
                                formattedSize = "1.4 GiB",
                                sources = listOf("Nyaa.si"),
                                seederBreakdown = mapOf("Nyaa.si" to 80),
                                bestSeeders = 80,
                                bestLeechers = 5,
                                trusted = true,
                                mergedMagnetUri = "magnet:?xt=urn:btih:ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b",
                                torrentMirrorUrls = emptyList()
                            )
                        ),
                        watchlistKeys = emptySet(),
                        onOpenDetail = {},
                        onQuickPlay = {},
                        onToggleWatchlist = {},
                        onStreamRelease = {},
                        onDownloadRelease = {}
                    )
                }
            }
        }
        composeRule.onNodeWithTag("discover_menu_drawer_button").assertIsDisplayed()
        composeRule.onNodeWithTag("aero_organized_search_sections").assertIsDisplayed()
        composeRule.onNodeWithText("Anime").assertIsDisplayed()
        composeRule.onNodeWithText("Manga").performScrollTo().assertIsDisplayed()
    }
}
