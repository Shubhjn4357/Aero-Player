package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.resolver.SeanimeAnimeFilenameParser
import java.util.Locale

/**
 * Pure Kotlin translation of Seanime's `internal/torrents/autoselect/` and
 * `internal/library/autodownloader/autodownloader_helpers.go`.
 *
 * Filters and scores torrent/stream releases using resolution priority, seeder floors,
 * byte-size bounds, preferred release groups, and REQUIRE / BLOCK / SCORE rules.
 */

enum class SeanimeConditionAction(val apiValue: String) {
    REQUIRE("require"),
    BLOCK("block"),
    SCORE("score");

    companion object {
        fun fromApi(raw: String?): SeanimeConditionAction =
            entries.firstOrNull { it.apiValue.equals(raw?.trim(), ignoreCase = true) } ?: SCORE
    }
}

data class SeanimeRuleCondition(
    val id: String,
    val term: String,
    val isRegex: Boolean = false,
    val action: SeanimeConditionAction = SeanimeConditionAction.SCORE,
    val score: Int = 10
)

data class SeanimeAutoSelectProfile(
    val dbId: Int = 0,
    val providers: List<String> = emptyList(),
    val releaseGroups: List<String> = emptyList(),
    val resolutions: List<String> = listOf("1080p", "720p"),
    val excludeTerms: List<String> = emptyList(),
    val preferBatch: Boolean = false,
    val minSeeders: Int = 1,
    val minSize: String = "",
    val maxSize: String = "",
    val conditions: List<SeanimeRuleCondition> = emptyList()
)

data class SeanimeTorrentCandidate(
    val name: String,
    val provider: String = "",
    val infoHash: String = "",
    val magnetLink: String = "",
    val downloadUrl: String = "",
    val sizeBytes: Long = 0L,
    val formattedSize: String = "",
    val seeders: Int = 0,
    val leechers: Int = 0,
    val resolution: String = "",
    val releaseGroup: String = "",
    val isBatch: Boolean = false,
    val isBestRelease: Boolean = false,
    val isInstantDebridCached: Boolean = false
)

data class SeanimeScoredCandidate(
    val candidate: SeanimeTorrentCandidate,
    val score: Int,
    val passedFilters: Boolean,
    val reasons: List<String> = emptyList()
)

object SeanimeAutoSelectEngine {

    private val sizeRegex = Regex("""^\s*(\d+(?:\.\d+)?)\s*(B|KB|KIB|MB|MIB|GB|GIB|TB|TIB)?\s*$""", RegexOption.IGNORE_CASE)

    fun parseHumanByteSize(raw: String?): Long? {
        val text = raw?.trim().orEmpty()
        if (text.isBlank()) return null
        val match = sizeRegex.find(text) ?: return null
        val value = match.groupValues[1].toDoubleOrNull() ?: return null
        val unit = match.groupValues[2].uppercase(Locale.ROOT)
        val multiplier = when (unit) {
            "", "B" -> 1.0
            "KB", "KIB" -> 1024.0
            "MB", "MIB" -> 1024.0 * 1024.0
            "GB", "GIB" -> 1024.0 * 1024.0 * 1024.0
            "TB", "TIB" -> 1024.0 * 1024.0 * 1024.0 * 1024.0
            else -> 1.0
        }
        return (value * multiplier).toLong().coerceAtLeast(0L)
    }

    fun normalizeResolution(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase(Locale.ROOT).orEmpty()
        return when {
            cleaned == "4k" || cleaned.contains("2160") -> "2160p"
            cleaned.contains("1440") -> "1440p"
            cleaned.contains("1080") -> "1080p"
            cleaned.contains("720") -> "720p"
            cleaned.contains("480") -> "480p"
            else -> cleaned
        }
    }

    fun scoreAndRank(
        candidates: List<SeanimeTorrentCandidate>,
        profile: SeanimeAutoSelectProfile
    ): List<SeanimeScoredCandidate> {
        val minBytes = parseHumanByteSize(profile.minSize)
        val maxBytes = parseHumanByteSize(profile.maxSize)
        val preferredResolutions = profile.resolutions.map(::normalizeResolution).filter { it.isNotBlank() }

        return candidates.map { candidate ->
            evaluateCandidate(candidate, profile, preferredResolutions, minBytes, maxBytes)
        }.sortedWith(
            compareByDescending<SeanimeScoredCandidate> { it.passedFilters }
                .thenByDescending { it.score }
                .thenByDescending { it.candidate.seeders }
        )
    }

    fun pickBest(
        candidates: List<SeanimeTorrentCandidate>,
        profile: SeanimeAutoSelectProfile
    ): SeanimeScoredCandidate? = scoreAndRank(candidates, profile).firstOrNull { it.passedFilters }

    private fun evaluateCandidate(
        candidate: SeanimeTorrentCandidate,
        profile: SeanimeAutoSelectProfile,
        preferredResolutions: List<String>,
        minBytes: Long?,
        maxBytes: Long?
    ): SeanimeScoredCandidate {
        val parsed = SeanimeAnimeFilenameParser.parse(candidate.name)
        val effectiveRes = normalizeResolution(candidate.resolution.ifBlank { parsed.resolution })
        val effectiveGroup = candidate.releaseGroup.ifBlank { parsed.releaseGroup.orEmpty() }
        val lowerName = candidate.name.lowercase(Locale.ROOT)
        val reasons = mutableListOf<String>()
        var passed = true
        var score = 0

        if (profile.minSeeders > 0 && candidate.seeders in 0 until profile.minSeeders) {
            passed = false
            reasons += "Below min seeders (${candidate.seeders} < ${profile.minSeeders})"
        }
        if (minBytes != null && candidate.sizeBytes > 0 && candidate.sizeBytes < minBytes) {
            passed = false
            reasons += "Below min size"
        }
        if (maxBytes != null && candidate.sizeBytes > 0 && candidate.sizeBytes > maxBytes) {
            passed = false
            reasons += "Exceeds max size"
        }

        for (rawTerm in profile.excludeTerms) {
            val tokens = rawTerm.split(',').map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }
            if (tokens.any { lowerName.contains(it) }) {
                passed = false
                reasons += "Excluded: $rawTerm"
                break
            }
        }

        for (cond in profile.conditions) {
            val matched = matchesCondition(candidate.name, lowerName, cond)
            when (cond.action) {
                SeanimeConditionAction.BLOCK -> if (matched) {
                    passed = false
                    reasons += "Blocked: ${cond.term}"
                }
                SeanimeConditionAction.REQUIRE -> if (!matched) {
                    passed = false
                    reasons += "Missing required: ${cond.term}"
                }
                SeanimeConditionAction.SCORE -> if (matched) {
                    score += cond.score
                    reasons += "${if (cond.score >= 0) "+" else ""}${cond.score} ${cond.term}"
                }
            }
        }

        if (preferredResolutions.isNotEmpty() && effectiveRes.isNotBlank()) {
            val resIdx = preferredResolutions.indexOf(effectiveRes)
            if (resIdx >= 0) {
                val resPts = (preferredResolutions.size - resIdx) * 15
                score += resPts
                reasons += "+$resPts $effectiveRes"
            }
        }

        if (profile.releaseGroups.isNotEmpty() && effectiveGroup.isNotBlank()) {
            val grpIdx = profile.releaseGroups.indexOfFirst { it.equals(effectiveGroup, ignoreCase = true) }
            if (grpIdx >= 0) {
                val grpPts = (profile.releaseGroups.size - grpIdx) * 12
                score += grpPts
                reasons += "+$grpPts $effectiveGroup"
            }
        }

        if (candidate.isInstantDebridCached) {
            score += 20
            reasons += "+20 Instant Stream"
        }
        if (candidate.isBestRelease) {
            score += 10
            reasons += "+10 Best Release"
        }
        if (profile.preferBatch && candidate.isBatch) {
            score += 8
            reasons += "+8 Batch"
        }

        val seedBonus = minOf(candidate.seeders / 10, 15)
        if (seedBonus > 0) score += seedBonus

        return SeanimeScoredCandidate(
            candidate = candidate.copy(resolution = effectiveRes, releaseGroup = effectiveGroup),
            score = score,
            passedFilters = passed,
            reasons = reasons
        )
    }

    private fun matchesCondition(rawName: String, lowerName: String, cond: SeanimeRuleCondition): Boolean {
        if (cond.term.isBlank()) return false
        return if (cond.isRegex) {
            runCatching { Regex(cond.term).containsMatchIn(rawName) }.getOrDefault(false)
        } else {
            cond.term.split(',')
                .map { it.trim().lowercase(Locale.ROOT) }
                .filter { it.isNotBlank() }
                .any { lowerName.contains(it) }
        }
    }
}
