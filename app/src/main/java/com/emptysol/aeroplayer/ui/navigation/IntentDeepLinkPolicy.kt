package com.emptysol.aeroplayer.ui.navigation

/**
 * Pure-JVM deep-link and Picture-in-Picture eligibility policy used by MainActivity.
 */
object IntentDeepLinkPolicy {

    sealed interface DeepLinkTarget {
        data object None : DeepLinkTarget
        data class OpenScreen(val route: String, val torrentTab: String? = null) : DeepLinkTarget
        data class OpenTorrentInput(val uriString: String) : DeepLinkTarget
        data class OpenMedia(val uriString: String, val mimeType: String?) : DeepLinkTarget
    }

    fun isMagnetOrTorrentUri(uriString: String, mimeType: String?): Boolean {
        val trimmed = uriString.trim()
        if (trimmed.isEmpty()) return false
        if (trimmed.startsWith("magnet:", ignoreCase = true)) return true
        val pathOnly = trimmed.substringBefore('?').substringBefore('#').lowercase()
        if (pathOnly.endsWith(".torrent")) return true
        return mimeType.equals("application/x-bittorrent", ignoreCase = true)
    }

    fun classify(
        action: String?,
        dataUri: String?,
        streamUri: String?,
        mimeType: String?,
        openTabExtra: String?,
        openTorrentVpnExtra: Boolean,
        navigateToPlayerExtra: Boolean
    ): DeepLinkTarget {
        val candidateUri = when (action) {
            "android.intent.action.SEND" -> streamUri ?: dataUri
            else -> dataUri ?: streamUri
        }?.trim().orEmpty()

        if (candidateUri.isNotEmpty()) {
            return if (isMagnetOrTorrentUri(candidateUri, mimeType)) {
                DeepLinkTarget.OpenTorrentInput(candidateUri)
            } else {
                DeepLinkTarget.OpenMedia(candidateUri, mimeType)
            }
        }

        if (navigateToPlayerExtra) {
            return DeepLinkTarget.OpenScreen(AeroRoute.PLAYER)
        }
        if (openTabExtra == "Torrents") {
            return DeepLinkTarget.OpenScreen(AeroRoute.TORRENTS, torrentTab = "DOWNLOADS")
        }
        if (openTorrentVpnExtra) {
            return DeepLinkTarget.OpenScreen(AeroRoute.VPN_MANAGER)
        }
        if (openTabExtra == "Downloads") {
            return DeepLinkTarget.OpenScreen(AeroRoute.DOWNLOAD_MANAGER)
        }
        return DeepLinkTarget.None
    }

    fun shouldEnterPipOnUserLeave(
        currentRoute: String,
        isAudioOnly: Boolean,
        hasPlayingItem: Boolean,
        isVideo: Boolean,
        isPlaying: Boolean,
        backgroundMode: String
    ): Boolean {
        val isPipBgMode = backgroundMode.equals("LAUNCH_PIP_MODE", ignoreCase = true) ||
            backgroundMode.equals("PiP", ignoreCase = true)
        return currentRoute == AeroRoute.PLAYER &&
            !isAudioOnly &&
            hasPlayingItem &&
            isVideo &&
            isPlaying &&
            isPipBgMode
    }
}
