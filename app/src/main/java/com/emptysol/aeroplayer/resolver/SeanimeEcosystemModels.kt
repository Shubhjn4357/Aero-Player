package com.emptysol.aeroplayer.resolver

import com.emptysol.aeroplayer.discover.DiscoverSubtitleTrack

/**
 * Native Kotlin domain models translated from 5rahim/seanime (/api/v1/ endpoints).
 */

enum class SeanimeAniListStatus(val apiValue: String, val label: String) {
    CURRENT("CURRENT", "Watching"),
    PLANNING("PLANNING", "Planning"),
    COMPLETED("COMPLETED", "Completed"),
    PAUSED("PAUSED", "Paused"),
    DROPPED("DROPPED", "Dropped");

    companion object {
        fun fromApi(raw: String?): SeanimeAniListStatus? =
            entries.firstOrNull { it.apiValue.equals(raw?.trim(), ignoreCase = true) }
    }
}

data class SeanimeServerStatus(
    val version: String = "",
    val os: String = "",
    val aniListUsername: String? = null,
    val libraryPaths: List<String> = emptyList(),
    val isOfflineMode: Boolean = false
)

data class SeanimeMissingEpisodeEntry(
    val mediaId: Int,
    val seriesTitle: String,
    val posterUrl: String? = null,
    val missingEpisodeNumbers: List<Int> = emptyList(),
    val totalMissingCount: Int = missingEpisodeNumbers.size,
    val latestEpisodeNumber: Int = missingEpisodeNumbers.maxOrNull() ?: 0
)

data class SeanimeMediastreamInfo(
    val mediaId: Int,
    val episodeNumber: Int,
    val filePath: String = "",
    val streamUrl: String,
    val hlsUrl: String? = null,
    val container: String = "mp4",
    val subtitles: List<DiscoverSubtitleTrack> = emptyList(),
    val durationSec: Int = 0
)

data class SeanimeTorrentItem(
    val hash: String,
    val name: String,
    val progress: Float = 0f,
    val status: String = "downloading",
    val etaSeconds: Long = 0L,
    val sizeBytes: Long = 0L,
    val seeds: Int = 0,
    val downloadSpeedBps: Long = 0L
) {
    val progressPercent: Int get() = (progress * 100f).toInt().coerceIn(0, 100)
}

data class SeanimeAutoDownloaderRule(
    val id: Int,
    val mediaId: Int,
    val title: String,
    val destination: String = "",
    val enabled: Boolean = true,
    val resolution: String = "1080p",
    val releaseGroups: List<String> = emptyList(),
    val minEpisodes: Int = 0,
    val maxEpisodes: Int = 0
)

data class SeanimeParsedAnimeFilename(
    val rawFilename: String,
    val releaseGroup: String? = null,
    val animeTitle: String,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val resolution: String? = null,
    val videoCodec: String? = null,
    val audioCodec: String? = null,
    val crc32Hash: String? = null,
    val extension: String = "mkv"
)
