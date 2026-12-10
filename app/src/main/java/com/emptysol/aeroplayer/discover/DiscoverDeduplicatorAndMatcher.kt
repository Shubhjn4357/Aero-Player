package com.emptysol.aeroplayer.discover

import java.util.Locale
import kotlin.math.abs

/**
 * Pure, deterministic title normalization, cross-source deduplication, intelligent best-source
 * ranking, and strict metadata confidence validation.
 *
 * Strict metadata rule:
 * External metadata (Jikan, TVMaze, TMDB) is attached ONLY if `computeMatchConfidence(...)`
 * meets or exceeds [MIN_METADATA_CONFIDENCE] (0.72f). Otherwise the item keeps
 * `metadataSource = MetadataSourceType.NONE` with null poster/synopsis rather than showing wrong data.
 */
object DiscoverDeduplicatorAndMatcher {

    const val MIN_METADATA_CONFIDENCE = 0.72f

    private val BRACKET_TAG_REGEX = Regex("""\[[^\]]*]|\([^)]*\)""")
    private val RELEASE_NOISE_REGEX = Regex(
        """\b(2160p|1080p|720p|480p|360p|4k|uhd|hdr10|hdr|hevc|x265|x264|h264|h265|av1|webrip|web-dl|webdl|bluray|bdrip|dvdrip|hdrip|remux|proper|repack|dual\s*audio|multi\s*sub|subbed|dubbed|complete|batch|pack|uncensored|directors\s*cut|extended|remastered|open\s*movie|full\s*movie|hd|sd)\b""",
        RegexOption.IGNORE_CASE
    )
    private val YEAR_REGEX = Regex("""\b(19[1-9]\d|20[0-3]\d)\b""")
    private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]""")
    private val MULTI_SPACE_REGEX = Regex("""\s+""")
    private val STOP_WORDS = setOf("the", "a", "an", "of", "and", "in", "on", "at", "to", "for")

    /**
     * Produces a canonical, noise-free key for matching identical movies/series/anime
     * across different open-source repositories and metadata providers.
     */
    fun normalizeTitle(rawTitle: String): String {
        var cleaned = rawTitle.lowercase(Locale.ROOT)
        cleaned = BRACKET_TAG_REGEX.replace(cleaned, " ")
        cleaned = cleaned.replace('.', ' ').replace('_', ' ').replace('-', ' ')
        cleaned = RELEASE_NOISE_REGEX.replace(cleaned, " ")
        cleaned = YEAR_REGEX.replace(cleaned, " ")
        cleaned = NON_ALNUM_REGEX.replace(cleaned, " ")
        cleaned = MULTI_SPACE_REGEX.replace(cleaned, " ").trim()
        return cleaned.ifBlank {
            NON_ALNUM_REGEX.replace(rawTitle.lowercase(Locale.ROOT), " ")
                .let { MULTI_SPACE_REGEX.replace(it, " ").trim() }
        }
    }

    /**
     * Extracts a plausible release year (1910..2039) from a title string if present.
     */
    fun extractYear(rawTitle: String): Int? {
        return YEAR_REGEX.find(rawTitle)?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    /**
     * Computes strict match confidence in [0.0f, 1.0f] between a source item and a metadata candidate.
     * Enforces strong token overlap AND rejects conflicting years (>2 year difference).
     */
    fun computeMatchConfidence(
        targetTitle: String,
        targetYear: Int?,
        candidateTitle: String,
        candidateYear: Int?
    ): Float {
        val normTarget = normalizeTitle(targetTitle)
        val normCandidate = normalizeTitle(candidateTitle)
        if (normTarget.isBlank() || normCandidate.isBlank()) return 0f

        // Hard year conflict guard: if both years are known and far apart, reject mismatch
        if (targetYear != null && candidateYear != null && abs(targetYear - candidateYear) > 2) {
            return 0.15f
        }

        if (normTarget == normCandidate) {
            return if (targetYear != null && candidateYear != null && abs(targetYear - candidateYear) <= 1) {
                1.0f
            } else {
                0.94f
            }
        }

        val targetTokens = tokenizeMeaningful(normTarget)
        val candTokens = tokenizeMeaningful(normCandidate)
        if (targetTokens.isEmpty() || candTokens.isEmpty()) return 0f

        val intersectionCount = targetTokens.intersect(candTokens).size
        if (intersectionCount == 0) return 0f

        val unionCount = targetTokens.union(candTokens).size
        val jaccard = intersectionCount.toFloat() / unionCount.toFloat()
        val containment = intersectionCount.toFloat() / minOf(targetTokens.size, candTokens.size).toFloat()

        // Guard against single short generic word matching a long unrelated title
        val lengthRatio = minOf(targetTokens.size, candTokens.size).toFloat() /
            maxOf(targetTokens.size, candTokens.size).toFloat()

        var score = (jaccard * 0.65f) + (containment * lengthRatio * 0.35f)

        // Exact prefix/substring match boost only when lengths are reasonably close
        if ((normCandidate.startsWith(normTarget) || normTarget.startsWith(normCandidate)) && lengthRatio >= 0.5f) {
            score = maxOf(score, 0.78f * lengthRatio + 0.18f)
        }

        // Year agreement boost
        if (targetYear != null && candidateYear != null) {
            val diff = abs(targetYear - candidateYear)
            if (diff == 0) score = (score + 0.12f).coerceAtMost(1.0f)
            else if (diff == 1) score = (score + 0.06f).coerceAtMost(1.0f)
        }

        return score.coerceIn(0f, 1f)
    }

    fun isConfidentMatch(
        targetTitle: String,
        targetYear: Int?,
        candidateTitle: String,
        candidateYear: Int?
    ): Boolean {
        return computeMatchConfidence(targetTitle, targetYear, candidateTitle, candidateYear) >= MIN_METADATA_CONFIDENCE
    }

    /**
     * Intelligent source ranker:
     * Prioritizes direct instant playback (MP4/HLS), higher resolution (4K > 1080p > 720p),
     * server reliability health, embedded subtitles, and provider quality.
     */
    fun scoreSource(source: DiscoverStreamSource): Int {
        var score = 0
        if (!source.streamUrl.isNullOrBlank()) score += 500
        if (!source.directDownloadUrl.isNullOrBlank()) score += 120
        if (!source.torrentOrMagnetUrl.isNullOrBlank()) score += 90
        score += when {
            source.resolutionRank >= 2160 -> 260
            source.resolutionRank >= 1080 -> 200
            source.resolutionRank >= 720 -> 140
            source.resolutionRank >= 480 -> 80
            else -> 40
        }
        score += source.healthScore.coerceIn(0, 100)
        if (source.subtitles.isNotEmpty()) score += 45
        if (source.provider == DiscoverProviderId.BLENDER_STUDIO) score += 40
        return score
    }

    /**
     * Auto-combines duplicate titles from multiple providers into single unified items,
     * preserving every unique stream/download/torrent mirror and auto-selecting the best source first.
     */
    fun mergeAndDeduplicate(items: List<DiscoverItem>): List<DiscoverItem> {
        if (items.isEmpty()) return emptyList()

        val grouped = LinkedHashMap<String, MutableList<DiscoverItem>>()
        for (item in items) {
            val norm = item.canonicalKey.ifBlank { normalizeTitle(item.title) }
            val key = if (item.year != null) "$norm::${item.year}" else norm
            // If an entry without year matches an entry with the same normalized title, merge them
            val existingKey = when {
                grouped.containsKey(key) -> key
                grouped.containsKey(norm) -> norm
                item.year == null -> grouped.keys.firstOrNull { it.startsWith("$norm::") } ?: norm
                else -> key
            }
            grouped.getOrPut(existingKey) { mutableListOf() }.add(item)
        }

        return grouped.values.map { cluster ->
            if (cluster.size == 1) {
                val single = cluster.first()
                single.copy(sources = single.sources.distinctBy { sourceDedupKey(it) }.sortedByDescending { scoreSource(it) })
            } else {
                mergeCluster(cluster)
            }
        }
    }

    private fun mergeCluster(cluster: List<DiscoverItem>): DiscoverItem {
        // Pick the richest metadata representative as base
        val primary = cluster.maxByOrNull { item ->
            var richness = 0
            if (item.metadataSource != MetadataSourceType.NONE) richness += 100
            richness += (item.metadataConfidence * 50).toInt()
            if (!item.posterUrl.isNullOrBlank()) richness += 40
            if (!item.synopsis.isNullOrBlank()) richness += 30
            if (item.seasons.isNotEmpty()) richness += 50
            richness += item.screenshots.size * 5
            richness
        } ?: cluster.first()

        val combinedSources = cluster
            .flatMap { it.sources }
            .distinctBy { sourceDedupKey(it) }
            .sortedByDescending { scoreSource(it) }

        val combinedScreenshots = cluster
            .flatMap { it.screenshots }
            .filter { it.isNotBlank() }
            .distinct()
            .take(10)

        val combinedGenres = cluster
            .flatMap { it.genres }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .take(5)

        val combinedSeasons = mergeSeasons(cluster.flatMap { it.seasons })
        val bestPoster = cluster.firstNotNullOfOrNull { it.posterUrl?.takeIf { u -> u.isNotBlank() } }
        val bestBackdrop = cluster.firstNotNullOfOrNull { it.backdropUrl?.takeIf { u -> u.isNotBlank() } }
        val bestSynopsis = cluster
            .mapNotNull { it.synopsis?.takeIf { s -> s.isNotBlank() } }
            .maxByOrNull { it.length }
        val bestYear = cluster.firstNotNullOfOrNull { it.year }
        val bestRating = cluster.mapNotNull { it.rating }.maxOrNull()
        val bestArchiveId = cluster.firstNotNullOfOrNull { it.archiveIdentifier }
        val bestMetaSource = cluster
            .filter { it.metadataSource != MetadataSourceType.NONE }
            .maxByOrNull { it.metadataConfidence }
            ?.metadataSource ?: primary.metadataSource

        return primary.copy(
            year = bestYear,
            isSeries = cluster.any { it.isSeries } || combinedSeasons.isNotEmpty(),
            isAnime = cluster.any { it.isAnime },
            rating = bestRating,
            genres = combinedGenres,
            synopsis = bestSynopsis,
            posterUrl = bestPoster,
            backdropUrl = bestBackdrop ?: bestPoster,
            screenshots = combinedScreenshots,
            metadataSource = bestMetaSource,
            metadataConfidence = cluster.maxOfOrNull { it.metadataConfidence } ?: primary.metadataConfidence,
            sources = combinedSources,
            seasons = combinedSeasons,
            archiveIdentifier = bestArchiveId,
            relatedFranchiseTitles = cluster.flatMap { it.relatedFranchiseTitles }.distinct(),
            isDetailEnriched = cluster.any { it.isDetailEnriched }
        )
    }

    private fun mergeSeasons(seasons: List<DiscoverSeason>): List<DiscoverSeason> {
        if (seasons.isEmpty()) return emptyList()
        return seasons.groupBy { it.seasonNumber }
            .toSortedMap()
            .map { (seasonNum, list) ->
                val mergedEps = list.flatMap { it.episodes }
                    .groupBy { it.episodeNumber }
                    .toSortedMap()
                    .map { (_, eps) ->
                        val base = eps.first()
                        base.copy(
                            synopsis = eps.firstNotNullOfOrNull { it.synopsis?.takeIf { s -> s.isNotBlank() } },
                            thumbnailUrl = eps.firstNotNullOfOrNull { it.thumbnailUrl?.takeIf { u -> u.isNotBlank() } },
                            streamUrl = eps.firstNotNullOfOrNull { it.streamUrl?.takeIf { u -> u.isNotBlank() } },
                            directDownloadUrl = eps.firstNotNullOfOrNull { it.directDownloadUrl?.takeIf { u -> u.isNotBlank() } },
                            torrentOrMagnetUrl = eps.firstNotNullOfOrNull { it.torrentOrMagnetUrl?.takeIf { u -> u.isNotBlank() } },
                            subtitles = eps.flatMap { it.subtitles }.distinctBy { it.url }
                        )
                    }
                DiscoverSeason(
                    seasonNumber = seasonNum,
                    title = list.firstOrNull { it.title.isNotBlank() }?.title ?: "Season $seasonNum",
                    episodes = mergedEps,
                    seasonPackTorrentUrl = list.firstNotNullOfOrNull { it.seasonPackTorrentUrl }
                )
            }
    }

    private fun sourceDedupKey(s: DiscoverStreamSource): String {
        val primaryUrl = s.streamUrl ?: s.directDownloadUrl ?: s.torrentOrMagnetUrl ?: s.id
        return "${s.provider.name}:${s.qualityLabel}:${primaryUrl.lowercase(Locale.ROOT)}"
    }

    private fun tokenizeMeaningful(normalized: String): Set<String> {
        val tokens = normalized.split(' ')
            .filter { it.length > 1 && it !in STOP_WORDS }
            .toSet()
        return if (tokens.isNotEmpty()) tokens else normalized.split(' ').filter { it.isNotBlank() }.toSet()
    }
}
