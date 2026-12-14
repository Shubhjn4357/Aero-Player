package com.emptysol.aeroplayer.resolver

import android.content.Context
import android.content.SharedPreferences
import com.emptysol.aeroplayer.core.security.PlaybackSourcePolicy
import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID

/**
 * Aero Cloud Debrid BYOK Client (Real-Debrid, TorBox, AllDebrid, Seanime Debrid proxy)
 * and Pure-JSON Repository Index Importer.
 *
 * Security & Google Play Policy:
 * - Zero hardcoded keys; user-provided API tokens are stored in MODE_PRIVATE prefs and never logged.
 * - Declarative JSON repository indexer strictly accepts pure JSON stream manifests and blocks
 *   any executable script/DCL payloads (.js, .ts, .go, .dex, .jar, .so).
 */

enum class DebridProviderType(val displayName: String, val baseApiUrl: String) {
    REAL_DEBRID("Real-Debrid", "https://api.real-debrid.com/rest/1.0"),
    TORBOX("TorBox", "https://api.torbox.app/v1/api"),
    ALLDEBRID("AllDebrid", "https://api.alldebrid.com/v4"),
    SEANIME_DEBRID("Seanime Debrid", "")
}

data class DebridAccountConfig(
    val id: String,
    val providerType: DebridProviderType,
    val displayName: String,
    val apiToken: String,
    val username: String = "",
    val enabled: Boolean = true,
    val serverId: String? = null,
    val addedAtMs: Long = System.currentTimeMillis()
)

data class DebridCloudFile(
    val fileId: String,
    val torrentId: String,
    val path: String,
    val sizeBytes: Long = 0L,
    val linkOrUrl: String = ""
) {
    val fileName: String get() = path.substringAfterLast('/')
    val isPlayableVideo: Boolean
        get() {
            val ext = path.substringAfterLast('.', "").lowercase()
            return ext in setOf("mkv", "mp4", "webm", "avi", "mov", "m4v", "ts")
        }
}

data class DebridCloudTorrentItem(
    val id: String,
    val filename: String,
    val status: String = "downloaded",
    val sizeBytes: Long = 0L,
    val progress: Float = 1f,
    val links: List<String> = emptyList(),
    val files: List<DebridCloudFile> = emptyList()
)

data class JsonRepositoryEntry(
    val id: String,
    val name: String,
    val manifestUrl: String,
    val description: String = "",
    val version: String = "1.0.0",
    val supportedTypes: List<String> = listOf("movie", "series", "anime")
)

data class JsonRepositoryParseResult(
    val acceptedEntries: List<JsonRepositoryEntry>,
    val rejectedScriptCount: Int = 0
)

object JsonRepositoryIndexParser {

    private val BLOCKED_CODE_EXTENSIONS = setOf("js", "mjs", "cjs", "ts", "tsx", "go", "jar", "dex", "so", "apk", "wasm")
    private val BLOCKED_LANGUAGES = setOf("javascript", "js", "typescript", "ts", "go", "golang", "kotlin", "java", "lua", "python")

    /**
     * Parses a Pure-JSON Add-on Directory Index (accepts array or object with `addons`/`manifests`/`extensions`/`data`).
     * Strictly rejects entries carrying executable `payload` code or script languages so zero DCL occurs.
     */
    fun parseDirectoryIndexJson(rawJson: String): JsonRepositoryParseResult {
        val trimmed = rawJson.trim()
        if (trimmed.isBlank()) return JsonRepositoryParseResult(emptyList(), 0)

        val candidates: JSONArray = when {
            trimmed.startsWith("[") -> runCatching { JSONArray(trimmed) }.getOrNull() ?: JSONArray()
            else -> {
                val obj = runCatching { JSONObject(trimmed) }.getOrNull()
                obj?.optJSONArray("addons")
                    ?: obj?.optJSONArray("manifests")
                    ?: obj?.optJSONArray("extensions")
                    ?: obj?.optJSONArray("items")
                    ?: obj?.optJSONArray("data")
                    ?: JSONArray()
            }
        }

        val accepted = mutableListOf<JsonRepositoryEntry>()
        val seenUrls = mutableSetOf<String>()
        var rejectedCount = 0

        for (i in 0 until candidates.length()) {
            val obj = candidates.optJSONObject(i) ?: continue
            val payload = obj.optString("payload", "").trim()
            val payloadUrl = obj.optString("payloadURI", "").trim()
            val lang = obj.optString("language", "").trim().lowercase()
            if (payload.isNotBlank() || payloadUrl.isNotBlank() || lang in BLOCKED_LANGUAGES) {
                rejectedCount++
                continue
            }

            val rawManifestUrl = obj.optString("manifestUrl").trim()
                .ifBlank { obj.optString("manifestURI").trim() }
                .ifBlank { obj.optString("transportUrl").trim() }
                .ifBlank { obj.optString("url").trim() }
            if (rawManifestUrl.isBlank()) {
                rejectedCount++
                continue
            }

            val cleanPath = rawManifestUrl.substringBefore('?').substringBefore('#')
            val ext = cleanPath.substringAfterLast('.', "").lowercase()
            if (ext in BLOCKED_CODE_EXTENSIONS) {
                rejectedCount++
                continue
            }

            val validation = SourceUrlValidator.validateRemoteSourceUrl(
                rawUrl = rawManifestUrl,
                requireHttps = false,
                requireStandardPort = false
            )
            if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
                rejectedCount++
                continue
            }

            val normalizedUrl = validation.normalizedUrl
            if (!seenUrls.add(normalizedUrl)) continue

            val name = obj.optString("name").trim().ifBlank { "JSON Manifest #${i + 1}" }
            val id = obj.optString("id").trim().ifBlank { "repo_addon_${normalizedUrl.hashCode()}" }
            val desc = obj.optString("description", "").trim()
            val version = obj.optString("version", "1.0.0").trim().ifBlank { "1.0.0" }
            val typesArr = obj.optJSONArray("types")
            val types = buildList {
                if (typesArr != null) {
                    for (t in 0 until typesArr.length()) {
                        val tv = typesArr.optString(t).trim().lowercase()
                        if (tv.isNotBlank()) add(tv)
                    }
                }
            }.ifEmpty { listOf("movie", "series", "anime") }

            accepted += JsonRepositoryEntry(
                id = id,
                name = name,
                manifestUrl = normalizedUrl,
                description = desc,
                version = version,
                supportedTypes = types
            )
        }

        return JsonRepositoryParseResult(
            acceptedEntries = accepted,
            rejectedScriptCount = rejectedCount
        )
    }
}

object DebridJsonParsers {

    fun parseRealDebridUserJson(rawJson: String): String? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return obj.optString("username").takeIf { it.isNotBlank() }
            ?: obj.optString("email").takeIf { it.isNotBlank() }
    }

    fun parseRealDebridTorrentsJson(rawJson: String): List<DebridCloudTorrentItem> {
        val arr = runCatching { JSONArray(rawJson) }.getOrNull() ?: return emptyList()
        val out = mutableListOf<DebridCloudTorrentItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id")
            val filename = o.optString("filename").ifBlank { continue }
            val status = o.optString("status", "downloaded")
            val bytes = o.optLong("bytes", 0L)
            val progress = (o.optDouble("progress", 100.0).toFloat() / 100f).coerceIn(0f, 1f)
            val linksArr = o.optJSONArray("links")
            val links = buildList {
                if (linksArr != null) {
                    for (j in 0 until linksArr.length()) {
                        val l = linksArr.optString(j).trim()
                        if (l.isNotBlank()) add(l)
                    }
                }
            }
            val files = links.mapIndexed { idx, link ->
                DebridCloudFile(
                    fileId = "${id}_$idx",
                    torrentId = id,
                    path = if (links.size == 1) filename else "$filename (Part ${idx + 1})",
                    sizeBytes = if (links.size == 1) bytes else 0L,
                    linkOrUrl = link
                )
            }
            out += DebridCloudTorrentItem(
                id = id,
                filename = filename,
                status = status,
                sizeBytes = bytes,
                progress = progress,
                links = links,
                files = files
            )
        }
        return out
    }

    fun parseRealDebridUnrestrictJson(rawJson: String): String? {
        val obj = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return obj.optString("download").trim().takeIf { it.startsWith("http") }
    }

    fun parseTorBoxUserJson(rawJson: String): String? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        if (!root.optBoolean("success", true)) return null
        val data = root.optJSONObject("data") ?: root
        return data.optString("email").takeIf { it.isNotBlank() }
            ?: data.optString("plan").takeIf { it.isNotBlank() }
            ?: "TorBox User"
    }

    fun parseTorBoxTorrentsJson(rawJson: String): List<DebridCloudTorrentItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: return emptyList()
        val out = mutableListOf<DebridCloudTorrentItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val tId = o.optInt("id", 0).takeIf { it > 0 }?.toString() ?: o.optString("id")
            if (tId.isBlank()) continue
            val name = o.optString("name").ifBlank { continue }
            val status = o.optString("download_state", o.optString("status", "cached"))
            val size = o.optLong("size", 0L)
            val prog = o.optDouble("progress", 1.0).toFloat().coerceIn(0f, 1f)
            val filesArr = o.optJSONArray("files")
            val files = buildList {
                if (filesArr != null) {
                    for (fIdx in 0 until filesArr.length()) {
                        val f = filesArr.optJSONObject(fIdx) ?: continue
                        val fId = f.optInt("id", fIdx).toString()
                        val path = f.optString("short_name").ifBlank { f.optString("name", "file_$fId") }
                        val fSize = f.optLong("size", 0L)
                        add(
                            DebridCloudFile(
                                fileId = fId,
                                torrentId = tId,
                                path = path,
                                sizeBytes = fSize
                            )
                        )
                    }
                }
            }
            out += DebridCloudTorrentItem(
                id = tId,
                filename = name,
                status = status,
                sizeBytes = size,
                progress = prog,
                files = files
            )
        }
        return out
    }

    fun parseTorBoxRequestDlJson(rawJson: String): String? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val url = root.optString("data").trim()
        return url.takeIf { it.startsWith("http") }
    }

    fun parseAllDebridUserJson(rawJson: String): String? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        val user = root.optJSONObject("data")?.optJSONObject("user") ?: return null
        return user.optString("username").takeIf { it.isNotBlank() }
    }

    fun parseAllDebridMagnetsJson(rawJson: String): List<DebridCloudTorrentItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val magnets = root.optJSONObject("data")?.optJSONArray("magnets") ?: return emptyList()
        val out = mutableListOf<DebridCloudTorrentItem>()
        for (i in 0 until magnets.length()) {
            val m = magnets.optJSONObject(i) ?: continue
            val id = m.optInt("id", i).toString()
            val name = m.optString("filename").ifBlank { continue }
            val status = m.optString("status", "Ready")
            val size = m.optLong("size", 0L)
            val linksArr = m.optJSONArray("links")
            val files = mutableListOf<DebridCloudFile>()
            val links = mutableListOf<String>()
            if (linksArr != null) {
                for (lIdx in 0 until linksArr.length()) {
                    val lObj = linksArr.optJSONObject(lIdx) ?: continue
                    val linkUrl = lObj.optString("link").trim()
                    val fname = lObj.optString("filename", name)
                    val fSize = lObj.optLong("size", 0L)
                    if (linkUrl.isNotBlank()) {
                        links += linkUrl
                        files += DebridCloudFile(
                            fileId = "${id}_$lIdx",
                            torrentId = id,
                            path = fname,
                            sizeBytes = fSize,
                            linkOrUrl = linkUrl
                        )
                    }
                }
            }
            out += DebridCloudTorrentItem(
                id = id,
                filename = name,
                status = status,
                sizeBytes = size,
                links = links,
                files = files
            )
        }
        return out
    }

    fun parseAllDebridUnlockJson(rawJson: String): String? {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return null
        return root.optJSONObject("data")?.optString("link")?.trim()?.takeIf { it.startsWith("http") }
    }

    fun parseSeanimeDebridTorrentsJson(rawJson: String): List<DebridCloudTorrentItem> {
        val root = runCatching { JSONObject(rawJson) }.getOrNull() ?: return emptyList()
        val arr = root.optJSONArray("data") ?: root.optJSONArray("torrents") ?: return emptyList()
        val out = mutableListOf<DebridCloudTorrentItem>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id", "sea_deb_$i")
            val name = o.optString("name", o.optString("filename", "")).ifBlank { continue }
            val status = o.optString("status", "cached")
            val size = o.optLong("size", 0L)
            val filesArr = o.optJSONArray("files")
            val files = buildList {
                if (filesArr != null) {
                    for (j in 0 until filesArr.length()) {
                        val f = filesArr.optJSONObject(j) ?: continue
                        val fId = f.optString("id", "$j")
                        val path = f.optString("path", f.optString("name", name))
                        val fUrl = f.optString("streamUrl", f.optString("url", ""))
                        add(DebridCloudFile(fileId = fId, torrentId = id, path = path, linkOrUrl = fUrl))
                    }
                }
            }
            out += DebridCloudTorrentItem(id = id, filename = name, status = status, sizeBytes = size, files = files)
        }
        return out
    }
}

/**
 * Private persistent store for user BYOK Debrid accounts (Real-Debrid, TorBox, AllDebrid).
 */
class DebridAccountStore(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _accounts = MutableStateFlow(loadAccounts())
    val accounts: StateFlow<List<DebridAccountConfig>> = _accounts.asStateFlow()

    fun upsertAccount(account: DebridAccountConfig) {
        val updated = _accounts.value.filterNot {
            it.id == account.id || it.providerType == account.providerType
        } + account
        _accounts.value = updated
        saveAccounts(updated)
    }

    fun removeAccount(accountId: String) {
        val updated = _accounts.value.filterNot { it.id == accountId }
        _accounts.value = updated
        saveAccounts(updated)
    }

    fun toggleEnabled(accountId: String, enabled: Boolean) {
        val updated = _accounts.value.map { if (it.id == accountId) it.copy(enabled = enabled) else it }
        _accounts.value = updated
        saveAccounts(updated)
    }

    private fun loadAccounts(): List<DebridAccountConfig> {
        val raw = prefs.getString(KEY_ACCOUNTS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val type = runCatching {
                        DebridProviderType.valueOf(o.optString("providerType", "REAL_DEBRID"))
                    }.getOrDefault(DebridProviderType.REAL_DEBRID)
                    add(
                        DebridAccountConfig(
                            id = o.optString("id"),
                            providerType = type,
                            displayName = o.optString("displayName"),
                            apiToken = o.optString("apiToken"),
                            username = o.optString("username"),
                            enabled = o.optBoolean("enabled", true),
                            serverId = o.optString("serverId").takeIf { it.isNotBlank() },
                            addedAtMs = o.optLong("addedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveAccounts(list: List<DebridAccountConfig>) {
        val arr = JSONArray()
        list.forEach { a ->
            arr.put(
                JSONObject()
                    .put("id", a.id)
                    .put("providerType", a.providerType.name)
                    .put("displayName", a.displayName)
                    .put("apiToken", a.apiToken)
                    .put("username", a.username)
                    .put("enabled", a.enabled)
                    .put("serverId", a.serverId.orEmpty())
                    .put("addedAtMs", a.addedAtMs)
            )
        }
        prefs.edit().putString(KEY_ACCOUNTS, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "aero_debrid_accounts_prefs"
        private const val KEY_ACCOUNTS = "debrid_accounts_json"
    }
}

class DebridCloudClient(
    private val httpClient: OkHttpClient = SelfHostedServerClient.defaultHttpClient()
) {
    suspend fun authenticateAccount(
        providerType: DebridProviderType,
        rawToken: String,
        displayName: String = "",
        seanimeServer: SelfHostedServerConfig? = null
    ): Result<DebridAccountConfig> = withContext(Dispatchers.IO) {
        val token = rawToken.trim()
        if (providerType != DebridProviderType.SEANIME_DEBRID && token.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Enter your ${providerType.displayName} API token"))
        }
        runCatching {
            val username = when (providerType) {
                DebridProviderType.REAL_DEBRID -> {
                    val req = Request.Builder()
                        .url("${providerType.baseApiUrl}/user")
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("Real-Debrid rejected token (HTTP ${resp.code})")
                        DebridJsonParsers.parseRealDebridUserJson(resp.body?.string().orEmpty())
                            ?: "Real-Debrid User"
                    }
                }
                DebridProviderType.TORBOX -> {
                    val req = Request.Builder()
                        .url("${providerType.baseApiUrl}/user/me")
                        .header("Authorization", "Bearer $token")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("TorBox rejected token (HTTP ${resp.code})")
                        DebridJsonParsers.parseTorBoxUserJson(resp.body?.string().orEmpty())
                            ?: error("Invalid TorBox user response")
                    }
                }
                DebridProviderType.ALLDEBRID -> {
                    val url = "${providerType.baseApiUrl}/user?agent=aeroplayer&apikey=${URLEncoder.encode(token, "UTF-8")}"
                    val req = Request.Builder().url(url).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("AllDebrid rejected token (HTTP ${resp.code})")
                        DebridJsonParsers.parseAllDebridUserJson(resp.body?.string().orEmpty())
                            ?: error("Invalid AllDebrid user response")
                    }
                }
                DebridProviderType.SEANIME_DEBRID -> {
                    val srv = seanimeServer ?: error("Connect a Seanime server first")
                    srv.displayName
                }
            }

            DebridAccountConfig(
                id = "deb_${UUID.randomUUID().toString().take(10)}",
                providerType = providerType,
                displayName = displayName.trim().ifBlank { providerType.displayName },
                apiToken = token,
                username = username,
                enabled = true,
                serverId = seanimeServer?.id
            )
        }
    }

    suspend fun fetchCachedTorrents(
        account: DebridAccountConfig,
        seanimeServer: SelfHostedServerConfig? = null
    ): Result<List<DebridCloudTorrentItem>> = withContext(Dispatchers.IO) {
        if (!account.enabled) return@withContext Result.success(emptyList())
        runCatching {
            when (account.providerType) {
                DebridProviderType.REAL_DEBRID -> {
                    val req = Request.Builder()
                        .url("${account.providerType.baseApiUrl}/torrents?limit=40")
                        .header("Authorization", "Bearer ${account.apiToken}")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("Real-Debrid torrents failed (HTTP ${resp.code})")
                        DebridJsonParsers.parseRealDebridTorrentsJson(resp.body?.string().orEmpty())
                    }
                }
                DebridProviderType.TORBOX -> {
                    val req = Request.Builder()
                        .url("${account.providerType.baseApiUrl}/torrents/mylist")
                        .header("Authorization", "Bearer ${account.apiToken}")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("TorBox list failed (HTTP ${resp.code})")
                        DebridJsonParsers.parseTorBoxTorrentsJson(resp.body?.string().orEmpty())
                    }
                }
                DebridProviderType.ALLDEBRID -> {
                    val url = "${account.providerType.baseApiUrl}/magnet/status?agent=aeroplayer&apikey=${URLEncoder.encode(account.apiToken, "UTF-8")}"
                    val req = Request.Builder().url(url).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("AllDebrid magnets failed (HTTP ${resp.code})")
                        DebridJsonParsers.parseAllDebridMagnetsJson(resp.body?.string().orEmpty())
                    }
                }
                DebridProviderType.SEANIME_DEBRID -> {
                    val srv = seanimeServer ?: return@runCatching emptyList()
                    val base = srv.baseUrl.trimEnd('/')
                    val builder = Request.Builder()
                        .url("$base/api/v1/debrid/torrents")
                        .header("Accept", "application/json")
                        .get()
                    if (srv.accessToken.isNotBlank()) {
                        builder.header("Authorization", "Bearer ${srv.accessToken}")
                    }
                    httpClient.newCall(builder.build()).execute().use { resp ->
                        if (!resp.isSuccessful) return@use emptyList()
                        DebridJsonParsers.parseSeanimeDebridTorrentsJson(resp.body?.string().orEmpty())
                    }
                }
            }
        }
    }

    suspend fun resolveDirectStreamUrl(
        account: DebridAccountConfig,
        file: DebridCloudFile,
        seanimeServer: SelfHostedServerConfig? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val resolved = when (account.providerType) {
                DebridProviderType.REAL_DEBRID -> {
                    val form = FormBody.Builder().add("link", file.linkOrUrl).build()
                    val req = Request.Builder()
                        .url("${account.providerType.baseApiUrl}/unrestrict/link")
                        .header("Authorization", "Bearer ${account.apiToken}")
                        .post(form)
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("Real-Debrid unrestrict failed (HTTP ${resp.code})")
                        DebridJsonParsers.parseRealDebridUnrestrictJson(resp.body?.string().orEmpty())
                            ?: error("Real-Debrid did not return a direct stream URL")
                    }
                }
                DebridProviderType.TORBOX -> {
                    val url = "${account.providerType.baseApiUrl}/torrents/requestdl" +
                        "?token=${URLEncoder.encode(account.apiToken, "UTF-8")}" +
                        "&torrent_id=${URLEncoder.encode(file.torrentId, "UTF-8")}" +
                        "&file_id=${URLEncoder.encode(file.fileId, "UTF-8")}"
                    val req = Request.Builder().url(url).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("TorBox requestdl failed (HTTP ${resp.code})")
                        DebridJsonParsers.parseTorBoxRequestDlJson(resp.body?.string().orEmpty())
                            ?: error("TorBox did not return a direct CDN URL")
                    }
                }
                DebridProviderType.ALLDEBRID -> {
                    val url = "${account.providerType.baseApiUrl}/link/unlock?agent=aeroplayer" +
                        "&apikey=${URLEncoder.encode(account.apiToken, "UTF-8")}" +
                        "&link=${URLEncoder.encode(file.linkOrUrl, "UTF-8")}"
                    val req = Request.Builder().url(url).get().build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) error("AllDebrid unlock failed (HTTP ${resp.code})")
                        DebridJsonParsers.parseAllDebridUnlockJson(resp.body?.string().orEmpty())
                            ?: error("AllDebrid did not return an unlocked stream URL")
                    }
                }
                DebridProviderType.SEANIME_DEBRID -> {
                    val direct = file.linkOrUrl.trim()
                    if (direct.startsWith("http")) direct
                    else {
                        val srv = seanimeServer ?: error("Seanime server missing")
                        "${srv.baseUrl.trimEnd('/')}/api/v1/debrid/torrent/stream?id=${URLEncoder.encode(file.torrentId, "UTF-8")}"
                    }
                }
            }
            val policy = PlaybackSourcePolicy.validatePlaybackUri(
                rawUri = resolved,
                allowSelfHostedLan = account.providerType == DebridProviderType.SEANIME_DEBRID
            )
            if (!policy.allowed) error(policy.reason ?: "Blocked unsafe Debrid stream URL")
            resolved
        }
    }

    suspend fun fetchJsonRepositoryIndex(rawIndexUrl: String): Result<JsonRepositoryParseResult> =
        withContext(Dispatchers.IO) {
            val validation = SourceUrlValidator.validateRemoteSourceUrl(
                rawUrl = rawIndexUrl,
                requireHttps = false,
                requireStandardPort = false
            )
            if (!validation.isValid || validation.normalizedUrl.isNullOrBlank()) {
                return@withContext Result.failure(
                    IllegalArgumentException(validation.reason ?: "Invalid JSON repository index URL")
                )
            }
            runCatching {
                val req = Request.Builder()
                    .url(validation.normalizedUrl)
                    .header("Accept", "application/json")
                    .get()
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) error("Repository index returned HTTP ${resp.code}")
                    JsonRepositoryIndexParser.parseDirectoryIndexJson(resp.body?.string().orEmpty())
                }
            }
        }
}

/**
 * Decoupled [StreamProvider] matching user personal Debrid cloud cache against Discover titles/episodes.
 */
class DebridStreamProvider(
    private val account: DebridAccountConfig,
    private val client: DebridCloudClient,
    private val seanimeServer: SelfHostedServerConfig? = null
) : StreamProvider {
    override val id: String = "debrid_${account.id}"
    override val name: String = account.displayName

    override suspend fun resolveStreams(request: StreamResolveRequest): List<ResolvedStream> {
        if (!account.enabled) return emptyList()
        val queryTokens = request.title.lowercase()
            .replace(Regex("[^a-z0-9]+"), " ")
            .split(" ")
            .filter { it.length >= 2 }
            .toSet()
        if (queryTokens.isEmpty()) return emptyList()

        val torrents = client.fetchCachedTorrents(account, seanimeServer).getOrDefault(emptyList())
        val out = mutableListOf<ResolvedStream>()

        for (torrent in torrents) {
            val haystack = torrent.filename.lowercase()
            val candidateTokens = haystack.replace(Regex("[^a-z0-9]+"), " ").split(" ").toSet()
            val matchedCount = queryTokens.count { candidateTokens.contains(it) }
            if (matchedCount.toFloat() / queryTokens.size.toFloat() < 0.7f) continue

            val filesToTry = if (torrent.files.isNotEmpty()) torrent.files else emptyList()
            val matchingFile = filesToTry.firstOrNull { f ->
                val fn = f.fileName.lowercase()
                val ep = request.episodeNumber
                if (ep == null) f.isPlayableVideo || filesToTry.size == 1
                else {
                    val e2 = ep.toString().padStart(2, '0')
                    fn.contains("e$e2") || fn.contains(" $e2") || fn.contains("-$e2") || fn.contains("ep$ep")
                }
            } ?: filesToTry.firstOrNull() ?: continue

            val directUrl = client.resolveDirectStreamUrl(account, matchingFile, seanimeServer).getOrNull() ?: continue
            val rank = when {
                matchingFile.fileName.contains("2160") || matchingFile.fileName.contains("4k", true) -> 2160
                matchingFile.fileName.contains("1080") -> 1080
                matchingFile.fileName.contains("720") -> 720
                else -> 1080
            }
            out += ResolvedStream(
                id = "debrid_${account.id}_${torrent.id}_${matchingFile.fileId}",
                providerId = id,
                providerName = "${account.displayName} Cloud",
                sourceType = ResolvedStreamSourceType.DEBRID_CLOUD,
                label = matchingFile.fileName,
                qualityLabel = if (rank == 2160) "4K Cloud" else "${rank}p Cloud",
                resolutionRank = rank,
                streamUrl = directUrl,
                isSelfHostedLan = account.providerType == DebridProviderType.SEANIME_DEBRID,
                transportLabel = account.providerType.displayName
            )
            if (out.size >= 4) break
        }
        return out
    }
}
