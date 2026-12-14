package com.emptysol.aeroplayer.resolver

import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.discover.*
import com.emptysol.aeroplayer.player.StreamHeaderRegistry
import com.emptysol.aeroplayer.resolver.JellyfinJsonParsers.toDiscoverItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

/**
 * Self-Hosted Personal Media Server client supporting:
 * 1. Jellyfin REST API (`jellyfin/jellyfin`, `jellyfin-android`, `Findroid`, `Streamyfin` parity):
 *    - API Key, Username/Password, and Quick Connect PIN pairing
 *    - Personalized Resume, Next Up, Latest Media, User Views & full Movies/Series/Anime libraries
 *    - PlaybackInfo (Direct Play + HLS Transcode fallback + Trickplay metadata)
 *    - MediaSegments (Intro / Outro / Recap Skip)
 *    - Active Sessions & Playback Progress / Watched Status Sync
 * 2. Seanime REST API (Status check + Anime library collection browsing)
 * 3. Jellyseerr / Overseerr REST API (`Streamyfin` Seerr discovery & request submission)
 *
 * Security:
 * - All URLs validated via [SourceUrlValidator.validateSelfHostedServerUrl] (blocks cloud metadata & non-HTTP schemes).
 * - Raw passwords are sent only in the auth POST body and discarded immediately; never stored or logged.
 * - Auth tokens are attached via [StreamHeaderRegistry] on playback rather than leaked in logs.
 */
class SelfHostedServerClient(
    private val httpClient: OkHttpClient = defaultHttpClient()
) {
    suspend fun connectAndAuthenticate(
        serverType: SelfHostedServerType,
        rawBaseUrl: String,
        displayName: String,
        apiKey: String = "",
        username: String = "",
        password: String = ""
    ): Result<SelfHostedServerConfig> = withContext(Dispatchers.IO) {
        val validation = SourceUrlValidator.validateSelfHostedServerUrl(rawBaseUrl)
        if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException(validation.reason ?: "Invalid self-hosted server URL")
            )
        }
        val baseUrl = validation.normalizedUrl.trimEnd('/')
        val cleanApiKey = apiKey.trim()
        val cleanUsername = username.trim()

        runCatching {
            when (serverType) {
                SelfHostedServerType.JELLYFIN -> connectJellyfin(
                    baseUrl = baseUrl,
                    displayName = displayName.trim(),
                    apiKey = cleanApiKey,
                    username = cleanUsername,
                    password = password
                )
                SelfHostedServerType.SEANIME -> connectSeanime(
                    baseUrl = baseUrl,
                    displayName = displayName.trim(),
                    apiKey = cleanApiKey
                )
                SelfHostedServerType.JELLYSEERR -> connectSeerr(
                    baseUrl = baseUrl,
                    displayName = displayName.trim(),
                    apiKey = cleanApiKey
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // Jellyfin Quick Connect Pairing (jellyfin/jellyfin, Findroid, Streamyfin)
    // -------------------------------------------------------------------------

    suspend fun initiateQuickConnect(rawBaseUrl: String): Result<JellyfinQuickConnectSession> =
        withContext(Dispatchers.IO) {
            val validation = SourceUrlValidator.validateSelfHostedServerUrl(rawBaseUrl)
            if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException(validation.reason ?: "Invalid Jellyfin server URL")
                )
            }
            val baseUrl = validation.normalizedUrl.trimEnd('/')
            val authHeader = buildJellyfinAuthHeader()
            runCatching {
                val checkReq = Request.Builder()
                    .url("$baseUrl/QuickConnect/Enabled")
                    .header("Accept", "application/json")
                    .header("X-Emby-Authorization", authHeader)
                    .get()
                    .build()
                httpClient.newCall(checkReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val enabled = resp.body?.string()?.trim()?.equals("true", ignoreCase = true) ?: true
                        if (!enabled) error("Quick Connect is disabled on this Jellyfin server.")
                    }
                }

                val initReq = Request.Builder()
                    .url("$baseUrl/QuickConnect/Initiate")
                    .header("Accept", "application/json")
                    .header("X-Emby-Authorization", authHeader)
                    .post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(initReq).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Unable to initiate Quick Connect (HTTP ${resp.code})")
                    }
                    JellyfinJsonParsers.parseQuickConnectJson(resp.body?.string().orEmpty())
                        ?: error("Invalid Quick Connect response from Jellyfin")
                }
            }
        }

    suspend fun completeQuickConnectSignIn(
        rawBaseUrl: String,
        secret: String,
        displayName: String = ""
    ): Result<SelfHostedServerConfig> = withContext(Dispatchers.IO) {
        val validation = SourceUrlValidator.validateSelfHostedServerUrl(rawBaseUrl)
        if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException(validation.reason ?: "Invalid Jellyfin server URL")
            )
        }
        val baseUrl = validation.normalizedUrl.trimEnd('/')
        val cleanSecret = secret.trim()
        if (cleanSecret.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Missing Quick Connect secret"))
        }
        val deviceId = "aero-android-${UUID.randomUUID().toString().take(8)}"
        val authHeader = buildJellyfinAuthHeader(deviceId = deviceId)

        runCatching {
            val pollUrl = "$baseUrl/QuickConnect/Connect?secret=${URLEncoder.encode(cleanSecret, "UTF-8")}"
            val pollReq = Request.Builder()
                .url(pollUrl)
                .header("Accept", "application/json")
                .header("X-Emby-Authorization", authHeader)
                .get()
                .build()
            httpClient.newCall(pollReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Quick Connect check failed (HTTP ${resp.code})")
                }
                val session = JellyfinJsonParsers.parseQuickConnectJson(resp.body?.string().orEmpty())
                if (session == null || !session.authenticated) {
                    error("Code not authorized yet. Approve the code inside your Jellyfin Dashboard first.")
                }
            }

            val authBody = JSONObject().put("Secret", cleanSecret).toString()
            val authReq = Request.Builder()
                .url("$baseUrl/Users/AuthenticateWithQuickConnect")
                .header("Accept", "application/json")
                .header("X-Emby-Authorization", authHeader)
                .post(authBody.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val (token, userId) = httpClient.newCall(authReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Quick Connect token exchange failed (HTTP ${resp.code})")
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                val tok = json.optString("AccessToken", "")
                val uId = json.optJSONObject("User")?.optString("Id", "").orEmpty()
                if (tok.isBlank()) error("Jellyfin did not return an access token")
                tok to uId
            }

            var serverName = displayName.trim()
            var serverVersion = ""
            val infoReq = Request.Builder()
                .url("$baseUrl/System/Info/Public")
                .header("Accept", "application/json")
                .get()
                .build()
            runCatching {
                httpClient.newCall(infoReq).execute().use { resp ->
                    if (resp.isSuccessful) {
                        val json = JSONObject(resp.body?.string().orEmpty())
                        if (serverName.isBlank()) {
                            serverName = json.optString("ServerName").ifBlank { "My Jellyfin Server" }
                        }
                        serverVersion = json.optString("Version", "")
                    }
                }
            }

            SelfHostedServerConfig(
                id = "srv_${UUID.randomUUID().toString().take(10)}",
                displayName = serverName.ifBlank { "My Jellyfin Server" },
                serverType = SelfHostedServerType.JELLYFIN,
                baseUrl = baseUrl,
                userId = userId,
                accessToken = token,
                enabled = true,
                serverVersion = serverVersion,
                lastStatusMessage = if (serverVersion.isNotBlank()) {
                    "Quick Connect • Jellyfin $serverVersion"
                } else {
                    "Quick Connect • Connected"
                }
            )
        }
    }

    private fun connectJellyfin(
        baseUrl: String,
        displayName: String,
        apiKey: String,
        username: String,
        password: String
    ): SelfHostedServerConfig {
        val deviceId = "aero-android-${UUID.randomUUID().toString().take(8)}"
        val authHeader = buildJellyfinAuthHeader(deviceId = deviceId)

        var detectedName = displayName
        var detectedVersion = ""
        val publicReq = Request.Builder()
            .url("$baseUrl/System/Info/Public")
            .header("Accept", "application/json")
            .header("X-Emby-Authorization", authHeader)
            .get()
            .build()
        httpClient.newCall(publicReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Jellyfin server responded with HTTP ${resp.code}")
            }
            val body = resp.body?.string().orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            if (json != null) {
                if (detectedName.isBlank()) {
                    detectedName = json.optString("ServerName").ifBlank { "My Jellyfin Server" }
                }
                detectedVersion = json.optString("Version", "")
            }
        }

        var resolvedToken = apiKey
        var resolvedUserId = ""

        if (resolvedToken.isNotBlank()) {
            val usersReq = Request.Builder()
                .url("$baseUrl/Users")
                .header("Accept", "application/json")
                .header("X-Emby-Authorization", buildJellyfinAuthHeader(deviceId = deviceId, token = resolvedToken))
                .header("X-Emby-Token", resolvedToken)
                .get()
                .build()
            httpClient.newCall(usersReq).execute().use { resp ->
                if (resp.code == 401 || resp.code == 403) {
                    error("Jellyfin API key was rejected (HTTP ${resp.code})")
                }
                if (resp.isSuccessful) {
                    val arr = runCatching { JSONArray(resp.body?.string().orEmpty()) }.getOrNull()
                    resolvedUserId = arr?.optJSONObject(0)?.optString("Id", "").orEmpty()
                }
            }
        } else if (username.isNotBlank()) {
            val payload = JSONObject()
                .put("Username", username)
                .put("Pw", password)
                .toString()
            val authReq = Request.Builder()
                .url("$baseUrl/Users/AuthenticateByName")
                .header("Accept", "application/json")
                .header("X-Emby-Authorization", authHeader)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(authReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    error("Jellyfin login failed (HTTP ${resp.code}). Check username/password.")
                }
                val json = JSONObject(resp.body?.string().orEmpty())
                resolvedToken = json.optString("AccessToken", "")
                resolvedUserId = json.optJSONObject("User")?.optString("Id", "").orEmpty()
                if (resolvedToken.isBlank()) {
                    error("Jellyfin did not return an access token")
                }
            }
        } else {
            error("Provide either a Jellyfin API Key, Username & Password, or Quick Connect")
        }

        return SelfHostedServerConfig(
            id = "srv_${UUID.randomUUID().toString().take(10)}",
            displayName = detectedName.ifBlank { "My Jellyfin Server" },
            serverType = SelfHostedServerType.JELLYFIN,
            baseUrl = baseUrl,
            userId = resolvedUserId,
            accessToken = resolvedToken,
            enabled = true,
            serverVersion = detectedVersion,
            lastStatusMessage = if (detectedVersion.isNotBlank()) "Connected • Jellyfin $detectedVersion" else "Connected"
        )
    }

    private fun connectSeanime(
        baseUrl: String,
        displayName: String,
        apiKey: String
    ): SelfHostedServerConfig {
        val reqBuilder = Request.Builder()
            .url("$baseUrl/api/v1/status")
            .header("Accept", "application/json")
            .get()
        if (apiKey.isNotBlank()) {
            reqBuilder.header("Authorization", "Bearer $apiKey")
        }
        var version = ""
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Seanime server responded with HTTP ${resp.code}")
            }
            val body = resp.body?.string().orEmpty()
            val json = runCatching { JSONObject(body) }.getOrNull()
            val dataObj = json?.optJSONObject("data") ?: json
            version = dataObj?.optString("version", "").orEmpty()
        }

        return SelfHostedServerConfig(
            id = "srv_${UUID.randomUUID().toString().take(10)}",
            displayName = displayName.ifBlank { "My Seanime Server" },
            serverType = SelfHostedServerType.SEANIME,
            baseUrl = baseUrl,
            userId = "",
            accessToken = apiKey,
            enabled = true,
            serverVersion = version,
            lastStatusMessage = if (version.isNotBlank()) "Connected • Seanime $version" else "Connected"
        )
    }

    private fun connectSeerr(
        baseUrl: String,
        displayName: String,
        apiKey: String
    ): SelfHostedServerConfig {
        val reqBuilder = Request.Builder()
            .url("$baseUrl/api/v1/status")
            .header("Accept", "application/json")
            .get()
        if (apiKey.isNotBlank()) {
            reqBuilder.header("X-Api-Key", apiKey)
        }
        var version = ""
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                error("Jellyseerr server responded with HTTP ${resp.code}")
            }
            val json = runCatching { JSONObject(resp.body?.string().orEmpty()) }.getOrNull()
            version = json?.optString("version", "").orEmpty()
        }

        return SelfHostedServerConfig(
            id = "srv_${UUID.randomUUID().toString().take(10)}",
            displayName = displayName.ifBlank { "My Jellyseerr" },
            serverType = SelfHostedServerType.JELLYSEERR,
            baseUrl = baseUrl,
            userId = "",
            accessToken = apiKey,
            enabled = true,
            serverVersion = version,
            lastStatusMessage = if (version.isNotBlank()) "Connected • Jellyseerr $version" else "Connected"
        )
    }

    // -------------------------------------------------------------------------
    // Library Browsing & Personalized Jellyfin Home Feeds
    // -------------------------------------------------------------------------

    suspend fun fetchServerLibrary(
        config: SelfHostedServerConfig,
        categoryFilter: DiscoverCategory = DiscoverCategory.ALL,
        searchQuery: String = "",
        limit: Int = 60
    ): Result<List<DiscoverItem>> = withContext(Dispatchers.IO) {
        val validation = SourceUrlValidator.validateSelfHostedServerUrl(config.baseUrl)
        if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
            return@withContext Result.failure(IllegalArgumentException(validation.reason ?: "Invalid server URL"))
        }
        val safeBaseUrl = validation.normalizedUrl.trimEnd('/')
        val safeConfig = config.copy(baseUrl = safeBaseUrl)
        runCatching {
            when (config.serverType) {
                SelfHostedServerType.JELLYFIN -> fetchJellyfinLibrary(
                    config = safeConfig,
                    categoryFilter = categoryFilter,
                    searchQuery = searchQuery,
                    limit = limit
                )
                SelfHostedServerType.SEANIME -> fetchSeanimeLibrary(
                    config = safeConfig,
                    searchQuery = searchQuery
                )
                SelfHostedServerType.JELLYSEERR -> {
                    val seerrItems = if (searchQuery.isNotBlank()) {
                        searchSeerrInternal(safeConfig, searchQuery)
                    } else {
                        fetchSeerrTrendingInternal(safeConfig)
                    }
                    seerrItems.map { it.toDiscoverItem(safeConfig) }
                }
            }
        }
    }

    suspend fun fetchJellyfinResumeItems(
        config: SelfHostedServerConfig,
        limit: Int = 12
    ): Result<List<DiscoverItem>> = withContext(Dispatchers.IO) {
        if (config.serverType != SelfHostedServerType.JELLYFIN || config.userId.isBlank()) {
            return@withContext Result.success(emptyList())
        }
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        runCatching {
            val url = "${safeConfig.baseUrl}/Users/${safeConfig.userId}/Items/Resume" +
                "?Recursive=true&MediaTypes=Video&Limit=${limit.coerceIn(1, 30)}" +
                "&Fields=Overview,Genres,MediaSources,CommunityRating,ProductionYear,RunTimeTicks,UserData"
            executeJellyfinItemsGet(safeConfig, url)
        }
    }

    suspend fun fetchJellyfinNextUp(
        config: SelfHostedServerConfig,
        limit: Int = 12
    ): Result<List<DiscoverItem>> = withContext(Dispatchers.IO) {
        if (config.serverType != SelfHostedServerType.JELLYFIN || config.userId.isBlank()) {
            return@withContext Result.success(emptyList())
        }
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        runCatching {
            val url = "${safeConfig.baseUrl}/Shows/NextUp" +
                "?UserId=${URLEncoder.encode(safeConfig.userId, "UTF-8")}" +
                "&Limit=${limit.coerceIn(1, 30)}" +
                "&Fields=Overview,Genres,MediaSources,CommunityRating,ProductionYear,RunTimeTicks"
            executeJellyfinItemsGet(safeConfig, url)
        }
    }

    suspend fun fetchJellyfinUserViews(
        config: SelfHostedServerConfig
    ): Result<List<JellyfinLibraryView>> = withContext(Dispatchers.IO) {
        if (config.serverType != SelfHostedServerType.JELLYFIN || config.userId.isBlank()) {
            return@withContext Result.success(emptyList())
        }
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        runCatching {
            val headers = buildJellyfinHeaders(safeConfig)
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/Users/${safeConfig.userId}/Views")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Jellyfin views failed (HTTP ${resp.code})")
                JellyfinJsonParsers.parseJellyfinViewsJson(resp.body?.string().orEmpty())
            }
        }
    }

    // -------------------------------------------------------------------------
    // MediaSegments (Skip Intro / Outro), PlaybackInfo & Trickplay, Sessions
    // -------------------------------------------------------------------------

    suspend fun fetchJellyfinMediaSegments(
        config: SelfHostedServerConfig,
        itemId: String
    ): Result<List<JellyfinMediaSegment>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        val headers = buildJellyfinHeaders(safeConfig)
        runCatching {
            val cleanId = URLEncoder.encode(itemId, "UTF-8")
            val primaryUrl = "${safeConfig.baseUrl}/MediaSegments/$cleanId"
            val req = Request.Builder().url(primaryUrl).header("Accept", "application/json").applyJellyfinHeaders(headers).get().build()
            val primaryBody = httpClient.newCall(req).execute().use { resp ->
                if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
            }
            val parsedPrimary = JellyfinJsonParsers.parseJellyfinMediaSegmentsJson(itemId, primaryBody)
            if (parsedPrimary.isNotEmpty()) return@runCatching parsedPrimary

            // Fallback to IntroSkipper plugin endpoint
            val introReq = Request.Builder()
                .url("${safeConfig.baseUrl}/Episode/$cleanId/IntroTimestamps")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            val introBody = runCatching {
                httpClient.newCall(introReq).execute().use { resp ->
                    if (resp.isSuccessful) resp.body?.string().orEmpty() else ""
                }
            }.getOrDefault("")
            JellyfinJsonParsers.parseJellyfinMediaSegmentsJson(itemId, introBody)
        }
    }

    suspend fun fetchJellyfinPlaybackInfo(
        config: SelfHostedServerConfig,
        itemId: String
    ): Result<JellyfinPlaybackMediaInfo?> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(null)
        val headers = buildJellyfinHeaders(safeConfig)
        runCatching {
            val cleanId = URLEncoder.encode(itemId, "UTF-8")
            val userQuery = if (safeConfig.userId.isNotBlank()) "?UserId=${URLEncoder.encode(safeConfig.userId, "UTF-8")}" else ""
            val payload = JSONObject()
                .put("EnableDirectPlay", true)
                .put("EnableDirectStream", true)
                .put("EnableTranscoding", true)
                .toString()
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/Items/$cleanId/PlaybackInfo$userQuery")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("PlaybackInfo failed (HTTP ${resp.code})")
                JellyfinJsonParsers.parseJellyfinPlaybackInfoJson(
                    baseUrl = safeConfig.baseUrl,
                    itemId = itemId,
                    rawJson = resp.body?.string().orEmpty()
                )
            }
        }
    }

    suspend fun reportJellyfinPlayback(
        config: SelfHostedServerConfig,
        itemId: String,
        playSessionId: String = "",
        positionMs: Long,
        isPaused: Boolean,
        event: String = "progress" // "start", "progress", "stopped"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(Unit)
        val headers = buildJellyfinHeaders(safeConfig)
        val endpoint = when (event) {
            "start" -> "${safeConfig.baseUrl}/Sessions/Playing"
            "stopped" -> "${safeConfig.baseUrl}/Sessions/Playing/Stopped"
            else -> "${safeConfig.baseUrl}/Sessions/Playing/Progress"
        }
        runCatching {
            val payload = JSONObject()
                .put("ItemId", itemId)
                .put("PlaySessionId", playSessionId)
                .put("PositionTicks", JellyfinJsonParsers.msToTicks(positionMs))
                .put("IsPaused", isPaused)
                .put("PlayMethod", "DirectPlay")
                .toString()
            val req = Request.Builder()
                .url(endpoint)
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { }
        }
    }

    suspend fun markJellyfinItemPlayed(
        config: SelfHostedServerConfig,
        itemId: String,
        played: Boolean
    ): Result<Boolean> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server"))
        if (safeConfig.userId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Jellyfin userId required to mark watched"))
        }
        val headers = buildJellyfinHeaders(safeConfig)
        runCatching {
            val url = "${safeConfig.baseUrl}/Users/${safeConfig.userId}/PlayedItems/${URLEncoder.encode(itemId, "UTF-8")}"
            val builder = Request.Builder().url(url).header("Accept", "application/json").applyJellyfinHeaders(headers)
            if (played) {
                builder.post("{}".toRequestBody("application/json; charset=utf-8".toMediaType()))
            } else {
                builder.delete()
            }
            httpClient.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("Jellyfin mark played failed (HTTP ${resp.code})")
                played
            }
        }
    }

    suspend fun fetchJellyfinActiveSessions(
        config: SelfHostedServerConfig
    ): Result<List<JellyfinActiveSession>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        val headers = buildJellyfinHeaders(safeConfig)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/Sessions")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Sessions fetch failed (HTTP ${resp.code})")
                JellyfinJsonParsers.parseJellyfinSessionsJson(resp.body?.string().orEmpty())
            }
        }
    }

    // -------------------------------------------------------------------------
    // Jellyseerr / Overseerr Integration (Streamyfin Seerr feature)
    // -------------------------------------------------------------------------

    suspend fun fetchSeerrTrending(config: SelfHostedServerConfig): Result<List<SeerrDiscoverItem>> =
        withContext(Dispatchers.IO) {
            val safeConfig = validatedConfig(config)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid Jellyseerr URL"))
            runCatching { fetchSeerrTrendingInternal(safeConfig) }
        }

    suspend fun submitSeerrRequest(
        config: SelfHostedServerConfig,
        mediaType: String,
        tmdbId: Int
    ): Result<SeerrRequestResult> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Jellyseerr URL"))
        runCatching {
            val payload = JSONObject()
                .put("mediaType", if (mediaType == "tv") "tv" else "movie")
                .put("mediaId", tmdbId)
            if (mediaType == "tv") {
                payload.put("seasons", JSONArray().put(1))
            }
            val reqBuilder = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/request")
                .header("Accept", "application/json")
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            if (safeConfig.accessToken.isNotBlank()) {
                reqBuilder.header("X-Api-Key", safeConfig.accessToken)
            }
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) error("Jellyseerr request failed (HTTP ${resp.code})")
                JellyfinJsonParsers.parseSeerrRequestJson(resp.body?.string().orEmpty())
                    ?: SeerrRequestResult(0, tmdbId, mediaType, "Requested")
            }
        }
    }

    private fun fetchSeerrTrendingInternal(config: SelfHostedServerConfig): List<SeerrDiscoverItem> {
        val reqBuilder = Request.Builder()
            .url("${config.baseUrl}/api/v1/discover/trending?page=1")
            .header("Accept", "application/json")
            .get()
        if (config.accessToken.isNotBlank()) {
            reqBuilder.header("X-Api-Key", config.accessToken)
        }
        return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Jellyseerr trending failed (HTTP ${resp.code})")
            JellyfinJsonParsers.parseSeerrDiscoverJson(resp.body?.string().orEmpty())
        }
    }

    private fun searchSeerrInternal(config: SelfHostedServerConfig, query: String): List<SeerrDiscoverItem> {
        val reqBuilder = Request.Builder()
            .url("${config.baseUrl}/api/v1/search?query=${URLEncoder.encode(query.trim(), "UTF-8")}&page=1")
            .header("Accept", "application/json")
            .get()
        if (config.accessToken.isNotBlank()) {
            reqBuilder.header("X-Api-Key", config.accessToken)
        }
        return httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Jellyseerr search failed (HTTP ${resp.code})")
            JellyfinJsonParsers.parseSeerrDiscoverJson(resp.body?.string().orEmpty())
        }
    }

    private fun fetchJellyfinLibrary(
        config: SelfHostedServerConfig,
        categoryFilter: DiscoverCategory,
        searchQuery: String,
        limit: Int
    ): List<DiscoverItem> {
        val includeTypes = when (categoryFilter) {
            DiscoverCategory.MOVIES -> "Movie"
            DiscoverCategory.WEB_SERIES, DiscoverCategory.ANIME -> "Series"
            else -> "Movie,Series"
        }
        val pathPrefix = if (config.userId.isNotBlank()) "/Users/${config.userId}/Items" else "/Items"
        val queryParts = mutableListOf(
            "Recursive=true",
            "IncludeItemTypes=$includeTypes",
            "Fields=Overview,Genres,MediaSources,CommunityRating,ProductionYear,RunTimeTicks,UserData",
            "SortBy=DateCreated,SortName",
            "SortOrder=Descending",
            "Limit=${limit.coerceIn(1, 100)}"
        )
        if (searchQuery.isNotBlank()) {
            queryParts += "SearchTerm=${URLEncoder.encode(searchQuery.trim(), "UTF-8")}"
        }
        val url = "${config.baseUrl}$pathPrefix?${queryParts.joinToString("&")}"
        val items = executeJellyfinItemsGet(config, url)

        return if (categoryFilter == DiscoverCategory.ANIME) {
            items.filter { it.isAnime || it.genres.any { g -> g.equals("Anime", ignoreCase = true) } }
                .ifEmpty { items }
        } else {
            items
        }
    }

    private fun executeJellyfinItemsGet(config: SelfHostedServerConfig, url: String): List<DiscoverItem> {
        val headers = buildJellyfinHeaders(config)
        val req = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .applyJellyfinHeaders(headers)
            .get()
            .build()
        val items = httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) error("Jellyfin request failed (HTTP ${resp.code})")
            parseJellyfinItemsJson(config = config, rawJson = resp.body?.string().orEmpty())
        }
        items.forEach { item ->
            item.sources.forEach { src ->
                src.streamUrl?.let { streamUrl ->
                    StreamHeaderRegistry.registerHeaders(streamUrl, headers)
                }
            }
        }
        return items
    }

    suspend fun fetchJellyfinSeasonsAndEpisodes(
        config: SelfHostedServerConfig,
        jellyfinSeriesId: String
    ): Result<List<DiscoverSeason>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val headers = buildJellyfinHeaders(safeConfig)

        runCatching {
            val userQuery = if (safeConfig.userId.isNotBlank()) "userId=${safeConfig.userId}&" else ""
            val url = "${safeConfig.baseUrl}/Shows/${URLEncoder.encode(jellyfinSeriesId, "UTF-8")}/Episodes" +
                "?${userQuery}Fields=Overview,MediaSources,RunTimeTicks"
            val req = Request.Builder()
                .url(url)
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()

            val seasons = httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Jellyfin episodes request failed (HTTP ${resp.code})")
                parseJellyfinEpisodesJson(safeConfig, resp.body?.string().orEmpty())
            }
            seasons.forEach { season ->
                season.episodes.forEach { ep ->
                    ep.streamUrl?.let { streamUrl ->
                        StreamHeaderRegistry.registerHeaders(streamUrl, headers)
                    }
                }
            }
            seasons
        }
    }

    private fun fetchSeanimeLibrary(
        config: SelfHostedServerConfig,
        searchQuery: String
    ): List<DiscoverItem> {
        val headers = buildSeanimeHeaders(config)
        val reqBuilder = Request.Builder()
            .url("${config.baseUrl}/api/v1/library/collection")
            .header("Accept", "application/json")
            .applyJellyfinHeaders(headers)
            .get()

        val items = httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) error("Seanime library request failed (HTTP ${resp.code})")
            parseSeanimeCollectionJson(config, resp.body?.string().orEmpty())
        }
        if (headers.isNotEmpty()) {
            items.forEach { item ->
                item.seasons.forEach { s ->
                    s.episodes.forEach { ep ->
                        ep.streamUrl?.let { url -> StreamHeaderRegistry.registerHeaders(url, headers) }
                    }
                }
            }
        }

        val q = searchQuery.trim().lowercase()
        return if (q.isBlank()) items else items.filter {
            it.title.lowercase().contains(q) || it.genres.any { g -> g.lowercase().contains(q) }
        }
    }

    suspend fun fetchSeanimeStatus(
        config: SelfHostedServerConfig
    ): Result<SeanimeServerStatus> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Seanime server URL"))
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/status")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Seanime status failed (HTTP ${resp.code})")
                SeanimeJsonParsers.parseStatusJson(resp.body?.string().orEmpty())
                    ?: SeanimeServerStatus(version = safeConfig.serverVersion)
            }
        }
    }

    suspend fun fetchSeanimeMissingEpisodes(
        config: SelfHostedServerConfig
    ): Result<List<SeanimeMissingEpisodeEntry>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.success(emptyList())
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/library/missing-episodes")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Seanime missing episodes failed (HTTP ${resp.code})")
                SeanimeJsonParsers.parseMissingEpisodesJson(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun triggerSeanimeLibraryScan(
        config: SelfHostedServerConfig,
        enhanced: Boolean = false
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Seanime server URL"))
        val headers = buildSeanimeHeaders(safeConfig)
        val bodyJson = JSONObject()
            .put("enhanced", enhanced)
            .put("skipLockedFiles", true)
            .put("skipIgnoredFiles", true)
            .toString()
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/library/scan")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Seanime library scan failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun updateSeanimeAniListEntry(
        config: SelfHostedServerConfig,
        mediaId: Int,
        status: SeanimeAniListStatus,
        progress: Int? = null,
        score: Int? = null
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Seanime server URL"))
        val headers = buildSeanimeHeaders(safeConfig)
        val payload = JSONObject()
            .put("mediaId", mediaId)
            .put("status", status.apiValue)
        if (progress != null && progress >= 0) payload.put("progress", progress)
        if (score != null && score in 0..10) payload.put("score", score)

        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/anilist/list-entry")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("AniList sync failed on Seanime (HTTP ${resp.code})")
            }
        }
    }

    suspend fun startSeanimeMediastream(
        config: SelfHostedServerConfig,
        mediaId: Int,
        episodeNumber: Int,
        filePath: String
    ): Result<SeanimeMediastreamInfo> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Seanime server URL"))
        val headers = buildSeanimeHeaders(safeConfig)
        val payload = JSONObject()
            .put("mediaId", mediaId)
            .put("aniDBEpisode", episodeNumber.toString())
            .put("path", filePath)
            .put("type", "direct")
            .put("clientId", "aero-${safeConfig.id}")

        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/mediastream/start")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Seanime mediastream start failed (HTTP ${resp.code})")
                val parsed = SeanimeJsonParsers.parseMediastreamStartJson(
                    baseUrl = safeConfig.baseUrl,
                    mediaId = mediaId,
                    episodeNumber = episodeNumber,
                    rawJson = resp.body?.string().orEmpty()
                ) ?: error("Seanime returned an empty mediastream response")
                if (headers.isNotEmpty()) {
                    StreamHeaderRegistry.registerHeaders(parsed.streamUrl, headers)
                    parsed.hlsUrl?.let { StreamHeaderRegistry.registerHeaders(it, headers) }
                }
                parsed
            }
        }
    }

    suspend fun fetchSeanimeTorrentQueue(
        config: SelfHostedServerConfig
    ): Result<List<SeanimeTorrentItem>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.success(emptyList())
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/torrent-client/list")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Seanime torrent queue failed (HTTP ${resp.code})")
                SeanimeJsonParsers.parseTorrentListJson(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun fetchSeanimeAutoDownloaderRules(
        config: SelfHostedServerConfig
    ): Result<List<SeanimeAutoDownloaderRule>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.success(emptyList())
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/auto-downloader/rules")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Seanime auto-downloader rules failed (HTTP ${resp.code})")
                SeanimeJsonParsers.parseAutoDownloaderRulesJson(resp.body?.string().orEmpty())
            }
        }
    }

    suspend fun toggleSeanimeAutoDownloaderRule(
        config: SelfHostedServerConfig,
        rule: SeanimeAutoDownloaderRule,
        enabled: Boolean
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config)
            ?: return@withContext Result.failure(IllegalArgumentException("Invalid Seanime server URL"))
        val headers = buildSeanimeHeaders(safeConfig)
        val payload = JSONObject()
            .put("dbId", rule.id)
            .put("mediaId", rule.mediaId)
            .put("comparisonTitle", rule.title)
            .put("destination", rule.destination)
            .put("enabled", enabled)
            .put("resolution", rule.resolution)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/auto-downloader/rule")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .patch(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Rule update failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun reportSeanimeContinuityProgress(
        config: SelfHostedServerConfig,
        mediaId: Int,
        episodeNumber: Int,
        currentTimeSec: Int,
        durationSec: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(Unit)
        val headers = buildSeanimeHeaders(safeConfig)
        val options = JSONObject()
            .put("mediaId", mediaId)
            .put("kind", "mediastream")
            .put("episodeNumber", episodeNumber)
            .put("currentTime", currentTimeSec.coerceAtLeast(0))
            .put("duration", durationSec.coerceAtLeast(0))
        val payload = JSONObject().put("options", options)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/continuity/item")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .patch(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().close()
        }
    }

    // -------------------------------------------------------------------------
    // Seanime Manga Reader & Offline Snapshot Endpoints (/api/v1/manga/, /api/v1/offline/)
    // -------------------------------------------------------------------------

    suspend fun fetchSeanimeMangaCollection(
        config: SelfHostedServerConfig
    ): Result<List<com.emptysol.aeroplayer.manga.AeroMangaEntry>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/manga/collection")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Manga collection failed (HTTP ${resp.code})")
                com.emptysol.aeroplayer.manga.SeanimeMangaParsers.parseMangaCollectionJson(
                    safeConfig,
                    resp.body?.string().orEmpty()
                )
            }
        }
    }

    suspend fun fetchSeanimeMangaChapters(
        config: SelfHostedServerConfig,
        mediaId: Int,
        providerId: String = ""
    ): Result<List<com.emptysol.aeroplayer.manga.AeroMangaChapter>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val payload = JSONObject().put("mediaId", mediaId)
            if (providerId.isNotBlank()) payload.put("provider", providerId)
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/manga/chapters")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Manga chapters failed (HTTP ${resp.code})")
                com.emptysol.aeroplayer.manga.SeanimeMangaParsers.parseMangaChaptersJson(
                    resp.body?.string().orEmpty()
                )
            }
        }
    }

    suspend fun fetchSeanimeMangaPages(
        config: SelfHostedServerConfig,
        mediaId: Int,
        chapterId: String,
        providerId: String = ""
    ): Result<List<com.emptysol.aeroplayer.manga.AeroMangaPage>> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.success(emptyList())
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val payload = JSONObject()
                .put("mediaId", mediaId)
                .put("chapterId", chapterId)
            if (providerId.isNotBlank()) payload.put("provider", providerId)
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/manga/pages")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Manga pages failed (HTTP ${resp.code})")
                com.emptysol.aeroplayer.manga.SeanimeMangaParsers.parseMangaPagesJson(
                    rawJson = resp.body?.string().orEmpty(),
                    baseUrl = safeConfig.baseUrl,
                    headers = headers
                )
            }
        }
    }

    suspend fun updateSeanimeMangaProgress(
        config: SelfHostedServerConfig,
        mediaId: Int,
        chapterNumber: Int
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val headers = buildSeanimeHeaders(safeConfig)
        val payload = JSONObject()
            .put("mediaId", mediaId)
            .put("chapterNumber", chapterNumber.coerceAtLeast(1))
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/manga/update-progress")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Manga progress update failed (HTTP ${resp.code})")
            }
        }
    }

    suspend fun fetchSeanimeOfflineSnapshot(
        config: SelfHostedServerConfig
    ): Result<Int> = withContext(Dispatchers.IO) {
        val safeConfig = validatedConfig(config) ?: return@withContext Result.failure(IllegalArgumentException("Invalid server URL"))
        val headers = buildSeanimeHeaders(safeConfig)
        runCatching {
            val req = Request.Builder()
                .url("${safeConfig.baseUrl}/api/v1/offline/snapshot")
                .header("Accept", "application/json")
                .applyJellyfinHeaders(headers)
                .get()
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) error("Offline snapshot failed (HTTP ${resp.code})")
                val root = JSONObject(resp.body?.string().orEmpty())
                val data = root.optJSONObject("data") ?: root
                val entriesCount = data.optJSONArray("entries")?.length()
                    ?: data.optJSONObject("collection")?.optJSONArray("lists")?.length()
                    ?: 1
                entriesCount
            }
        }
    }

    private fun validatedConfig(config: SelfHostedServerConfig): SelfHostedServerConfig? {
        val validation = SourceUrlValidator.validateSelfHostedServerUrl(config.baseUrl)
        if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) return null
        return config.copy(baseUrl = validation.normalizedUrl.trimEnd('/'))
    }

    private fun Request.Builder.applyJellyfinHeaders(headers: Map<String, String>): Request.Builder {
        headers.forEach { (k, v) -> header(k, v) }
        return this
    }

    companion object {
        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(8, TimeUnit.SECONDS)
            .readTimeout(12, TimeUnit.SECONDS)
            .writeTimeout(10, TimeUnit.SECONDS)
            .callTimeout(15, TimeUnit.SECONDS)
            .build()

        fun buildJellyfinAuthHeader(
            deviceId: String = "aero-player-android",
            token: String? = null
        ): String {
            val base = "MediaBrowser Client=\"Aero Player\", Device=\"Android\", DeviceId=\"$deviceId\", Version=\"1.5.0\""
            return if (!token.isNullOrBlank()) "$base, Token=\"$token\"" else base
        }

        fun buildJellyfinHeaders(config: SelfHostedServerConfig): Map<String, String> {
            val map = linkedMapOf(
                "X-Emby-Authorization" to buildJellyfinAuthHeader(
                    deviceId = "aero-${config.id}",
                    token = config.accessToken.ifBlank { null }
                )
            )
            if (config.accessToken.isNotBlank()) {
                map["X-Emby-Token"] = config.accessToken
            }
            return map
        }

        fun buildSeanimeHeaders(config: SelfHostedServerConfig): Map<String, String> =
            if (config.accessToken.isNotBlank()) mapOf("Authorization" to "Bearer ${config.accessToken}") else emptyMap()

        fun extractJellyfinIds(itemId: String): Pair<String, String>? {
            if (!itemId.startsWith("jellyfin:")) return null
            val parts = itemId.split(":")
            if (parts.size < 3) return null
            return parts[1] to parts[2]
        }

        fun extractSeanimeIds(itemId: String): Pair<String, Int>? {
            if (!itemId.startsWith("seanime:")) return null
            val parts = itemId.split(":")
            if (parts.size < 3) return null
            val mediaId = parts[2].removePrefix("anilist_").toIntOrNull() ?: return null
            return parts[1] to mediaId
        }

        fun formatTicksDuration(runTimeTicks: Long): String =
            JellyfinJsonParsers.formatTicksDuration(runTimeTicks)

        fun parseJellyfinItemsJson(config: SelfHostedServerConfig, rawJson: String): List<DiscoverItem> =
            JellyfinJsonParsers.parseJellyfinItemsJson(config, rawJson)

        fun parseJellyfinEpisodesJson(config: SelfHostedServerConfig, rawJson: String): List<DiscoverSeason> =
            JellyfinJsonParsers.parseJellyfinEpisodesJson(config, rawJson)

        fun parseSeanimeCollectionJson(config: SelfHostedServerConfig, rawJson: String): List<DiscoverItem> =
            JellyfinJsonParsers.parseSeanimeCollectionJson(config, rawJson)
    }
}
