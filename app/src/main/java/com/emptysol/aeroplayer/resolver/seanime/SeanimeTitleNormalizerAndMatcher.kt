package com.emptysol.aeroplayer.resolver.seanime

import java.util.Locale
import kotlin.math.min

/**
 * Pure Kotlin translation of Seanime's `internal/library/scanner/title_normalization.go`,
 * `efficient_dice.go`, and `matcher.go`.
 *
 * Normalizes anime/media titles (macrons, roman numerals, ordinal seasons, parts/cours,
 * format tags, noise words) and scores candidate matches using token overlap + Sorensen-Dice
 * bigram similarity + season/year/format signals.
 */

enum class SeanimeFileFormatType {
    UNKNOWN,
    OVA,
    SPECIAL,
    MOVIE,
    NC
}

data class SeanimeNormalizedTitle(
    val original: String,
    val normalized: String,
    val cleanBaseTitle: String,
    val denoisedTitle: String,
    val tokens: List<String>,
    val season: Int = -1,
    val part: Int = -1,
    val year: Int = -1,
    val formatType: SeanimeFileFormatType = SeanimeFileFormatType.UNKNOWN
)

data class SeanimeMatchCandidate(
    val id: String,
    val title: String,
    val synonyms: List<String> = emptyList(),
    val year: Int? = null,
    val season: Int? = null,
    val formatType: SeanimeFileFormatType = SeanimeFileFormatType.UNKNOWN
)

data class SeanimeTitleMatchResult(
    val candidate: SeanimeMatchCandidate,
    val score: Double,
    val diceSimilarity: Double
)

object EfficientDice {

    fun compare(aRaw: String, bRaw: String, caseSensitive: Boolean = false): Double {
        if (aRaw.isEmpty() && bRaw.isEmpty()) return 1.0
        if (aRaw.isEmpty() || bRaw.isEmpty()) return 0.0

        val a = if (caseSensitive) aRaw else aRaw.lowercase(Locale.ROOT)
        val b = if (caseSensitive) bRaw else bRaw.lowercase(Locale.ROOT)

        val mapA = buildBigramMap(a)
        val mapB = buildBigramMap(b)
        val totalA = mapA.values.sum()
        val totalB = mapB.values.sum()
        if (totalA == 0 && totalB == 0) return 1.0
        if (totalA == 0 || totalB == 0) return 0.0

        var intersection = 0
        for ((gram, countA) in mapA) {
            val countB = mapB[gram] ?: continue
            intersection += min(countA, countB)
        }
        return (2.0 * intersection) / (totalA + totalB).toDouble()
    }

    private fun buildBigramMap(s: String): Map<Long, Int> {
        if (s.length == 1) {
            return mapOf(s[0].code.toLong() to 1)
        }
        if (s.length < 2) return emptyMap()
        val counts = HashMap<Long, Int>(s.length)
        for (i in 0 until s.length - 1) {
            val hash = (s[i].code.toLong() shl 32) or (s[i + 1].code.toLong() and 0xFFFF_FFFFL)
            counts[hash] = (counts[hash] ?: 0) + 1
        }
        return counts
    }
}

object SeanimeTitleNormalizer {

    private val noiseWords = setOf(
        "the", "a", "an", "of", "to", "in", "for", "on", "with", "at", "by", "from", "as", "is",
        "it", "that", "this", "be", "are", "was", "were",
        "no", "wa", "wo", "ga", "ni", "de", "ka", "mo", "ya", "e", "he",
        "anime", "ova", "ona", "oad", "tv", "movie", "nc", "nced", "ncop",
        "extras", "ending", "opening", "preview", "special", "specials", "sp",
        "finale", "season", "uncensored", "censored", "bluray"
    )

    private val ordinalToNumber = mapOf(
        "first" to 1, "1st" to 1,
        "second" to 2, "2nd" to 2,
        "third" to 3, "3rd" to 3,
        "fourth" to 4, "4th" to 4,
        "fifth" to 5, "5th" to 5,
        "sixth" to 6, "6th" to 6,
        "seventh" to 7, "7th" to 7,
        "eighth" to 8, "8th" to 8,
        "ninth" to 9, "9th" to 9,
        "tenth" to 10, "10th" to 10
    )

    private val romanToNumber = mapOf(
        "ii" to "2", "iii" to "3", "iv" to "4", "v" to "5",
        "vi" to "6", "vii" to "7", "viii" to "8", "ix" to "9",
        "xi" to "11", "xii" to "12", "xiii" to "13"
    )

    private val seasonExplicit = Regex("""(?i)\b(?:season|s|series)\s*0*(\d+)\b""")
    private val seasonOrdinal = Regex("""(?i)\b(\d+)(?:st|nd|rd|th)\s*(?:part|season|series)\b""")
    private val seasonWordOrdinal = Regex("""(?i)\b(first|second|third|fourth|fifth|sixth|seventh|eighth|ninth|tenth)\s+season\b""")
    private val partExplicit = Regex("""(?i)\b(?:part|cour)\s*0*(\d+)\b""")
    private val partOrdinal = Regex("""(?i)\b(\d+)(?:st|nd|rd|th)\s*(?:part|cour)\b""")
    private val yearParen = Regex("""\((\d{4})\)""")
    private val yearStandalone = Regex("""\b(19\d{2}|20\d{2})\b""")
    private val ovaRegex = Regex("""(?i)(?:\b|_|\d)(?:OVA|OAD|OAV)\s*\d*(?:\b|_)""")
    private val specialRegex = Regex("""(?i)(?:\b|_)(?:SP|Specials?)\s*\d*(?:\b|_)""")
    private val movieRegex = Regex("""(?i)(?:\b|_)(?:Movie|Film|Gekijouban|Gekijō|Gekijyou)(?:\b|_)""")
    private val ncRegex = Regex("""(?i)(?:\b|_)(?:NCOP|NCED|OP|ED)\d*(?:\b|_)""")

    fun detectFormat(title: String): SeanimeFileFormatType = when {
        ncRegex.containsMatchIn(title) -> SeanimeFileFormatType.NC
        ovaRegex.containsMatchIn(title) -> SeanimeFileFormatType.OVA
        specialRegex.containsMatchIn(title) -> SeanimeFileFormatType.SPECIAL
        movieRegex.containsMatchIn(title) -> SeanimeFileFormatType.MOVIE
        else -> SeanimeFileFormatType.UNKNOWN
    }

    fun extractSeason(title: String): Int {
        seasonExplicit.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        seasonOrdinal.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        seasonWordOrdinal.find(title)?.groupValues?.getOrNull(1)?.lowercase(Locale.ROOT)?.let { w ->
            ordinalToNumber[w]?.let { return it }
        }
        return -1
    }

    fun extractPart(title: String): Int {
        partExplicit.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        partOrdinal.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { return it }
        return -1
    }

    fun extractYear(title: String): Int {
        yearParen.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
            if (y in 1950..2099) return y
        }
        yearStandalone.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull()?.let { y ->
            if (y in 1950..2099) return y
        }
        return -1
    }

    fun normalize(title: String): SeanimeNormalizedTitle {
        if (title.isBlank()) {
            return SeanimeNormalizedTitle(title, "", "", "", emptyList())
        }
        val season = extractSeason(title)
        val part = extractPart(title)
        val year = extractYear(title)
        val formatType = detectFormat(title)

        var s = title.lowercase(Locale.ROOT)
            .replace("ō", "ou")
            .replace("ū", "uu")
            .replace("@", "a")
            .replace("×", " x ")
            .replace("꞉", ":")
            .replace("＊", " * ")
            .replace("'s", " ")
            .replace("’s", " ")
            .replace("(tv)", " ")
            .replace(Regex("""\bthe animation\b"""), " ")
            .replace(Regex("""\boad\b"""), "ova")
            .replace(Regex("""\boav\b"""), "ova")
            .replace(Regex("""\bspecials?\b"""), "sp")
            .replace("&", " and ")

        s = s.map { ch ->
            when {
                ch in setOf('_', '.', '-', ':', ';', ',', '|', '/', '\\') -> ' '
                ch.isLetterOrDigit() || ch == ' ' -> ch
                else -> ' '
            }
        }.joinToString("")
            .replace(Regex("""\s+"""), " ")
            .trim()

        val rawTokens = s.split(' ').filter { it.isNotBlank() }
        val convertedTokens = rawTokens.map { tok ->
            romanToNumber[tok] ?: ordinalToNumber[tok]?.toString() ?: tok
        }
        val cleanBase = convertedTokens
            .filterNot { it in setOf("season", "part", "cour") }
            .filterNot { year > 0 && it == year.toString() }
            .joinToString(" ")
            .trim()
        val denoised = convertedTokens
            .filterNot { it in noiseWords }
            .filterNot { year > 0 && it == year.toString() }
            .joinToString(" ")
            .trim()

        return SeanimeNormalizedTitle(
            original = title,
            normalized = s,
            cleanBaseTitle = cleanBase.ifBlank { s },
            denoisedTitle = denoised.ifBlank { cleanBase.ifBlank { s } },
            tokens = convertedTokens,
            season = season,
            part = part,
            year = year,
            formatType = formatType
        )
    }
}

object SeanimeMediaMatcher {

    private const val SCORE_TITLE_EXACT = 15.0
    private const val SCORE_TITLE_NORMALIZED_EQ = 14.0
    private const val SCORE_TOKEN_PERFECT = 12.0
    private const val SCORE_TOKEN_COMPLETE = 10.0
    private const val SCORE_TOKEN_HIGH = 8.0
    private const val SCORE_TOKEN_MEDIUM = 5.0
    private const val SCORE_FUZZY_HIGH = 6.0
    private const val SCORE_FUZZY_MEDIUM = 3.0
    private const val SCORE_BASE_MATCH = 4.0
    private const val SCORE_SEASON_EXACT = 5.0
    private const val SCORE_SEASON_MISMATCH = -8.0
    private const val SCORE_YEAR_EXACT = 4.0
    private const val SCORE_YEAR_CLOSE = 2.0
    private const val SCORE_YEAR_MISMATCH = -10.0
    private const val SCORE_FORMAT_MATCH = 5.0
    private const val SCORE_FORMAT_MISMATCH = -5.0
    private const val THRESHOLD_MATCH = 6.0

    fun findBestMatch(
        queryTitle: String,
        candidates: List<SeanimeMatchCandidate>,
        minScore: Double = THRESHOLD_MATCH
    ): SeanimeTitleMatchResult? {
        if (queryTitle.isBlank() || candidates.isEmpty()) return null
        val qNorm = SeanimeTitleNormalizer.normalize(queryTitle)

        var best: SeanimeTitleMatchResult? = null
        for (candidate in candidates) {
            val names = listOf(candidate.title) + candidate.synonyms
            for (name in names) {
                if (name.isBlank()) continue
                val cNorm = SeanimeTitleNormalizer.normalize(name)
                val (score, dice) = scorePair(qNorm, cNorm, candidate)
                if (score >= minScore && (best == null || score > best.score)) {
                    best = SeanimeTitleMatchResult(candidate, score, dice)
                }
            }
        }
        return best
    }

    private fun scorePair(
        q: SeanimeNormalizedTitle,
        c: SeanimeNormalizedTitle,
        candidate: SeanimeMatchCandidate
    ): Pair<Double, Double> {
        var score = 0.0
        val dice = EfficientDice.compare(q.denoisedTitle, c.denoisedTitle)

        when {
            q.original.equals(c.original, ignoreCase = true) -> score += SCORE_TITLE_EXACT
            q.normalized == c.normalized && q.normalized.isNotBlank() -> score += SCORE_TITLE_NORMALIZED_EQ
            else -> {
                val qSet = q.tokens.toSet()
                val cSet = c.tokens.toSet()
                val overlap = qSet.intersect(cSet).size
                val ratio = if (qSet.isNotEmpty() && cSet.isNotEmpty()) {
                    overlap.toDouble() / maxOf(qSet.size, cSet.size).toDouble()
                } else 0.0
                score += when {
                    overlap > 0 && qSet == cSet -> SCORE_TOKEN_PERFECT
                    overlap > 0 && (qSet.containsAll(cSet) || cSet.containsAll(qSet)) -> SCORE_TOKEN_COMPLETE
                    ratio >= 0.9 -> SCORE_TOKEN_HIGH
                    ratio >= 0.7 -> SCORE_TOKEN_MEDIUM
                    dice >= 0.9 -> SCORE_FUZZY_HIGH
                    dice >= 0.8 -> SCORE_FUZZY_MEDIUM
                    else -> 0.0
                }
                if (q.cleanBaseTitle == c.cleanBaseTitle && q.cleanBaseTitle.isNotBlank()) {
                    score += SCORE_BASE_MATCH
                }
            }
        }

        val cSeason = candidate.season ?: c.season
        if (q.season > 0 && cSeason > 0) {
            score += if (q.season == cSeason) SCORE_SEASON_EXACT else SCORE_SEASON_MISMATCH
        }

        val cYear = candidate.year ?: c.year
        if (q.year > 0 && cYear > 0) {
            val diff = kotlin.math.abs(q.year - cYear)
            score += when {
                diff == 0 -> SCORE_YEAR_EXACT
                diff == 1 -> SCORE_YEAR_CLOSE
                else -> SCORE_YEAR_MISMATCH
            }
        }

        val cFmt = if (candidate.formatType != SeanimeFileFormatType.UNKNOWN) candidate.formatType else c.formatType
        if (q.formatType != SeanimeFileFormatType.UNKNOWN && cFmt != SeanimeFileFormatType.UNKNOWN) {
            score += if (q.formatType == cFmt) SCORE_FORMAT_MATCH else SCORE_FORMAT_MISMATCH
        }

        return score to dice
    }
}
