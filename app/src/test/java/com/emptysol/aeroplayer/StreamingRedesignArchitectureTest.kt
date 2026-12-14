package com.emptysol.aeroplayer

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.emptysol.aeroplayer.data.database.HistoryEntity
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.resolver.seanime.MergedTorrentRelease
import com.emptysol.aeroplayer.ui.components.media.*
import com.emptysol.aeroplayer.ui.navigation.AeroStreamingBottomNav
import com.emptysol.aeroplayer.ui.navigation.AeroStreamingNavRail
import com.emptysol.aeroplayer.ui.navigation.AppPrimarySection
import com.emptysol.aeroplayer.ui.player.*
import com.emptysol.aeroplayer.ui.screens.streaming.*
import com.emptysol.aeroplayer.ui.theme.AeroTheme
import com.emptysol.aeroplayer.ui.theme.MyApplicationTheme
import com.emptysol.aeroplayer.ui.viewmodel.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * End-to-end verification of the unified streaming architecture across Phases 2–10:
 * design tokens, reduced motion, 6-section adaptive navigation, Home, Search,
 * Details/Episodes, Personal Library, Player controls/gestures, and Continue Watching logic.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StreamingRedesignArchitectureTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun designTokens_exposeCentralizedScalesAndHonorReducedMotion() {
        var resolvedNormalMs = -1
        var resolvedReducedMs = -1
        var capturedRadiusDp = 0f

        composeRule.setContent {
            MyApplicationTheme(darkTheme = true, reducedMotion = false) {
                resolvedNormalMs = AeroTheme.motion.duration(AeroTheme.motion.mediumMs)
                capturedRadiusDp = AeroTheme.radius.md.value
            }
            MyApplicationTheme(darkTheme = true, reducedMotion = true) {
                resolvedReducedMs = AeroTheme.motion.duration(AeroTheme.motion.mediumMs)
            }
        }

        assertEquals(260, resolvedNormalMs)
        assertEquals(0, resolvedReducedMs)
        assertTrue(capturedRadiusDp > 0f)
    }

    @Test
    fun sixTabBottomNav_andNavRail_switchAllPrimarySectionsWithDownloadBadge() {
        val selected = mutableStateOf(AppPrimarySection.HOME)
        val useRail = mutableStateOf(false)
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                if (useRail.value) {
                    AeroStreamingNavRail(
                        currentSection = selected.value,
                        activeDownloadCount = 2,
                        onSelectSection = { selected.value = it }
                    )
                } else {
                    AeroStreamingBottomNav(
                        currentSection = selected.value,
                        activeDownloadCount = 3,
                        onSelectSection = { selected.value = it }
                    )
                }
            }
        }

        AppPrimarySection.entries.forEach { section ->
            composeRule.onNodeWithTag("streaming_nav_${section.route}").assertIsDisplayed().performClick()
            assertEquals(section, selected.value)
        }
        composeRule.onNodeWithText("3").assertIsDisplayed()

        useRail.value = true
        composeRule.onNodeWithTag("aero_streaming_nav_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_rail_search").performClick()
        assertEquals(AppPrimarySection.SEARCH, selected.value)
    }

    @Test
    fun streamingHomeScreen_displaysFeaturedHero_continueWatching_andCollections() {
        var removedId: String? = null
        val sampleMovie = DiscoverItem(
            id = "m_1",
            canonicalKey = "sintel",
            title = "Sintel",
            year = 2010,
            category = DiscoverCategory.MOVIES,
            synopsis = "A girl searches for a baby dragon."
        )
        val homeState = StreamingHomeUiState(
            isLoading = false,
            hero = FeaturedHeroData(
                id = "m_1",
                title = "Sintel",
                subtitle = "2010 • Animation",
                synopsis = "A girl searches for a baby dragon.",
                backdropUrl = null,
                posterUrl = null,
                categoryLabel = "Movies",
                qualityLabel = "4K"
            ),
            heroItem = sampleMovie,
            allItems = listOf(sampleMovie),
            sections = listOf(
                HomeCollectionSection("trending", "Trending Now", DiscoverCategory.ALL, listOf(sampleMovie))
            )
        )
        val cw = listOf(
            ContinueWatchingEntry(
                id = "cw_1",
                title = "Frieren",
                episodeLabel = "Episode 14",
                remainingLabel = "12m left",
                artworkUrl = null,
                progressFraction = 0.45f
            )
        )

        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                StreamingHomeScreen(
                    homeState = homeState,
                    continueWatching = cw,
                    watchlistIds = emptySet(),
                    onPlayHero = {},
                    onOpenDetails = {},
                    onToggleWatchlist = {},
                    onResumeContinueWatching = {},
                    onRemoveContinueWatching = { removedId = it.id },
                    onSeeAllCategory = {},
                    onOpenLocalLibrary = {},
                    onRetry = {}
                )
            }
        }

        composeRule.onNodeWithTag("featured_hero_banner").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_home_lazy_column").performScrollToNode(hasText("Continue Watching"))
        composeRule.onNodeWithText("Continue Watching").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Remove Frieren from history").performClick()
        assertEquals("cw_1", removedId)
        composeRule.onNodeWithTag("streaming_home_lazy_column").performScrollToNode(hasText("Trending Now"))
        composeRule.onNodeWithText("Trending Now").assertIsDisplayed()
    }

    @Test
    fun streamingSearchScreen_separatesMediaEntitiesFromSourceReleases() {
        val sampleAnime = DiscoverItem(
            id = "a_1",
            canonicalKey = "frieren",
            title = "Frieren: Beyond Journey's End",
            category = DiscoverCategory.ANIME,
            isAnime = true
        )
        val release = MergedTorrentRelease(
            canonicalHash = "ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b",
            title = "[SubsPlease] Frieren - 14 (1080p).mkv",
            parsedTitle = "Frieren",
            resolution = "1080p",
            releaseGroup = "SubsPlease",
            episodeNumber = 14,
            sizeBytes = 1_400_000_000L,
            formattedSize = "1.4 GiB",
            sources = listOf("Nyaa.si"),
            seederBreakdown = mapOf("Nyaa.si" to 120),
            bestSeeders = 120,
            bestLeechers = 4,
            trusted = true,
            mergedMagnetUri = "magnet:?xt=urn:btih:ef3e7ad1b12bdd9fc341691d8866cd1fa8374a4b",
            torrentMirrorUrls = emptyList()
        )
        var streamedHash: String? = null

        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                StreamingSearchScreen(
                    searchState = StreamingSearchUiState(
                        query = "frieren",
                        isSearching = false,
                        results = listOf(sampleAnime),
                        mergedReleases = listOf(release)
                    ),
                    searchHistory = emptyList(),
                    catalogPool = listOf(sampleAnime),
                    onQueryChange = {},
                    onSubmitQuery = {},
                    onApplyFilter = {},
                    onClearHistory = {},
                    onOpenDetails = {},
                    onStreamRelease = { streamedHash = it.canonicalHash },
                    onDownloadRelease = {}
                )
            }
        }

        composeRule.onNodeWithText("Frieren: Beyond Journey's End").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_search_lazy_column").performScrollToNode(hasText("Available Source Releases"))
        composeRule.onNodeWithText("Available Source Releases").assertIsDisplayed()
        composeRule.onNodeWithTag("streaming_search_lazy_column").performScrollToNode(hasContentDescription("Stream release Frieren"))
        composeRule.onNodeWithContentDescription("Stream release Frieren").performClick()
        assertEquals(release.canonicalHash, streamedHash)
    }

    @Test
    fun streamingLibraryScreen_switchesGridAndListLayoutsAndFilters() {
        val local = MediaEntity(
            uriString = "file:///movies/sample.mkv",
            title = "Sample Film",
            artist = "Local",
            album = "Movies",
            duration = 120_000L,
            size = 1024L,
            dateAdded = 100L,
            isVideo = true,
            path = "/movies/sample.mkv",
            mimeType = "video/x-matroska"
        )
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                StreamingLibraryScreen(
                    libraryEntries = emptyList(),
                    localMedia = listOf(local),
                    historyList = emptyList(),
                    hiddenMediaUris = emptySet(),
                    onOpenDiscoverDetails = {},
                    onPlayLocalMedia = {},
                    onHideLocalUris = {},
                    onRemoveLibraryIds = {},
                    onOpenLocalBrowser = {}
                )
            }
        }

        composeRule.onNodeWithTag("library_grid_view").assertIsDisplayed()
        composeRule.onNodeWithTag("library_layout_toggle_btn").performClick()
        composeRule.onNodeWithTag("library_list_view").assertIsDisplayed()
        composeRule.onNodeWithText("Sample Film").assertIsDisplayed()
    }

    @Test
    fun playerGesturePolicy_andModularControls_behavePredictably() {
        assertEquals(DoubleTapZone.LEFT_REWIND, PlayerGesturePolicy.classifyDoubleTapZone(100f, 1000f))
        assertEquals(DoubleTapZone.CENTER_TOGGLE, PlayerGesturePolicy.classifyDoubleTapZone(500f, 1000f))
        assertEquals(DoubleTapZone.RIGHT_FORWARD, PlayerGesturePolicy.classifyDoubleTapZone(900f, 1000f))

        assertEquals(45_000L, PlayerGesturePolicy.computeHorizontalSeekTarget(0L, 500f, 1000f, 120_000L, 90_000L))
        assertEquals(1.0f, PlayerGesturePolicy.computeVerticalLevel(0.5f, -800f, 800f), 0.01f)
        assertEquals("-01:30", PlayerGesturePolicy.formatRemainingTime(30_000L, 120_000L))

        val locked = mutableStateOf(false)
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                PlayerControls(
                    title = "Episode 1",
                    episodeSubtitle = "Season 1 • HD",
                    isPlaying = true,
                    isLocked = locked.value,
                    currentPositionMs = 30_000L,
                    durationMs = 120_000L,
                    bufferedFraction = 0.5f,
                    playbackSpeed = 1.25f,
                    qualityLabel = "1080p",
                    onBack = {},
                    onTogglePlayPause = {},
                    onSeekBackward = {},
                    onSeekForward = {},
                    onSeekTo = {},
                    onToggleLock = { locked.value = !locked.value },
                    onOpenSpeedSelector = {},
                    onOpenAudioSelector = {},
                    onOpenSubtitleSettings = {},
                    onOpenQualitySelector = {},
                    onToggleOrientation = {},
                    onEnterPip = {}
                )
            }
        }

        composeRule.onNodeWithTag("player_controls_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("player_lock_btn").performClick()
        assertTrue(locked.value)
        composeRule.onNodeWithTag("player_unlock_btn").assertIsDisplayed()
    }

    @Test
    fun fuzzySearchAndContinueWatchingMerge_deduplicateConsistentIdentities() {
        assertTrue(fuzzyMatchScore("friren", "Frieren") >= 0.45)
        val merged = buildUnifiedContinueWatching(
            historyList = listOf(
                HistoryEntity("file:///a.mkv", "Test Movie", true, 120_000L, 1000L, 60_000L)
            ),
            mediaByUri = emptyMap(),
            continuityList = emptyList()
        )
        assertEquals(1, merged.size)
        assertEquals("Test Movie", merged.first().title)
        assertEquals(0.5f, merged.first().progressFraction, 0.01f)
    }
}
