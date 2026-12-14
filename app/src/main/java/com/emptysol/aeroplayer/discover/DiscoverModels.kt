package com.emptysol.aeroplayer.discover

/**
 * Isolated domain models for the Aero Discover Hub (Movies, Web-Series & Anime).
 * Uses strictly legal open-source, public-domain, and Creative Commons stream sources
 * (Internet Archive Torrents, Blender Studio 4K, Custom Torznab / RSS 2.0 feeds) enriched with
 * confidence-verified metadata (Jikan v4, TVMaze, and optional TMDB via BuildConfig).
 */

enum class DiscoverCategory(val label: String) {
    ALL("All"),
    ANIME("Anime"),
    MANGA("Manga"),
    WEB_SERIES("Web-Series"),
    MOVIES("Movies"),
    NEWS_EVENTS("News"),
    BLENDER_4K("Blender 4K"),
    SCIFI_NOIR("Sci-Fi & Noir"),
    INDIE_ANIMATION("Indie Animation");

    val displayName: String get() = label
}

enum class DiscoverNewsCategory(val label: String) {
    ALL("All News"),
    ANIME_ANILIST("Anime & AniList"),
    WEBSERIES_TV("Web-Series & TV"),
    MOVIES_STUDIO("Movies & Open Studio")
}

data class DiscoverNewsArticle(
    val id: String,
    val title: String,
    val summary: String,
    val category: DiscoverNewsCategory,
    val sourceName: String,
    val publishedLabel: String,
    val imageUrl: String? = null,
    val eventBadge: String? = null,
    val relatedMediaTitle: String? = null,
    val externalUrl: String? = null,
    val studioOrAuthor: String? = null,
    val scoreOrRating: String? = null
)

enum class DiscoverProviderId(val displayName: String, val subtitle: String) {
    ALL_SOURCES("All Sources (Auto-Combined)", "Merges & picks best mirror or torrent across all servers"),
    INTERNET_ARCHIVE("Internet Archive Torrents", "Public Domain Films, Classic TV, Anime & Official .torrent"),
    BLENDER_STUDIO("Blender Studio 4K", "Open 4K Movies with Direct CDN & Official .torrent"),
    NYAA_SI("Nyaa.si RSS", "Public Anime, Raw & Manga RSS + InfoHash Magnets"),
    EXT_TO("Ext.to Index", "HTML / Torznab Mirror Torrent Index"),
    CUSTOM_TORZNAB_RSS("Torznab / RSS Torrent Feeds", "Your custom RSS 2.0 & Torznab XML torrent indexers");

    companion object {
        val ALL_COMBINED = ALL_SOURCES
        val BLENDER_OPEN = BLENDER_STUDIO
    }
}

enum class MetadataSourceType(val badgeLabel: String) {
    NATIVE("Source Metadata"),
    JIKAN_MAL("Verified • Jikan/MAL"),
    TVMAZE("Verified • TVMaze"),
    TMDB("Verified • TMDB"),
    NONE("No Verified Metadata")
}

enum class StreamTransportType(val label: String) {
    DIRECT_MP4("Direct MP4"),
    DIRECT_HLS("Direct HLS"),
    TORRENT_FILE("Torrent"),
    MAGNET_PACK("Magnet / Pack")
}

data class DiscoverSubtitleTrack(
    val language: String,
    val label: String,
    val url: String
)

data class DiscoverStreamSource(
    val id: String,
    val provider: DiscoverProviderId,
    val serverLabel: String,
    val qualityLabel: String,
    val resolutionRank: Int, // 2160, 1080, 720, 480, 360
    val transport: StreamTransportType,
    val streamUrl: String? = null,
    val directDownloadUrl: String? = null,
    val torrentOrMagnetUrl: String? = null,
    val fileSizeBytes: Long = 0L,
    val healthScore: Int = 80, // 0..100 reliability & speed score
    val isBatchPack: Boolean = false,
    val subtitles: List<DiscoverSubtitleTrack> = emptyList()
)

data class DiscoverEpisode(
    val episodeNumber: Int,
    val seasonNumber: Int = 1,
    val title: String,
    val synopsis: String? = null,
    val durationLabel: String = "",
    val thumbnailUrl: String? = null,
    val streamUrl: String? = null,
    val directDownloadUrl: String? = null,
    val torrentOrMagnetUrl: String? = null,
    val subtitles: List<DiscoverSubtitleTrack> = emptyList()
)

data class DiscoverSeason(
    val seasonNumber: Int,
    val title: String,
    val episodes: List<DiscoverEpisode>,
    val seasonPackTorrentUrl: String? = null
)

data class DiscoverItem(
    val id: String,
    val canonicalKey: String,
    val title: String,
    val year: Int? = null,
    val category: DiscoverCategory,
    val isSeries: Boolean = false,
    val isAnime: Boolean = false,
    val licenseLabel: String = "Public Domain / CC",
    val durationLabel: String = "",
    val rating: Float? = null,
    val genres: List<String> = emptyList(),
    val synopsis: String? = null,
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val screenshots: List<String> = emptyList(),
    val metadataSource: MetadataSourceType = MetadataSourceType.NONE,
    val metadataConfidence: Float = 0f,
    val sources: List<DiscoverStreamSource> = emptyList(),
    val seasons: List<DiscoverSeason> = emptyList(),
    val relatedFranchiseTitles: List<String> = emptyList(),
    val archiveIdentifier: String? = null,
    val isDetailEnriched: Boolean = false
) {
    val bestSource: DiscoverStreamSource?
        get() = sources.firstOrNull()

    val releaseYear: Int?
        get() = year

    val mergedSources: List<DiscoverStreamSource>
        get() = sources

    val bestStreamUrl: String?
        get() = bestSource?.streamUrl
            ?: sources.firstOrNull { !it.streamUrl.isNullOrBlank() }?.streamUrl
            ?: seasons.firstOrNull()?.episodes?.firstOrNull { !it.streamUrl.isNullOrBlank() }?.streamUrl

    val bestTorrentOrMagnet: String?
        get() = bestSource?.torrentOrMagnetUrl
            ?: sources.firstOrNull { !it.torrentOrMagnetUrl.isNullOrBlank() }?.torrentOrMagnetUrl
            ?: seasons.firstOrNull()?.seasonPackTorrentUrl

    val subtitleTracks: List<DiscoverSubtitleTrack>
        get() = bestSource?.subtitles ?: emptyList()

    val providerId: DiscoverProviderId
        get() = bestSource?.provider ?: DiscoverProviderId.ALL_SOURCES

    val hasAnyDirectStream: Boolean
        get() = sources.any { !it.streamUrl.isNullOrBlank() } ||
            seasons.any { s -> s.episodes.any { !it.streamUrl.isNullOrBlank() } }

    val hasAnyTorrentOrPack: Boolean
        get() = sources.any { !it.torrentOrMagnetUrl.isNullOrBlank() } ||
            seasons.any { !it.seasonPackTorrentUrl.isNullOrBlank() || it.episodes.any { ep -> !ep.torrentOrMagnetUrl.isNullOrBlank() } }

    val mergedProviderNames: List<String>
        get() = sources.map { it.provider.displayName }.distinct()
}

typealias DiscoverServerStatus = DiscoverServerHealth

data class DiscoverServerHealth(
    val provider: DiscoverProviderId,
    val isOnline: Boolean,
    val itemCount: Int,
    val latencyMs: Long,
    val errorMessage: String? = null
) {
    val providerId: DiscoverProviderId get() = provider
    val resultCount: Int get() = itemCount
}

data class DiscoverFeedResult(
    val items: List<DiscoverItem>,
    val serverHealth: List<DiscoverServerHealth>,
    val tmdbConfigured: Boolean,
    val fromCache: Boolean = false,
    val errorMessage: String? = null
) {
    val serverStatuses: List<DiscoverServerHealth> get() = serverHealth
    val tmdbActive: Boolean get() = tmdbConfigured
}
