package com.emptysol.aeroplayer

import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.ui.components.DiscoverAppTab
import com.emptysol.aeroplayer.ui.navigation.AeroNavBackStack
import com.emptysol.aeroplayer.ui.navigation.AeroRoute
import com.emptysol.aeroplayer.ui.navigation.DiscoverSessionState
import com.emptysol.aeroplayer.ui.navigation.DiscoverTabBackStack
import org.junit.Assert.*
import org.junit.Test

class NavigationFlowAndBackStackTest {

    @Test
    fun discoverToTorrentsToPlayerBackChain_returnsStepByStepWithoutDroppingToMain() {
        var stack = AeroNavBackStack.ofRoot(AeroRoute.MAIN)
        stack = stack.switchMode(AeroRoute.DISCOVER)
        assertEquals(AeroRoute.DISCOVER, stack.current)
        assertTrue(stack.canPop)

        stack = stack.push(AeroRoute.TORRENTS)
        assertEquals(AeroRoute.TORRENTS, stack.current)
        assertEquals(AeroRoute.DISCOVER, stack.previous)

        stack = stack.push(AeroRoute.PLAYER)
        assertEquals(AeroRoute.PLAYER, stack.current)
        assertEquals("Torrents", stack.returnDestinationLabel)

        // Back 1: Player -> Torrents
        stack = stack.pop()
        assertEquals(AeroRoute.TORRENTS, stack.current)

        // Back 2: Torrents -> Discover
        stack = stack.pop()
        assertEquals(AeroRoute.DISCOVER, stack.current)

        // Back 3: Discover -> Main
        stack = stack.pop()
        assertEquals(AeroRoute.MAIN, stack.current)
        assertFalse(stack.canPop)
    }

    @Test
    fun switchModeBetweenMainAndDiscover_neverCreatesCircularBackTrap() {
        // Launched in Main
        var stack = AeroNavBackStack.ofRoot(AeroRoute.MAIN)
        stack = stack.switchMode(AeroRoute.DISCOVER)
        assertEquals(listOf(AeroRoute.MAIN, AeroRoute.DISCOVER), stack.entries)

        // Switching back to Player/Library root collapses cleanly to [Main]
        stack = stack.switchMode(AeroRoute.MAIN)
        assertEquals(listOf(AeroRoute.MAIN), stack.entries)
        assertFalse(stack.canPop)

        // Launched in Discover root
        var discoverRoot = AeroNavBackStack.ofRoot(AeroRoute.DISCOVER)
        assertFalse("Discover root should allow exiting app when at root", discoverRoot.canPop)

        discoverRoot = discoverRoot.switchMode(AeroRoute.MAIN)
        assertEquals(listOf(AeroRoute.DISCOVER, AeroRoute.MAIN), discoverRoot.entries)
        assertEquals(AeroRoute.DISCOVER, discoverRoot.pop().current)

        discoverRoot = discoverRoot.switchMode(AeroRoute.DISCOVER)
        assertEquals(listOf(AeroRoute.DISCOVER), discoverRoot.entries)
        assertFalse(discoverRoot.canPop)
    }

    @Test
    fun playerPushedFromDiscoverOrMain_returnsToExactCaller() {
        var fromMain = AeroNavBackStack.ofRoot(AeroRoute.MAIN)
            .push(AeroRoute.PLAYER)
        assertEquals("Library", fromMain.returnDestinationLabel)
        assertEquals(AeroRoute.MAIN, fromMain.pop().current)

        var fromDiscover = AeroNavBackStack.ofRoot(AeroRoute.DISCOVER)
            .push(AeroRoute.PLAYER)
        assertEquals("Discover", fromDiscover.returnDestinationLabel)
        assertEquals(AeroRoute.DISCOVER, fromDiscover.pop().current)

        // Pushing Player twice does not duplicate Player on top
        val doublePush = fromDiscover.push(AeroRoute.PLAYER)
        assertEquals(2, doublePush.entries.size)
    }

    @Test
    fun discoverTabBackStack_unwindsVisitedTabsCleanlyBackToHome() {
        var tabs = DiscoverTabBackStack()
        assertFalse(tabs.canPop)
        assertEquals(DiscoverAppTab.HOME, tabs.current)

        tabs = tabs.select(DiscoverAppTab.EXPLORE)
            .select(DiscoverAppTab.WATCHLIST)
            .select(DiscoverAppTab.SOURCES)

        assertEquals(DiscoverAppTab.SOURCES, tabs.current)
        assertTrue(tabs.canPop)

        tabs = tabs.pop()
        assertEquals(DiscoverAppTab.WATCHLIST, tabs.current)

        tabs = tabs.pop()
        assertEquals(DiscoverAppTab.EXPLORE, tabs.current)

        tabs = tabs.pop()
        assertEquals(DiscoverAppTab.HOME, tabs.current)
        assertFalse(tabs.canPop)

        // Re-selecting HOME resets history cleanly
        val reset = tabs.select(DiscoverAppTab.SCHEDULE).select(DiscoverAppTab.HOME)
        assertEquals(listOf(DiscoverAppTab.HOME), reset.entries)
    }

    @Test
    fun discoverSessionState_preservesTabSearchCategoryAndOpenDetail() {
        val sampleItem = DiscoverItem(
            id = "jikan_52991",
            canonicalKey = "frieren_2023",
            title = "Frieren: Beyond Journey's End",
            category = DiscoverCategory.ANIME,
            isAnime = true,
            isSeries = true
        )
        val session = DiscoverSessionState(
            tabStack = DiscoverTabBackStack().select(DiscoverAppTab.EXPLORE),
            selectedCategory = DiscoverCategory.ANIME,
            searchQuery = "Frieren",
            activeSearchQuery = "Frieren",
            selectedDetailItem = sampleItem
        )

        assertEquals(DiscoverAppTab.EXPLORE, session.activeTab)
        assertEquals(DiscoverCategory.ANIME, session.selectedCategory)
        assertEquals("Frieren", session.activeSearchQuery)
        assertEquals("jikan_52991", session.selectedDetailItem?.id)
    }
}
