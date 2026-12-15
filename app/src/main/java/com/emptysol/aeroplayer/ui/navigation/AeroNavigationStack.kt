package com.emptysol.aeroplayer.ui.navigation

import com.emptysol.aeroplayer.discover.DiscoverCategory
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverProviderId
import com.emptysol.aeroplayer.ui.components.DiscoverAppTab

/**
 * Canonical top-level screen route keys for Aero Player <-> Discover navigation.
 */
object AeroRoute {
    const val MAIN = "Main"
    const val DISCOVER = "Discover"
    const val PLAYER = "Player"
    const val TORRENTS = "Torrents"
    const val VPN_MANAGER = "VpnManager"
    const val DOWNLOAD_MANAGER = "DownloadManager"
    const val SETTINGS = "Settings"
}

/**
 * Immutable ordered navigation back stack for Aero Player, Discover, and utility hubs.
 * Prevents single-variable `previousScreen` corruption, circular mode-switch traps,
 * and lost return destinations when chaining Discover -> Torrents -> Player -> Back.
 */
data class AeroNavBackStack(
    val entries: List<String>,
    val rootMode: String = AeroRoute.MAIN
) {
    val current: String
        get() = entries.lastOrNull() ?: rootMode

    val previous: String?
        get() = entries.dropLast(1).lastOrNull()

    val canPop: Boolean
        get() = entries.size > 1

    val returnDestinationLabel: String
        get() = when (previous) {
            AeroRoute.DISCOVER -> "Discover"
            AeroRoute.TORRENTS -> "Torrents"
            AeroRoute.DOWNLOAD_MANAGER -> "Downloads"
            AeroRoute.VPN_MANAGER -> "VPN"
            AeroRoute.SETTINGS -> "Settings"
            AeroRoute.MAIN -> "Library"
            else -> if (rootMode == AeroRoute.DISCOVER) "Discover" else "Library"
        }

    fun push(route: String): AeroNavBackStack {
        if (route.isBlank() || route == current) return this
        val nextEntries = if (route == AeroRoute.PLAYER) {
            // Keep at most one Player entry at the top of the stack
            entries.filterNot { it == AeroRoute.PLAYER } + AeroRoute.PLAYER
        } else {
            entries + route
        }
        return copy(entries = nextEntries)
    }

    /**
     * Switches between top-level peer modes ("Main" Library <-> "Discover") cleanly:
     * - Switching back to `rootMode` collapses to `[rootMode]` so Back exits naturally.
     * - Switching from `rootMode` to the peer mode keeps `[rootMode, peerMode]` so Back returns cleanly.
     */
    fun switchMode(targetMode: String): AeroNavBackStack {
        val normalized = if (targetMode == AeroRoute.DISCOVER) AeroRoute.DISCOVER else AeroRoute.MAIN
        return if (normalized == rootMode) {
            copy(entries = listOf(rootMode))
        } else {
            copy(entries = listOf(rootMode, normalized))
        }
    }

    /**
     * Replaces the root mode (used when applying launch preference or onboarding selection).
     */
    fun resetToRoot(newRoot: String): AeroNavBackStack {
        val normalized = if (newRoot == AeroRoute.DISCOVER) AeroRoute.DISCOVER else AeroRoute.MAIN
        return AeroNavBackStack(entries = listOf(normalized), rootMode = normalized)
    }

    /**
     * Pops the top entry if possible, returning the true prior route.
     */
    fun pop(): AeroNavBackStack {
        if (entries.size <= 1) return this
        return copy(entries = entries.dropLast(1))
    }

    companion object {
        fun ofRoot(root: String): AeroNavBackStack {
            val normalized = if (root == AeroRoute.DISCOVER) AeroRoute.DISCOVER else AeroRoute.MAIN
            return AeroNavBackStack(entries = listOf(normalized), rootMode = normalized)
        }
    }
}

/**
 * Pure back stack for Discover's internal bottom/rail tabs so Back steps cleanly
 * through visited tabs back to HOME before leaving Discover.
 */
data class DiscoverTabBackStack(
    val entries: List<DiscoverAppTab> = listOf(DiscoverAppTab.HOME)
) {
    val current: DiscoverAppTab
        get() = entries.lastOrNull() ?: DiscoverAppTab.HOME

    val canPop: Boolean
        get() = entries.size > 1 || current != DiscoverAppTab.HOME

    fun select(tab: DiscoverAppTab): DiscoverTabBackStack {
        if (tab == current) return this
        return if (tab == DiscoverAppTab.HOME) {
            DiscoverTabBackStack(listOf(DiscoverAppTab.HOME))
        } else {
            val cleaned = entries.filterNot { it == tab }
            val withHomeRoot = if (cleaned.firstOrNull() == DiscoverAppTab.HOME) cleaned else listOf(DiscoverAppTab.HOME) + cleaned
            DiscoverTabBackStack(withHomeRoot + tab)
        }
    }

    fun pop(): DiscoverTabBackStack {
        if (entries.size <= 1) return DiscoverTabBackStack(listOf(DiscoverAppTab.HOME))
        return DiscoverTabBackStack(entries.dropLast(1))
    }
}

/**
 * Hoisted Discover navigation session preserved across Discover <-> Player <-> Torrents transitions.
 * Opening Player from a Discover detail page or search result and pressing Back restores the
 * user's exact tab, category, search query, and open title detail without resetting to Home.
 */
data class DiscoverSessionState(
    val tabStack: DiscoverTabBackStack = DiscoverTabBackStack(),
    val selectedCategory: DiscoverCategory = DiscoverCategory.ALL,
    val selectedProvider: DiscoverProviderId = DiscoverProviderId.ALL_COMBINED,
    val searchQuery: String = "",
    val activeSearchQuery: String = "",
    val selectedDetailItem: DiscoverItem? = null
) {
    val activeTab: DiscoverAppTab get() = tabStack.current
}
