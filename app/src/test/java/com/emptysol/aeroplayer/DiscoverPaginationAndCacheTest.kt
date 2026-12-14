package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.openscreen.OpenScreenCatalogClient
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiscoverPaginationAndCacheTest {

    private lateinit var repository: DiscoverRepository

    @Before
    fun setUp() {
        repository = DiscoverRepository()
    }

    @Test
    fun getInstantInitialItems_returnsNonEmptyContentImmediatelyForCoreCategories() {
        val allItems = repository.getInstantInitialItems(DiscoverCategory.ALL)
        val movieItems = repository.getInstantInitialItems(DiscoverCategory.MOVIES)
        val blenderItems = repository.getInstantInitialItems(DiscoverCategory.BLENDER_4K)
        val sciFiItems = repository.getInstantInitialItems(DiscoverCategory.SCIFI_NOIR)

        assertTrue("ALL feed should have instant initial items", allItems.isNotEmpty())
        assertTrue("MOVIES feed should have instant initial items", movieItems.isNotEmpty())
        assertTrue("BLENDER_4K feed should have instant initial items", blenderItems.isNotEmpty())
        assertTrue("SCIFI_NOIR feed should have instant initial items", sciFiItems.isNotEmpty())

        // Verify all returned items have unique IDs so Compose Lazy layouts never crash on duplicate keys
        assertEquals(allItems.size, allItems.map { it.id }.distinct().size)
    }

    @Test
    fun buildFeedCacheKey_matchesBetweenPrefetchAndInitialLoad_andDiffersAcrossPages() {
        val prefetchPage1 = repository.buildFeedCacheKey(
            category = DiscoverCategory.ANIME,
            provider = DiscoverProviderId.ALL_SOURCES,
            searchQuery = "",
            page = 1
        )
        val loadPage1 = repository.buildFeedCacheKey(
            category = DiscoverCategory.ANIME,
            provider = DiscoverProviderId.ALL_SOURCES,
            searchQuery = "   ",
            page = 1,
            customPlugins = emptyList()
        )
        val page2 = repository.buildFeedCacheKey(
            category = DiscoverCategory.ANIME,
            provider = DiscoverProviderId.ALL_SOURCES,
            searchQuery = "",
            page = 2
        )

        assertEquals(prefetchPage1, loadPage1)
        assertNotEquals(prefetchPage1, page2)
        assertTrue(prefetchPage1.contains("|p1|"))
        assertTrue(page2.contains("|p2|"))
    }

    @Test
    fun parsers_handleMalformedHtmlResponsesWithoutThrowing() {
        val htmlErrorPage = "<html><body>502 Bad Gateway</body></html>"

        assertTrue(OpenScreenCatalogClient.parseTvMazeShowsList(htmlErrorPage).isEmpty())
        assertTrue(OpenScreenCatalogClient.parseJikanAnimeList(htmlErrorPage).isEmpty())
        assertNull(OpenScreenCatalogClient.parseJikanAnimeDetail(htmlErrorPage))
    }

    @Test
    fun mergeAndDeduplicate_preservesDistinctPage2ItemsAlongsidePage1() {
        val page1 = listOf(
            DiscoverItem(
                id = "jikan_1",
                canonicalKey = "cowboy_bebop_1998",
                title = "Cowboy Bebop",
                year = 1998,
                category = DiscoverCategory.ANIME,
                isAnime = true,
                isSeries = true,
                rating = 8.8f
            ),
            DiscoverItem(
                id = "jikan_2",
                canonicalKey = "steins_gate_2011",
                title = "Steins;Gate",
                year = 2011,
                category = DiscoverCategory.ANIME,
                isAnime = true,
                isSeries = true,
                rating = 9.0f
            )
        )
        val page2 = listOf(
            // Overlapping duplicate from page 1
            DiscoverItem(
                id = "jikan_2",
                canonicalKey = "steins_gate_2011",
                title = "Steins;Gate",
                year = 2011,
                category = DiscoverCategory.ANIME,
                isAnime = true,
                isSeries = true,
                rating = 9.0f
            ),
            // New page 2 item
            DiscoverItem(
                id = "jikan_3",
                canonicalKey = "frieren_2023",
                title = "Frieren: Beyond Journey's End",
                year = 2023,
                category = DiscoverCategory.ANIME,
                isAnime = true,
                isSeries = true,
                rating = 9.3f
            )
        )

        val merged = DiscoverDeduplicatorAndMatcher.mergeAndDeduplicate(page1 + page2)
        assertEquals(3, merged.size)
        assertTrue(merged.any { it.title == "Frieren: Beyond Journey's End" })
        assertEquals(merged.size, merged.map { it.id }.distinct().size)
    }
}
