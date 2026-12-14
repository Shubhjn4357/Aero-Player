package com.emptysol.aeroplayer.resolver.seanime

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin JSON parsers for Seanime library, continuity, playlists, schedule,
 * AniList stats, scan summaries, file tree, and InSight character endpoints.
 */
object SeanimeLibraryAndStatsParsers {

    fun parseContinuityHistoryJson(rawJson: String): List<SeanimeContinuityItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        val out = mutableListOf<SeanimeContinuityItem>()
        val keys = data.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val obj = data.optJSONObject(k) ?: continue
            parseContinuityItemObj(obj)?.let { out += it }
        }
        return out.sortedByDescending { it.timeUpdated }
    }

    fun parseContinuityItemJson(rawJson: String): SeanimeContinuityItem? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val data = root.optJSONObject("data") ?: root
        val itemObj = data.optJSONObject("item") ?: data
        if (data.has("found") && !data.optBoolean("found", false)) return null
        return parseContinuityItemObj(itemObj)
    }

    private fun parseContinuityItemObj(obj: JSONObject): SeanimeContinuityItem? {
        val mediaId = obj.optInt("mediaId", 0)
        if (mediaId <= 0) return null
        return SeanimeContinuityItem(
            mediaId = mediaId,
            kind = SeanimeContinuityKind.fromApi(obj.optString("kind")),
            filepath = obj.optString("filepath", ""),
            episodeNumber = obj.optInt("episodeNumber", 1).coerceAtLeast(1),
            currentTimeSec = obj.optDouble("currentTime", 0.0).coerceAtLeast(0.0),
            durationSec = obj.optDouble("duration", 0.0).coerceAtLeast(0.0),
            timeUpdated = obj.optString("timeUpdated", "")
        )
    }

    fun parsePlaylistsJson(rawJson: String): List<SeanimePlaylist> {
        val arr = extractArray(rawJson) ?: return emptyList()
        val out = mutableListOf<SeanimePlaylist>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val dbId = obj.optInt("dbId", obj.optInt("id", i + 1))
            val name = obj.optString("name", "Playlist #${i + 1}").ifBlank { "Playlist #${i + 1}" }
            val eps = parsePlaylistEpisodesArray(obj.optJSONArray("episodes"))
            out += SeanimePlaylist(dbId = dbId, name = name, episodes = eps)
        }
        return out
    }

    fun parsePlaylistEpisodesJson(rawJson: String): List<SeanimePlaylistEpisode> =
        parsePlaylistEpisodesArray(extractArray(rawJson))

    private fun parsePlaylistEpisodesArray(arr: JSONArray?): List<SeanimePlaylistEpisode> {
        if (arr == null) return emptyList()
        val out = mutableListOf<SeanimePlaylistEpisode>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val ep = item.optJSONObject("episode") ?: item
            val media = ep.optJSONObject("baseMedia") ?: ep.optJSONObject("media")
            val mediaId = media?.optInt("id", 0) ?: ep.optInt("mediaId", 0)
            val title = extractPreferredTitle(media?.optJSONObject("title"))
                ?: ep.optString("seriesTitle", "Anime #$mediaId")
            val epNum = ep.optInt("episodeNumber", i + 1).coerceAtLeast(1)
            val displayTitle = ep.optString("displayTitle", "Episode $epNum")
            val epTitle = ep.optString("episodeTitle", "")
            val filePath = ep.optJSONObject("localFile")?.optString("path").orEmpty()
            val poster = media?.optJSONObject("coverImage")?.let { c ->
                c.optString("large").ifBlank { c.optString("medium") }
            }?.takeIf { it.isNotBlank() }

            out += SeanimePlaylistEpisode(
                mediaId = mediaId,
                mediaTitle = title,
                episodeNumber = epNum,
                displayTitle = displayTitle,
                episodeTitle = epTitle,
                filePath = filePath,
                posterUrl = poster,
                isCompleted = item.optBoolean("isCompleted", false),
                watchType = SeanimePlaylistWatchType.fromApi(item.optString("watchType"))
            )
        }
        return out
    }

    fun parseUpcomingEpisodesJson(rawJson: String): List<SeanimeUpcomingEpisode> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        val arr = data.optJSONArray("episodes") ?: return emptyList()
        val out = mutableListOf<SeanimeUpcomingEpisode>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val mediaId = obj.optInt("mediaId", 0)
            if (mediaId <= 0) continue
            val baseMedia = obj.optJSONObject("baseMedia")
            val epMeta = obj.optJSONObject("episodeMetadata")
            val title = extractPreferredTitle(baseMedia?.optJSONObject("title")) ?: "Anime #$mediaId"
            val poster = baseMedia?.optJSONObject("coverImage")?.let { c ->
                c.optString("large").ifBlank { c.optString("medium") }
            }?.takeIf { it.isNotBlank() }

            out += SeanimeUpcomingEpisode(
                mediaId = mediaId,
                seriesTitle = title,
                episodeNumber = obj.optInt("episodeNumber", 1).coerceAtLeast(1),
                episodeTitle = epMeta?.optString("title", "").orEmpty(),
                airingAtEpochSec = obj.optLong("airingAt", 0L),
                timeUntilAiringSec = obj.optInt("timeUntilAiring", 0),
                posterUrl = poster
            )
        }
        return out
    }

    fun parseMissedSequelsJson(rawJson: String): List<SeanimeMissedSequel> {
        val arr = extractArray(rawJson) ?: return emptyList()
        val out = mutableListOf<SeanimeMissedSequel>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            val id = m.optInt("id", 0)
            if (id <= 0) continue
            val title = extractPreferredTitle(m.optJSONObject("title")) ?: continue
            val poster = m.optJSONObject("coverImage")?.let { c ->
                c.optString("large").ifBlank { c.optString("medium") }
            }?.takeIf { it.isNotBlank() }
            out += SeanimeMissedSequel(
                mediaId = id,
                title = title,
                format = m.optString("format", ""),
                seasonYear = m.optInt("seasonYear", 0).takeIf { it > 1950 },
                episodesCount = m.optInt("episodes", 0).takeIf { it > 0 },
                averageScore = m.optInt("averageScore", 0).takeIf { it > 0 },
                posterUrl = poster
            )
        }
        return out
    }

    fun parseAniListStatsJson(rawJson: String): SeanimeAniListStats? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val data = root.optJSONObject("data") ?: root
        val anime = data.optJSONObject("animeStats")
        val manga = data.optJSONObject("mangaStats")
        if (anime == null && manga == null) return null

        val genreArr = anime?.optJSONArray("genres")
        val topGenres = buildList {
            if (genreArr != null) {
                for (i in 0 until minOf(genreArr.length(), 8)) {
                    val g = genreArr.optJSONObject(i) ?: continue
                    val label = g.optString("genre", "").trim()
                    if (label.isBlank()) continue
                    add(
                        SeanimeStatBucket(
                            label = label,
                            count = g.optInt("count", 0),
                            minutesWatched = g.optInt("minutesWatched", 0),
                            meanScore = g.optDouble("meanScore", 0.0)
                        )
                    )
                }
            }
        }

        return SeanimeAniListStats(
            animeCount = anime?.optInt("count", 0) ?: 0,
            minutesWatched = anime?.optInt("minutesWatched", 0) ?: 0,
            episodesWatched = anime?.optInt("episodesWatched", 0) ?: 0,
            animeMeanScore = anime?.optDouble("meanScore", 0.0) ?: 0.0,
            mangaCount = manga?.optInt("count", 0) ?: 0,
            chaptersRead = manga?.optInt("chaptersRead", 0) ?: 0,
            volumesRead = manga?.optInt("volumesRead", 0) ?: 0,
            topGenres = topGenres
        )
    }

    fun parseScanSummariesJson(rawJson: String): List<SeanimeScanSummary> {
        val arr = extractArray(rawJson) ?: return emptyList()
        val out = mutableListOf<SeanimeScanSummary>()
        for (i in 0 until arr.length()) {
            val item = arr.optJSONObject(i) ?: continue
            val summary = item.optJSONObject("scanSummary") ?: item
            val logs = summary.optJSONArray("logs")
            var matched = 0
            var unmatched = 0
            val warnings = mutableListOf<String>()
            if (logs != null) {
                for (j in 0 until logs.length()) {
                    val log = logs.optJSONObject(j) ?: continue
                    val lvl = log.optString("level", "")
                    val msg = log.optString("message", "").trim()
                    if (lvl.equals("warning", ignoreCase = true) || lvl.equals("error", ignoreCase = true)) {
                        if (msg.isNotBlank()) warnings += msg
                        unmatched++
                    } else if (log.optInt("mediaId", 0) > 0) {
                        matched++
                    }
                }
            }
            val unmatchedArr = summary.optJSONArray("unmatchedFiles")
            if (unmatchedArr != null && unmatchedArr.length() > unmatched) {
                unmatched = unmatchedArr.length()
            }
            val groupsArr = summary.optJSONArray("groups")
            if (groupsArr != null && matched == 0) {
                for (g in 0 until groupsArr.length()) {
                    val grp = groupsArr.optJSONObject(g) ?: continue
                    matched += grp.optJSONArray("files")?.length() ?: 0
                }
            }
            out += SeanimeScanSummary(
                id = item.optString("id", "scan_$i"),
                createdAt = item.optString("createdAt", ""),
                totalFiles = matched + unmatched,
                matchedFiles = matched,
                unmatchedFiles = unmatched,
                warningMessages = warnings.take(5)
            )
        }
        return out
    }

    fun parseFileTreeJson(rawJson: String): SeanimeFileTreeNode? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val data = root.optJSONObject("data") ?: root
        val treeRoot = data.optJSONObject("root") ?: return null
        return parseTreeNode(treeRoot)
    }

    private fun parseTreeNode(obj: JSONObject): SeanimeFileTreeNode {
        val childrenArr = obj.optJSONArray("children")
        val children = buildList {
            if (childrenArr != null) {
                for (i in 0 until childrenArr.length()) {
                    childrenArr.optJSONObject(i)?.let { add(parseTreeNode(it)) }
                }
            }
        }
        val localFile = obj.optJSONObject("localFile")
        val mediaId = localFile?.optInt("mediaId", 0)
            ?: obj.optJSONArray("mediaIds")?.optInt(0, 0)
            ?: 0
        return SeanimeFileTreeNode(
            name = obj.optString("name", ""),
            path = obj.optString("path", ""),
            isDirectory = obj.optString("kind", "file").equals("directory", ignoreCase = true),
            mediaId = mediaId,
            sizeBytes = obj.optLong("size", 0L),
            children = children
        )
    }

    fun parseInSightCharacterDetailsJson(rawJson: String): SeanimeInSightCharacterDetails? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val data = root.optJSONObject("data") ?: root
        val malId = data.optInt("mal_id", 0)
        val name = data.optString("name", "").trim()
        if (malId <= 0 && name.isBlank()) return null
        val images = data.optJSONObject("images")
        val imgUrl = images?.optJSONObject("webp")?.optString("image_url")?.takeIf { it.isNotBlank() }
            ?: images?.optJSONObject("jpg")?.optString("image_url")?.takeIf { it.isNotBlank() }
        val nicks = buildList {
            val arr = data.optJSONArray("nicknames")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }
        return SeanimeInSightCharacterDetails(
            malId = malId,
            name = name,
            nameKanji = data.optString("name_kanji", ""),
            nicknames = nicks,
            about = data.optString("about", "").trim(),
            imageUrl = imgUrl,
            favorites = data.optInt("favorites", 0)
        )
    }

    internal fun extractArray(rawJson: String): JSONArray? {
        val trimmed = rawJson.trimStart()
        return if (trimmed.startsWith("[")) {
            runCatching { JSONArray(trimmed) }.getOrNull()
        } else {
            runCatching { JSONObject(trimmed) }.getOrNull()?.optJSONArray("data")
        }
    }

    internal fun extractPreferredTitle(titleObj: JSONObject?): String? {
        if (titleObj == null) return null
        return titleObj.optString("english").takeIf { it.isNotBlank() && it != "null" }
            ?: titleObj.optString("userPreferred").takeIf { it.isNotBlank() && it != "null" }
            ?: titleObj.optString("romaji").takeIf { it.isNotBlank() && it != "null" }
            ?: titleObj.optString("native").takeIf { it.isNotBlank() && it != "null" }
    }
}
