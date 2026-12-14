package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.resolver.SelfHostedServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/**
 * Seanime streaming, torrent search/stream, auto-downloader, auto-select,
 * manga download/search, and Nakama watch-party API operations.
 */
class SeanimeStreamingApiService(
    private val api: SeanimeApiService = SeanimeApiService()
) {
    suspend fun fetchOnlineStreamProviders(config: SelfHostedServerConfig): Result<List<SeanimeOnlineStreamProvider>> =
        api.getAndParse(config, "/api/v1/extensions/list/onlinestream-provider") { body ->
            SeanimeStreamingAndEventParsers.parseOnlineStreamProvidersJson(body)
        }

    suspend fun fetchOnlineStreamEpisodes(
        config: SelfHostedServerConfig,
        mediaId: Int,
        provider: String = "",
        dubbed: Boolean = false
    ): Result<List<SeanimeOnlineStreamEpisode>> {
        val body = JSONObject()
            .put("mediaId", mediaId)
            .put("dubbed", dubbed)
            .apply { if (provider.isNotBlank()) put("provider", provider) }
        return api.postAndParse(config, "/api/v1/onlinestream/episode-list", body.toString()) { raw ->
            SeanimeStreamingAndEventParsers.parseOnlineStreamEpisodesJson(raw)
        }
    }

    suspend fun fetchOnlineStreamSources(
        config: SelfHostedServerConfig,
        mediaId: Int,
        episodeNumber: Int,
        provider: String,
        dubbed: Boolean = false
    ): Result<List<SeanimeOnlineStreamSource>> {
        val body = JSONObject()
            .put("mediaId", mediaId)
            .put("episodeNumber", episodeNumber)
            .put("provider", provider)
            .put("dubbed", dubbed)
        return api.postAndParse(config, "/api/v1/onlinestream/episode-source", body.toString()) { raw ->
            SeanimeStreamingAndEventParsers.parseOnlineStreamSourcesJson(raw)
        }
    }

    suspend fun searchTorrents(
        config: SelfHostedServerConfig,
        query: String,
        episodeNumber: Int = 0,
        resolution: String = "",
        batch: Boolean = false
    ): Result<List<SeanimeTorrentCandidate>> {
        val body = JSONObject()
            .put("type", if (episodeNumber > 0) "smart" else "simple")
            .put("query", query)
            .put("episodeNumber", episodeNumber)
            .put("batch", batch)
            .apply { if (resolution.isNotBlank()) put("resolution", resolution) }
        return api.postAndParse(config, "/api/v1/torrent/search", body.toString()) { raw ->
            SeanimeStreamingAndEventParsers.parseTorrentSearchJson(raw)
        }
    }

    suspend fun startTorrentStream(
        config: SelfHostedServerConfig,
        mediaId: Int,
        episodeNumber: Int,
        autoSelect: Boolean = true,
        candidate: SeanimeTorrentCandidate? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val payload = JSONObject()
            .put("mediaId", mediaId)
            .put("episodeNumber", episodeNumber)
            .put("aniDBEpisode", episodeNumber.toString())
            .put("autoSelect", autoSelect)
            .put("playbackType", "default")
        if (candidate != null && !autoSelect) {
            payload.put(
                "torrent",
                JSONObject()
                    .put("name", candidate.name)
                    .put("provider", candidate.provider)
                    .put("infoHash", candidate.infoHash)
                    .put("magnetLink", candidate.magnetLink)
                    .put("downloadUrl", candidate.downloadUrl)
                    .put("size", candidate.sizeBytes)
                    .put("seeders", candidate.seeders)
            )
        }
        api.executeWrite(safe, "POST", "/api/v1/torrentstream/start", payload.toString())
    }

    suspend fun stopTorrentStream(config: SelfHostedServerConfig): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        api.executeWrite(safe, "POST", "/api/v1/torrentstream/stop", "{}")
    }

    suspend fun performTorrentClientAction(
        config: SelfHostedServerConfig,
        hash: String,
        action: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val payload = JSONObject().put("hash", hash).put("action", action)
        api.executeWrite(safe, "POST", "/api/v1/torrent-client/action", payload.toString())
    }

    suspend fun runAutoDownloader(config: SelfHostedServerConfig): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        api.executeWrite(safe, "POST", "/api/v1/auto-downloader/run", "{}")
    }

    suspend fun fetchAutoDownloaderItems(config: SelfHostedServerConfig): Result<List<SeanimeAutoDownloaderItem>> =
        api.getAndParse(config, "/api/v1/auto-downloader/items") { raw ->
            SeanimeStreamingAndEventParsers.parseAutoDownloaderItemsJson(raw)
        }

    suspend fun deleteAutoDownloaderRule(config: SelfHostedServerConfig, ruleId: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
            api.executeWrite(safe, "DELETE", "/api/v1/auto-downloader/rule/$ruleId", "{}")
        }

    suspend fun fetchAutoSelectProfile(config: SelfHostedServerConfig): Result<SeanimeAutoSelectProfile?> =
        api.getAndParse(config, "/api/v1/auto-select/profile") { raw ->
            SeanimeStreamingAndEventParsers.parseAutoSelectProfileJson(raw)
        }

    suspend fun saveAutoSelectProfile(
        config: SelfHostedServerConfig,
        profile: SeanimeAutoSelectProfile
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val pObj = JSONObject()
            .put("dbId", profile.dbId)
            .put("providers", JSONArray(profile.providers))
            .put("releaseGroups", JSONArray(profile.releaseGroups))
            .put("resolutions", JSONArray(profile.resolutions))
            .put("excludeTerms", JSONArray(profile.excludeTerms))
            .put("preferBatch", profile.preferBatch)
            .put("minSeeders", profile.minSeeders)
            .put("minSize", profile.minSize)
            .put("maxSize", profile.maxSize)
        api.executeWrite(safe, "POST", "/api/v1/auto-select/profile", JSONObject().put("profile", pObj).toString())
    }

    suspend fun downloadMangaChapters(
        config: SelfHostedServerConfig,
        mediaId: Int,
        provider: String,
        chapterIds: List<String>
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val payload = JSONObject()
            .put("mediaId", mediaId)
            .put("provider", provider)
            .put("chapterIds", JSONArray(chapterIds))
        api.executeWrite(safe, "POST", "/api/v1/manga/download-chapters", payload.toString())
    }

    suspend fun fetchNakamaAvailableRooms(config: SelfHostedServerConfig): Result<List<SeanimeNakamaRoom>> =
        api.getAndParse(config, "/api/v1/nakama/room/available") { raw ->
            SeanimeStreamingAndEventParsers.parseNakamaRoomsJson(raw)
        }

    suspend fun createAndJoinNakamaRoom(config: SelfHostedServerConfig): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        api.executeWrite(safe, "POST", "/api/v1/nakama/room/create", "{}")
    }

    suspend fun joinNakamaWatchParty(config: SelfHostedServerConfig, clientId: String = "aero-android"): Result<Unit> =
        withContext(Dispatchers.IO) {
            val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
            api.executeWrite(safe, "POST", "/api/v1/nakama/watch-party/join", JSONObject().put("clientId", clientId).toString())
        }

    suspend fun leaveNakamaWatchParty(config: SelfHostedServerConfig): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        api.executeWrite(safe, "POST", "/api/v1/nakama/watch-party/leave", "{}")
    }

    suspend fun sendNakamaChatMessage(config: SelfHostedServerConfig, message: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            val safe = api.validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
            api.executeWrite(safe, "POST", "/api/v1/nakama/watch-party/chat", JSONObject().put("message", message).toString())
        }
}
