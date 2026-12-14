package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.data.sources.IndexerTorrentRelease
import com.emptysol.aeroplayer.discover.DiscoverProviderId
import com.emptysol.aeroplayer.discover.DiscoverStreamSource
import com.emptysol.aeroplayer.discover.StreamTransportType
import com.emptysol.aeroplayer.domain.matching.CatalogueDeduplicator
import com.emptysol.aeroplayer.resolver.SeanimeAnimeFilenameParser
import java.net.URLEncoder
import java.util.Locale

data class MergedTorrentRelease(
    val canonicalHash: String,
    val title: String,
    val parsedTitle: String,
    val resolution: String,
    val releaseGroup: String,
    val episodeNumber: Int?,
    val sizeBytes: Long,
    val formattedSize: String,
    val sources: List<String>,
    val seederBreakdown: Map<String, Int>,
    val bestSeeders: Int,
    val bestLeechers: Int,
    val trusted: Boolean,
    val mergedMagnetUri: String,
    val torrentMirrorUrls: List<String>
) {
    fun toSeanimeCandidate(): SeanimeTorrentCandidate = SeanimeTorrentCandidate(
        name = title,
        provider = sources.joinToString(" + "),
        infoHash = canonicalHash,
        magnetLink = mergedMagnetUri,
        downloadUrl = torrentMirrorUrls.firstOrNull().orEmpty(),
        sizeBytes = sizeBytes,
        formattedSize = formattedSize,
        seeders = bestSeeders,
        leechers = bestLeechers,
        resolution = resolution,
        releaseGroup = releaseGroup,
        isBatch = title.contains("batch", ignoreCase = true) || title.contains("complete", ignoreCase = true),
        isBestRelease = trusted || bestSeeders >= 25
    )

    fun toDiscoverStreamSource(): DiscoverStreamSource = DiscoverStreamSource(
        id = "merged_${canonicalHash.ifBlank { title.hashCode().toString() }}",
        provider = when {
            sources.any { it.contains("Nyaa", true) } -> DiscoverProviderId.NYAA_SI
            sources.any { it.contains("Ext.to", true) } -> DiscoverProviderId.EXT_TO
            else -> DiscoverProviderId.CUSTOM_TORZNAB_RSS
        },
        serverLabel = sources.joinToString(" + "),
        qualityLabel = listOfNotNull(
            resolution.takeIf { it.isNotBlank() },
            releaseGroup.takeIf { it.isNotBlank() },
            if (sources.size > 1) "${sources.size} mirrors" else null
        ).joinToString(" • ").ifBlank { "Torrent" },
        resolutionRank = when (resolution) {
            "2160p", "4K" -> 2160
            "1080p" -> 1080
            "720p" -> 720
            "480p" -> 480
            else -> 720
        },
        transport = if (mergedMagnetUri.startsWith("magnet:", true)) StreamTransportType.MAGNET_PACK else StreamTransportType.TORRENT_FILE,
        torrentOrMagnetUrl = mergedMagnetUri.ifBlank { torrentMirrorUrls.firstOrNull() },
        directDownloadUrl = torrentMirrorUrls.firstOrNull(),
        fileSizeBytes = sizeBytes,
        healthScore = (40 + bestSeeders.coerceAtMost(60)).coerceIn(0, 100),
        isBatchPack = title.contains("batch", true)
    )
}

data class OrganizedMediaTorrentGroup(
    val canonicalTitle: String,
    val normalizedKey: String,
    val releases: List<MergedTorrentRelease>,
    val bestPick: SeanimeScoredCandidate?
)

/**
 * Deduplicates and merges torrent releases across Nyaa.si, Ext.to, Torznab/RSS, and Seanime.
 * - Level 1 (infoHash): merges identical hashes into one entry combining trackers & mirror URLs
 *   while preserving per-source seeder counts (never summed).
 * - Level 2 (Title normalization): groups releases into canonical series/movie bundles sorted
 *   by [SeanimeAutoSelectEngine].
 */
object TorrentLinkMergerEngine {

    private val TRACKER_PARAM_REGEX = Regex("""(?:^|&)tr=([^&]+)""", RegexOption.IGNORE_CASE)

    fun mergeReleases(
        releases: List<IndexerTorrentRelease>,
        profile: SeanimeAutoSelectProfile = SeanimeAutoSelectProfile()
    ): List<MergedTorrentRelease> {
        val byIdentity = LinkedHashMap<String, MutableList<IndexerTorrentRelease>>()
        releases.forEach { rel ->
            val hash = CatalogueDeduplicator.normalizeInfoHash(rel.infoHash.ifBlank { rel.magnetUrl })
            val parsed = SeanimeAnimeFilenameParser.parse(rel.title)
            val key = if (!hash.isNullOrBlank()) {
                "hash:$hash"
            } else {
                val norm = SeanimeTitleNormalizer.normalize(parsed.animeTitle).normalized
                "rel:${norm}_${parsed.episodeNumber}_${parsed.resolution.orEmpty()}_${rel.sizeBytes / 1_048_576}"
            }
            byIdentity.getOrPut(key) { mutableListOf() }.add(rel)
        }

        val merged = byIdentity.values.map { group ->
            val primary = group.maxByOrNull { (if (it.trusted) 50 else 0) + it.seeders } ?: group.first()
            val parsed = SeanimeAnimeFilenameParser.parse(primary.title)
            val hash = group.firstNotNullOfOrNull {
                CatalogueDeduplicator.normalizeInfoHash(it.infoHash.ifBlank { it.magnetUrl })
            }.orEmpty()

            val trackers = LinkedHashSet<String>()
            group.forEach { rel ->
                if (rel.magnetUrl.isNotBlank()) {
                    TRACKER_PARAM_REGEX.findAll(rel.magnetUrl).forEach { m ->
                        trackers += java.net.URLDecoder.decode(m.groupValues[1], "UTF-8")
                    }
                }
            }

            val mergedMagnet = when {
                hash.isNotBlank() -> {
                    val baseDn = URLEncoder.encode(primary.title, "UTF-8")
                    val trQuery = if (trackers.isEmpty()) {
                        ""
                    } else {
                        trackers.joinToString("") { "&tr=${URLEncoder.encode(it, "UTF-8")}" }
                    }
                    "magnet:?xt=urn:btih:$hash&dn=$baseDn$trQuery"
                }
                else -> group.firstOrNull { it.magnetUrl.isNotBlank() }?.magnetUrl.orEmpty()
            }

            val mirrorUrls = group.mapNotNull { it.torrentUrl.takeIf(String::isNotBlank) }.distinct()
            val sourceBreakdown = linkedMapOf<String, Int>()
            group.forEach { rel ->
                val cur = sourceBreakdown[rel.sourceName] ?: 0
                if (rel.seeders >= cur) sourceBreakdown[rel.sourceName] = rel.seeders
            }

            MergedTorrentRelease(
                canonicalHash = hash,
                title = primary.title,
                parsedTitle = parsed.animeTitle,
                resolution = parsed.resolution.orEmpty(),
                releaseGroup = parsed.releaseGroup.orEmpty(),
                episodeNumber = parsed.episodeNumber.takeIf { it > 0 },
                sizeBytes = group.maxOf { it.sizeBytes },
                formattedSize = group.firstOrNull { it.formattedSize.isNotBlank() }?.formattedSize.orEmpty(),
                sources = group.map { it.sourceName }.distinct(),
                seederBreakdown = sourceBreakdown,
                bestSeeders = sourceBreakdown.values.maxOrNull() ?: 0,
                bestLeechers = group.maxOf { it.leechers },
                trusted = group.any { it.trusted },
                mergedMagnetUri = mergedMagnet,
                torrentMirrorUrls = mirrorUrls
            )
        }

        val scores = SeanimeAutoSelectEngine.scoreAndRank(merged.map { it.toSeanimeCandidate() }, profile)
        val scoreOrder = scores.mapIndexed { idx, s -> s.candidate.name to idx }.toMap()
        return merged.sortedWith(
            compareBy<MergedTorrentRelease> { scoreOrder[it.title] ?: Int.MAX_VALUE }
                .thenByDescending { it.bestSeeders }
        )
    }

    fun organizeByCanonicalMedia(
        mergedReleases: List<MergedTorrentRelease>,
        profile: SeanimeAutoSelectProfile = SeanimeAutoSelectProfile()
    ): List<OrganizedMediaTorrentGroup> {
        val grouped = LinkedHashMap<String, MutableList<MergedTorrentRelease>>()
        val displayTitles = HashMap<String, String>()

        mergedReleases.forEach { release ->
            val norm = SeanimeTitleNormalizer.normalize(release.parsedTitle.ifBlank { release.title })
            val key = norm.normalized.ifBlank { norm.cleanBaseTitle }
                .lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9]+"), "_")
            displayTitles.putIfAbsent(key, release.parsedTitle.ifBlank { release.title })
            grouped.getOrPut(key) { mutableListOf() }.add(release)
        }

        return grouped.entries.map { (key, list) ->
            val candidates = list.map { it.toSeanimeCandidate() }
            val best = SeanimeAutoSelectEngine.pickBest(candidates, profile)
            OrganizedMediaTorrentGroup(
                canonicalTitle = displayTitles[key] ?: key,
                normalizedKey = key,
                releases = list,
                bestPick = best
            )
        }.sortedByDescending { it.bestPick?.score ?: 0 }
    }
}
