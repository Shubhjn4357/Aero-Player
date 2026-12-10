package com.emptysol.aeroplayer.domain.identity

import com.emptysol.aeroplayer.domain.model.MediaType
import java.text.Normalizer
import java.util.Locale
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Unicode-aware NFKC title normalizer with diacritic stripping, Roman numeral folding,
 * punctuation cleanup, and tokenization for deterministic cross-source identity matching.
 */
object TitleNormalizer {

    private val ROMAN_NUMERALS = mapOf(
        "ii" to "2",
        "iii" to "3",
        "iv" to "4",
        "vi" to "6",
        "vii" to "7",
        "viii" to "8",
        "ix" to "9",
        "xi" to "11",
        "xii" to "12"
    )

    private val LEADING_ARTICLES = setOf("the", "a", "an")

    fun normalize(raw: String): String {
        if (raw.isBlank()) return ""
        val nfkc = Normalizer.normalize(raw, Normalizer.Form.NFKC)
        val stripped = Normalizer.normalize(nfkc, Normalizer.Form.NFD)
            .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
        val tokens = stripped
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace("'", "")
            .replace("’", "")
            .replace(Regex("[^a-z0-9\\s]"), " ")
            .trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .map { ROMAN_NUMERALS[it] ?: it }
        return tokens.joinToString(" ")
    }

    fun normalizeWithoutLeadingArticle(raw: String): String {
        val tokens = normalize(raw).split(" ").filter { it.isNotBlank() }
        if (tokens.size <= 1) return tokens.joinToString(" ")
        return if (tokens.first() in LEADING_ARTICLES) {
            tokens.drop(1).joinToString(" ")
        } else {
            tokens.joinToString(" ")
        }
    }

    fun tokenize(raw: String): Set<String> {
        return normalize(raw)
            .split(" ")
            .filter { it.isNotBlank() }
            .toSet()
    }
}

/**
 * Combines token Jaccard overlap, Levenshtein edit similarity, and prefix bonus.
 */
object TitleSimilarity {

    fun score(rawA: String, rawB: String): Float {
        val a = TitleNormalizer.normalize(rawA)
        val b = TitleNormalizer.normalize(rawB)
        if (a.isBlank() || b.isBlank()) return 0f
        if (a == b) return 1.0f

        val aNoArt = TitleNormalizer.normalizeWithoutLeadingArticle(rawA)
        val bNoArt = TitleNormalizer.normalizeWithoutLeadingArticle(rawB)
        if (aNoArt.isNotBlank() && aNoArt == bNoArt) return 0.98f

        val tokensA = a.split(" ").filter { it.isNotBlank() }.toSet()
        val tokensB = b.split(" ").filter { it.isNotBlank() }.toSet()
        val intersection = tokensA.intersect(tokensB).size.toFloat()
        val union = tokensA.union(tokensB).size.toFloat().coerceAtLeast(1f)
        val jaccard = intersection / union

        val editDist = levenshteinDistance(a, b)
        val maxLen = max(a.length, b.length).toFloat().coerceAtLeast(1f)
        val levSim = (1f - (editDist / maxLen)).coerceIn(0f, 1f)

        val prefixBonus = if (a.length >= 4 && b.length >= 4 && (a.startsWith(b) || b.startsWith(a))) {
            0.06f
        } else {
            0f
        }

        return ((jaccard * 0.55f) + (levSim * 0.45f) + prefixBonus).coerceIn(0f, 1f)
    }

    fun levenshteinDistance(lhs: String, rhs: String): Int {
        if (lhs == rhs) return 0
        if (lhs.isEmpty()) return rhs.length
        if (rhs.isEmpty()) return lhs.length

        var prev = IntArray(rhs.length + 1) { it }
        var curr = IntArray(rhs.length + 1)

        for (i in 1..lhs.length) {
            curr[0] = i
            for (j in 1..rhs.length) {
                val cost = if (lhs[i - 1] == rhs[j - 1]) 0 else 1
                curr[j] = min(
                    min(curr[j - 1] + 1, prev[j] + 1),
                    prev[j - 1] + cost
                )
            }
            val tmp = prev
            prev = curr
            curr = tmp
        }
        return prev[rhs.length]
    }
}

/**
 * Strictly separates source-local record identity (`sourceKey`) from cross-source
 * technical release equivalence (`comparisonKey`).
 */
data class ReleaseFingerprint(
    val sourceKey: String,
    val comparisonKey: String
) {
    companion object {
        fun compute(
            sourceId: String,
            sourceItemId: String,
            mediaId: String,
            season: Int?,
            episode: Int?,
            isSeasonPack: Boolean,
            resolution: String?,
            codec: String?,
            hdrFormat: String?,
            audio: String?,
            edition: String?,
            infoHash: String?
        ): ReleaseFingerprint {
            val cleanSourceKey = "${sourceId.lowercase(Locale.ROOT)}:${sourceItemId.trim()}"
            val cleanHash = infoHash?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
            val comparisonKey = if (cleanHash != null) {
                "btih:$cleanHash:s${season ?: 0}e${episode ?: 0}"
            } else {
                listOf(
                    mediaId.lowercase(Locale.ROOT),
                    "s${season ?: 0}",
                    "e${episode ?: 0}",
                    if (isSeasonPack) "pack" else "single",
                    resolution?.lowercase(Locale.ROOT) ?: "unk_res",
                    codec?.lowercase(Locale.ROOT) ?: "unk_codec",
                    hdrFormat?.lowercase(Locale.ROOT) ?: "sdr",
                    audio?.lowercase(Locale.ROOT) ?: "unk_aud",
                    edition?.lowercase(Locale.ROOT) ?: "std"
                ).joinToString("|")
            }
            return ReleaseFingerprint(
                sourceKey = cleanSourceKey,
                comparisonKey = comparisonKey
            )
        }
    }
}

data class IdentityCandidate(
    val mediaId: String,
    val title: String,
    val aliases: List<String> = emptyList(),
    val mediaType: MediaType,
    val year: Int? = null,
    val externalIds: Map<String, String> = emptyMap()
)

data class IncomingIdentityRequest(
    val title: String,
    val aliases: List<String> = emptyList(),
    val mediaType: MediaType,
    val year: Int? = null,
    val externalIds: Map<String, String> = emptyMap(),
    val sourceId: String = "unknown"
)

data class ScoredIdentityMatch(
    val candidate: IdentityCandidate,
    val confidence: Float,
    val matchedByExternalId: Boolean
)

sealed class IdentityDecision {
    data class ExactExternalMatch(val mediaId: String, val provider: String) : IdentityDecision()
    data class AutoMerge(val mediaId: String, val confidence: Float) : IdentityDecision()
    data class NeedsManualReview(
        val topCandidates: List<ScoredIdentityMatch>,
        val topConfidence: Float
    ) : IdentityDecision()
    data object CreateNew : IdentityDecision()
}

/**
 * Deterministic + confidence-thresholded cross-source media identity resolver:
 * 1. Exact external ID match (TMDB / AniList / TVMaze / MAL / IMDB) wins immediately.
 * 2. Hard-rejects incompatible media categories (e.g., MOVIE vs TV_SERIES) and large year mismatches (> 2 years).
 * 3. Scores incoming title & aliases against candidate titles & aliases.
 * 4. Auto-merges only when confidence >= autoMergeThreshold AND lead over runner-up >= winnerMargin.
 * 5. Queues ambiguous candidates in [reviewThreshold, autoMergeThreshold) or close ties for manual review.
 */
class MediaIdentityResolver(
    private val autoMergeThreshold: Float = 0.86f,
    private val reviewThreshold: Float = 0.62f,
    private val winnerMargin: Float = 0.08f
) {

    fun resolve(
        incoming: IncomingIdentityRequest,
        existingCandidates: List<IdentityCandidate>
    ): IdentityDecision {
        if (existingCandidates.isEmpty()) return IdentityDecision.CreateNew

        // 1. Exact external ID match
        for ((provider, extId) in incoming.externalIds) {
            if (provider.isBlank() || extId.isBlank()) continue
            val normProvider = provider.lowercase(Locale.ROOT).trim()
            val normExt = extId.lowercase(Locale.ROOT).trim()
            val exact = existingCandidates.firstOrNull { cand ->
                cand.externalIds.any { (p, id) ->
                    p.lowercase(Locale.ROOT).trim() == normProvider &&
                        id.lowercase(Locale.ROOT).trim() == normExt
                }
            }
            if (exact != null) {
                return IdentityDecision.ExactExternalMatch(exact.mediaId, normProvider)
            }
        }

        val incomingTitles = (listOf(incoming.title) + incoming.aliases).filter { it.isNotBlank() }
        if (incomingTitles.isEmpty()) return IdentityDecision.CreateNew

        // 2. Score compatible candidates with hard category & year guards
        val scored = existingCandidates.mapNotNull { candidate ->
            if (!areCategoriesCompatible(incoming.mediaType, candidate.mediaType)) {
                return@mapNotNull null
            }

            if (incoming.year != null && candidate.year != null) {
                val delta = abs(incoming.year - candidate.year)
                if (delta > 2) return@mapNotNull null
            }

            val candidateTitles = (listOf(candidate.title) + candidate.aliases).filter { it.isNotBlank() }
            var bestTitleSim = 0f
            for (inT in incomingTitles) {
                for (candT in candidateTitles) {
                    val sim = TitleSimilarity.score(inT, candT)
                    if (sim > bestTitleSim) bestTitleSim = sim
                }
            }

            val yearAdjustment = when {
                incoming.year == null || candidate.year == null -> 0f
                incoming.year == candidate.year -> 0.10f
                abs(incoming.year - candidate.year) == 1 -> 0.03f
                else -> -0.08f
            }

            val finalConfidence = (bestTitleSim * 0.90f + yearAdjustment).coerceIn(0f, 1f)
            if (finalConfidence < reviewThreshold) return@mapNotNull null

            ScoredIdentityMatch(
                candidate = candidate,
                confidence = finalConfidence,
                matchedByExternalId = false
            )
        }.sortedByDescending { it.confidence }

        if (scored.isEmpty()) return IdentityDecision.CreateNew

        val top = scored.first()
        val runnerUp = scored.getOrNull(1)
        val hasClearLead = runnerUp == null || (top.confidence - runnerUp.confidence) >= winnerMargin

        return if (top.confidence >= autoMergeThreshold && hasClearLead) {
            IdentityDecision.AutoMerge(top.candidate.mediaId, top.confidence)
        } else {
            IdentityDecision.NeedsManualReview(
                topCandidates = scored.take(5),
                topConfidence = top.confidence
            )
        }
    }

    private fun areCategoriesCompatible(a: MediaType, b: MediaType): Boolean {
        if (a == b) return true
        // Anime may be classified as TV_SERIES by general sources (e.g. TVMaze/TMDB)
        val pair = setOf(a, b)
        return pair == setOf(MediaType.ANIME, MediaType.TV_SERIES) ||
            pair == setOf(MediaType.MOVIE, MediaType.DOCUMENTARY) ||
            pair == setOf(MediaType.MOVIE, MediaType.SHORT_FILM)
    }
}
