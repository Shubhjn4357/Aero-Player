package com.emptysol.aeroplayer.resolver

import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.DiscoverSubtitleTrack
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Pure offline JSON parsers for 5rahim/seanime REST endpoints (/api/v1/ endpoints)
 * plus a native Kotlin Smart Anime Filename Parser (inspired by Seanime's habari/anitomy matcher).
 */
object SeanimeJsonParsers {

    fun parseStatusJson(rawJson: String): SeanimeServerStatus? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val data = root.optJSONObject("data") ?: root
        val userObj = data.optJSONObject("user")
        val settingsObj = data.optJSONObject("settings")
        val libraryObj = settingsObj?.optJSONObject("library")

        val paths = mutableListOf<String>()
        libraryObj?.optString("libraryPath")?.takeIf { it.isNotBlank() }?.let { paths += it }
        val extraPaths = libraryObj?.optJSONArray("libraryPaths")
        if (extraPaths != null) {
            for (i in 0 until extraPaths.length()) {
                val p = extraPaths.optString(i).trim()
                if (p.isNotBlank() && !paths.contains(p)) paths += p
            }
        }

        return SeanimeServerStatus(
            version = data.optString("version", "").trim(),
            os = data.optString("os", "").trim(),
            aniListUsername = userObj?.optString("name")?.takeIf { it.isNotBlank() }
                ?: userObj?.optJSONObject("viewer")?.optString("name")?.takeIf { it.isNotBlank() },
            libraryPaths = paths,
            isOfflineMode = data.optBoolean("isOfflineMode", false)
        )
    }

    fun parseMissingEpisodesJson(rawJson: String): List<SeanimeMissingEpisodeEntry> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        val episodesArr = data.optJSONArray("episodes") ?: data.optJSONArray("silencedEpisodes") ?: return emptyList()
        val results = mutableListOf<SeanimeMissingEpisodeEntry>()

        for (i in 0 until episodesArr.length()) {
            val obj = episodesArr.optJSONObject(i) ?: continue
            val baseMedia = obj.optJSONObject("baseMedia") ?: obj.optJSONObject("media")
            val mediaId = obj.optInt("mediaId", baseMedia?.optInt("id", 0) ?: 0)
            if (mediaId <= 0) continue

            val titleObj = baseMedia?.optJSONObject("title")
            val title = titleObj?.optString("english").takeUnless { it.isNullOrBlank() }
                ?: titleObj?.optString("userPreferred").takeUnless { it.isNullOrBlank() }
                ?: titleObj?.optString("romaji").takeUnless { it.isNullOrBlank() }
                ?: obj.optString("seriesTitle").takeIf { it.isNotBlank() }
                ?: "Anime #$mediaId"

            val coverObj = baseMedia?.optJSONObject("coverImage")
            val poster = coverObj?.optString("large").takeUnless { it.isNullOrBlank() }
                ?: coverObj?.optString("medium").takeUnless { it.isNullOrBlank() }

            val epsArr = obj.optJSONArray("episodes")
            val missingNums = mutableListOf<Int>()
            if (epsArr != null) {
                for (e in 0 until epsArr.length()) {
                    val epObj = epsArr.optJSONObject(e) ?: continue
                    val epNum = epObj.optInt("episodeNumber", epObj.optInt("progressNumber", 0))
                    if (epNum > 0) missingNums += epNum
                }
            }
            val totalMissing = obj.optInt("totalCount", missingNums.size).coerceAtLeast(missingNums.size)
            if (missingNums.isEmpty() && totalMissing == 0) continue

            results += SeanimeMissingEpisodeEntry(
                mediaId = mediaId,
                seriesTitle = title,
                posterUrl = poster,
                missingEpisodeNumbers = missingNums.distinct().sorted(),
                totalMissingCount = totalMissing,
                latestEpisodeNumber = missingNums.maxOrNull() ?: 0
            )
        }
        return results
    }

    fun parseMediastreamStartJson(
        baseUrl: String,
        mediaId: Int,
        episodeNumber: Int,
        rawJson: String
    ): SeanimeMediastreamInfo? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val data = root.optJSONObject("data") ?: root
        val cleanBase = baseUrl.trimEnd('/')

        val rawStreamUrl = data.optString("streamUrl").trim()
        val resolvedStreamUrl = when {
            rawStreamUrl.startsWith("http://") || rawStreamUrl.startsWith("https://") -> rawStreamUrl
            rawStreamUrl.isNotBlank() -> "$cleanBase/${rawStreamUrl.trimStart('/')}"
            else -> ""
        }
        val rawHls = data.optString("hlsUrl").trim()
        val resolvedHlsUrl = when {
            rawHls.startsWith("http://") || rawHls.startsWith("https://") -> rawHls
            rawHls.isNotBlank() -> "$cleanBase/${rawHls.trimStart('/')}"
            else -> null
        }

        val finalUrl = resolvedStreamUrl.ifBlank { resolvedHlsUrl.orEmpty() }
        if (finalUrl.isBlank()) return null

        val subtitles = mutableListOf<DiscoverSubtitleTrack>()
        val mediaInfoObj = data.optJSONObject("mediaInfo")
        val subsArr = data.optJSONArray("subtitles") ?: mediaInfoObj?.optJSONArray("subtitles")
        if (subsArr != null) {
            for (i in 0 until subsArr.length()) {
                val subObj = subsArr.optJSONObject(i) ?: continue
                val subPath = subObj.optString("url").ifBlank { subObj.optString("path") }.trim()
                if (subPath.isBlank()) continue
                val fullSubUrl = if (subPath.startsWith("http://") || subPath.startsWith("https://")) {
                    subPath
                } else {
                    "$cleanBase/${subPath.trimStart('/')}"
                }
                val lang = subObj.optString("language", "eng").ifBlank { "eng" }
                val label = subObj.optString("title").ifBlank { lang.uppercase(Locale.ROOT) }
                subtitles += DiscoverSubtitleTrack(
                    language = lang,
                    label = label,
                    url = fullSubUrl
                )
            }
        }

        return SeanimeMediastreamInfo(
            mediaId = mediaId,
            episodeNumber = episodeNumber,
            filePath = data.optString("filePath", ""),
            streamUrl = finalUrl,
            hlsUrl = resolvedHlsUrl,
            container = data.optString("streamType", "mp4").lowercase(Locale.ROOT),
            subtitles = subtitles,
            durationSec = mediaInfoObj?.optInt("duration", 0) ?: 0
        )
    }

    fun parseTorrentListJson(rawJson: String): List<SeanimeTorrentItem> {
        val trimmed = rawJson.trimStart()
        val arr: JSONArray = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            else -> runCatching { JSONObject(rawJson) }.getOrNull()?.optJSONArray("data") ?: return emptyList()
        }
        val list = mutableListOf<SeanimeTorrentItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val hash = obj.optString("hash").trim()
            val name = obj.optString("name").trim()
            if (name.isBlank()) continue
            list += SeanimeTorrentItem(
                hash = hash.ifBlank { "torrent_$i" },
                name = name,
                progress = obj.optDouble("progress", 0.0).toFloat().coerceIn(0f, 1f),
                status = obj.optString("status", "downloading"),
                etaSeconds = obj.optLong("eta", 0L),
                sizeBytes = obj.optLong("size", 0L),
                seeds = obj.optInt("seeds", 0),
                downloadSpeedBps = obj.optLong("downSpeed", 0L)
            )
        }
        return list
    }

    fun parseAutoDownloaderRulesJson(rawJson: String): List<SeanimeAutoDownloaderRule> {
        val trimmed = rawJson.trimStart()
        val arr: JSONArray = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            else -> runCatching { JSONObject(rawJson) }.getOrNull()?.optJSONArray("data") ?: return emptyList()
        }
        val list = mutableListOf<SeanimeAutoDownloaderRule>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optInt("dbId", obj.optInt("id", 0))
            val mediaId = obj.optInt("mediaId", 0)
            val title = obj.optString("comparisonTitle")
                .ifBlank { obj.optString("title") }
                .ifBlank { "Rule #$id" }
            val groupsArr = obj.optJSONArray("releaseGroups")
            val groups = buildList {
                if (groupsArr != null) {
                    for (g in 0 until groupsArr.length()) {
                        val grp = groupsArr.optString(g).trim()
                        if (grp.isNotBlank()) add(grp)
                    }
                }
            }
            list += SeanimeAutoDownloaderRule(
                id = id,
                mediaId = mediaId,
                title = title,
                destination = obj.optString("destination", ""),
                enabled = obj.optBoolean("enabled", true),
                resolution = obj.optString("resolution", "1080p"),
                releaseGroups = groups,
                minEpisodes = obj.optInt("minEpisodes", 0),
                maxEpisodes = obj.optInt("maxEpisodes", 0)
            )
        }
        return list
    }
}

/**
 * Pure Kotlin Smart Anime Filename Parser modeled after Seanime's `habari`/`anitomy` scanner.
 * Turns local/NAS anime filenames into clean title, season, episode, release group, codec, and resolution.
 */
object SeanimeAnimeFilenameParser {

    private val leadingGroupRegex = Regex("^\\[([^\\]]+)]\\s*")
    private val crcRegex = Regex("\\[([0-9A-Fa-f]{8})]")
    private val resolutionRegex = Regex("(2160p|4K|1440p|1080p|720p|480p)", RegexOption.IGNORE_CASE)
    private val videoCodecRegex = Regex("\\b(HEVC|x265|H\\.?265|x264|H\\.?264|AV1|10bit|Hi10P)\\b", RegexOption.IGNORE_CASE)
    private val audioCodecRegex = Regex("\\b(FLAC|AAC|EAC3|AC3|OPUS|DTS)\\b", RegexOption.IGNORE_CASE)
    private val seasonEpRegex = Regex("\\bS(\\d{1,2})E(\\d{1,4})(?:v\\d)?\\b", RegexOption.IGNORE_CASE)
    private val seasonPhraseRegex = Regex("\\b(?:Season|S)\\s*(\\d{1,2})\\b", RegexOption.IGNORE_CASE)
    private val dashEpRegex = Regex("\\s[-–—]\\s*(\\d{1,4})(?:v\\d)?(?:\\b|\\s|\\[|\\()")
    private val standaloneEpRegex = Regex("\\b(?:EP?|Episode)\\s*(\\d{1,4})(?:v\\d)?\\b", RegexOption.IGNORE_CASE)

    fun parse(rawInput: String): SeanimeParsedAnimeFilename {
        val baseName = rawInput.substringAfterLast('/').substringAfterLast('\\').trim()
        val ext = baseName.substringAfterLast('.', "mkv")
            .lowercase(Locale.ROOT)
            .takeIf { it.length in 2..4 && it != baseName.lowercase(Locale.ROOT) }
            ?: "mkv"
        var stem = if (baseName.contains('.')) baseName.substringBeforeLast('.') else baseName

        val groupMatch = leadingGroupRegex.find(stem)
        val releaseGroup = groupMatch?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        if (groupMatch != null) {
            stem = stem.removeRange(groupMatch.range).trim()
        }

        val crc32 = crcRegex.find(stem)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)
        val resolution = resolutionRegex.find(stem)?.groupValues?.getOrNull(1)?.let {
            if (it.equals("4K", ignoreCase = true)) "2160p" else it.lowercase(Locale.ROOT)
        }
        val videoCodec = videoCodecRegex.find(stem)?.groupValues?.getOrNull(1)
        val audioCodec = audioCodecRegex.find(stem)?.groupValues?.getOrNull(1)?.uppercase(Locale.ROOT)

        // Strip trailing [tags] and (tags) for cleaner title/episode extraction
        val normalized = stem
            .replace(crcRegex, " ")
            .replace(Regex("\\[[^\\]]*]"), " ")
            .replace(Regex("\\([^)]*\\)"), " ")
            .replace('_', ' ')
            .replace('.', ' ')
            .replace(Regex("\\s+"), " ")
            .trim()

        var seasonNum = 1
        var episodeNum = 1
        var titleCutIndex = normalized.length

        val sxeMatch = seasonEpRegex.find(normalized)
        if (sxeMatch != null) {
            seasonNum = sxeMatch.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
            episodeNum = sxeMatch.groupValues[2].toIntOrNull()?.coerceAtLeast(1) ?: 1
            titleCutIndex = sxeMatch.range.first
        } else {
            val dashMatch = dashEpRegex.find(normalized)
            if (dashMatch != null) {
                episodeNum = dashMatch.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                titleCutIndex = dashMatch.range.first
            } else {
                val epPhrase = standaloneEpRegex.find(normalized)
                if (epPhrase != null) {
                    episodeNum = epPhrase.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                    titleCutIndex = epPhrase.range.first
                }
            }
            val seasonMatch = seasonPhraseRegex.find(normalized.substring(0, titleCutIndex))
            if (seasonMatch != null) {
                seasonNum = seasonMatch.groupValues[1].toIntOrNull()?.coerceAtLeast(1) ?: 1
                titleCutIndex = minOf(titleCutIndex, seasonMatch.range.first)
            }
        }

        val rawTitle = normalized.substring(0, titleCutIndex.coerceIn(0, normalized.length))
            .replace(resolutionRegex, " ")
            .replace(videoCodecRegex, " ")
            .replace(audioCodecRegex, " ")
            .replace(Regex("[-–—\\s]+$"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .ifBlank { baseName }

        return SeanimeParsedAnimeFilename(
            rawFilename = baseName,
            releaseGroup = releaseGroup,
            animeTitle = rawTitle,
            seasonNumber = seasonNum,
            episodeNumber = episodeNum,
            resolution = resolution,
            videoCodec = videoCodec,
            audioCodec = audioCodec,
            crc32Hash = crc32,
            extension = ext
        )
    }

    fun matchToDiscoverCatalog(
        parsed: SeanimeParsedAnimeFilename,
        catalog: List<DiscoverItem>
    ): DiscoverItem? {
        if (parsed.animeTitle.isBlank() || catalog.isEmpty()) return null
        val candidates = catalog.map { item ->
            com.emptysol.aeroplayer.resolver.seanime.SeanimeMatchCandidate(
                id = item.id,
                title = item.title,
                year = item.year,
                season = com.emptysol.aeroplayer.resolver.seanime.SeanimeTitleNormalizer.extractSeason(item.title)
                    .takeIf { it > 0 }
            )
        }
        val queryWithSeason = if (parsed.seasonNumber > 1) {
            "${parsed.animeTitle} Season ${parsed.seasonNumber}"
        } else {
            parsed.animeTitle
        }
        val best = com.emptysol.aeroplayer.resolver.seanime.SeanimeMediaMatcher.findBestMatch(
            queryTitle = queryWithSeason,
            candidates = candidates
        )
        return best?.let { match -> catalog.firstOrNull { it.id == match.candidate.id } }
    }
}
