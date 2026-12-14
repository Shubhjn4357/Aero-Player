package com.emptysol.aeroplayer.resolver

import com.emptysol.aeroplayer.discover.DiscoverItem

/**
 * Supported self-hosted personal media server protocols.
 * Connects strictly to servers owned and configured by the user.
 */
enum class SelfHostedServerType(val displayName: String, val defaultPortHint: String) {
    JELLYFIN("Jellyfin", "http://192.168.1.10:8096"),
    SEANIME("Seanime", "http://192.168.1.10:43211"),
    JELLYSEERR("Jellyseerr", "http://192.168.1.10:5055")
}

/**
 * Persisted configuration for a user's self-hosted media server.
 * Security: raw passwords are NEVER stored—only the server-issued access token / API key.
 */
data class SelfHostedServerConfig(
    val id: String,
    val displayName: String,
    val serverType: SelfHostedServerType,
    val baseUrl: String,
    val userId: String = "",
    val accessToken: String = "",
    val enabled: Boolean = true,
    val serverVersion: String = "",
    val lastStatusMessage: String = "Connected",
    val addedAtMs: Long = System.currentTimeMillis()
)

/**
 * Persisted configuration for a declarative JSON Stream Manifest add-on.
 * Policy: Strictly pure JSON metadata/stream manifests—ZERO executable code or DCL.
 */
data class JsonManifestAddonConfig(
    val id: String,
    val name: String,
    val manifestUrl: String,
    val baseUrl: String,
    val description: String = "",
    val supportedTypes: List<String> = listOf("movie", "series", "anime"),
    val enabled: Boolean = true,
    val allowSelfHostedLan: Boolean = false,
    val version: String = "1.0.0",
    val addedAtMs: Long = System.currentTimeMillis()
)

data class ResolvedSubtitle(
    val label: String,
    val language: String,
    val url: String
)

enum class ResolvedStreamSourceType(val badgeLabel: String, val priorityOrder: Int) {
    LOCAL_LIBRARY("LOCAL", 0),
    JELLYFIN("JELLYFIN", 1),
    SEANIME("SEANIME", 2),
    DEBRID_CLOUD("DEBRID CLOUD", 3),
    JSON_MANIFEST("JSON ADD-ON", 4),
    OPEN_CATALOG("OPEN SOURCE", 5)
}

/**
 * Unified output from any decoupled [StreamProvider].
 * Passed into Media3 ExoPlayer or LibVLC after registering [httpHeaders] in StreamHeaderRegistry.
 */
data class ResolvedStream(
    val id: String,
    val providerId: String,
    val providerName: String,
    val sourceType: ResolvedStreamSourceType,
    val label: String,
    val qualityLabel: String = "Auto",
    val resolutionRank: Int = 720,
    val streamUrl: String,
    val httpHeaders: Map<String, String> = emptyMap(),
    val subtitles: List<ResolvedSubtitle> = emptyList(),
    val isLocalFile: Boolean = false,
    val isSelfHostedLan: Boolean = false,
    val transportLabel: String = "Direct",
    val jellyfinServerId: String? = null,
    val jellyfinItemId: String? = null,
    val seanimeServerId: String? = null,
    val seanimeMediaId: Int? = null,
    val seanimeEpisodeNumber: Int? = null
)

/**
 * Decoupled resolver query describing a Movie, Web Series episode, or Anime episode.
 */
data class StreamResolveRequest(
    val itemId: String,
    val title: String,
    val year: Int? = null,
    val mediaType: String = "movie", // "movie", "series", "anime"
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    val imdbId: String? = null,
    val tmdbId: String? = null,
    val aniListId: String? = null
) {
    companion object {
        fun fromDiscoverItem(
            item: DiscoverItem,
            seasonNumber: Int? = null,
            episodeNumber: Int? = null
        ): StreamResolveRequest {
            val mediaType = when {
                item.isAnime -> "anime"
                item.isSeries -> "series"
                else -> "movie"
            }
            val imdbMatch = Regex("tt\\d{6,9}").find(item.id)?.value
            val tmdbMatch = Regex("tmdb[:_-](\\d+)").find(item.id)?.groupValues?.getOrNull(1)
            val aniListMatch = Regex("anilist[:_-](\\d+)").find(item.id)?.groupValues?.getOrNull(1)
            return StreamResolveRequest(
                itemId = item.id,
                title = item.title,
                year = item.year,
                mediaType = mediaType,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                imdbId = imdbMatch,
                tmdbId = tmdbMatch,
                aniListId = aniListMatch
            )
        }
    }
}

/**
 * Decoupled Resolver Layer interface (Catalog Layer -> Resolver Layer -> Player Layer).
 * Implementations resolve playable stream URLs + custom HTTP headers + subtitles
 * from local files, user self-hosted servers, declarative JSON manifests, or open sources.
 */
interface StreamProvider {
    val id: String
    val name: String
    suspend fun resolveStreams(request: StreamResolveRequest): List<ResolvedStream>
}
