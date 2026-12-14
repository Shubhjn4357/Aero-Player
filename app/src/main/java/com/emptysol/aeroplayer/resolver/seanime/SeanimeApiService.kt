package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.resolver.SelfHostedServerClient
import com.emptysol.aeroplayer.resolver.SelfHostedServerConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native OkHttp client for Seanime library, continuity, playlists, schedule,
 * AniList stats, scan summaries, file tree explorer, filler, and InSight endpoints.
 */
class SeanimeApiService(
    private val httpClient: OkHttpClient = SelfHostedServerClient.defaultHttpClient()
) {
    private val jsonMediaType = "application/json; charset=utf-8".toMediaType()

    suspend fun fetchContinuityHistory(config: SelfHostedServerConfig): Result<List<SeanimeContinuityItem>> =
        getAndParse(config, "/api/v1/continuity/history") { body ->
            SeanimeLibraryAndStatsParsers.parseContinuityHistoryJson(body)
        }

    suspend fun fetchContinuityItem(config: SelfHostedServerConfig, mediaId: Int): Result<SeanimeContinuityItem?> =
        getAndParse(config, "/api/v1/continuity/item/$mediaId") { body ->
            SeanimeLibraryAndStatsParsers.parseContinuityItemJson(body)
        }

    suspend fun fetchPlaylists(config: SelfHostedServerConfig): Result<List<SeanimePlaylist>> =
        getAndParse(config, "/api/v1/playlists") { body ->
            SeanimeLibraryAndStatsParsers.parsePlaylistsJson(body)
        }

    suspend fun fetchPlaylistEpisodes(
        config: SelfHostedServerConfig,
        mediaId: Int
    ): Result<List<SeanimePlaylistEpisode>> =
        getAndParse(config, "/api/v1/playlist/episodes/$mediaId") { body ->
            SeanimeLibraryAndStatsParsers.parsePlaylistEpisodesJson(body)
        }

    suspend fun createPlaylist(
        config: SelfHostedServerConfig,
        name: String,
        episodes: List<SeanimePlaylistEpisode> = emptyList()
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val epArr = JSONArray().apply {
            episodes.forEach { ep ->
                put(
                    JSONObject()
                        .put("isCompleted", ep.isCompleted)
                        .put("watchType", ep.watchType.apiValue)
                        .put(
                            "episode",
                            JSONObject()
                                .put("episodeNumber", ep.episodeNumber)
                                .put("displayTitle", ep.displayTitle)
                                .put("episodeTitle", ep.episodeTitle)
                        )
                )
            }
        }
        val payload = JSONObject().put("name", name).put("episodes", epArr)
        executeWrite(safe, "POST", "/api/v1/playlist", payload.toString())
    }

    suspend fun deletePlaylist(config: SelfHostedServerConfig, dbId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        executeWrite(safe, "DELETE", "/api/v1/playlist", JSONObject().put("dbId", dbId).toString())
    }

    suspend fun fetchUpcomingEpisodes(config: SelfHostedServerConfig): Result<List<SeanimeUpcomingEpisode>> =
        getAndParse(config, "/api/v1/library/upcoming-episodes") { body ->
            SeanimeLibraryAndStatsParsers.parseUpcomingEpisodesJson(body)
        }

    suspend fun fetchMissedSequels(config: SelfHostedServerConfig): Result<List<SeanimeMissedSequel>> =
        getAndParse(config, "/api/v1/anilist/list-missed-sequels") { body ->
            SeanimeLibraryAndStatsParsers.parseMissedSequelsJson(body)
        }

    suspend fun fetchAniListStats(config: SelfHostedServerConfig): Result<SeanimeAniListStats?> =
        getAndParse(config, "/api/v1/anilist/stats") { body ->
            SeanimeLibraryAndStatsParsers.parseAniListStatsJson(body)
        }

    suspend fun fetchScanSummaries(config: SelfHostedServerConfig): Result<List<SeanimeScanSummary>> =
        getAndParse(config, "/api/v1/library/scan-summaries") { body ->
            SeanimeLibraryAndStatsParsers.parseScanSummariesJson(body)
        }

    suspend fun fetchFileTree(config: SelfHostedServerConfig): Result<SeanimeFileTreeNode?> =
        getAndParse(config, "/api/v1/library/explorer/file-tree") { body ->
            SeanimeLibraryAndStatsParsers.parseFileTreeJson(body)
        }

    suspend fun populateFillerData(config: SelfHostedServerConfig, mediaId: Int): Result<Unit> = withContext(Dispatchers.IO) {
        val safe = validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        executeWrite(safe, "POST", "/api/v1/metadata-provider/filler", JSONObject().put("mediaId", mediaId).toString())
    }

    suspend fun fetchInSightCharacter(
        config: SelfHostedServerConfig,
        malId: Int
    ): Result<SeanimeInSightCharacterDetails?> =
        getAndParse(config, "/api/v1/videocore/insight/character/$malId") { body ->
            SeanimeLibraryAndStatsParsers.parseInSightCharacterDetailsJson(body)
        }

    internal suspend fun <T> getAndParse(
        config: SelfHostedServerConfig,
        path: String,
        parser: (String) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        val safe = validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val headers = SelfHostedServerClient.buildSeanimeHeaders(safe)
        runCatching {
            val req = Request.Builder()
                .url("${safe.baseUrl}$path")
                .header("Accept", "application/json")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Request failed (HTTP ${resp.code})")
                parser(resp.body?.string().orEmpty())
            }
        }
    }

    internal suspend fun <T> postAndParse(
        config: SelfHostedServerConfig,
        path: String,
        jsonBody: String,
        parser: (String) -> T
    ): Result<T> = withContext(Dispatchers.IO) {
        val safe = validated(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val headers = SelfHostedServerClient.buildSeanimeHeaders(safe)
        runCatching {
            val req = Request.Builder()
                .url("${safe.baseUrl}$path")
                .header("Accept", "application/json")
                .apply { headers.forEach { (k, v) -> header(k, v) } }
                .post(jsonBody.toRequestBody(jsonMediaType))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Request failed (HTTP ${resp.code})")
                parser(resp.body?.string().orEmpty())
            }
        }
    }

    internal fun executeWrite(
        safeConfig: SelfHostedServerConfig,
        method: String,
        path: String,
        jsonBody: String
    ): Result<Unit> = runCatching {
        val headers = SelfHostedServerClient.buildSeanimeHeaders(safeConfig)
        val body = jsonBody.toRequestBody(jsonMediaType)
        val reqBuilder = Request.Builder()
            .url("${safeConfig.baseUrl}$path")
            .header("Accept", "application/json")
            .apply { headers.forEach { (k, v) -> header(k, v) } }
        when (method.uppercase()) {
            "POST" -> reqBuilder.post(body)
            "PATCH" -> reqBuilder.patch(body)
            "DELETE" -> reqBuilder.delete(body)
            else -> reqBuilder.post(body)
        }
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Server request failed (HTTP ${resp.code})")
        }
    }

    internal fun validated(config: SelfHostedServerConfig): SelfHostedServerConfig? {
        val validation = SourceUrlValidator.validateSelfHostedServerUrl(config.baseUrl)
        if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) return null
        return config.copy(baseUrl = validation.normalizedUrl.trimEnd('/'))
    }
}
