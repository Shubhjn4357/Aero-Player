package com.emptysol.aeroplayer.ui.viewmodel

import com.emptysol.aeroplayer.data.database.HistoryEntity
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.data.database.catalogue.LibraryItemWithMedia
import com.emptysol.aeroplayer.data.database.seanime.SeanimeContinuityEntity
import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.resolver.seanime.SeanimeTitleNormalizer
import java.util.Locale

/**
 * Shared immutable entry displayed in the unified Continue Watching row on Home.
 */
data class ContinueWatchingEntry(
    val id: String,
    val title: String,
    val episodeLabel: String,
    val remainingLabel: String,
    val artworkUrl: String?,
    val progressFraction: Float,
    val mediaEntity: MediaEntity? = null,
    val discoverItem: DiscoverItem? = null,
    val continuityMediaId: Int? = null,
    val updatedAtMs: Long = 0L
)

/**
 * Named Home carousel section backed by non-empty catalog items.
 */
data class HomeCollectionSection(
    val id: String,
    val title: String,
    val categoryHint: DiscoverCategory,
    val items: List<DiscoverItem>
)

/**
 * Maps a [DiscoverItem] into canonical domain [MediaItem] for Room PersonalLibrary persistence.
 */
fun DiscoverItem.toDomainMediaItem(): MediaItem {
    val domainType = when (category) {
        DiscoverCategory.ANIME, DiscoverCategory.INDIE_ANIMATION -> MediaType.ANIME
        DiscoverCategory.WEB_SERIES -> MediaType.TV_SERIES
        else -> MediaType.MOVIE
    }
    return MediaItem(
        id = id,
        metadataId = canonicalKey,
        metadataProvider = metadataSource.name,
        title = title,
        normalizedTitle = SeanimeTitleNormalizer.normalize(title).denoisedTitle,
        mediaType = domainType,
        year = year,
        posterUrl = posterUrl,
        backdropUrl = backdropUrl,
        overview = synopsis,
        genres = genres,
        rating = rating,
        runtimeMinutes = null
    )
}

/**
 * Projects Room [LibraryItemWithMedia] back into [DiscoverItem] for consistent details & cards.
 */
fun LibraryItemWithMedia.toDiscoverItem(): DiscoverItem {
    val cat = when (media.mediaType.uppercase(Locale.ROOT)) {
        MediaType.ANIME.name -> DiscoverCategory.ANIME
        MediaType.TV_SERIES.name -> DiscoverCategory.WEB_SERIES
        else -> DiscoverCategory.MOVIES
    }
    return DiscoverItem(
        id = media.id,
        canonicalKey = media.normalizedTitle.ifBlank { media.id },
        title = media.title,
        synopsis = media.overview.orEmpty(),
        category = cat,
        isSeries = cat == DiscoverCategory.WEB_SERIES || cat == DiscoverCategory.ANIME,
        isAnime = cat == DiscoverCategory.ANIME,
        licenseLabel = libraryEntry.watchStatus.replace('_', ' '),
        posterUrl = media.posterUrl,
        backdropUrl = media.backdropUrl,
        year = media.year,
        rating = media.rating,
        genres = media.genresCsv.split(',').map { it.trim() }.filter { it.isNotBlank() }
    )
}

/**
 * Formats millisecond durations into compact human-readable remaining time labels.
 */
fun formatRemainingDuration(progressMs: Long, durationMs: Long): String {
    if (durationMs <= 0L) return "Resume"
    val remSec = ((durationMs - progressMs).coerceAtLeast(0L)) / 1000L
    val mins = remSec / 60L
    val hrs = mins / 60L
    return when {
        hrs > 0L -> "${hrs}h ${mins % 60L}m left"
        mins > 0L -> "${mins}m left"
        else -> "<1m left"
    }
}

/**
 * Computes fuzzy normalized match score for typo-tolerant search & library duplicate detection.
 */
fun fuzzyMatchScore(query: String, candidate: String): Double {
    val qNorm = SeanimeTitleNormalizer.normalize(query).denoisedTitle
    val cNorm = SeanimeTitleNormalizer.normalize(candidate).denoisedTitle
    if (qNorm.isBlank() || cNorm.isBlank()) return 0.0
    if (cNorm == qNorm) return 1.0
    if (cNorm.contains(qNorm)) return 0.92
    val bigramsQ = qNorm.windowed(2, 1, partialWindows = false).toSet()
    val bigramsC = cNorm.windowed(2, 1, partialWindows = false).toSet()
    if (bigramsQ.isEmpty() || bigramsC.isEmpty()) return 0.0
    val overlap = bigramsQ.intersect(bigramsC).size
    return (2.0 * overlap) / (bigramsQ.size + bigramsC.size)
}

/**
 * Merges Room playback history, Seanime continuity, and cloud watch progress cleanly into sorted items.
 */
fun buildUnifiedContinueWatching(
    historyList: List<HistoryEntity>,
    mediaByUri: Map<String, MediaEntity>,
    continuityList: List<SeanimeContinuityEntity>
): List<ContinueWatchingEntry> {
    val entries = mutableListOf<ContinueWatchingEntry>()
    val seenKeys = HashSet<String>()

    historyList.sortedByDescending { it.lastPlayedTime }.forEach { hist ->
        val dur = hist.duration.coerceAtLeast(1L)
        val frac = (hist.progressMs.toFloat() / dur.toFloat()).coerceIn(0f, 1f)
        if (hist.progressMs > 1500L && frac < 0.95f) {
            val media = mediaByUri[hist.uriString]
            val key = SeanimeTitleNormalizer.normalize(hist.title).denoisedTitle.ifBlank { hist.uriString }
            if (seenKeys.add(key)) {
                entries += ContinueWatchingEntry(
                    id = "hist_${hist.uriString}",
                    title = hist.title,
                    episodeLabel = media?.album?.takeIf { it.isNotBlank() } ?: "Local Video",
                    remainingLabel = formatRemainingDuration(hist.progressMs, hist.duration),
                    artworkUrl = media?.uriString,
                    progressFraction = frac,
                    mediaEntity = media ?: MediaEntity(
                        uriString = hist.uriString,
                        title = hist.title,
                        artist = "",
                        album = "Resume",
                        duration = hist.duration,
                        size = 0L,
                        dateAdded = hist.lastPlayedTime / 1000L,
                        isVideo = true,
                        path = hist.uriString,
                        mimeType = "video/*"
                    ),
                    updatedAtMs = hist.lastPlayedTime
                )
            }
        }
    }

    continuityList.sortedByDescending { it.updatedAtMs }.forEach { cont ->
        val durMs = (cont.durationSec * 1000.0).toLong().coerceAtLeast(1L)
        val posMs = (cont.currentTimeSec * 1000.0).toLong().coerceAtLeast(0L)
        val frac = (posMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
        val key = "${SeanimeTitleNormalizer.normalize(cont.title).denoisedTitle}_ep${cont.episodeNumber}"
        if (seenKeys.add(key)) {
            entries += ContinueWatchingEntry(
                id = "cont_${cont.mediaId}",
                title = cont.title,
                episodeLabel = "Episode ${cont.episodeNumber}",
                remainingLabel = formatRemainingDuration(posMs, durMs),
                artworkUrl = cont.posterUrl,
                progressFraction = frac,
                continuityMediaId = cont.mediaId,
                updatedAtMs = cont.updatedAtMs
            )
        }
    }

    return entries.sortedByDescending { it.updatedAtMs }.take(20)
}
