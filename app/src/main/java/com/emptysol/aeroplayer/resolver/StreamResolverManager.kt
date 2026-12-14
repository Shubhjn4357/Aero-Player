package com.emptysol.aeroplayer.resolver

import android.content.Context
import android.content.SharedPreferences
import com.emptysol.aeroplayer.core.security.PlaybackSourcePolicy
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.player.StreamHeaderRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID

/**
 * Private persistent configuration store for user-connected Self-Hosted Servers
 * (Jellyfin / Seanime) and Declarative JSON Stream Manifest add-ons.
 */
class ServerAndAddonConfigStore(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _servers = MutableStateFlow(loadServers())
    val servers: StateFlow<List<SelfHostedServerConfig>> = _servers.asStateFlow()

    private val _addons = MutableStateFlow(loadAddons())
    val addons: StateFlow<List<JsonManifestAddonConfig>> = _addons.asStateFlow()

    fun upsertServer(config: SelfHostedServerConfig) {
        val updated = _servers.value.filterNot {
            it.id == config.id || (it.serverType == config.serverType && it.baseUrl.equals(config.baseUrl, ignoreCase = true))
        } + config
        _servers.value = updated
        saveServers(updated)
    }

    fun removeServer(serverId: String) {
        val updated = _servers.value.filterNot { it.id == serverId }
        _servers.value = updated
        saveServers(updated)
    }

    fun toggleServerEnabled(serverId: String, enabled: Boolean) {
        val updated = _servers.value.map { if (it.id == serverId) it.copy(enabled = enabled) else it }
        _servers.value = updated
        saveServers(updated)
    }

    fun upsertAddon(addon: JsonManifestAddonConfig) {
        val updated = _addons.value.filterNot {
            it.id == addon.id || it.manifestUrl.equals(addon.manifestUrl, ignoreCase = true)
        } + addon
        _addons.value = updated
        saveAddons(updated)
    }

    fun removeAddon(addonId: String) {
        val updated = _addons.value.filterNot { it.id == addonId }
        _addons.value = updated
        saveAddons(updated)
    }

    fun toggleAddonEnabled(addonId: String, enabled: Boolean) {
        val updated = _addons.value.map { if (it.id == addonId) it.copy(enabled = enabled) else it }
        _addons.value = updated
        saveAddons(updated)
    }

    private fun loadServers(): List<SelfHostedServerConfig> {
        val raw = prefs.getString(KEY_SERVERS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val type = runCatching {
                        SelfHostedServerType.valueOf(o.optString("serverType", "JELLYFIN"))
                    }.getOrDefault(SelfHostedServerType.JELLYFIN)
                    add(
                        SelfHostedServerConfig(
                            id = o.optString("id"),
                            displayName = o.optString("displayName"),
                            serverType = type,
                            baseUrl = o.optString("baseUrl"),
                            userId = o.optString("userId"),
                            accessToken = o.optString("accessToken"),
                            enabled = o.optBoolean("enabled", true),
                            serverVersion = o.optString("serverVersion"),
                            lastStatusMessage = o.optString("lastStatusMessage", "Connected"),
                            addedAtMs = o.optLong("addedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveServers(list: List<SelfHostedServerConfig>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("displayName", s.displayName)
                    .put("serverType", s.serverType.name)
                    .put("baseUrl", s.baseUrl)
                    .put("userId", s.userId)
                    .put("accessToken", s.accessToken)
                    .put("enabled", s.enabled)
                    .put("serverVersion", s.serverVersion)
                    .put("lastStatusMessage", s.lastStatusMessage)
                    .put("addedAtMs", s.addedAtMs)
            )
        }
        prefs.edit().putString(KEY_SERVERS, arr.toString()).apply()
    }

    private fun loadAddons(): List<JsonManifestAddonConfig> {
        val raw = prefs.getString(KEY_ADDONS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val typesArr = o.optJSONArray("supportedTypes")
                    val types = buildList {
                        if (typesArr != null) {
                            for (t in 0 until typesArr.length()) {
                                val v = typesArr.optString(t).trim()
                                if (v.isNotBlank()) add(v)
                            }
                        }
                    }.ifEmpty { listOf("movie", "series", "anime") }
                    add(
                        JsonManifestAddonConfig(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            manifestUrl = o.optString("manifestUrl"),
                            baseUrl = o.optString("baseUrl"),
                            description = o.optString("description"),
                            supportedTypes = types,
                            enabled = o.optBoolean("enabled", true),
                            allowSelfHostedLan = o.optBoolean("allowSelfHostedLan", false),
                            version = o.optString("version", "1.0.0"),
                            addedAtMs = o.optLong("addedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAddons(list: List<JsonManifestAddonConfig>) {
        val arr = JSONArray()
        list.forEach { a ->
            val typesArr = JSONArray()
            a.supportedTypes.forEach { typesArr.put(it) }
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("name", a.name)
                    .put("manifestUrl", a.manifestUrl)
                    .put("baseUrl", a.baseUrl)
                    .put("description", a.description)
                    .put("supportedTypes", typesArr)
                    .put("enabled", a.enabled)
                    .put("allowSelfHostedLan", a.allowSelfHostedLan)
                    .put("version", a.version)
                    .put("addedAtMs", a.addedAtMs)
            )
        }
        prefs.edit().putString(KEY_ADDONS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "aero_stream_resolvers_prefs"
        private const val KEY_SERVERS = "self_hosted_servers_json"
        private const val KEY_ADDONS = "json_manifest_addons_json"

        fun maskToken(token: String): String {
            val clean = token.trim()
            if (clean.isBlank()) return "None"
            if (clean.length <= 6) return "••••••"
            return "${clean.take(3)}••••${clean.takeLast(3)}"
        }
    }
}

/**
 * Provider #1: Resolves matching offline video files already in the user's Room MediaEntity library.
 */
class LocalLibraryStreamProvider(
    private val loadLocalMedia: suspend () -> List<MediaEntity>
) : StreamProvider {
    override val id: String = "local_device_library"
    override val name: String = "Local Device Library"

    override suspend fun resolveStreams(request: StreamResolveRequest): List<ResolvedStream> {
        val allMedia = runCatching { loadLocalMedia() }.getOrDefault(emptyList())
        return matchLocalMedia(allMedia, request)
    }

    companion object {
        fun matchLocalMedia(
            candidates: List<MediaEntity>,
            request: StreamResolveRequest
        ): List<ResolvedStream> {
            val queryTokens = tokenize(request.title)
            if (queryTokens.isEmpty()) return emptyList()

            val episodePatterns = buildList {
                val ep = request.episodeNumber
                val season = request.seasonNumber
                if (season != null && ep != null) {
                    val s2 = season.toString().padStart(2, '0')
                    val e2 = ep.toString().padStart(2, '0')
                    add("s${s2}e$e2")
                    add("${season}x$e2")
                    add("s${season}e$ep")
                }
                if (ep != null) {
                    val e2 = ep.toString().padStart(2, '0')
                    add("e$e2")
                    add("ep$e2")
                    add("episode $ep")
                }
            }

            return candidates
                .asSequence()
                .filter { it.isVideo && it.uriString.isNotBlank() }
                .filterNot {
                    it.uriString.startsWith("http://", ignoreCase = true) ||
                        it.uriString.startsWith("https://", ignoreCase = true)
                }
                .mapNotNull { entity ->
                    val haystack = "${entity.title} ${entity.path}".lowercase()
                    val candidateTokens = tokenize(haystack)
                    val matchedTokens = queryTokens.count { token -> candidateTokens.contains(token) }
                    val overlapRatio = matchedTokens.toFloat() / queryTokens.size.toFloat()
                    if (overlapRatio < 0.75f) return@mapNotNull null

                    if (episodePatterns.isNotEmpty() && episodePatterns.none { haystack.contains(it) }) {
                        return@mapNotNull null
                    }

                    val subs = entity.subtitleUri?.takeIf { it.isNotBlank() }?.let { subUri ->
                        listOf(ResolvedSubtitle(label = "Local Subtitle", language = "und", url = subUri))
                    }.orEmpty()

                    ResolvedStream(
                        id = "local_${entity.uriString.hashCode()}",
                        providerId = "local_device_library",
                        providerName = "Local Device Library",
                        sourceType = ResolvedStreamSourceType.LOCAL_LIBRARY,
                        label = entity.title,
                        qualityLabel = "Offline File",
                        resolutionRank = 2160,
                        streamUrl = entity.uriString,
                        httpHeaders = emptyMap(),
                        subtitles = subs,
                        isLocalFile = true,
                        isSelfHostedLan = false,
                        transportLabel = "Local"
                    )
                }
                .take(4)
                .toList()
        }

        private fun tokenize(raw: String): Set<String> = raw
            .lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .split(" ")
            .map { it.trim() }
            .filter { it.length >= 2 }
            .toSet()
    }
}

/**
 * Provider #2: Resolves streams from a user-connected Jellyfin self-hosted media server.
 */
class JellyfinStreamProvider(
    private val config: SelfHostedServerConfig,
    private val client: SelfHostedServerClient
) : StreamProvider {
    override val id: String = "jellyfin_${config.id}"
    override val name: String = config.displayName

    override suspend fun resolveStreams(request: StreamResolveRequest): List<ResolvedStream> {
        if (!config.enabled) return emptyList()
        val headers = SelfHostedServerClient.buildJellyfinHeaders(config)

        val matchedItems = client.fetchServerLibrary(
            config = config,
            categoryFilter = when (request.mediaType) {
                "series" -> com.emptysol.aeroplayer.discover.DiscoverCategory.WEB_SERIES
                "anime" -> com.emptysol.aeroplayer.discover.DiscoverCategory.ANIME
                else -> com.emptysol.aeroplayer.discover.DiscoverCategory.MOVIES
            },
            searchQuery = request.title,
            limit = 10
        ).getOrDefault(emptyList())

        val bestMatch = matchedItems.firstOrNull {
            it.title.equals(request.title, ignoreCase = true)
        } ?: matchedItems.firstOrNull() ?: return emptyList()

        // If series/anime and episode requested, resolve episode stream directly
        if (bestMatch.isSeries && request.episodeNumber != null) {
            val jfIds = SelfHostedServerClient.extractJellyfinIds(bestMatch.id) ?: return emptyList()
            val seasons = client.fetchJellyfinSeasonsAndEpisodes(config, jfIds.second).getOrDefault(emptyList())
            val targetSeason = request.seasonNumber?.let { sNum ->
                seasons.firstOrNull { it.seasonNumber == sNum }
            } ?: seasons.firstOrNull()
            val targetEp = targetSeason?.episodes?.firstOrNull { it.episodeNumber == request.episodeNumber }
                ?: return emptyList()
            val epUrl = targetEp.streamUrl ?: return emptyList()
            val epItemId = Regex("/Videos/([^/]+)/stream").find(epUrl)?.groupValues?.getOrNull(1) ?: jfIds.second

            return listOf(
                ResolvedStream(
                    id = "jf_ep_${jfIds.second}_s${targetEp.seasonNumber}e${targetEp.episodeNumber}",
                    providerId = id,
                    providerName = config.displayName,
                    sourceType = ResolvedStreamSourceType.JELLYFIN,
                    label = "${bestMatch.title} • S${targetEp.seasonNumber}E${targetEp.episodeNumber} ${targetEp.title}",
                    qualityLabel = "Direct Play",
                    resolutionRank = 1080,
                    streamUrl = epUrl,
                    httpHeaders = headers,
                    subtitles = targetEp.subtitles.map {
                        ResolvedSubtitle(label = it.label, language = it.language, url = it.url)
                    },
                    isLocalFile = false,
                    isSelfHostedLan = true,
                    transportLabel = "Jellyfin Direct",
                    jellyfinServerId = config.id,
                    jellyfinItemId = epItemId
                )
            )
        }

        val rootJfItemId = SelfHostedServerClient.extractJellyfinIds(bestMatch.id)?.second
        return bestMatch.sources.mapNotNull { src ->
            val streamUrl = src.streamUrl ?: return@mapNotNull null
            ResolvedStream(
                id = "jf_src_${src.id}",
                providerId = id,
                providerName = config.displayName,
                sourceType = ResolvedStreamSourceType.JELLYFIN,
                label = "${bestMatch.title} (${src.qualityLabel})",
                qualityLabel = src.qualityLabel,
                resolutionRank = src.resolutionRank,
                streamUrl = streamUrl,
                httpHeaders = headers,
                subtitles = src.subtitles.map {
                    ResolvedSubtitle(label = it.label, language = it.language, url = it.url)
                },
                isLocalFile = false,
                isSelfHostedLan = true,
                transportLabel = "Jellyfin Direct",
                jellyfinServerId = config.id,
                jellyfinItemId = rootJfItemId
            )
        }
    }
}

/**
 * Provider #2B: Self-Hosted Seanime Anime Server Resolver (5rahim/seanime).
 * Matches by title or AniList ID against the user's connected Seanime library collection
 * and attaches optional Bearer authentication headers cleanly.
 */
class SeanimeStreamProvider(
    private val config: SelfHostedServerConfig,
    private val client: SelfHostedServerClient
) : StreamProvider {
    override val id: String = "seanime_${config.id}"
    override val name: String = config.displayName

    override suspend fun resolveStreams(request: StreamResolveRequest): List<ResolvedStream> {
        if (!config.enabled || config.serverType != SelfHostedServerType.SEANIME) return emptyList()
        val libraryItems = client.fetchServerLibrary(
            config = config,
            searchQuery = request.title
        ).getOrDefault(emptyList())
        if (libraryItems.isEmpty()) return emptyList()

        val matched = libraryItems.firstOrNull { item ->
            val explicitId = request.aniListId?.takeIf { it.isNotBlank() }
            if (explicitId != null && item.id.endsWith("anilist_$explicitId")) return@firstOrNull true
            item.title.equals(request.title, ignoreCase = true)
        } ?: libraryItems.firstOrNull() ?: return emptyList()

        val headers = SelfHostedServerClient.buildSeanimeHeaders(config)
        val episodes = matched.seasons.flatMap { it.episodes }
        val targetEpisode = if (request.episodeNumber != null) {
            episodes.firstOrNull { it.episodeNumber == request.episodeNumber }
        } else {
            episodes.firstOrNull()
        } ?: return emptyList()

        val streamUrl = targetEpisode.streamUrl ?: return emptyList()
        val resolvedMediaId = SelfHostedServerClient.extractSeanimeIds(matched.id)?.second
        return listOf(
            ResolvedStream(
                id = "seanime_${config.id}_${matched.id}_ep${targetEpisode.episodeNumber}",
                providerId = id,
                providerName = config.displayName,
                sourceType = ResolvedStreamSourceType.SEANIME,
                label = "${matched.title} • Ep ${targetEpisode.episodeNumber}: ${targetEpisode.title}",
                qualityLabel = "Seanime Direct",
                resolutionRank = 1080,
                streamUrl = streamUrl,
                httpHeaders = headers,
                subtitles = targetEpisode.subtitles.map {
                    ResolvedSubtitle(label = it.label, language = it.language, url = it.url)
                },
                isLocalFile = false,
                isSelfHostedLan = true,
                transportLabel = "Seanime Mediastream",
                seanimeServerId = config.id,
                seanimeMediaId = resolvedMediaId,
                seanimeEpisodeNumber = targetEpisode.episodeNumber
            )
        )
    }
}

/**
 * Provider #3: Pure Declarative JSON Stream Manifest Resolver (Stremio / Euthopiar style JSON protocol).
 *
 * Google Play Policy Compliance:
 * - Strictly fetches and parses pure JSON (`manifest.json` & `/stream/{type}/{id}.json`).
 * - Zero dynamic code loading (no `.dex`, `.jar`, `.so`, or executable scripts).
 * - Sanitizes all custom HTTP headers (`proxyHeaders.request`) and validates every resolved URL.
 */
class JsonManifestStreamProvider(
    private val addon: JsonManifestAddonConfig,
    private val httpClient: OkHttpClient = SelfHostedServerClient.defaultHttpClient()
) : StreamProvider {
    override val id: String = addon.id
    override val name: String = addon.name

    override suspend fun resolveStreams(request: StreamResolveRequest): List<ResolvedStream> =
        withContext(Dispatchers.IO) {
            if (!addon.enabled) return@withContext emptyList()

            val typeSegment = when (request.mediaType.lowercase()) {
                "series", "anime" -> "series"
                else -> "movie"
            }
            if (addon.supportedTypes.isNotEmpty() &&
                addon.supportedTypes.none {
                    it.equals(typeSegment, ignoreCase = true) ||
                        it.equals(request.mediaType, ignoreCase = true)
                }
            ) {
                return@withContext emptyList()
            }

            val baseLookupId = when {
                !request.imdbId.isNullOrBlank() -> request.imdbId
                !request.tmdbId.isNullOrBlank() -> "tmdb:${request.tmdbId}"
                !request.aniListId.isNullOrBlank() -> "anilist:${request.aniListId}"
                else -> request.title.trim()
            }
            val fullId = if (typeSegment == "series" && request.episodeNumber != null) {
                val season = request.seasonNumber ?: 1
                "$baseLookupId:$season:${request.episodeNumber}"
            } else {
                baseLookupId
            }

            val encodedId = URLEncoder.encode(fullId, "UTF-8")
            val endpoint = "${addon.baseUrl.trimEnd('/')}/stream/$typeSegment/$encodedId.json"
            val validation = if (addon.allowSelfHostedLan) {
                SourceUrlValidator.validateSelfHostedServerUrl(endpoint)
            } else {
                SourceUrlValidator.validateRemoteSourceUrl(endpoint, requireHttps = false, requireStandardPort = false)
            }
            if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
                return@withContext emptyList()
            }

            runCatching {
                val req = Request.Builder()
                    .url(validation.normalizedUrl)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) return@use emptyList()
                    parseStreamsResponseJson(
                        providerId = addon.id,
                        providerName = addon.name,
                        rawJson = resp.body?.string().orEmpty(),
                        allowSelfHostedLan = addon.allowSelfHostedLan
                    )
                }
            }.getOrDefault(emptyList())
        }

    companion object {
        suspend fun fetchAndValidateManifest(
            rawManifestUrl: String,
            allowSelfHostedLan: Boolean = false,
            httpClient: OkHttpClient = SelfHostedServerClient.defaultHttpClient()
        ): Result<JsonManifestAddonConfig> = withContext(Dispatchers.IO) {
            val validation = if (allowSelfHostedLan) {
                SourceUrlValidator.validateSelfHostedServerUrl(rawManifestUrl)
            } else {
                SourceUrlValidator.validateRemoteSourceUrl(
                    rawUrl = rawManifestUrl,
                    requireHttps = false,
                    requireStandardPort = false
                )
            }
            if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException(validation.reason ?: "Invalid JSON manifest URL")
                )
            }

            val manifestUrl = validation.normalizedUrl
            runCatching {
                val req = Request.Builder()
                    .url(manifestUrl)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        error("Manifest endpoint returned HTTP ${resp.code}")
                    }
                    val body = resp.body?.string().orEmpty()
                    parseManifestJson(
                        manifestUrl = manifestUrl,
                        rawJson = body,
                        allowSelfHostedLan = allowSelfHostedLan
                    ) ?: error("Response is not a valid declarative JSON stream manifest")
                }
            }
        }

        /**
         * Pure JSON parser for declarative `manifest.json` (unit-testable offline).
         */
        fun parseManifestJson(
            manifestUrl: String,
            rawJson: String,
            allowSelfHostedLan: Boolean = false
        ): JsonManifestAddonConfig? {
            val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
            val name = obj.optString("name").trim()
            if (name.isBlank()) return null

            val id = obj.optString("id").trim().ifBlank { "addon_${UUID.randomUUID().toString().take(8)}" }
            val description = obj.optString("description", "").trim()
            val version = obj.optString("version", "1.0.0").trim()
            val typesArr = obj.optJSONArray("types")
            val supportedTypes = buildList {
                if (typesArr != null) {
                    for (i in 0 until typesArr.length()) {
                        val t = typesArr.optString(i).trim().lowercase()
                        if (t.isNotBlank()) add(t)
                    }
                }
            }.ifEmpty { listOf("movie", "series", "anime") }

            val baseUrl = manifestUrl
                .removeSuffix("/manifest.json")
                .removeSuffix("manifest.json")
                .trimEnd('/')

            return JsonManifestAddonConfig(
                id = id,
                name = name,
                manifestUrl = manifestUrl,
                baseUrl = baseUrl,
                description = description,
                supportedTypes = supportedTypes,
                enabled = true,
                allowSelfHostedLan = allowSelfHostedLan,
                version = version
            )
        }

        /**
         * Pure JSON parser for `/stream/{type}/{id}.json` responses (unit-testable offline).
         * Extracts stream URL, quality label, custom HTTP request headers (`proxyHeaders.request`), and subtitles.
         */
        fun parseStreamsResponseJson(
            providerId: String,
            providerName: String,
            rawJson: String,
            allowSelfHostedLan: Boolean = false
        ): List<ResolvedStream> {
            val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
            val streamsArr = root.optJSONArray("streams") ?: return emptyList()
            val results = mutableListOf<ResolvedStream>()

            for (i in 0 until streamsArr.length()) {
                val obj = streamsArr.optJSONObject(i) ?: continue
                val streamUrl = obj.optString("url").trim()
                if (streamUrl.isBlank()) continue

                val policy = PlaybackSourcePolicy.validatePlaybackUri(
                    rawUri = streamUrl,
                    allowSelfHostedLan = allowSelfHostedLan
                )
                if (!policy.allowed) continue

                val name = obj.optString("name").trim()
                val title = obj.optString("title").trim().ifBlank { obj.optString("description").trim() }
                val label = listOf(name, title).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { providerName }

                val qualityRank = when {
                    label.contains("2160", ignoreCase = true) || label.contains("4k", ignoreCase = true) -> 2160
                    label.contains("1080", ignoreCase = true) -> 1080
                    label.contains("720", ignoreCase = true) -> 720
                    label.contains("480", ignoreCase = true) -> 480
                    else -> 720
                }
                val qualityLabel = when (qualityRank) {
                    2160 -> "4K"
                    1080 -> "1080p"
                    720 -> "720p"
                    else -> "480p"
                }

                // Extract optional custom HTTP headers from behaviorHints.proxyHeaders.request or headers
                val rawHeaders = linkedMapOf<String, String>()
                val proxyReqHeaders = obj.optJSONObject("behaviorHints")
                    ?.optJSONObject("proxyHeaders")
                    ?.optJSONObject("request")
                if (proxyReqHeaders != null) {
                    val keys = proxyReqHeaders.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        rawHeaders[k] = proxyReqHeaders.optString(k, "")
                    }
                }
                val directHeaders = obj.optJSONObject("headers")
                if (directHeaders != null) {
                    val keys = directHeaders.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        rawHeaders[k] = directHeaders.optString(k, "")
                    }
                }
                val sanitizedHeaders = StreamHeaderRegistry.sanitizeHeaders(rawHeaders)

                val subtitles = mutableListOf<ResolvedSubtitle>()
                val subsArr = obj.optJSONArray("subtitles")
                if (subsArr != null) {
                    for (s in 0 until subsArr.length()) {
                        val sub = subsArr.optJSONObject(s) ?: continue
                        val subUrl = sub.optString("url").trim()
                        if (subUrl.isBlank()) continue
                        val subPolicy = PlaybackSourcePolicy.validatePlaybackUri(
                            rawUri = subUrl,
                            allowSelfHostedLan = allowSelfHostedLan
                        )
                        if (!subPolicy.allowed) continue
                        val lang = sub.optString("lang", "und").ifBlank { "und" }
                        val subLabel = sub.optString("label").ifBlank { lang.uppercase() }
                        subtitles += ResolvedSubtitle(label = subLabel, language = lang, url = subUrl)
                    }
                }

                val transport = when {
                    streamUrl.contains(".m3u8", ignoreCase = true) -> "HLS"
                    streamUrl.contains(".mpd", ignoreCase = true) -> "DASH"
                    else -> "Direct"
                }

                results += ResolvedStream(
                    id = "addon_${providerId}_$i",
                    providerId = providerId,
                    providerName = providerName,
                    sourceType = ResolvedStreamSourceType.JSON_MANIFEST,
                    label = label,
                    qualityLabel = qualityLabel,
                    resolutionRank = qualityRank,
                    streamUrl = streamUrl,
                    httpHeaders = sanitizedHeaders,
                    subtitles = subtitles,
                    isLocalFile = false,
                    isSelfHostedLan = allowSelfHostedLan,
                    transportLabel = transport
                )
            }

            return results
        }
    }
}

/**
 * Provider #4: Exposes legal built-in DiscoverItem streams (Internet Archive, Blender Studio 4K, etc.).
 */
class BuiltInDiscoverStreamProvider(
    private val item: DiscoverItem
) : StreamProvider {
    override val id: String = "open_catalog"
    override val name: String = "Open Catalog"

    override suspend fun resolveStreams(request: StreamResolveRequest): List<ResolvedStream> {
        val isSelfHosted = item.id.startsWith("jellyfin:") || item.id.startsWith("seanime:")
        val sourceType = when {
            item.id.startsWith("jellyfin:") -> ResolvedStreamSourceType.JELLYFIN
            item.id.startsWith("seanime:") -> ResolvedStreamSourceType.SEANIME
            else -> ResolvedStreamSourceType.OPEN_CATALOG
        }

        if (request.episodeNumber != null && item.seasons.isNotEmpty()) {
            val targetSeason = request.seasonNumber?.let { sNum ->
                item.seasons.firstOrNull { it.seasonNumber == sNum }
            } ?: item.seasons.firstOrNull()
            val ep = targetSeason?.episodes?.firstOrNull { it.episodeNumber == request.episodeNumber }
            val epUrl = ep?.streamUrl
            if (ep != null && !epUrl.isNullOrBlank()) {
                return listOf(
                    ResolvedStream(
                        id = "builtin_ep_${item.id}_${ep.seasonNumber}_${ep.episodeNumber}",
                        providerId = id,
                        providerName = item.licenseLabel,
                        sourceType = sourceType,
                        label = "S${ep.seasonNumber}E${ep.episodeNumber} • ${ep.title}",
                        qualityLabel = "Direct",
                        resolutionRank = 1080,
                        streamUrl = epUrl,
                        subtitles = ep.subtitles.map {
                            ResolvedSubtitle(label = it.label, language = it.language, url = it.url)
                        },
                        isSelfHostedLan = isSelfHosted,
                        transportLabel = "Direct"
                    )
                )
            }
        }

        return item.sources.mapNotNull { src ->
            val streamUrl = src.streamUrl ?: return@mapNotNull null
            ResolvedStream(
                id = "builtin_${src.id}",
                providerId = id,
                providerName = src.serverLabel,
                sourceType = sourceType,
                label = "${src.serverLabel} (${src.qualityLabel})",
                qualityLabel = src.qualityLabel,
                resolutionRank = src.resolutionRank,
                streamUrl = streamUrl,
                subtitles = src.subtitles.map {
                    ResolvedSubtitle(label = it.label, language = it.language, url = it.url)
                },
                isSelfHostedLan = isSelfHosted,
                transportLabel = src.transport.label
            )
        }
    }
}

/**
 * Coordinates all active [StreamProvider]s concurrently with per-provider timeouts,
 * deduplicates resolved streams, ranks by Local > Self-Hosted > JSON Add-on > Open Source,
 * and registers sanitized HTTP headers in [StreamHeaderRegistry] prior to playback.
 */
class StreamResolverManager(
    private val configStore: ServerAndAddonConfigStore,
    private val serverClient: SelfHostedServerClient,
    private val loadLocalMedia: suspend () -> List<MediaEntity>,
    private val debridStore: DebridAccountStore? = null,
    private val debridClient: DebridCloudClient = DebridCloudClient()
) {
    suspend fun resolveAll(
        request: StreamResolveRequest,
        fallbackItem: DiscoverItem? = null
    ): List<ResolvedStream> = coroutineScope {
        val seanimeSrv = configStore.servers.value.firstOrNull {
            it.enabled && it.serverType == SelfHostedServerType.SEANIME
        }
        val providers = buildList<StreamProvider> {
            add(LocalLibraryStreamProvider(loadLocalMedia))
            configStore.servers.value
                .filter { it.enabled && it.serverType == SelfHostedServerType.JELLYFIN }
                .forEach { add(JellyfinStreamProvider(it, serverClient)) }
            configStore.servers.value
                .filter { it.enabled && it.serverType == SelfHostedServerType.SEANIME }
                .forEach { add(SeanimeStreamProvider(it, serverClient)) }
            debridStore?.accounts?.value
                ?.filter { it.enabled }
                ?.forEach { acc -> add(DebridStreamProvider(acc, debridClient, seanimeSrv)) }
            configStore.addons.value
                .filter { it.enabled }
                .forEach { add(JsonManifestStreamProvider(it)) }
            if (fallbackItem != null) {
                add(BuiltInDiscoverStreamProvider(fallbackItem))
            }
        }

        val resolved = providers.map { provider ->
            async(Dispatchers.IO) {
                withTimeoutOrNull(PROVIDER_TIMEOUT_MS) {
                    runCatching { provider.resolveStreams(request) }.getOrDefault(emptyList())
                }.orEmpty()
            }
        }.awaitAll().flatten()

        resolved
            .distinctBy { it.streamUrl.trim() }
            .sortedWith(
                compareBy<ResolvedStream> { it.sourceType.priorityOrder }
                    .thenByDescending { it.resolutionRank }
            )
    }

    /**
     * Validates a resolved stream URL and registers its custom HTTP headers into
     * [StreamHeaderRegistry] so both Media3 ExoPlayer and LibVLC automatically attach them.
     */
    fun prepareStreamForPlayback(stream: ResolvedStream): PlaybackSourcePolicy.PlaybackValidation {
        val policy = PlaybackSourcePolicy.validatePlaybackUri(
            rawUri = stream.streamUrl,
            allowSelfHostedLan = stream.isSelfHostedLan
        )
        if (policy.allowed && stream.httpHeaders.isNotEmpty()) {
            StreamHeaderRegistry.registerHeaders(stream.streamUrl, stream.httpHeaders)
        }
        return policy
    }

    companion object {
        private const val PROVIDER_TIMEOUT_MS = 6_500L
    }
}
