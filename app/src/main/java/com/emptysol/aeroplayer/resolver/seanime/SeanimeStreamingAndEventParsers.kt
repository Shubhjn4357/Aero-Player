package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.discover.DiscoverSubtitleTrack
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin JSON parsers for Seanime online streaming, torrent search,
 * auto-downloader queue, Nakama watch party, and WebSocket live events.
 */
object SeanimeStreamingAndEventParsers {

    fun parseOnlineStreamProvidersJson(rawJson: String): List<SeanimeOnlineStreamProvider> {
        val arr = SeanimeLibraryAndStatsParsers.extractArray(rawJson) ?: return emptyList()
        val out = mutableListOf<SeanimeOnlineStreamProvider>()
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val id = obj.optString("id").trim()
            val name = obj.optString("name", id).trim()
            if (id.isBlank()) continue
            val settings = obj.optJSONObject("settings")
            out += SeanimeOnlineStreamProvider(
                id = id,
                name = name.ifBlank { id },
                supportsDub = settings?.optBoolean("supportsDub", false)
                    ?: obj.optBoolean("supportsDub", false)
            )
        }
        return out
    }

    fun parseOnlineStreamEpisodesJson(rawJson: String): List<SeanimeOnlineStreamEpisode> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        val arr = data.optJSONArray("episodes") ?: return emptyList()
        val out = mutableListOf<SeanimeOnlineStreamEpisode>()
        for (i in 0 until arr.length()) {
            val ep = arr.optJSONObject(i) ?: continue
            val num = ep.optInt("number", i + 1).coerceAtLeast(1)
            val meta = ep.optJSONObject("metadata")
            val isFiller = ep.optBoolean("isFiller", false) ||
                meta?.optJSONObject("episodeMetadata")?.optBoolean("isFiller", false) == true
            out += SeanimeOnlineStreamEpisode(
                number = num,
                title = ep.optString("title", "").ifBlank { "Episode $num" },
                url = ep.optString("url", ""),
                isFiller = isFiller
            )
        }
        return out.sortedBy { it.number }
    }

    fun parseOnlineStreamSourcesJson(rawJson: String): List<SeanimeOnlineStreamSource> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        val arr = data.optJSONArray("videoSources") ?: return emptyList()
        val out = mutableListOf<SeanimeOnlineStreamSource>()
        for (i in 0 until arr.length()) {
            val src = arr.optJSONObject(i) ?: continue
            val url = src.optString("url").trim()
            if (url.isBlank()) continue
            val headers = buildMap {
                src.optJSONObject("headers")?.let { hObj ->
                    val keys = hObj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = hObj.optString(k, "")
                        if (v.isNotBlank()) put(k, v)
                    }
                }
            }
            val subs = buildList {
                val subArr = src.optJSONArray("subtitles")
                if (subArr != null) {
                    for (s in 0 until subArr.length()) {
                        val sObj = subArr.optJSONObject(s) ?: continue
                        val sUrl = sObj.optString("url").trim()
                        if (sUrl.isBlank()) continue
                        val lang = sObj.optString("language", "en").ifBlank { "en" }
                        add(DiscoverSubtitleTrack(language = lang, label = lang.uppercase(), url = sUrl))
                    }
                }
            }
            val typeStr = src.optString("type", "")
            out += SeanimeOnlineStreamSource(
                server = src.optString("server", "Online Mirror"),
                quality = src.optString("quality", "Auto").ifBlank { "Auto" },
                url = url,
                isM3u8 = typeStr.equals("m3u8", ignoreCase = true) || url.contains(".m3u8", ignoreCase = true),
                headers = headers,
                subtitles = subs
            )
        }
        return out
    }

    fun parseTorrentSearchJson(rawJson: String): List<SeanimeTorrentCandidate> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val data = root.optJSONObject("data") ?: root
        val arr = data.optJSONArray("torrents") ?: return emptyList()
        val instantMap = data.optJSONObject("debridInstantAvailability")
        val out = mutableListOf<SeanimeTorrentCandidate>()
        for (i in 0 until arr.length()) {
            val t = arr.optJSONObject(i) ?: continue
            val name = t.optString("name").trim()
            if (name.isBlank()) continue
            val infoHash = t.optString("infoHash", "").trim()
            val isCached = infoHash.isNotBlank() && instantMap?.has(infoHash) == true
            out += SeanimeTorrentCandidate(
                name = name,
                provider = t.optString("provider", ""),
                infoHash = infoHash,
                magnetLink = t.optString("magnetLink", ""),
                downloadUrl = t.optString("downloadUrl", ""),
                sizeBytes = t.optLong("size", 0L),
                formattedSize = t.optString("formattedSize", ""),
                seeders = t.optInt("seeders", 0),
                leechers = t.optInt("leechers", 0),
                resolution = t.optString("resolution", ""),
                releaseGroup = t.optString("releaseGroup", ""),
                isBatch = t.optBoolean("isBatch", false),
                isBestRelease = t.optBoolean("isBestRelease", false),
                isInstantDebridCached = isCached
            )
        }
        return out
    }

    fun parseAutoDownloaderItemsJson(rawJson: String): List<SeanimeAutoDownloaderItem> {
        val arr = SeanimeLibraryAndStatsParsers.extractArray(rawJson) ?: return emptyList()
        val out = mutableListOf<SeanimeAutoDownloaderItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("torrentName").ifBlank { continue }
            out += SeanimeAutoDownloaderItem(
                dbId = o.optInt("id", o.optInt("dbId", i)),
                ruleId = o.optInt("ruleId", 0),
                mediaId = o.optInt("mediaId", 0),
                episode = o.optInt("episode", 1),
                torrentName = name,
                magnetLink = o.optString("magnetLink", ""),
                downloaded = o.optBoolean("downloaded", false),
                isDelayed = o.optBoolean("isDelayed", false)
            )
        }
        return out
    }

    fun parseAutoSelectProfileJson(rawJson: String): SeanimeAutoSelectProfile? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val data = root.optJSONObject("data") ?: root
        if (data.length() == 0) return null
        return SeanimeAutoSelectProfile(
            dbId = data.optInt("dbId", 0),
            providers = readStringList(data.optJSONArray("providers")),
            releaseGroups = readStringList(data.optJSONArray("releaseGroups")),
            resolutions = readStringList(data.optJSONArray("resolutions")).ifEmpty { listOf("1080p", "720p") },
            excludeTerms = readStringList(data.optJSONArray("excludeTerms")),
            preferBatch = data.optBoolean("preferBatch", false),
            minSeeders = data.optInt("minSeeders", 1),
            minSize = data.optString("minSize", ""),
            maxSize = data.optString("maxSize", "")
        )
    }

    fun parseNakamaRoomsJson(rawJson: String): List<SeanimeNakamaRoom> {
        val arr = SeanimeLibraryAndStatsParsers.extractArray(rawJson) ?: return emptyList()
        val out = mutableListOf<SeanimeNakamaRoom>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "").ifBlank { continue }
            out += SeanimeNakamaRoom(
                id = id,
                hostUsername = o.optString("hostUsername", "Host"),
                peerCount = o.optInt("peerCount", 0),
                isProtected = o.optBoolean("isProtected", false)
            )
        }
        return out
    }

    fun parseWebSocketEventJson(rawJson: String): SeanimeServerEvent? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val type = obj.optString("type", "").trim()
        if (type.isBlank()) return null
        val payloadObj = obj.optJSONObject("payload")
        val payloadStr = if (payloadObj == null) obj.optString("payload", "") else ""

        return when (type) {
            "scan-progress" -> SeanimeServerEvent.ScanProgress(
                percentage = payloadObj?.optInt("progress", 0) ?: obj.optInt("payload", 0),
                message = payloadObj?.optString("message", "Scanning library...") ?: "Scanning library..."
            )
            "scan-status" -> SeanimeServerEvent.ScanStatus(payloadStr.ifBlank { "Scanning" })
            "active-torrent-count-updated" -> SeanimeServerEvent.ActiveTorrentCount(
                payloadObj?.optInt("count", 0) ?: obj.optInt("payload", 0)
            )
            "torrentstream-state", "debrid-stream-state" -> SeanimeServerEvent.StreamStatus(
                source = if (type.startsWith("debrid")) "Debrid" else "Torrent",
                message = payloadObj?.optString("state", payloadStr).orEmpty().ifBlank { "Preparing stream" },
                isReady = payloadObj?.optString("state")?.equals("ready", ignoreCase = true) == true
            )
            "info-toast", "success-toast", "warning-toast", "error-toast" -> SeanimeServerEvent.ToastMessage(
                level = type.removeSuffix("-toast"),
                message = payloadStr.ifBlank { payloadObj?.optString("message", "").orEmpty() }
            )
            "nakama-watch-party-state" -> {
                val curMedia = payloadObj?.optJSONObject("currentMedia")
                val peers = payloadObj?.optJSONArray("peers")?.length() ?: 0
                SeanimeServerEvent.WatchPartyUpdated(
                    SeanimeNakamaWatchPartyState(
                        active = curMedia != null || peers > 0,
                        mediaId = curMedia?.optInt("mediaId", 0) ?: 0,
                        mediaTitle = curMedia?.optString("title", "Watch Party").orEmpty(),
                        episodeNumber = curMedia?.optInt("episodeNumber", 1) ?: 1,
                        isPaused = payloadObj?.optBoolean("isPaused", false) ?: false,
                        currentTimeSec = payloadObj?.optDouble("timestamp", 0.0) ?: 0.0,
                        peerCount = peers
                    )
                )
            }
            "nakama-watch-party-chat-message" -> SeanimeServerEvent.WatchPartyChat(
                SeanimeNakamaChatMessage(
                    sender = payloadObj?.optString("username", "Peer").orEmpty(),
                    message = payloadObj?.optString("message", "").orEmpty(),
                    timestamp = payloadObj?.optString("timestamp", "").orEmpty()
                )
            )
            else -> SeanimeServerEvent.GenericEvent(type = type, summary = payloadStr)
        }
    }

    private fun readStringList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                arr.optString(i).trim().takeIf { it.isNotBlank() }?.let(::add)
            }
        }
    }
}
