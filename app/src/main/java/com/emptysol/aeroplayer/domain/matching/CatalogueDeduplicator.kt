package com.emptysol.aeroplayer.domain.matching

import com.emptysol.aeroplayer.data.normalization.ReleaseFilenameParser
import com.emptysol.aeroplayer.domain.model.MediaItem
import com.emptysol.aeroplayer.domain.model.MediaType
import com.emptysol.aeroplayer.domain.model.ReleaseItem
import java.util.Locale
import kotlin.math.abs

/**
 * Phase 2 Multi-Level Deduplication Engine (Specification Section 4).
 *
 * Implements all four explicit identity levels:
 * - Level 1: Exact Torrent Identity (Normalized 40-char hex / 32-char base32 InfoHash comparison)
 * - Level 2: Metadata Identity (Normalized Title + Year + MediaType, or Title + Season + Episode)
 * - Level 3: Release Similarity (Resolution + Codec + Audio + Edition + FileSize tolerance)
 * - Level 4: Content Identity (Explicit file-level fingerprint when available)
 *
 * Crucial Rule:
 * - Same infoHash = same torrent identity (merged into a single ReleaseItem with highest health/seeders).
 * - Same title + episode = same MediaItem / EpisodeItem, but different qualities or editions are
 *   PRESERVED as distinct alternative ReleaseItems under that media item.
 */
object CatalogueDeduplicator {

    private val BTIH_HEX_REGEX = Regex("""xt=urn:btih:([a-fA-F0-9]{40})""", RegexOption.IGNORE_CASE)
    private val BTIH_BASE32_REGEX = Regex("""xt=urn:btih:([a-zA-Z2-7]{32})""", RegexOption.IGNORE_CASE)
    private val RAW_HEX_REGEX = Regex("""^[a-fA-F0-9]{40}$""")

    enum class DeduplicationRelation {
        /** Level 1: Exact same BitTorrent infoHash. */
        EXACT_TORRENT_IDENTITY,

        /** Level 4: Exact same verified content fingerprint. */
        EXACT_CONTENT_FINGERPRINT,

        /** Level 3: Same media/episode AND identical quality, codec, edition, and approximate file size. */
        EQUIVALENT_RELEASE_VARIANT,

        /** Level 2: Same movie or series episode, but a DIFFERENT quality or edition (keep both releases!). */
        SAME_MEDIA_DIFFERENT_RELEASE,

        /** Completely distinct media titles or episodes. */
        DISTINCT_MEDIA
    }

    data class DeduplicatedCatalogueBatch(
        val mediaItems: List<MediaItem>,
        val releasesByMediaId: Map<String, List<ReleaseItem>>
    )

    /**
     * Normalizes a raw infoHash or extracts it from a magnet URI.
     */
    fun normalizeInfoHash(infoHashOrMagnet: String?): String? {
        if (infoHashOrMagnet.isNullOrBlank()) return null
        val trimmed = infoHashOrMagnet.trim()
        if (RAW_HEX_REGEX.matches(trimmed)) {
            return trimmed.lowercase(Locale.ROOT)
        }
        val hexMatch = BTIH_HEX_REGEX.find(trimmed)
        if (hexMatch != null) {
            return hexMatch.groupValues[1].lowercase(Locale.ROOT)
        }
        val b32Match = BTIH_BASE32_REGEX.find(trimmed)
        if (b32Match != null) {
            return b32Match.groupValues[1].uppercase(Locale.ROOT)
        }
        return null
    }

    /**
     * Computes a stable canonical media ID for grouping releases that belong to the same Movie or Series.
     */
    fun computeCanonicalMediaKey(
        title: String,
        year: Int?,
        mediaType: MediaType,
        metadataId: String? = null
    ): String {
        if (!metadataId.isNullOrBlank()) {
            return "meta_${metadataId.lowercase(Locale.ROOT)}"
        }
        val normTitle = ReleaseFilenameParser.normalizeTitleForMatching(title)
            .replace(' ', '_')
            .ifBlank { "unknown" }
        val typePrefix = when (mediaType) {
            MediaType.TV_SERIES -> "series"
            MediaType.ANIME -> "anime"
            MediaType.DOCUMENTARY -> "doc"
            MediaType.SHORT_FILM -> "short"
            MediaType.MOVIE -> "movie"
        }
        return if (year != null && mediaType == MediaType.MOVIE) {
            "${typePrefix}_${normTitle}_$year"
        } else {
            "${typePrefix}_$normTitle"
        }
    }

    /**
     * Evaluates the 4-level identity relationship between two ReleaseItems.
     */
    fun classifyReleaseRelation(a: ReleaseItem, b: ReleaseItem): DeduplicationRelation {
        // Level 1: Exact torrent identity (InfoHash)
        val hashA = normalizeInfoHash(a.infoHash ?: a.magnetOrTorrentUrl)
        val hashB = normalizeInfoHash(b.infoHash ?: b.magnetOrTorrentUrl)
        if (hashA != null && hashB != null) {
            if (hashA == hashB) {
                return DeduplicationRelation.EXACT_TORRENT_IDENTITY
            }
        }

        // Level 4: Content identity (file-level fingerprint)
        if (!a.contentFingerprint.isNullOrBlank() &&
            !b.contentFingerprint.isNullOrBlank() &&
            a.contentFingerprint.equals(b.contentFingerprint, ignoreCase = true)
        ) {
            return DeduplicationRelation.EXACT_CONTENT_FINGERPRINT
        }

        // Level 2: Metadata identity (same media + same season + same episode + same pack status)
        val sameMedia = a.mediaId == b.mediaId ||
            ReleaseFilenameParser.normalizeTitleForMatching(a.title) ==
            ReleaseFilenameParser.normalizeTitleForMatching(b.title)

        val sameEpisodeTarget = (a.season ?: 0) == (b.season ?: 0) &&
            (a.episode ?: 0) == (b.episode ?: 0) &&
            a.isSeasonPack == b.isSeasonPack

        if (!sameMedia || !sameEpisodeTarget) {
            return DeduplicationRelation.DISTINCT_MEDIA
        }

        // If both have distinct non-null infoHashes, they are distinct torrent swarms for the same media/episode.
        // We check Level 3 to see if they are different quality/edition releases or near-identical mirrors.
        val sameEdition = (a.edition ?: "").equals(b.edition ?: "", ignoreCase = true)
        val sameQuality = (a.quality ?: "").equals(b.quality ?: "", ignoreCase = true)
        val sameCodec = (a.codec ?: "").equals(b.codec ?: "", ignoreCase = true)
        val sameAudio = (a.audio ?: "").equals(b.audio ?: "", ignoreCase = true)
        val sameHdr = (a.hdrFormat ?: "").equals(b.hdrFormat ?: "", ignoreCase = true)

        if (!sameEdition || !sameQuality || !sameCodec || !sameAudio || !sameHdr) {
            return DeduplicationRelation.SAME_MEDIA_DIFFERENT_RELEASE
        }

        // If neither has an infoHash and their direct stream URLs match, or file sizes are within 1%
        val sameStream = !a.streamUrl.isNullOrBlank() && a.streamUrl == b.streamUrl
        val sizeClose = if (a.fileSize != null && b.fileSize != null && a.fileSize > 0 && b.fileSize > 0) {
            val deltaRatio = abs(a.fileSize - b.fileSize).toDouble() / maxOf(a.fileSize, b.fileSize).toDouble()
            deltaRatio < 0.01
        } else {
            false
        }

        return if ((hashA == null && hashB == null && (sameStream || sizeClose))) {
            DeduplicationRelation.EQUIVALENT_RELEASE_VARIANT
        } else {
            DeduplicationRelation.SAME_MEDIA_DIFFERENT_RELEASE
        }
    }

    /**
     * Deduplicates a list of ReleaseItems belonging to a media item or episode:
     * - Merges Level 1 (`EXACT_TORRENT_IDENTITY`), Level 4 (`EXACT_CONTENT_FINGERPRINT`), and
     *   exact-URL Level 3 (`EQUIVALENT_RELEASE_VARIANT`) duplicates.
     * - Strictly PRESERVES all alternative quality, codec, audio, and edition releases
     *   (`SAME_MEDIA_DIFFERENT_RELEASE`).
     * - Sorts surviving releases by resolution rank, HDR, seeders, and confidence.
     */
    fun deduplicateReleases(releases: List<ReleaseItem>): List<ReleaseItem> {
        if (releases.isEmpty()) return emptyList()
        val survivors = mutableListOf<ReleaseItem>()

        for (incoming in releases) {
            val normalizedHash = normalizeInfoHash(incoming.infoHash ?: incoming.magnetOrTorrentUrl)
            val normalizedIncoming = if (normalizedHash != null && incoming.infoHash != normalizedHash) {
                incoming.copy(infoHash = normalizedHash)
            } else {
                incoming
            }

            val existingIdx = survivors.indexOfFirst { existing ->
                when (classifyReleaseRelation(existing, normalizedIncoming)) {
                    DeduplicationRelation.EXACT_TORRENT_IDENTITY,
                    DeduplicationRelation.EXACT_CONTENT_FINGERPRINT,
                    DeduplicationRelation.EQUIVALENT_RELEASE_VARIANT -> true
                    DeduplicationRelation.SAME_MEDIA_DIFFERENT_RELEASE,
                    DeduplicationRelation.DISTINCT_MEDIA -> false
                }
            }

            if (existingIdx < 0) {
                survivors.add(normalizedIncoming)
            } else {
                survivors[existingIdx] = mergeDuplicateReleaseRecords(survivors[existingIdx], normalizedIncoming)
            }
        }

        return survivors.sortedWith(
            compareByDescending<ReleaseItem> { qualityRank(it.quality) }
                .thenByDescending { !it.hdrFormat.isNullOrBlank() }
                .thenByDescending { it.seeders ?: 0 }
                .thenByDescending { it.extractionConfidence }
        )
    }

    /**
     * Groups and deduplicates both MediaItems (Level 2 Metadata identity) and their associated
     * ReleaseItems (Level 1, Level 3, Level 4), ensuring alternative releases are never lost.
     */
    fun deduplicateCatalogueBatch(
        mediaItems: List<MediaItem>,
        releases: List<ReleaseItem>
    ): DeduplicatedCatalogueBatch {
        val canonicalMediaMap = LinkedHashMap<String, MediaItem>()
        val mediaIdRemap = HashMap<String, String>()

        for (item in mediaItems) {
            val key = computeCanonicalMediaKey(
                title = item.title,
                year = item.year,
                mediaType = item.mediaType,
                metadataId = item.metadataId
            )
            val existing = canonicalMediaMap[key]
            if (existing == null) {
                val canonicalItem = item.copy(
                    id = item.id.ifBlank { key },
                    normalizedTitle = ReleaseFilenameParser.normalizeTitleForMatching(item.title)
                )
                canonicalMediaMap[key] = canonicalItem
                mediaIdRemap[item.id] = canonicalItem.id
            } else {
                val mergedMedia = mergeMediaItems(existing, item)
                canonicalMediaMap[key] = mergedMedia
                mediaIdRemap[item.id] = mergedMedia.id
            }
        }

        val remappedReleases = releases.map { rel ->
            val targetMediaId = mediaIdRemap[rel.mediaId] ?: rel.mediaId
            rel.copy(mediaId = targetMediaId)
        }

        val groupedReleases = remappedReleases
            .groupBy { it.mediaId }
            .mapValues { (_, list) -> deduplicateReleases(list) }

        return DeduplicatedCatalogueBatch(
            mediaItems = canonicalMediaMap.values.toList(),
            releasesByMediaId = groupedReleases
        )
    }

    private fun mergeDuplicateReleaseRecords(primary: ReleaseItem, secondary: ReleaseItem): ReleaseItem {
        val bestSeeders = maxOf(primary.seeders ?: 0, secondary.seeders ?: 0)
            .takeIf { primary.seeders != null || secondary.seeders != null }
        return primary.copy(
            infoHash = primary.infoHash ?: secondary.infoHash,
            quality = primary.quality ?: secondary.quality,
            codec = primary.codec ?: secondary.codec,
            container = primary.container ?: secondary.container,
            audio = primary.audio ?: secondary.audio,
            hdrFormat = primary.hdrFormat ?: secondary.hdrFormat,
            edition = primary.edition ?: secondary.edition,
            releaseGroup = primary.releaseGroup ?: secondary.releaseGroup,
            fileSize = primary.fileSize?.takeIf { it > 0 } ?: secondary.fileSize,
            seeders = bestSeeders,
            streamUrl = primary.streamUrl ?: secondary.streamUrl,
            magnetOrTorrentUrl = primary.magnetOrTorrentUrl ?: secondary.magnetOrTorrentUrl,
            subtitleUrl = primary.subtitleUrl ?: secondary.subtitleUrl,
            contentFingerprint = primary.contentFingerprint ?: secondary.contentFingerprint,
            extractionConfidence = maxOf(primary.extractionConfidence, secondary.extractionConfidence)
        )
    }

    private fun mergeMediaItems(a: MediaItem, b: MediaItem): MediaItem {
        val preferB = b.matchConfidence > a.matchConfidence && !b.posterUrl.isNullOrBlank()
        return a.copy(
            metadataId = a.metadataId ?: b.metadataId,
            metadataProvider = a.metadataProvider ?: b.metadataProvider,
            year = a.year ?: b.year,
            posterUrl = if (preferB) b.posterUrl else (a.posterUrl ?: b.posterUrl),
            backdropUrl = if (preferB) (b.backdropUrl ?: a.backdropUrl) else (a.backdropUrl ?: b.backdropUrl),
            overview = if ((b.overview?.length ?: 0) > (a.overview?.length ?: 0)) b.overview else a.overview,
            genres = (a.genres + b.genres).distinct(),
            rating = a.rating ?: b.rating,
            runtimeMinutes = a.runtimeMinutes ?: b.runtimeMinutes,
            studioOrNetwork = a.studioOrNetwork ?: b.studioOrNetwork,
            matchConfidence = maxOf(a.matchConfidence, b.matchConfidence)
        )
    }

    fun qualityRank(quality: String?): Int {
        if (quality.isNullOrBlank()) return 0
        val q = quality.lowercase(Locale.ROOT)
        return when {
            q.contains("2160") || q.contains("4k") -> 2160
            q.contains("1440") || q.contains("2k") -> 1440
            q.contains("1080") -> 1080
            q.contains("720") -> 720
            q.contains("480") || q.contains("576") -> 480
            q.contains("360") -> 360
            else -> 100
        }
    }
}
