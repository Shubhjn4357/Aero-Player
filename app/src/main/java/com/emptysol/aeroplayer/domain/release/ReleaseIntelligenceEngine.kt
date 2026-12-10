package com.emptysol.aeroplayer.domain.release

import com.emptysol.aeroplayer.domain.model.ReleaseItem
import java.util.Locale
import kotlin.math.ln

/**
 * Provenance tracking for technical release specifications.
 */
enum class ReleaseProvenance(val label: String) {
    PROVIDER("Provider API"),
    MEDIA_PROBE("Media Probe"),
    TITLE_INFERENCE("Filename Inference"),
    USER("User Verified")
}

/**
 * Single observation from one source at a point in time.
 */
data class SourceReleaseObservation(
    val releaseId: String,
    val sourceId: String,
    val seeders: Int?,
    val leechers: Int?,
    val observedAtMs: Long,
    val isAvailable: Boolean = true
)

/**
 * Aggregated availability computed strictly from the latest observation per source.
 * NEVER sums seeders across duplicate sources to avoid inflating swarm health.
 */
data class ReleaseAvailabilitySummary(
    val releaseId: String,
    val bestObservedSeeders: Int?,
    val bestObservedLeechers: Int?,
    val distinctSourceCount: Int,
    val latestObservedAtMs: Long,
    val isAvailable: Boolean
) {
    companion object {
        fun fromObservations(
            releaseId: String,
            observations: List<SourceReleaseObservation>
        ): ReleaseAvailabilitySummary {
            if (observations.isEmpty()) {
                return ReleaseAvailabilitySummary(
                    releaseId = releaseId,
                    bestObservedSeeders = null,
                    bestObservedLeechers = null,
                    distinctSourceCount = 0,
                    latestObservedAtMs = 0L,
                    isAvailable = false
                )
            }
            // Keep strictly the single latest observation per sourceId
            val latestBySource = observations
                .groupBy { it.sourceId }
                .mapValues { (_, list) -> list.maxBy { it.observedAtMs } }
                .values

            val availableObs = latestBySource.filter { it.isAvailable }
            val maxSeeders = availableObs.mapNotNull { it.seeders?.coerceAtLeast(0) }.maxOrNull()
            val maxLeechers = availableObs.mapNotNull { it.leechers?.coerceAtLeast(0) }.maxOrNull()
            val latestTime = latestBySource.maxOf { it.observedAtMs }

            return ReleaseAvailabilitySummary(
                releaseId = releaseId,
                bestObservedSeeders = maxSeeders,
                bestObservedLeechers = maxLeechers,
                distinctSourceCount = latestBySource.size,
                latestObservedAtMs = latestTime,
                isAvailable = availableObs.isNotEmpty()
            )
        }
    }
}

enum class ReleaseSortOption(val label: String) {
    RECOMMENDED("Best Overall"),
    QUALITY_DESC("Highest Quality"),
    SEEDERS_DESC("Most Seeders"),
    SIZE_ASC("Smallest Size"),
    SIZE_DESC("Largest Size"),
    NEWEST("Newest First")
}

data class ScoredReleasePresentation(
    val release: ReleaseItem,
    val availability: ReleaseAvailabilitySummary?,
    val provenance: ReleaseProvenance,
    val qualityTierScore: Float,
    val seederLogScore: Float,
    val compositeScore: Float,
    val warnings: List<String>
)

/**
 * Validates parsed release specifications and flags inconsistencies.
 */
object ReleaseValidator {
    private val VALID_RESOLUTIONS = setOf("2160p", "1440p", "1080p", "720p", "480p", "360p")

    fun validate(release: ReleaseItem): List<String> {
        val warnings = mutableListOf<String>()
        if (release.fileSize != null && release.fileSize <= 0L) {
            warnings += "Invalid non-positive file size"
        }
        if (release.seeders != null && release.seeders < 0) {
            warnings += "Negative seeder count sanitized"
        }
        val normRes = release.quality?.lowercase(Locale.ROOT)
        if (normRes != null && VALID_RESOLUTIONS.none { normRes.contains(it.removeSuffix("p")) || normRes.contains("4k") }) {
            warnings += "Unrecognized resolution tag: ${release.quality}"
        }
        if (!release.hdrFormat.isNullOrBlank() && resolutionRank(release.quality) in 1..480) {
            warnings += "HDR tag unusual for SD resolution"
        }
        return warnings
    }

    fun resolutionRank(quality: String?): Int {
        if (quality.isNullOrBlank()) return 0
        val q = quality.lowercase(Locale.ROOT)
        return when {
            q.contains("2160") || q.contains("4k") || q.contains("uhd") -> 2160
            q.contains("1440") || q.contains("2k") -> 1440
            q.contains("1080") -> 1080
            q.contains("720") -> 720
            q.contains("480") || q.contains("576") -> 480
            q.contains("360") -> 360
            else -> 0
        }
    }
}

/**
 * Computes technical quality score and logarithmic seeder health composite score.
 */
object ReleaseQualityScorer {

    fun score(
        release: ReleaseItem,
        availability: ReleaseAvailabilitySummary? = null,
        provenance: ReleaseProvenance = ReleaseProvenance.TITLE_INFERENCE
    ): ScoredReleasePresentation {
        val warnings = ReleaseValidator.validate(release)

        val resPoints = when (ReleaseValidator.resolutionRank(release.quality)) {
            2160 -> 40f
            1440 -> 34f
            1080 -> 30f
            720 -> 20f
            480 -> 10f
            360 -> 5f
            else -> 8f
        }

        val codecPoints = when (release.codec?.uppercase(Locale.ROOT)) {
            "AV1" -> 12f
            "H.265", "HEVC", "X265" -> 10f
            "H.264", "AVC", "X264" -> 7f
            "VP9" -> 8f
            else -> 2f
        }

        val hdrPoints = when {
            release.hdrFormat.isNullOrBlank() -> 0f
            release.hdrFormat.contains("Dolby", ignoreCase = true) -> 10f
            release.hdrFormat.contains("HDR10+", ignoreCase = true) -> 8f
            else -> 6f
        }

        val audioPoints = when {
            release.audio.isNullOrBlank() -> 0f
            release.audio.contains("Atmos", ignoreCase = true) ||
                release.audio.contains("TrueHD", ignoreCase = true) -> 8f
            release.audio.contains("FLAC", ignoreCase = true) ||
                release.audio.contains("DTS", ignoreCase = true) -> 7f
            release.audio.contains("E-AC3", ignoreCase = true) ||
                release.audio.contains("Opus", ignoreCase = true) -> 5f
            else -> 3f
        }

        val directStreamBonus = if (!release.streamUrl.isNullOrBlank()) 8f else 0f
        val qualityTierScore = resPoints + codecPoints + hdrPoints + audioPoints + directStreamBonus

        // Strictly use best per-source observation (never sum across sources)
        val effectiveSeeders = (availability?.bestObservedSeeders ?: release.seeders ?: 0).coerceAtLeast(0)
        val seederLogScore = (ln(1.0 + effectiveSeeders.toDouble()) * 5.0).toFloat()

        val sourceDiversityBonus = ((availability?.distinctSourceCount ?: 1).coerceAtMost(4) - 1) * 2.5f
        val provenanceBonus = when (provenance) {
            ReleaseProvenance.MEDIA_PROBE, ReleaseProvenance.USER -> 4f
            ReleaseProvenance.PROVIDER -> 2f
            ReleaseProvenance.TITLE_INFERENCE -> 0f
        }

        val composite = qualityTierScore + seederLogScore + sourceDiversityBonus + provenanceBonus

        return ScoredReleasePresentation(
            release = release,
            availability = availability,
            provenance = provenance,
            qualityTierScore = qualityTierScore,
            seederLogScore = seederLogScore,
            compositeScore = composite,
            warnings = warnings
        )
    }
}

/**
 * Deterministic multi-mode release comparator & sorter.
 */
object ReleaseSorter {

    fun sort(
        releases: List<ReleaseItem>,
        sortOption: ReleaseSortOption = ReleaseSortOption.RECOMMENDED,
        observationsByReleaseId: Map<String, List<SourceReleaseObservation>> = emptyMap(),
        provenanceByReleaseId: Map<String, ReleaseProvenance> = emptyMap()
    ): List<ScoredReleasePresentation> {
        val scored = releases.map { rel ->
            val obs = observationsByReleaseId[rel.id]
            val summary = if (!obs.isNullOrEmpty()) {
                ReleaseAvailabilitySummary.fromObservations(rel.id, obs)
            } else {
                null
            }
            val prov = provenanceByReleaseId[rel.id] ?: if (!rel.streamUrl.isNullOrBlank()) {
                ReleaseProvenance.PROVIDER
            } else {
                ReleaseProvenance.TITLE_INFERENCE
            }
            ReleaseQualityScorer.score(rel, summary, prov)
        }

        return when (sortOption) {
            ReleaseSortOption.RECOMMENDED -> scored.sortedWith(
                compareByDescending<ScoredReleasePresentation> { it.compositeScore }
                    .thenByDescending { ReleaseValidator.resolutionRank(it.release.quality) }
                    .thenByDescending { effectiveSeeders(it) }
            )
            ReleaseSortOption.QUALITY_DESC -> scored.sortedWith(
                compareByDescending<ScoredReleasePresentation> { ReleaseValidator.resolutionRank(it.release.quality) }
                    .thenByDescending { it.qualityTierScore }
                    .thenByDescending { effectiveSeeders(it) }
            )
            ReleaseSortOption.SEEDERS_DESC -> scored.sortedWith(
                compareByDescending<ScoredReleasePresentation> { effectiveSeeders(it) }
                    .thenByDescending { it.compositeScore }
            )
            ReleaseSortOption.SIZE_ASC -> scored.sortedWith(
                compareBy<ScoredReleasePresentation> { it.release.fileSize?.takeIf { s -> s > 0 } ?: Long.MAX_VALUE }
                    .thenByDescending { it.compositeScore }
            )
            ReleaseSortOption.SIZE_DESC -> scored.sortedWith(
                compareByDescending<ScoredReleasePresentation> { it.release.fileSize ?: 0L }
                    .thenByDescending { it.compositeScore }
            )
            ReleaseSortOption.NEWEST -> scored.sortedWith(
                compareByDescending<ScoredReleasePresentation> { it.release.discoveredAtMs }
                    .thenByDescending { it.compositeScore }
            )
        }
    }

    private fun effectiveSeeders(item: ScoredReleasePresentation): Int {
        return (item.availability?.bestObservedSeeders ?: item.release.seeders ?: 0).coerceAtLeast(0)
    }
}
