package com.emptysol.aeroplayer.resolver

import com.emptysol.aeroplayer.discover.*
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Pure JSON parsers for Jellyfin, Seanime, Jellyseerr, Streamyfin, and Findroid REST payloads.
 * Strictly offline & unit-testable with zero Android framework dependencies.
 */
object JellyfinJsonParsers {

    fun formatTicksDuration(runTimeTicks: Long): String {
        if (runTimeTicks <= 0L) return ""
        val totalMinutes = (runTimeTicks / 10_000_000L) / 60L
        if (totalMinutes <= 0L) return ""
        val hours = totalMinutes / 60L
        val mins = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${mins}m" else "${mins}m"
    }

    fun ticksToMs(ticks: Long): Long = if (ticks <= 0L) 0L else ticks / 10_000L

    fun msToTicks(ms: Long): Long = if (ms <= 0L) 0L else ms * 10_000L

    fun parseQuickConnectJson(rawJson: String): JellyfinQuickConnectSession? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val secret = obj.optString("Secret").trim()
        val code = obj.optString("Code").trim()
        if (secret.isBlank() && code.isBlank()) return null
        return JellyfinQuickConnectSession(
            secret = secret,
            code = code,
            authenticated = obj.optBoolean("Authenticated", false)
        )
    }

    fun parseJellyfinViewsJson(rawJson: String): List<JellyfinLibraryView> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("Items") ?: return emptyList()
        val views = mutableListOf<JellyfinLibraryView>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("Id").trim()
            val name = obj.optString("Name").trim()
            if (id.isBlank() || name.isBlank()) continue
            views += JellyfinLibraryView(
                id = id,
                name = name,
                collectionType = obj.optString("CollectionType", "mixed").lowercase(Locale.ROOT)
            )
        }
        return views
    }

    fun parseJellyfinItemsJson(
        config: SelfHostedServerConfig,
        rawJson: String
    ): List<DiscoverItem> {
        val trimmed = rawJson.trimStart()
        val arr: JSONArray = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
            else -> runCatching { JSONObject(rawJson) }.getOrNull()?.optJSONArray("Items") ?: return emptyList()
        }
        val baseUrl = config.baseUrl.trimEnd('/')
        val results = mutableListOf<DiscoverItem>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val jfId = obj.optString("Id").trim()
            val rawName = obj.optString("Name").trim()
            if (jfId.isBlank() || rawName.isBlank()) continue

            val type = obj.optString("Type", "Movie")
            val isSeries = type.equals("Series", ignoreCase = true)
            val isEpisode = type.equals("Episode", ignoreCase = true)
            val seriesName = obj.optString("SeriesName").trim()
            val seasonIdx = obj.optInt("ParentIndexNumber", 1).coerceAtLeast(1)
            val epIdx = obj.optInt("IndexNumber", 0)

            val displayTitle = if (isEpisode && seriesName.isNotBlank()) {
                val epTag = if (epIdx > 0) "S${seasonIdx.toString().padStart(2, '0')}E${epIdx.toString().padStart(2, '0')} " else ""
                "$seriesName • $epTag$rawName"
            } else {
                rawName
            }

            val year = obj.optInt("ProductionYear", 0).takeIf { it > 1900 }
            val rating = obj.optDouble("CommunityRating", Double.NaN)
                .takeIf { !it.isNaN() && it > 0.0 }?.toFloat()
            val overview = obj.optString("Overview").takeIf { it.isNotBlank() }
            val runTimeTicks = obj.optLong("RunTimeTicks", 0L)
            val durationLabel = formatTicksDuration(runTimeTicks)

            val genresArr = obj.optJSONArray("Genres")
            val genres = buildList {
                if (genresArr != null) {
                    for (g in 0 until genresArr.length()) {
                        val genreName = genresArr.optString(g).trim()
                        if (genreName.isNotBlank()) add(genreName)
                    }
                }
            }
            val isAnime = genres.any {
                it.equals("Anime", ignoreCase = true) || it.equals("Animation", ignoreCase = true)
            } || seriesName.contains("anime", ignoreCase = true)

            val category = when {
                isAnime -> DiscoverCategory.ANIME
                isSeries || isEpisode -> DiscoverCategory.WEB_SERIES
                else -> DiscoverCategory.MOVIES
            }

            val primaryImageItemId = if (isEpisode && obj.optString("SeriesId").isNotBlank() && !obj.has("ImageTags")) {
                obj.optString("SeriesId")
            } else {
                jfId
            }
            val posterUrl = "$baseUrl/Items/$primaryImageItemId/Images/Primary?maxWidth=400&quality=88"
            val backdropTargetId = obj.optString("ParentBackdropItemId").ifBlank { jfId }
            val backdropUrl = "$baseUrl/Items/$backdropTargetId/Images/Backdrop/0?maxWidth=1280&quality=85"

            val userData = obj.optJSONObject("UserData")
            val playbackPositionTicks = userData?.optLong("PlaybackPositionTicks", 0L) ?: 0L
            val resumeHint = if (playbackPositionTicks > 0L && runTimeTicks > 0L) {
                val pct = ((playbackPositionTicks.toDouble() / runTimeTicks.toDouble()) * 100.0).toInt().coerceIn(1, 99)
                "$pct% watched"
            } else null

            val sources = if (!isSeries) {
                parseJellyfinMediaSources(
                    baseUrl = baseUrl,
                    itemId = jfId,
                    serverName = config.displayName,
                    mediaSources = obj.optJSONArray("MediaSources")
                )
            } else {
                emptyList()
            }

            val licenseSuffix = listOfNotNull(config.displayName, resumeHint).joinToString(" • ")
            results += DiscoverItem(
                id = "jellyfin:${config.id}:$jfId",
                canonicalKey = "jellyfin_${config.id}_$jfId",
                title = displayTitle,
                year = year,
                category = category,
                isSeries = isSeries,
                isAnime = isAnime,
                licenseLabel = "Jellyfin • $licenseSuffix",
                durationLabel = durationLabel,
                rating = rating,
                genres = genres.ifEmpty { listOf("Jellyfin") },
                synopsis = overview,
                posterUrl = posterUrl,
                backdropUrl = backdropUrl,
                metadataSource = MetadataSourceType.NATIVE,
                metadataConfidence = 1.0f,
                sources = sources,
                isDetailEnriched = !isSeries
            )
        }
        return results
    }

    fun parseJellyfinEpisodesJson(
        config: SelfHostedServerConfig,
        rawJson: String
    ): List<DiscoverSeason> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("Items") ?: return emptyList()
        val baseUrl = config.baseUrl.trimEnd('/')
        val grouped = linkedMapOf<Int, MutableList<DiscoverEpisode>>()

        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val epId = obj.optString("Id").trim()
            val title = obj.optString("Name").trim().ifBlank { "Episode ${i + 1}" }
            if (epId.isBlank()) continue

            val seasonNum = obj.optInt("ParentIndexNumber", 1).coerceAtLeast(1)
            val epNum = obj.optInt("IndexNumber", i + 1).coerceAtLeast(1)
            val synopsis = obj.optString("Overview").takeIf { it.isNotBlank() }
            val durationLabel = formatTicksDuration(obj.optLong("RunTimeTicks", 0L))
            val thumbUrl = "$baseUrl/Items/$epId/Images/Primary?maxWidth=480&quality=85"

            val sources = parseJellyfinMediaSources(
                baseUrl = baseUrl,
                itemId = epId,
                serverName = config.displayName,
                mediaSources = obj.optJSONArray("MediaSources")
            )
            val primarySource = sources.firstOrNull()
            val streamUrl = primarySource?.streamUrl ?: "$baseUrl/Videos/$epId/stream?static=true"

            val list = grouped.getOrPut(seasonNum) { mutableListOf() }
            list += DiscoverEpisode(
                episodeNumber = epNum,
                seasonNumber = seasonNum,
                title = title,
                synopsis = synopsis,
                durationLabel = durationLabel,
                thumbnailUrl = thumbUrl,
                streamUrl = streamUrl,
                directDownloadUrl = "$baseUrl/Items/$epId/Download",
                subtitles = primarySource?.subtitles.orEmpty()
            )
        }

        return grouped.entries
            .sortedBy { it.key }
            .map { (seasonNum, eps) ->
                DiscoverSeason(
                    seasonNumber = seasonNum,
                    title = "Season $seasonNum",
                    episodes = eps.sortedBy { it.episodeNumber }
                )
            }
    }

    fun parseJellyfinMediaSources(
        baseUrl: String,
        itemId: String,
        serverName: String,
        mediaSources: JSONArray?
    ): List<DiscoverStreamSource> {
        if (mediaSources == null || mediaSources.length() == 0) {
            return listOf(
                DiscoverStreamSource(
                    id = "jf_direct_$itemId",
                    provider = DiscoverProviderId.ALL_SOURCES,
                    serverLabel = "Jellyfin • $serverName",
                    qualityLabel = "Direct Play",
                    resolutionRank = 1080,
                    transport = StreamTransportType.DIRECT_MP4,
                    streamUrl = "$baseUrl/Videos/$itemId/stream?static=true",
                    directDownloadUrl = "$baseUrl/Items/$itemId/Download",
                    healthScore = 98
                )
            )
        }

        val results = mutableListOf<DiscoverStreamSource>()
        for (s in 0 until mediaSources.length()) {
            val src = mediaSources.optJSONObject(s) ?: continue
            val mediaSourceId = src.optString("Id").ifBlank { itemId }
            val container = src.optString("Container", "mp4").lowercase(Locale.ROOT)
            val sizeBytes = src.optLong("Size", 0L)
            val mediaStreams = src.optJSONArray("MediaStreams")

            var height = 1080
            val subtitles = mutableListOf<DiscoverSubtitleTrack>()
            if (mediaStreams != null) {
                for (m in 0 until mediaStreams.length()) {
                    val ms = mediaStreams.optJSONObject(m) ?: continue
                    when (ms.optString("Type")) {
                        "Video" -> {
                            val h = ms.optInt("Height", 0)
                            if (h > 0) height = h
                        }
                        "Subtitle" -> {
                            val idx = ms.optInt("Index", -1)
                            if (idx >= 0) {
                                val lang = ms.optString("Language", "und").ifBlank { "und" }
                                val label = ms.optString("DisplayTitle").ifBlank { lang.uppercase(Locale.ROOT) }
                                val codec = ms.optString("Codec", "vtt").lowercase(Locale.ROOT)
                                val ext = if (codec in setOf("srt", "subrip", "ass", "ssa", "vtt")) {
                                    if (codec == "subrip") "srt" else codec
                                } else {
                                    "vtt"
                                }
                                subtitles += DiscoverSubtitleTrack(
                                    language = lang,
                                    label = label,
                                    url = "$baseUrl/Videos/$itemId/$mediaSourceId/Subtitles/$idx/Stream.$ext"
                                )
                            }
                        }
                    }
                }
            }

            val qualityLabel = when {
                height >= 2000 -> "4K Direct"
                height >= 1000 -> "1080p Direct"
                height >= 700 -> "720p Direct"
                else -> "${height}p Direct"
            }
            val streamUrl = "$baseUrl/Videos/$itemId/stream.$container?static=true&mediaSourceId=$mediaSourceId"
            results += DiscoverStreamSource(
                id = "jf_${itemId}_$mediaSourceId",
                provider = DiscoverProviderId.ALL_SOURCES,
                serverLabel = "Jellyfin • $serverName",
                qualityLabel = qualityLabel,
                resolutionRank = height,
                transport = StreamTransportType.DIRECT_MP4,
                streamUrl = streamUrl,
                directDownloadUrl = "$baseUrl/Items/$itemId/Download",
                fileSizeBytes = sizeBytes,
                healthScore = 99,
                subtitles = subtitles
            )
        }
        return results
    }

    /**
     * Parses Jellyfin 10.10+ `/MediaSegments/{itemId}` OR IntroSkipper `/Episode/{id}/IntroTimestamps`.
     */
    fun parseJellyfinMediaSegmentsJson(
        itemId: String,
        rawJson: String
    ): List<JellyfinMediaSegment> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("Items")
        if (arr != null) {
            val list = mutableListOf<JellyfinMediaSegment>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val segId = obj.optString("Id").ifBlank { "seg_${itemId}_$i" }
                val segType = JellyfinSegmentType.fromApi(obj.optString("Type"))
                val startTicks = obj.optLong("StartTicks", -1L)
                val endTicks = obj.optLong("EndTicks", -1L)
                if (startTicks >= 0L && endTicks > startTicks) {
                    list += JellyfinMediaSegment(
                        id = segId,
                        itemId = obj.optString("ItemId").ifBlank { itemId },
                        type = segType,
                        startMs = ticksToMs(startTicks),
                        endMs = ticksToMs(endTicks)
                    )
                }
            }
            return list.sortedBy { it.startMs }
        }

        // Fallback IntroSkipper plugin format: IntroStart/IntroEnd seconds
        val introStartSec = root.optDouble("IntroStart", Double.NaN)
        val introEndSec = root.optDouble("IntroEnd", Double.NaN)
        if (!introStartSec.isNaN() && !introEndSec.isNaN() && introEndSec > introStartSec) {
            return listOf(
                JellyfinMediaSegment(
                    id = "intro_$itemId",
                    itemId = itemId,
                    type = JellyfinSegmentType.INTRO,
                    startMs = (introStartSec * 1000.0).toLong(),
                    endMs = (introEndSec * 1000.0).toLong()
                )
            )
        }
        return emptyList()
    }

    /**
     * Parses `POST /Items/{itemId}/PlaybackInfo` response including TranscodingUrl & Trickplay metadata.
     */
    fun parseJellyfinPlaybackInfoJson(
        baseUrl: String,
        itemId: String,
        rawJson: String
    ): JellyfinPlaybackMediaInfo? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val playSessionId = root.optString("PlaySessionId", "")
        val mediaSources = root.optJSONArray("MediaSources")
        val firstSrc = mediaSources?.optJSONObject(0)
        val cleanBase = baseUrl.trimEnd('/')

        val supportsDirectPlay = firstSrc?.optBoolean("SupportsDirectPlay", true) ?: true
        val mediaSourceId = firstSrc?.optString("Id")?.ifBlank { itemId } ?: itemId
        val container = firstSrc?.optString("Container", "mp4")?.lowercase(Locale.ROOT) ?: "mp4"
        val directUrl = "$cleanBase/Videos/$itemId/stream.$container?static=true&mediaSourceId=$mediaSourceId"
        val rawTranscode = firstSrc?.optString("TranscodingUrl")?.trim().orEmpty()
        val hlsUrl = when {
            rawTranscode.startsWith("http://") || rawTranscode.startsWith("https://") -> rawTranscode
            rawTranscode.isNotBlank() -> "$cleanBase/${rawTranscode.trimStart('/')}"
            else -> null
        }

        val trickplay = parseTrickplayObject(root.optJSONObject("Trickplay") ?: firstSrc?.optJSONObject("Trickplay"))

        return JellyfinPlaybackMediaInfo(
            itemId = itemId,
            playSessionId = playSessionId,
            directStreamUrl = directUrl,
            hlsTranscodeUrl = hlsUrl,
            supportsDirectPlay = supportsDirectPlay,
            trickplay = trickplay
        )
    }

    fun parseTrickplayObject(trickplayObj: JSONObject?): JellyfinTrickplayInfo? {
        if (trickplayObj == null) return null
        // Jellyfin nests Trickplay either directly by width key ("320": {...}) or by mediaSourceId -> width key
        val candidateObj = locateTrickplayLeaf(trickplayObj) ?: return null
        val width = candidateObj.optInt("Width", 0)
        val height = candidateObj.optInt("Height", 0)
        if (width <= 0 || height <= 0) return null
        return JellyfinTrickplayInfo(
            width = width,
            height = height,
            tileWidth = candidateObj.optInt("TileWidth", 10).coerceAtLeast(1),
            tileHeight = candidateObj.optInt("TileHeight", 10).coerceAtLeast(1),
            thumbnailCount = candidateObj.optInt("ThumbnailCount", 0).coerceAtLeast(1),
            intervalMs = candidateObj.optInt("Interval", 10_000).coerceAtLeast(1_000)
        )
    }

    private fun locateTrickplayLeaf(obj: JSONObject): JSONObject? {
        if (obj.has("Width") && obj.has("TileWidth")) return obj
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val nested = obj.optJSONObject(k) ?: continue
            locateTrickplayLeaf(nested)?.let { return it }
        }
        return null
    }

    fun parseJellyfinSessionsJson(rawJson: String): List<JellyfinActiveSession> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val sessions = mutableListOf<JellyfinActiveSession>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val sessionId = obj.optString("Id").trim()
            if (sessionId.isBlank()) continue
            val nowPlaying = obj.optJSONObject("NowPlayingItem")
            val playState = obj.optJSONObject("PlayState")
            val npTitle = if (nowPlaying != null) {
                val sName = nowPlaying.optString("SeriesName").trim()
                val name = nowPlaying.optString("Name").trim()
                if (sName.isNotBlank()) "$sName • $name" else name.ifBlank { null }
            } else null

            sessions += JellyfinActiveSession(
                sessionId = sessionId,
                deviceName = obj.optString("DeviceName", "Unknown Device"),
                clientName = obj.optString("Client", "Jellyfin Client"),
                userName = obj.optString("UserName", "User"),
                nowPlayingTitle = npTitle,
                nowPlayingType = nowPlaying?.optString("Type")?.takeIf { it.isNotBlank() },
                positionTicks = playState?.optLong("PositionTicks", 0L) ?: 0L,
                runTimeTicks = nowPlaying?.optLong("RunTimeTicks", 0L) ?: 0L,
                isPaused = playState?.optBoolean("IsPaused", false) ?: false
            )
        }
        return sessions
    }

    fun parseSeanimeCollectionJson(
        config: SelfHostedServerConfig,
        rawJson: String
    ): List<DiscoverItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        val lists = data.optJSONArray("lists") ?: return emptyList()
        val results = mutableListOf<DiscoverItem>()
        val seenIds = hashSetOf<String>()

        for (i in 0 until lists.length()) {
            val listObj = lists.optJSONObject(i) ?: continue
            val entries = listObj.optJSONArray("entries") ?: continue
            for (j in 0 until entries.length()) {
                val entry = entries.optJSONObject(j) ?: continue
                val media = entry.optJSONObject("media") ?: continue
                val mediaId = media.optInt("id", 0).takeIf { it > 0 }?.toString()
                    ?: entry.optInt("mediaId", 0).takeIf { it > 0 }?.toString()
                    ?: continue
                if (!seenIds.add(mediaId)) continue

                val titleObj = media.optJSONObject("title")
                val title = titleObj?.optString("english").takeUnless { it.isNullOrBlank() }
                    ?: titleObj?.optString("userPreferred").takeUnless { it.isNullOrBlank() }
                    ?: titleObj?.optString("romaji").takeUnless { it.isNullOrBlank() }
                    ?: continue

                val coverObj = media.optJSONObject("coverImage")
                val posterUrl = coverObj?.optString("extraLarge").takeUnless { it.isNullOrBlank() }
                    ?: coverObj?.optString("large").takeUnless { it.isNullOrBlank() }
                val backdropUrl = media.optString("bannerImage").takeUnless { it.isBlank() }
                val year = media.optInt("seasonYear", 0).takeIf { it > 1950 }
                val avgScore = media.optInt("averageScore", 0)
                val rating = if (avgScore > 0) avgScore / 10f else null
                val synopsis = media.optString("description")
                    .replace(Regex("<[^>]+>"), "")
                    .trim()
                    .takeIf { it.isNotBlank() }

                val genresArr = media.optJSONArray("genres")
                val genres = buildList {
                    if (genresArr != null) {
                        for (g in 0 until genresArr.length()) {
                            val genre = genresArr.optString(g).trim()
                            if (genre.isNotBlank()) add(genre)
                        }
                    }
                }

                val episodes = mutableListOf<DiscoverEpisode>()
                val epArr = entry.optJSONArray("episodes")
                val cleanBase = config.baseUrl.trimEnd('/')
                if (epArr != null) {
                    for (e in 0 until epArr.length()) {
                        val epObj = epArr.optJSONObject(e) ?: continue
                        val epNum = epObj.optInt("episodeNumber", e + 1).coerceAtLeast(1)
                        val epTitle = epObj.optString("displayTitle")
                            .ifBlank { epObj.optString("episodeTitle", "Episode $epNum") }
                        val fileObj = epObj.optJSONObject("localFile")
                        val localPath = fileObj?.optString("path")?.trim().orEmpty()
                        val directStreamFallback = if (localPath.isNotBlank() && !localPath.startsWith("http://") && !localPath.startsWith("https://")) {
                            val encPath = java.net.URLEncoder.encode(localPath, "UTF-8")
                            "$cleanBase/api/v1/mediastream/direct?path=$encPath"
                        } else {
                            localPath.takeIf { it.startsWith("http://") || it.startsWith("https://") }
                        }
                        val streamUrl = epObj.optString("streamUrl").takeIf { it.isNotBlank() }
                            ?: directStreamFallback
                        val epMeta = epObj.optJSONObject("episodeMetadata")
                        episodes += DiscoverEpisode(
                            episodeNumber = epNum,
                            seasonNumber = 1,
                            title = epTitle,
                            synopsis = epMeta?.optString("summary")?.takeIf { it.isNotBlank() },
                            thumbnailUrl = epMeta?.optString("image")?.takeIf { it.isNotBlank() },
                            streamUrl = streamUrl
                        )
                    }
                }

                val listData = entry.optJSONObject("listData")
                val listProgress = listData?.optInt("progress", 0) ?: 0
                val listStatus = SeanimeAniListStatus.fromApi(listData?.optString("status"))
                val progressBadge = when {
                    listStatus != null && listProgress > 0 -> "${listStatus.label} • Ep $listProgress"
                    listStatus != null -> listStatus.label
                    else -> null
                }
                val fullLicense = listOfNotNull("Seanime", config.displayName, progressBadge).joinToString(" • ")

                results += DiscoverItem(
                    id = "seanime:${config.id}:anilist_$mediaId",
                    canonicalKey = "seanime_${config.id}_$mediaId",
                    title = title,
                    year = year,
                    category = DiscoverCategory.ANIME,
                    isSeries = true,
                    isAnime = true,
                    licenseLabel = fullLicense,
                    rating = rating,
                    genres = genres.ifEmpty { listOf("Anime") },
                    synopsis = synopsis,
                    posterUrl = posterUrl,
                    backdropUrl = backdropUrl ?: posterUrl,
                    metadataSource = MetadataSourceType.NATIVE,
                    metadataConfidence = 1.0f,
                    seasons = if (episodes.isNotEmpty()) {
                        listOf(DiscoverSeason(seasonNumber = 1, title = "Season 1", episodes = episodes))
                    } else emptyList(),
                    isDetailEnriched = true
                )
            }
        }
        return results
    }

    fun parseSeerrDiscoverJson(rawJson: String): List<SeerrDiscoverItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("results") ?: return emptyList()
        val items = mutableListOf<SeerrDiscoverItem>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val tmdbId = obj.optInt("id", 0)
            if (tmdbId <= 0) continue
            val mediaType = obj.optString("mediaType", "movie").lowercase(Locale.ROOT)
            if (mediaType != "movie" && mediaType != "tv") continue
            val title = obj.optString("title").ifBlank { obj.optString("name") }.trim()
            if (title.isBlank()) continue

            val releaseDate = obj.optString("releaseDate").ifBlank { obj.optString("firstAirDate") }
            val year = releaseDate.take(4).toIntOrNull()?.takeIf { it > 1900 }
            val posterPath = obj.optString("posterPath").takeIf { it.isNotBlank() && it != "null" }
            val backdropPath = obj.optString("backdropPath").takeIf { it.isNotBlank() && it != "null" }
            val voteAvg = obj.optDouble("voteAverage", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }?.toFloat()
            val mediaInfo = obj.optJSONObject("mediaInfo")
            val mediaStatus = mediaInfo?.optInt("status", 1) ?: 1

            items += SeerrDiscoverItem(
                tmdbId = tmdbId,
                mediaType = mediaType,
                title = title,
                year = year,
                overview = obj.optString("overview", "").trim(),
                posterUrl = posterPath?.let { "https://image.tmdb.org/t/p/w500$it" },
                backdropUrl = backdropPath?.let { "https://image.tmdb.org/t/p/w780$it" },
                rating = voteAvg,
                mediaStatus = mediaStatus
            )
        }
        return items
    }

    fun parseSeerrRequestJson(rawJson: String): SeerrRequestResult? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val reqId = obj.optInt("id", 0)
        val media = obj.optJSONObject("media")
        val mediaId = media?.optInt("tmdbId", 0) ?: obj.optInt("mediaId", 0)
        val mediaType = obj.optString("type").ifBlank { media?.optString("mediaType") ?: "movie" }
        val statusCode = obj.optInt("status", 1)
        val statusLabel = when (statusCode) {
            2 -> "Approved"
            3 -> "Declined"
            else -> "Pending Approval"
        }
        return SeerrRequestResult(
            requestId = reqId,
            mediaId = mediaId,
            mediaType = mediaType,
            statusLabel = statusLabel
        )
    }

    fun SeerrDiscoverItem.toDiscoverItem(server: SelfHostedServerConfig): DiscoverItem {
        val isSeries = mediaType == "tv"
        return DiscoverItem(
            id = "seerr:${server.id}:$mediaType:$tmdbId",
            canonicalKey = "tmdb_${mediaType}_$tmdbId",
            title = title,
            year = year,
            category = if (isSeries) DiscoverCategory.WEB_SERIES else DiscoverCategory.MOVIES,
            isSeries = isSeries,
            isAnime = false,
            licenseLabel = "Jellyseerr • $statusBadge",
            rating = rating,
            genres = listOf("Jellyseerr", statusBadge),
            synopsis = overview.takeIf { it.isNotBlank() },
            posterUrl = posterUrl,
            backdropUrl = backdropUrl ?: posterUrl,
            metadataSource = MetadataSourceType.TMDB,
            metadataConfidence = 0.96f,
            isDetailEnriched = false
        )
    }
}
