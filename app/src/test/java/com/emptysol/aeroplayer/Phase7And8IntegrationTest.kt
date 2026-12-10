package com.emptysol.aeroplayer

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.PreferenceEntity
import com.emptysol.aeroplayer.data.metadata.MetadataCandidate
import com.emptysol.aeroplayer.data.metadata.MetadataMatchingPipeline
import com.emptysol.aeroplayer.data.metadata.MetadataProvider
import com.emptysol.aeroplayer.data.repository.CatalogueRepository
import com.emptysol.aeroplayer.data.sources.BlenderStudioDiscoverySource
import com.emptysol.aeroplayer.data.sources.DiscoverySourceOrchestrator
import com.emptysol.aeroplayer.data.sources.PublicDomainCatalogDiscoverySource
import com.emptysol.aeroplayer.data.sources.UserMagnetImportDiscoverySource
import com.emptysol.aeroplayer.domain.model.CollectionType
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.playback.api.PlaybackEngineBackend
import com.emptysol.aeroplayer.playback.api.PlaybackTransportMode
import com.emptysol.aeroplayer.playback.router.PlaybackRouter
import com.emptysol.aeroplayer.torrent.transport.AuthorizedTorrentTransport
import com.emptysol.aeroplayer.ui.components.AeroCollapsibleBottomDrawer
import com.emptysol.aeroplayer.ui.components.AeroHeroWatchNowSpotlight
import com.emptysol.aeroplayer.ui.components.AeroModeSwitchPillBar
import com.emptysol.aeroplayer.ui.screens.OnboardingScreen
import com.emptysol.aeroplayer.ui.theme.MyApplicationTheme
import com.emptysol.aeroplayer.ui.viewmodel.DiscoveryViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class Phase7And8IntegrationTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var database: AppDatabase
    private lateinit var catalogueRepository: CatalogueRepository

    @Before
    fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        catalogueRepository = CatalogueRepository(database.catalogueDao())
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun endToEndDiscoveryViewModel_orchestratesSourcesEnrichesMetadataAndRoutesPlayback() = runBlocking {
        val blenderSource = BlenderStudioDiscoverySource()
        val publicDomainSource = PublicDomainCatalogDiscoverySource()
        val magnetSource = UserMagnetImportDiscoverySource()

        val orchestrator = DiscoverySourceOrchestrator(
            catalogueRepository = catalogueRepository,
            dispatcher = Dispatchers.Unconfined
        ).apply {
            registerSource(blenderSource)
            registerSource(publicDomainSource)
            registerSource(magnetSource)
        }

        val fakeTmdbProvider = object : MetadataProvider {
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
                    rating = 8.4f
                )
            )

            override suspend fun fetchFullMetadata(externalId: String, mediaType: MediaType): MetadataCandidate? = null
        }

        val metadataPipeline = MetadataMatchingPipeline(
            providers = listOf(fakeTmdbProvider),
            catalogueRepository = catalogueRepository
        )
        val torrentTransport = AuthorizedTorrentTransport(
            appContext = null,
            dispatcher = Dispatchers.Unconfined,
            delegateToNativeEngine = false
        )
        val playbackRouter = PlaybackRouter(torrentTransport = torrentTransport)

        val viewModel = DiscoveryViewModel(
            catalogueRepository = catalogueRepository,
            orchestrator = orchestrator,
            metadataPipeline = metadataPipeline,
            torrentTransport = torrentTransport,
            playbackRouter = playbackRouter
        )

        // 1. Refresh discovery and verify merged catalogue is populated
        viewModel.refreshDiscovery(query = "Sintel", bypassCache = true)
        val state = viewModel.discoveryState.value
        assertFalse(state.isLoading)
        assertTrue(state.catalogueItems.any { it.title.contains("Sintel", ignoreCase = true) })

        val sintelItem = state.catalogueItems.first { it.title.contains("Sintel", ignoreCase = true) }

        // 2. Open details and verify 9-step metadata intelligence auto-enriches TMDB metadataId
        viewModel.openMediaDetails(sintelItem.id)
        val details = viewModel.detailsState.value
        assertNotNull(details.selectedAggregate)
        assertEquals("tmdb_movie_45745", details.selectedAggregate?.media?.metadataId)

        // 3. Toggle watchlist collection in Room
        viewModel.toggleWatchlist(sintelItem.id)
        val watchlist = catalogueRepository.observeCollection(CollectionType.WATCHLIST).first()
        assertTrue(watchlist.any { it.id == sintelItem.id })

        // 4. Route playback for the first release
        val release = details.selectedAggregate!!.directReleases.first()
        val routeDecision = viewModel.preparePlayback(sintelItem.id, sintelItem.title, release)
        assertEquals(PlaybackEngineBackend.MEDIA3_EXOPLAYER, routeDecision.backend)
        assertEquals(PlaybackTransportMode.DIRECT_HTTP_OR_HLS, routeDecision.transportMode)

        // 5. Toggle collapsible bottom drawer state
        assertTrue(viewModel.discoveryState.value.isCollapsibleDrawerExpanded)
        viewModel.toggleCollapsibleDrawer()
        assertFalse(viewModel.discoveryState.value.isCollapsibleDrawerExpanded)
    }

    @Test
    fun appPreferences_persistsDefaultLaunchModeAndLastActiveAppMode() = runBlocking {
        val prefDao = database.preferenceDao()
        prefDao.insertOrUpdatePreferences(
            PreferenceEntity(
                defaultLaunchMode = "DISCOVER",
                lastActiveAppMode = "DISCOVER"
            )
        )
        val saved = prefDao.getPreferencesFlow().first()
        assertNotNull(saved)
        assertEquals("DISCOVER", saved?.defaultLaunchMode)
        assertEquals("DISCOVER", saved?.lastActiveAppMode)
    }

    @Test
    fun ref1OnboardingAndImmersiveComponents_renderAndInteractCleanly() {
        var finished = false
        var chosenMode = "PLAYER"

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = "Dark", useDynamicColor = false) {
                OnboardingScreen(
                    onFinished = { finished = true },
                    initialDefaultMode = chosenMode,
                    onSelectDefaultMode = { chosenMode = it }
                )
            }
        }

        // Page 1: "Binge. Enjoy.\nRepeat"
        composeTestRule.onNodeWithTag("onboarding_step_label").assertIsDisplayed()
        composeTestRule.onNodeWithText("Binge. Enjoy.\nRepeat").assertIsDisplayed()
        composeTestRule.onNodeWithTag("onboarding_next_btn").performClick()
        composeTestRule.waitForIdle()

        // Page 2: "Streaming.\nCinema. Anywhere"
        composeTestRule.onNodeWithText("Streaming.\nCinema. Anywhere").assertIsDisplayed()
        composeTestRule.onNodeWithTag("onboarding_next_btn").performClick()
        composeTestRule.waitForIdle()

        // Page 3: "Unleash Mobile\nMovie Magic" + Default Mode selector + "Get Started"
        composeTestRule.onNodeWithText("Unleash Mobile\nMovie Magic").assertIsDisplayed()
        composeTestRule.onNodeWithTag("onboarding_mode_DISCOVER").performClick()
        composeTestRule.waitForIdle()
        assertEquals("DISCOVER", chosenMode)
        composeTestRule.onNodeWithTag("onboarding_next_btn").performClick()
        assertTrue(finished)
    }

    @Test
    fun ref4HeroSpotlightModeSwitcherAndCollapsibleDrawer_renderAndRespondToClicks() {
        var modeSwitchedToPlayer = false
        var watchNowClicked = false
        var drawerExpanded = true

        composeTestRule.setContent {
            MyApplicationTheme(themeMode = "Dark", useDynamicColor = false) {
                androidx.compose.foundation.layout.Column {
                    AeroModeSwitchPillBar(
                        isDiscoverModeActive = true,
                        onSelectPlayerMode = { modeSwitchedToPlayer = true },
                        onSelectDiscoverMode = {}
                    )
                    AeroHeroWatchNowSpotlight(
                        title = "Sintel 4K",
                        subtitle = "2010 • Blender 4K • 15m",
                        posterOrBackdropUrl = null,
                        ratingText = "8.4",
                        qualityBadge = "4K UHD",
                        isInWatchlist = false,
                        onWatchNow = { watchNowClicked = true },
                        onOpenDetails = {},
                        onToggleWatchlist = {}
                    )
                    AeroCollapsibleBottomDrawer(
                        title = "Sintel (4K Open Movie)",
                        subtitle = "Instant HTTP & Sequential Torrent Preview",
                        isExpanded = drawerExpanded,
                        onToggleExpanded = { drawerExpanded = !drawerExpanded },
                        onPlayPreview = {}
                    ) {}
                }
            }
        }

        composeTestRule.onNodeWithTag("mode_switch_player_pill").performClick()
        assertTrue(modeSwitchedToPlayer)

        composeTestRule.onNodeWithTag("hero_watch_now_overlapping_pill").performClick()
        assertTrue(watchNowClicked)

        composeTestRule.onNodeWithTag("aero_collapsible_drawer_toggle").performClick()
        assertFalse(drawerExpanded)
    }
}
