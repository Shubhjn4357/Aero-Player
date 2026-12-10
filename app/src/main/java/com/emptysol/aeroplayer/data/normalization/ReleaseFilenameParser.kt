package com.emptysol.aeroplayer.data.normalization

import com.emptysol.aeroplayer.domain.model.MediaRelease
import java.util.Locale

/**
 * Phase 2 Technical Metadata & Filename Parser (Specification Section 3.A).
 *
 * Parses raw release filenames and torrent titles such as:
 * - "Example.Show.S02E04.1080p.WEB-DL.x265.mkv"
 * - "[SubsPlease] Frieren - 12 (1080p) [AV1][FLAC].mkv"
 * - "Blade.Runner.1982.Final.Cut.2160p.UHD.BluRay.HDR10.HEVC.Atmos-GROUP.mkv"
 * - "Classic.SciFi.Show.S01E01-E03.720p.H264.AAC.mp4"
 * - "Open.Anime.Series.Season.01.Complete.1080p.x265.FLAC"
 *
 * Never trusts filename parsing blindly: preserves `originalFilename` and calculates a deterministic
 * `extractionConfidence` in [0.0f, 1.0f].
 */
object ReleaseFilenameParser {

    private val EXTENSION_REGEX = Regex("""\.(mkv|mp4|avi|webm|m4v|mov|ts|flv|ogv|m3u8)$""", RegexOption.IGNORE_CASE)
    private val LEADING_GROUP_REGEX = Regex("""^\[([^\[\]]+)]\s*""")
    private val TRAILING_HASH_REGEX = Regex("""\[[0-9A-Fa-f]{8}]""")
    private val SXX_EXX_MULTI_REGEX = Regex(
        """\bS(\d{1,2})\s*[._-]?\s*E(\d{1,3})(?:(?:\s*[-~]\s*E?|\s+to\s+|E)(\d{1,3}))*\b""",
        RegexOption.IGNORE_CASE
    )
    private val SEASON_EPISODE_WORDS_REGEX = Regex(
        """\bSeason\s*(\d{1,2})\s*(?:Episode|Ep)\.?\s*(\d{1,3})\b""",
        RegexOption.IGNORE_CASE
    )
    private val N_X_M_REGEX = Regex("""\b(\d{1,2})x(\d{2,3})\b""", RegexOption.IGNORE_CASE)
    private val SEASON_PACK_REGEX = Regex(
        """\b(?:S(\d{1,2})\s*(?:Complete|Pack|Full|Batch)|Season\s*(\d{1,2})(?:\s*(?:Complete|Pack|Full|Batch))?|\bS(\d{1,2})\b(?![._-]?E\d))""",
        RegexOption.IGNORE_CASE
    )
    private val ANIME_ABSOLUTE_EP_REGEX = Regex(
        """(?:-\s*|\bEp(?:isode)?\.?\s*)(\d{2,4})(?:v\d)?(?=\s*(?:\(|\[|\b(?:480p|720p|1080p|2160p|4K|WEB|BD|BluRay|HEVC|x264|x265|AV1)\b|$))""",
        RegexOption.IGNORE_CASE
    )
    private val SPECIAL_OVA_REGEX = Regex("""\b(OVA|OAD|ONA|NCED|NCOP|Special|SP\d{0,2})\b""", RegexOption.IGNORE_CASE)
    private val YEAR_REGEX = Regex("""(?:^|[\s._(\[-])((?:19\d{2}|20[0-3]\d))(?=[\s._)\]-]|$)""")

    private val RESOLUTION_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(2160p|4k|uhd|3840x2160)\b""", RegexOption.IGNORE_CASE) to "2160p",
        Regex("""\b(1440p|2k|2560x1440)\b""", RegexOption.IGNORE_CASE) to "1440p",
        Regex("""\b(1080p|1080i|fhd|1920x1080)\b""", RegexOption.IGNORE_CASE) to "1080p",
        Regex("""\b(720p|hd|1280x720)\b""", RegexOption.IGNORE_CASE) to "720p",
        Regex("""\b(576p|480p|sd|854x480|640x480)\b""", RegexOption.IGNORE_CASE) to "480p",
        Regex("""\b(360p)\b""", RegexOption.IGNORE_CASE) to "360p"
    )

    private val CODEC_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(av1)\b""", RegexOption.IGNORE_CASE) to "AV1",
        Regex("""\b(x265|h\.?265|hevc)\b""", RegexOption.IGNORE_CASE) to "H.265",
        Regex("""\b(x264|h\.?264|avc)\b""", RegexOption.IGNORE_CASE) to "H.264",
        Regex("""\b(vp9)\b""", RegexOption.IGNORE_CASE) to "VP9",
        Regex("""\b(xvid|divx|mpeg4)\b""", RegexOption.IGNORE_CASE) to "MPEG-4"
    )

    private val AUDIO_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(truehd(?:\s*atmos)?|atmos)\b""", RegexOption.IGNORE_CASE) to "TrueHD Atmos",
        Regex("""\b(dts-hd(?:\s*ma)?|dts-x|dts)\b""", RegexOption.IGNORE_CASE) to "DTS",
        Regex("""\b(flac)\b""", RegexOption.IGNORE_CASE) to "FLAC",
        Regex("""\b(opus)\b""", RegexOption.IGNORE_CASE) to "Opus",
        Regex("""\b(eac3|e-ac-3|dd\+|ddp5\.?1|ddp)\b""", RegexOption.IGNORE_CASE) to "E-AC3",
        Regex("""\b(ac3|dd5\.?1)\b""", RegexOption.IGNORE_CASE) to "AC3",
        Regex("""\b(aac(?:2\.0|5\.1)?)\b""", RegexOption.IGNORE_CASE) to "AAC",
        Regex("""\b(mp3)\b""", RegexOption.IGNORE_CASE) to "MP3"
    )

    private val HDR_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(dv|dovi|dolby[.\s-]?vision)\b""", RegexOption.IGNORE_CASE) to "Dolby Vision",
        Regex("""\b(hdr10\+|hdr10plus)(?=[.\s_)\]-]|$)""", RegexOption.IGNORE_CASE) to "HDR10+",
        Regex("""\b(hdr10|hdr)\b""", RegexOption.IGNORE_CASE) to "HDR10",
        Regex("""\b(hlg)\b""", RegexOption.IGNORE_CASE) to "HLG"
    )

    private val EDITION_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(director'?s[.\s-]?cut)\b""", RegexOption.IGNORE_CASE) to "Director's Cut",
        Regex("""\b(final[.\s-]?cut)\b""", RegexOption.IGNORE_CASE) to "Final Cut",
        Regex("""\b(extended(?:[.\s-]?edition|[.\s-]?cut)?)\b""", RegexOption.IGNORE_CASE) to "Extended",
        Regex("""\b(unrated(?:[.\s-]?cut)?)\b""", RegexOption.IGNORE_CASE) to "Unrated",
        Regex("""\b(theatrical(?:[.\s-]?cut)?)\b""", RegexOption.IGNORE_CASE) to "Theatrical",
        Regex("""\b(remastered|4k[.\s-]?remaster)\b""", RegexOption.IGNORE_CASE) to "Remastered",
        Regex("""\b(criterion(?:[.\s-]?collection)?)\b""", RegexOption.IGNORE_CASE) to "Criterion",
        Regex("""\b(imax)\b""", RegexOption.IGNORE_CASE) to "IMAX"
    )

    private val SOURCE_TYPE_PATTERNS: List<Pair<Regex, String>> = listOf(
        Regex("""\b(remux)\b""", RegexOption.IGNORE_CASE) to "REMUX",
        Regex("""\b(blu-?ray|bdrip|brrip|bdremux)\b""", RegexOption.IGNORE_CASE) to "BluRay",
        Regex("""\b(web-?dl)\b""", RegexOption.IGNORE_CASE) to "WEB-DL",
        Regex("""\b(webrip|web)\b""", RegexOption.IGNORE_CASE) to "WEBRip",
        Regex("""\b(hdtv)\b""", RegexOption.IGNORE_CASE) to "HDTV",
        Regex("""\b(dvdrip|dvd)\b""", RegexOption.IGNORE_CASE) to "DVDRip"
    )

    private val TECHNICAL_NOISE_REGEX = Regex(
        """\b(480p|576p|720p|1080p|1080i|1440p|2160p|4k|uhd|fhd|hd|sd|web-?dl|webrip|blu-?ray|bdrip|brrip|remux|dvdrip|hdtv|x264|h\.?264|avc|x265|h\.?265|hevc|av1|vp9|xvid|divx|aac(?:2\.0|5\.1)?|flac|opus|eac3|e-ac-3|ac3|ddp(?:5\.1)?|dd5\.1|dts(?:-hd)?|truehd|atmos|mp3|10bit|8bit|hdr10\+?|hdr|dv|dovi|dolby[.\s-]?vision|proper|repack|internal|multi|dual[.\s-]?audio|dubbed|subbed|eng|jap|complete|batch|pack)\b""",
        RegexOption.IGNORE_CASE
    )

    fun parse(rawInput: String): MediaRelease {
        val original = rawInput.trim()
        if (original.isEmpty()) {
            return MediaRelease(
                title = "",
                year = null,
                season = null,
                episode = null,
                resolution = null,
                codec = null,
                container = null,
                audio = null,
                releaseGroup = null,
                originalFilename = original,
                extractionConfidence = 0.0f
            )
        }

        // 1. Container extension
        val extMatch = EXTENSION_REGEX.find(original)
        val container = extMatch?.groupValues?.get(1)?.uppercase(Locale.ROOT)
        var working = if (extMatch != null) original.substring(0, extMatch.range.first) else original

        // 2. Leading anime / release group in [Brackets]
        var releaseGroup: String? = null
        val leadingGroup = LEADING_GROUP_REGEX.find(working)
        if (leadingGroup != null) {
            releaseGroup = leadingGroup.groupValues[1].trim()
            working = working.substring(leadingGroup.range.last + 1).trim()
        }

        // Remove CRC32 hash tags like [A1B2C3D4]
        working = TRAILING_HASH_REGEX.replace(working, " ")

        // 3. Resolution, Codec, Audio, HDR, Edition, SourceType
        val resolution = RESOLUTION_PATTERNS.firstNotNullOfOrNull { (regex, label) ->
            if (regex.containsMatchIn(working)) label else null
        }
        val codec = CODEC_PATTERNS.firstNotNullOfOrNull { (regex, label) ->
            if (regex.containsMatchIn(working)) label else null
        }
        val audio = AUDIO_PATTERNS.firstNotNullOfOrNull { (regex, label) ->
            if (regex.containsMatchIn(working)) label else null
        }
        val hdrFormat = HDR_PATTERNS.firstNotNullOfOrNull { (regex, label) ->
            if (regex.containsMatchIn(working)) label else null
        }
        val edition = EDITION_PATTERNS.firstNotNullOfOrNull { (regex, label) ->
            if (regex.containsMatchIn(working)) label else null
        }
        val sourceType = SOURCE_TYPE_PATTERNS.firstNotNullOfOrNull { (regex, label) ->
            if (regex.containsMatchIn(working)) label else null
        }

        // 4. Trailing release group after hyphen (e.g. "-SPARKS", "-NTb") if not already found
        if (releaseGroup == null) {
            val tailGroupMatch = Regex("""-([A-Za-z0-9_]{2,16})(?:\s*\[[^\]]*])?$""").find(working)
            if (tailGroupMatch != null) {
                val candidate = tailGroupMatch.groupValues[1]
                val isTechnicalToken = candidate.equals("DL", ignoreCase = true) ||
                    candidate.equals("HD", ignoreCase = true) ||
                    candidate.equals("MA", ignoreCase = true) ||
                    candidate.matches(Regex("""E?\d{1,3}""", RegexOption.IGNORE_CASE))
                if (!isTechnicalToken) {
                    releaseGroup = candidate
                }
            }
        }

        // 5. Season / Episode / Multi-Episode / Anime Absolute Episode / Season Pack
        var season: Int? = null
        var episode: Int? = null
        var absoluteEpisode: Int? = null
        val additionalEpisodes = mutableListOf<Int>()
        var isSeasonPack = false
        var titleCutIndex = working.length

        val sxxExxMatch = SXX_EXX_MULTI_REGEX.find(working)
        if (sxxExxMatch != null) {
            season = sxxExxMatch.groupValues[1].toIntOrNull()
            episode = sxxExxMatch.groupValues[2].toIntOrNull()
            val fullToken = sxxExxMatch.value
            val extraEpNumbers = Regex("""(?:[-~]\s*E?|to\s+|(?<=E\d{2})E)(\d{1,3})""", RegexOption.IGNORE_CASE)
                .findAll(fullToken)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .toList()
            if (episode != null && extraEpNumbers.isNotEmpty()) {
                val lastEp = extraEpNumbers.last()
                if (lastEp > episode && (lastEp - episode) <= 24) {
                    for (epNum in (episode + 1)..lastEp) {
                        additionalEpisodes.add(epNum)
                    }
                } else {
                    additionalEpisodes.addAll(extraEpNumbers)
                }
            }
            titleCutIndex = minOf(titleCutIndex, sxxExxMatch.range.first)
        } else {
            val wordsMatch = SEASON_EPISODE_WORDS_REGEX.find(working)
            val nxmMatch = N_X_M_REGEX.find(working)
            when {
                wordsMatch != null -> {
                    season = wordsMatch.groupValues[1].toIntOrNull()
                    episode = wordsMatch.groupValues[2].toIntOrNull()
                    titleCutIndex = minOf(titleCutIndex, wordsMatch.range.first)
                }
                nxmMatch != null -> {
                    season = nxmMatch.groupValues[1].toIntOrNull()
                    episode = nxmMatch.groupValues[2].toIntOrNull()
                    titleCutIndex = minOf(titleCutIndex, nxmMatch.range.first)
                }
                else -> {
                    val packMatch = SEASON_PACK_REGEX.find(working)
                    if (packMatch != null) {
                        season = packMatch.groupValues.drop(1).firstOrNull { it.isNotBlank() }?.toIntOrNull()
                        isSeasonPack = true
                        titleCutIndex = minOf(titleCutIndex, packMatch.range.first)
                    } else {
                        val animeEpMatch = ANIME_ABSOLUTE_EP_REGEX.find(working)
                        if (animeEpMatch != null) {
                            val epVal = animeEpMatch.groupValues[1].toIntOrNull()
                            if (epVal != null && epVal !in 1920..2039 && epVal !in setOf(480, 720, 1080, 2160, 264, 265)) {
                                absoluteEpisode = epVal
                                episode = epVal
                                season = 1
                                titleCutIndex = minOf(titleCutIndex, animeEpMatch.range.first)
                            }
                        }
                    }
                }
            }
        }

        if (Regex("""\b(complete\s+series|season\s+pack|batch|complete\s+collection)\b""", RegexOption.IGNORE_CASE).containsMatchIn(working)) {
            isSeasonPack = true
        }
        val isSpecialOrOva = SPECIAL_OVA_REGEX.containsMatchIn(working) || (season != null && season == 0)

        // 6. Release Year (ignore resolution numbers)
        var year: Int? = null
        for (m in YEAR_REGEX.findAll(working)) {
            val candidateYear = m.groupValues[1].toIntOrNull() ?: continue
            if (candidateYear in 1900..2035) {
                year = candidateYear
                if (m.range.first > 1) {
                    titleCutIndex = minOf(titleCutIndex, m.range.first)
                }
                break
            }
        }

        // 7. Clean Title extraction
        val rawTitlePortion = working.substring(0, titleCutIndex).ifBlank { working }
        val cleanTitle = cleanTitleSegment(rawTitlePortion)

        // 8. Confidence score calculation
        var confidence = 0.45f
        if (cleanTitle.length >= 2) confidence += 0.20f
        if (year != null || (season != null && episode != null) || isSeasonPack) confidence += 0.15f
        if (resolution != null) confidence += 0.10f
        if (codec != null || container != null) confidence += 0.05f
        if (audio != null || releaseGroup != null) confidence += 0.05f

        return MediaRelease(
            title = cleanTitle.ifBlank { original },
            year = year,
            season = season,
            episode = episode,
            resolution = resolution,
            codec = codec,
            container = container,
            audio = audio,
            releaseGroup = releaseGroup,
            additionalEpisodes = additionalEpisodes,
            absoluteEpisode = absoluteEpisode,
            isSeasonPack = isSeasonPack,
            isSpecialOrOva = isSpecialOrOva,
            edition = edition,
            hdrFormat = hdrFormat,
            sourceType = sourceType,
            originalFilename = original,
            extractionConfidence = confidence.coerceIn(0.0f, 1.0f)
        )
    }

    fun normalizeTitleForMatching(title: String): String {
        val parsedTitle = cleanTitleSegment(title)
        return parsedTitle
            .lowercase(Locale.ROOT)
            .replace("&", " and ")
            .replace(Regex("""[^a-z0-9\s]"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun cleanTitleSegment(segment: String): String {
        var s = segment
            .replace(Regex("""\[[^\]]*]"""), " ")
            .replace(Regex("""\([^)]*(?:480p|720p|1080p|2160p|x264|x265|HEVC|AV1|BluRay|WEB)[^)]*\)""", RegexOption.IGNORE_CASE), " ")
        EDITION_PATTERNS.forEach { (regex, _) -> s = regex.replace(s, " ") }
        s = TECHNICAL_NOISE_REGEX.replace(s, " ")
        s = s.replace('.', ' ').replace('_', ' ')
        s = s.replace(Regex("""\s*[-–—:]+\s*$"""), "")
        s = s.replace(Regex("""\s+"""), " ").trim()
        return s.removeSurrounding("(").removeSurrounding(")").trim()
    }
}
