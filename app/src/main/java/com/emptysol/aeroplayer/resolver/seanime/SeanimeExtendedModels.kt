package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.discover.DiscoverSubtitleTrack

/**
 * Complete native Kotlin domain models for Seanime's web + server modules:
 * Continuity, Playlists, Schedule/Upcoming/Missed Sequels, AniList Stats,
 * Library Explorer & Scan Summaries, Online Streaming, Torrent Search,
 * Auto-Downloader Queue, InSight Characters, Nakama Watch Party, and Live Events.
 */

enum class SeanimeContinuityKind(val apiValue: String) {
    MEDIASTREAM("mediastream"),
    ONLINESTREAM("onlinestream"),
    DIRECTSTREAM("directstream"),
    TORRENTSTREAM("torrentstream"),
    DEBRIDSTREAM("debridstream");

    companion object {
        fun fromApi(raw: String?): SeanimeContinuityKind =
            entries.firstOrNull { it.apiValue.equals(raw?.trim(), ignoreCase = true) } ?: MEDIASTREAM
    }
}

data class SeanimeContinuityItem(
    val mediaId: Int,
    val kind: SeanimeContinuityKind = SeanimeContinuityKind.MEDIASTREAM,
    val filepath: String = "",
    val episodeNumber: Int = 1,
    val currentTimeSec: Double = 0.0,
    val durationSec: Double = 0.0,
    val timeUpdated: String = ""
) {
    val progressFraction: Float
        get() = if (durationSec > 0.0) (currentTimeSec / durationSec).toFloat().coerceIn(0f, 1f) else 0f
}

enum class SeanimePlaylistWatchType(val apiValue: String) {
    LOCAL_FILE("localfile"),
    DEBRID("debrid"),
    TORRENT("torrent"),
    NAKAMA("nakama"),
    ONLINE("online");

    companion object {
        fun fromApi(raw: String?): SeanimePlaylistWatchType =
            entries.firstOrNull { it.apiValue.equals(raw?.trim(), ignoreCase = true) } ?: LOCAL_FILE
    }
}

data class SeanimePlaylistEpisode(
    val mediaId: Int,
    val mediaTitle: String,
    val episodeNumber: Int,
    val displayTitle: String,
    val episodeTitle: String = "",
    val filePath: String = "",
    val posterUrl: String? = null,
    val isCompleted: Boolean = false,
    val watchType: SeanimePlaylistWatchType = SeanimePlaylistWatchType.LOCAL_FILE
)

data class SeanimePlaylist(
    val dbId: Int,
    val name: String,
    val episodes: List<SeanimePlaylistEpisode> = emptyList()
)

data class SeanimeUpcomingEpisode(
    val mediaId: Int,
    val seriesTitle: String,
    val episodeNumber: Int,
    val episodeTitle: String = "",
    val airingAtEpochSec: Long = 0L,
    val timeUntilAiringSec: Int = 0,
    val posterUrl: String? = null
)

data class SeanimeMissedSequel(
    val mediaId: Int,
    val title: String,
    val format: String = "",
    val seasonYear: Int? = null,
    val episodesCount: Int? = null,
    val averageScore: Int? = null,
    val posterUrl: String? = null
)

data class SeanimeStatBucket(
    val label: String,
    val count: Int,
    val minutesWatched: Int = 0,
    val meanScore: Double = 0.0
)

data class SeanimeAniListStats(
    val animeCount: Int = 0,
    val minutesWatched: Int = 0,
    val episodesWatched: Int = 0,
    val animeMeanScore: Double = 0.0,
    val mangaCount: Int = 0,
    val chaptersRead: Int = 0,
    val volumesRead: Int = 0,
    val topGenres: List<SeanimeStatBucket> = emptyList()
)

data class SeanimeScanSummary(
    val id: String,
    val createdAt: String = "",
    val totalFiles: Int = 0,
    val matchedFiles: Int = 0,
    val unmatchedFiles: Int = 0,
    val warningMessages: List<String> = emptyList()
)

data class SeanimeFileTreeNode(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val mediaId: Int = 0,
    val sizeBytes: Long = 0L,
    val children: List<SeanimeFileTreeNode> = emptyList()
)

data class SeanimeOnlineStreamProvider(
    val id: String,
    val name: String,
    val supportsDub: Boolean = false
)

data class SeanimeOnlineStreamEpisode(
    val number: Int,
    val title: String = "",
    val url: String = "",
    val isFiller: Boolean = false
)

data class SeanimeOnlineStreamSource(
    val server: String,
    val quality: String = "Auto",
    val url: String,
    val isM3u8: Boolean = false,
    val headers: Map<String, String> = emptyMap(),
    val subtitles: List<DiscoverSubtitleTrack> = emptyList()
)

data class SeanimeAutoDownloaderItem(
    val dbId: Int,
    val ruleId: Int,
    val mediaId: Int,
    val episode: Int,
    val torrentName: String,
    val magnetLink: String = "",
    val downloaded: Boolean = false,
    val isDelayed: Boolean = false
)

data class SeanimeInSightCharacter(
    val malId: Int,
    val name: String,
    val role: String = "",
    val imageUrl: String? = null,
    val favorites: Int = 0
)

data class SeanimeInSightCharacterDetails(
    val malId: Int,
    val name: String,
    val nameKanji: String = "",
    val nicknames: List<String> = emptyList(),
    val about: String = "",
    val imageUrl: String? = null,
    val favorites: Int = 0
)

data class SeanimeNakamaRoom(
    val id: String,
    val hostUsername: String,
    val peerCount: Int = 0,
    val isProtected: Boolean = false
)

data class SeanimeNakamaChatMessage(
    val sender: String,
    val message: String,
    val timestamp: String = ""
)

data class SeanimeNakamaWatchPartyState(
    val active: Boolean = false,
    val mediaId: Int = 0,
    val mediaTitle: String = "",
    val episodeNumber: Int = 0,
    val isPaused: Boolean = false,
    val currentTimeSec: Double = 0.0,
    val peerCount: Int = 0
)

sealed interface SeanimeServerEvent {
    data class ScanProgress(val percentage: Int, val message: String) : SeanimeServerEvent
    data class ScanStatus(val status: String) : SeanimeServerEvent
    data class ActiveTorrentCount(val count: Int) : SeanimeServerEvent
    data class StreamStatus(val source: String, val message: String, val isReady: Boolean) : SeanimeServerEvent
    data class ToastMessage(val level: String, val message: String) : SeanimeServerEvent
    data class WatchPartyUpdated(val state: SeanimeNakamaWatchPartyState) : SeanimeServerEvent
    data class WatchPartyChat(val chat: SeanimeNakamaChatMessage) : SeanimeServerEvent
    data class GenericEvent(val type: String, val summary: String) : SeanimeServerEvent
}
