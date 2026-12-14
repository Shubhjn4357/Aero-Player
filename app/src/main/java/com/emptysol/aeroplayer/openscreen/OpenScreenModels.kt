package com.emptysol.aeroplayer.openscreen

/**
 * Native Kotlin domain models translated from openScreen (Anime, Movies & TV Series hub).
 */

enum class OpenScreenMediaType(val key: String, val displayName: String, val subtitle: String) {
    ANIME("anime", "Anime", "Trending Series & Anime"),
    MOVIE("movie", "Movies", "Films & Features"),
    TV("tv", "TV Series", "Shows & Seasons");

    companion object {
        fun fromKey(raw: String?): OpenScreenMediaType = when (raw?.lowercase()?.trim()) {
            "movie", "movies" -> MOVIE
            "tv", "series", "tv_series" -> TV
            else -> ANIME
        }
    }
}

enum class OpenScreenWatchStatus(val label: String, val shortLabel: String) {
    WATCHING("Watching", "Watching"),
    PLAN_TO_WATCH("Plan to Watch", "Plan"),
    COMPLETED("Completed", "Done"),
    ON_HOLD("On Hold", "Paused"),
    DROPPED("Dropped", "Dropped");

    companion object {
        fun fromLabel(raw: String?): OpenScreenWatchStatus =
            entries.firstOrNull { it.label.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: PLAN_TO_WATCH
    }
}

enum class OpenScreenWatchlistSort(val label: String) {
    RECENTLY_ADDED("Recently Added"),
    HIGHEST_RATED("Highest Rated"),
    TITLE_AZ("Title (A-Z)"),
    MOST_PROGRESS("Most Episodes Watched")
}

data class OpenScreenGenre(
    val id: Int,
    val name: String
)

data class OpenScreenMediaItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String = "",
    val backdropUrl: String = "",
    val score: Double? = null,
    val typeLabel: String = "TV",
    val mediaType: OpenScreenMediaType = OpenScreenMediaType.ANIME,
    val year: Int? = null,
    val ratingLabel: String = "",
    val genres: List<String> = emptyList(),
    val overview: String = "",
    val totalEpisodes: Int? = null
)

data class OpenScreenCastMember(
    val id: Int,
    val name: String,
    val character: String,
    val profileUrl: String = ""
)

data class OpenScreenRelation(
    val id: String,
    val title: String,
    val relationLabel: String,
    val mediaType: OpenScreenMediaType = OpenScreenMediaType.ANIME
)

data class OpenScreenSeasonSummary(
    val seasonNumber: Int,
    val name: String,
    val episodeCount: Int,
    val posterUrl: String = ""
)

data class OpenScreenEpisode(
    val episodeNumber: Int,
    val seasonNumber: Int = 1,
    val title: String,
    val overview: String = "",
    val airDate: String = "",
    val runtimeMinutes: Int? = null,
    val stillUrl: String = "",
    val hasAired: Boolean = true,
    val isFiller: Boolean = false
)

data class SubDubAvailability(
    val hasSub: Boolean = true,
    val hasDub: Boolean = false,
    val maxSubEp: Int? = null,
    val maxDubEp: Int? = null
) {
    fun isSubAvailable(epNumber: Int): Boolean {
        if (!hasSub) return false
        return maxSubEp == null || epNumber <= maxSubEp
    }

    fun isDubAvailable(epNumber: Int): Boolean {
        if (!hasDub) return false
        return maxDubEp == null || epNumber <= maxDubEp
    }
}

data class OpenScreenDetail(
    val item: OpenScreenMediaItem,
    val tagline: String = "",
    val synopsis: String = "",
    val statusText: String = "",
    val runtimeMinutes: Int? = null,
    val totalSeasons: Int? = null,
    val totalEpisodes: Int? = null,
    val rank: Int? = null,
    val popularity: Int? = null,
    val studios: List<String> = emptyList(),
    val cast: List<OpenScreenCastMember> = emptyList(),
    val relations: List<OpenScreenRelation> = emptyList(),
    val seasons: List<OpenScreenSeasonSummary> = emptyList(),
    val recommendations: List<OpenScreenMediaItem> = emptyList(),
    val imdbId: String? = null
)

data class OpenScreenWatchlistItem(
    val id: String,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String = "",
    val score: Double? = null,
    val typeLabel: String = "TV",
    val mediaType: OpenScreenMediaType = OpenScreenMediaType.ANIME,
    val status: OpenScreenWatchStatus = OpenScreenWatchStatus.PLAN_TO_WATCH,
    val addedAtMs: Long = System.currentTimeMillis(),
    val progressEp: Int = 0,
    val totalEps: Int? = null
)

data class OpenScreenContinueWatchingItem(
    val mediaId: String,
    val title: String,
    val subtitle: String = "",
    val imageUrl: String = "",
    val mediaType: OpenScreenMediaType = OpenScreenMediaType.ANIME,
    val seasonNumber: Int = 1,
    val epNumber: Int = 1,
    val epTitle: String = "",
    val streamType: String = "sub", // "sub" or "dub"
    val updatedAtMs: Long = System.currentTimeMillis(),
    val totalEps: Int? = null,
    val progressPercent: Int = 25
)

fun OpenScreenMediaItem.toDiscoverItem(): com.emptysol.aeroplayer.discover.DiscoverItem {
    val cleanCanonical = com.emptysol.aeroplayer.discover.DiscoverDeduplicatorAndMatcher.normalizeTitle(title)
    val resolvedId = when (mediaType) {
        OpenScreenMediaType.ANIME ->
            if (id.startsWith("jikan_") || id.startsWith("blender_") || id.startsWith("ia_") || id.startsWith("seed_")) id
            else "jikan_$id"
        OpenScreenMediaType.MOVIE ->
            if (id.all { it.isDigit() }) "tmdb_movie_$id" else id
        OpenScreenMediaType.TV -> when {
            id.startsWith("tvmaze_") || id.startsWith("tmdb_tv_") -> id
            id.all { it.isDigit() } -> "tmdb_tv_$id"
            else -> id
        }
    }
    val discoverCategory = when (mediaType) {
        OpenScreenMediaType.ANIME -> com.emptysol.aeroplayer.discover.DiscoverCategory.ANIME
        OpenScreenMediaType.MOVIE -> com.emptysol.aeroplayer.discover.DiscoverCategory.MOVIES
        OpenScreenMediaType.TV -> com.emptysol.aeroplayer.discover.DiscoverCategory.WEB_SERIES
    }
    val metaSource = when {
        mediaType == OpenScreenMediaType.ANIME && id.all { it.isDigit() } ->
            com.emptysol.aeroplayer.discover.MetadataSourceType.JIKAN_MAL
        resolvedId.startsWith("tvmaze_") ->
            com.emptysol.aeroplayer.discover.MetadataSourceType.TVMAZE
        resolvedId.startsWith("tmdb_") ->
            com.emptysol.aeroplayer.discover.MetadataSourceType.TMDB
        else -> com.emptysol.aeroplayer.discover.MetadataSourceType.NATIVE
    }
    val license = when {
        resolvedId.startsWith("jikan_") -> "Jikan v4 • Anime Catalog"
        resolvedId.startsWith("tvmaze_") -> "TVMaze • Web-Series Catalog"
        resolvedId.startsWith("tmdb_") -> "TMDB • Movies & TV Catalog"
        else -> subtitle.ifBlank { "Open Catalog" }
    }
    val durationText = totalEpisodes?.takeIf { it > 0 }?.let { "$it Eps" } ?: subtitle
    return com.emptysol.aeroplayer.discover.DiscoverItem(
        id = resolvedId,
        canonicalKey = cleanCanonical,
        title = title,
        year = year,
        category = discoverCategory,
        isSeries = mediaType == OpenScreenMediaType.TV ||
            (mediaType == OpenScreenMediaType.ANIME && !typeLabel.equals("MOVIE", ignoreCase = true)),
        isAnime = mediaType == OpenScreenMediaType.ANIME,
        licenseLabel = license,
        durationLabel = durationText,
        rating = score?.toFloat(),
        genres = genres,
        synopsis = overview.takeIf { it.isNotBlank() },
        posterUrl = imageUrl.takeIf { it.isNotBlank() },
        backdropUrl = backdropUrl.ifBlank { imageUrl }.takeIf { it.isNotBlank() },
        screenshots = listOfNotNull(backdropUrl.takeIf { it.isNotBlank() }, imageUrl.takeIf { it.isNotBlank() }).distinct(),
        metadataSource = metaSource,
        metadataConfidence = if (metaSource != com.emptysol.aeroplayer.discover.MetadataSourceType.NATIVE) 0.95f else 0.85f,
        isDetailEnriched = false
    )
}

fun com.emptysol.aeroplayer.discover.DiscoverItem.toOpenScreenMediaItem(): OpenScreenMediaItem {
    val mediaType = when {
        isAnime || category == com.emptysol.aeroplayer.discover.DiscoverCategory.ANIME -> OpenScreenMediaType.ANIME
        isSeries || category == com.emptysol.aeroplayer.discover.DiscoverCategory.WEB_SERIES -> OpenScreenMediaType.TV
        else -> OpenScreenMediaType.MOVIE
    }
    val rawId = when {
        id.startsWith("jikan_") -> id.removePrefix("jikan_")
        id.startsWith("tmdb_movie_") -> id.removePrefix("tmdb_movie_")
        id.startsWith("tmdb_tv_") -> id.removePrefix("tmdb_tv_")
        else -> id
    }
    val totalEps = seasons.sumOf { it.episodes.size }.takeIf { it > 0 }
    return OpenScreenMediaItem(
        id = rawId,
        title = title,
        subtitle = licenseLabel,
        imageUrl = posterUrl.orEmpty(),
        backdropUrl = backdropUrl ?: posterUrl.orEmpty(),
        score = rating?.toDouble(),
        typeLabel = when (mediaType) {
            OpenScreenMediaType.ANIME -> if (isSeries) "TV" else "MOVIE"
            OpenScreenMediaType.TV -> "TV"
            OpenScreenMediaType.MOVIE -> "MOVIE"
        },
        mediaType = mediaType,
        year = year,
        genres = genres,
        overview = synopsis.orEmpty(),
        totalEpisodes = totalEps
    )
}
