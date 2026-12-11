package com.emptysol.aeroplayer.discover

import android.content.Context
import com.emptysol.aeroplayer.core.LayerDispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.TimeUnit

typealias DiscoverWatchProgress = DiscoverWatchProgressEntry
typealias DiscoverUserReview = DiscoverUserReviewEntry

data class DiscoverWatchProgressEntry(
    val itemId: String,
    val title: String,
    val categoryName: String,
    val posterUrl: String?,
    val streamUrl: String?,
    val torrentUrl: String?,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val episodeTitle: String = "",
    val progressFraction: Float = 0.15f,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val canonicalKey: String get() = itemId
    val lastStreamUrl: String get() = streamUrl ?: ""
    val lastEpisodeTitle: String? get() = episodeTitle.takeIf { it.isNotBlank() }
}

data class DiscoverUserReviewEntry(
    val itemId: String,
    val title: String,
    val ratingOutOfTen: Int,
    val moodTags: List<String>,
    val note: String,
    val updatedAtMs: Long = System.currentTimeMillis()
) {
    val userRating: Int get() = ratingOutOfTen
}

data class CustomDiscoverSourcePlugin(
    val id: String,
    val name: String,
    val type: String, // "TORZNAB_RSS" or "JSON_RSS_FEED"
    val endpointUrl: String,
    val enabled: Boolean = true
) {
    val pluginType: String get() = type
}

/**
 * Isolated persistence & smart offline cache manager for the standalone Aero Discover app:
 * 1. Persistent Watchlist / Favorites (`My List`)
 * 2. Continue Watching episode & movie progress tracker
 * 3. User ratings & mood tags (inspired by Ref 6 "Flick" review & mood tags)
 * 4. Custom Torznab / RSS 2.0 Torrent Indexer plug-ins
 * 5. Smart Offline Metadata & Subtitle (.srt/.vtt) Disk Cache (`filesDir/aero_discover_cache`)
 * 6. Portable Watch-Progress & Watchlist Export / Import (Trakt / MAL / JSON compatible)
 */
class DiscoverPersistenceManager(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("aero_discover_isolated_store", Context.MODE_PRIVATE)
    private val offlineCacheDir = File(appContext.filesDir, "aero_discover_cache").apply { mkdirs() }
    private val subtitleCacheDir = File(offlineCacheDir, "subtitles").apply { mkdirs() }

    private val okHttp = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    private val _watchlistItems = MutableStateFlow<List<DiscoverItem>>(loadWatchlistInternal())
    val watchlistItems: StateFlow<List<DiscoverItem>> = _watchlistItems.asStateFlow()

    private val _watchProgressList = MutableStateFlow<List<DiscoverWatchProgressEntry>>(loadProgressInternal())
    val watchProgressList: StateFlow<List<DiscoverWatchProgressEntry>> = _watchProgressList.asStateFlow()

    private val _userReviews = MutableStateFlow<Map<String, DiscoverUserReviewEntry>>(loadReviewsInternal())
    val userReviews: StateFlow<Map<String, DiscoverUserReviewEntry>> = _userReviews.asStateFlow()

    private val _customPlugins = MutableStateFlow<List<CustomDiscoverSourcePlugin>>(loadPluginsInternal())
    val customPlugins: StateFlow<List<CustomDiscoverSourcePlugin>> = _customPlugins.asStateFlow()

    fun isInWatchlist(itemId: String): Boolean {
        return _watchlistItems.value.any { it.id == itemId || it.canonicalKey == itemId }
    }

    suspend fun toggleWatchlist(item: DiscoverItem) = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val current = _watchlistItems.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.id == item.id || it.canonicalKey == item.canonicalKey }
        if (existingIdx >= 0) {
            current.removeAt(existingIdx)
        } else {
            current.add(0, item)
            cacheItemMetadataOffline(item)
        }
        _watchlistItems.value = current
        saveWatchlistInternal(current)
    }

    suspend fun removeWatchProgress(itemIdOrKey: String) = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val updated = _watchProgressList.value.filterNot { it.itemId == itemIdOrKey || it.canonicalKey == itemIdOrKey }
        _watchProgressList.value = updated
        saveProgressInternal(updated)
    }

    suspend fun recordWatchProgress(
        item: DiscoverItem,
        streamUrl: String?,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        episodeTitle: String = "",
        progressFraction: Float = 0.22f
    ) = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val current = _watchProgressList.value.toMutableList()
        current.removeAll { it.itemId == item.id || it.itemId == item.canonicalKey }
        current.add(
            0,
            DiscoverWatchProgressEntry(
                itemId = item.id,
                title = item.title,
                categoryName = item.category.label,
                posterUrl = item.posterUrl,
                streamUrl = streamUrl ?: item.bestSource?.streamUrl,
                torrentUrl = item.bestSource?.torrentOrMagnetUrl,
                seasonNumber = seasonNumber,
                episodeNumber = episodeNumber,
                episodeTitle = episodeTitle,
                progressFraction = progressFraction.coerceIn(0.05f, 1.0f),
                updatedAtMs = System.currentTimeMillis()
            )
        )
        val trimmed = current.take(30)
        _watchProgressList.value = trimmed
        saveProgressInternal(trimmed)
        cacheItemMetadataOffline(item)
    }

    suspend fun saveUserReview(
        itemId: String,
        title: String,
        ratingOutOfTen: Int,
        moodTags: List<String>,
        note: String
    ) = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val updated = _userReviews.value.toMutableMap()
        updated[itemId] = DiscoverUserReviewEntry(
            itemId = itemId,
            title = title,
            ratingOutOfTen = ratingOutOfTen.coerceIn(1, 10),
            moodTags = moodTags,
            note = note.trim()
        )
        _userReviews.value = updated
        saveReviewsInternal(updated.values.toList())
    }

    suspend fun addCustomPlugin(name: String, type: String, endpointUrl: String) =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            val cleanUrl = endpointUrl.trim().removeSuffix("/")
            if (cleanUrl.isBlank()) return@withContext
            val current = _customPlugins.value.toMutableList()
            val id = "custom_${System.currentTimeMillis()}"
            current.add(
                CustomDiscoverSourcePlugin(
                    id = id,
                    name = name.trim().ifBlank { cleanUrl.substringAfter("://") },
                    type = type,
                    endpointUrl = cleanUrl,
                    enabled = true
                )
            )
            _customPlugins.value = current
            savePluginsInternal(current)
        }

    suspend fun removeCustomPlugin(pluginId: String) =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            val current = _customPlugins.value.filterNot { it.id == pluginId }
            _customPlugins.value = current
            savePluginsInternal(current)
        }

    /**
     * Smart Offline Auto-Cache: persists item metadata JSON + downloads .srt/.vtt subtitles to disk
     * so downloaded movies/episodes retain their rich synopsis, poster URL, and subtitles offline.
     */
    suspend fun cacheItemMetadataOffline(item: DiscoverItem) =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            try {
                val safeId = item.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
                val metaFile = File(offlineCacheDir, "$safeId.json")
                metaFile.writeText(serializeDiscoverItem(item).toString())

                // Proactively cache first 2 subtitle tracks on disk
                val subTracks = (item.sources.flatMap { it.subtitles } +
                    item.seasons.flatMap { s -> s.episodes.flatMap { it.subtitles } })
                    .distinctBy { it.url }
                    .take(2)

                for (sub in subTracks) {
                    if (!sub.url.startsWith("http")) continue
                    val ext = if (sub.url.endsWith(".vtt", true)) "vtt" else "srt"
                    val subFile = File(subtitleCacheDir, "${safeId}_${sub.language}.$ext")
                    if (!subFile.exists()) {
                        val req = Request.Builder()
                            .url(sub.url)
                            .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME}")
                            .build()
                        okHttp.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                resp.body?.bytes()?.let { subFile.writeBytes(it) }
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
            }
        }

    fun getOfflineCacheStats(): Pair<Int, Long> {
        val files = offlineCacheDir.walkTopDown().filter { it.isFile }.toList()
        return files.size to files.sumOf { it.length() }
    }

    suspend fun clearOfflineCache() = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        try {
            offlineCacheDir.deleteRecursively()
            offlineCacheDir.mkdirs()
            subtitleCacheDir.mkdirs()
        } catch (_: Throwable) {
        }
    }

    /**
     * Portable JSON Export (Watchlist + Continue Watching + User Ratings/Moods) compatible with
     * backup/restore and external tracker scripts.
     */
    fun exportWatchDataJson(): String {
        val root = JSONObject().apply {
            put("app", "AeroDiscover")
            put("version", 1)
            put("exportedAtMs", System.currentTimeMillis())
            put("watchlist", JSONArray().apply {
                _watchlistItems.value.forEach { put(serializeDiscoverItem(it)) }
            })
            put("watchProgress", JSONArray().apply {
                _watchProgressList.value.forEach { p ->
                    put(JSONObject().apply {
                        put("itemId", p.itemId)
                        put("title", p.title)
                        put("categoryName", p.categoryName)
                        put("posterUrl", p.posterUrl ?: "")
                        put("streamUrl", p.streamUrl ?: "")
                        put("torrentUrl", p.torrentUrl ?: "")
                        put("seasonNumber", p.seasonNumber)
                        put("episodeNumber", p.episodeNumber)
                        put("episodeTitle", p.episodeTitle)
                        put("progressFraction", p.progressFraction.toDouble())
                        put("updatedAtMs", p.updatedAtMs)
                    })
                }
            })
            put("reviews", JSONArray().apply {
                _userReviews.value.values.forEach { r ->
                    put(JSONObject().apply {
                        put("itemId", r.itemId)
                        put("title", r.title)
                        put("ratingOutOfTen", r.ratingOutOfTen)
                        put("moodTags", JSONArray(r.moodTags))
                        put("note", r.note)
                        put("updatedAtMs", r.updatedAtMs)
                    })
                }
            })
        }
        return root.toString(2)
    }

    suspend fun importWatchDataJson(rawJson: String): Result<Int> =
        withContext(LayerDispatchers.discoverNetworkDispatcher) {
            try {
                val root = JSONObject(rawJson.trim())
                var importedCount = 0

                root.optJSONArray("watchlist")?.let { arr ->
                    val list = (0 until arr.length()).mapNotNull { idx ->
                        arr.optJSONObject(idx)?.let { deserializeDiscoverItem(it) }
                    }
                    if (list.isNotEmpty()) {
                        val merged = (list + _watchlistItems.value).distinctBy { it.id }
                        _watchlistItems.value = merged
                        saveWatchlistInternal(merged)
                        importedCount += list.size
                    }
                }

                root.optJSONArray("watchProgress")?.let { arr ->
                    val list = (0 until arr.length()).mapNotNull { idx ->
                        arr.optJSONObject(idx)?.let { o ->
                            DiscoverWatchProgressEntry(
                                itemId = o.optString("itemId"),
                                title = o.optString("title"),
                                categoryName = o.optString("categoryName", "Movies"),
                                posterUrl = o.optString("posterUrl").takeIf { it.isNotBlank() },
                                streamUrl = o.optString("streamUrl").takeIf { it.isNotBlank() },
                                torrentUrl = o.optString("torrentUrl").takeIf { it.isNotBlank() },
                                seasonNumber = o.optInt("seasonNumber", 1),
                                episodeNumber = o.optInt("episodeNumber", 1),
                                episodeTitle = o.optString("episodeTitle"),
                                progressFraction = o.optDouble("progressFraction", 0.2).toFloat(),
                                updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                            )
                        }
                    }
                    if (list.isNotEmpty()) {
                        val merged = (list + _watchProgressList.value).distinctBy { it.itemId }.take(30)
                        _watchProgressList.value = merged
                        saveProgressInternal(merged)
                        importedCount += list.size
                    }
                }

                Result.success(importedCount)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    // -------------------------------------------------------------------------
    // Internal JSON Serialization
    // -------------------------------------------------------------------------

    private fun serializeDiscoverItem(item: DiscoverItem): JSONObject {
        return JSONObject().apply {
            put("id", item.id)
            put("canonicalKey", item.canonicalKey)
            put("title", item.title)
            if (item.year != null) put("year", item.year)
            put("category", item.category.name)
            put("isSeries", item.isSeries)
            put("isAnime", item.isAnime)
            put("licenseLabel", item.licenseLabel)
            put("durationLabel", item.durationLabel)
            if (item.rating != null) put("rating", item.rating.toDouble())
            put("genres", JSONArray(item.genres))
            put("synopsis", item.synopsis ?: "")
            put("posterUrl", item.posterUrl ?: "")
            put("backdropUrl", item.backdropUrl ?: "")
            put("archiveIdentifier", item.archiveIdentifier ?: "")
            put("metadataSource", item.metadataSource.name)
            put("streamUrl", item.bestSource?.streamUrl ?: "")
            put("directDownloadUrl", item.bestSource?.directDownloadUrl ?: "")
            put("torrentOrMagnetUrl", item.bestSource?.torrentOrMagnetUrl ?: "")
            put("qualityLabel", item.bestSource?.qualityLabel ?: "HD")
        }
    }

    private fun deserializeDiscoverItem(o: JSONObject): DiscoverItem? {
        val id = o.optString("id").takeIf { it.isNotBlank() } ?: return null
        val title = o.optString("title").takeIf { it.isNotBlank() } ?: return null
        val cat = try {
            DiscoverCategory.valueOf(o.optString("category", "MOVIES"))
        } catch (_: Throwable) {
            DiscoverCategory.MOVIES
        }
        val metaSource = try {
            MetadataSourceType.valueOf(o.optString("metadataSource", "NATIVE"))
        } catch (_: Throwable) {
            MetadataSourceType.NATIVE
        }
        val genres = mutableListOf<String>()
        o.optJSONArray("genres")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optString(i).takeIf { it.isNotBlank() }?.let { genres.add(it) }
            }
        }
        val streamUrl = o.optString("streamUrl").takeIf { it.isNotBlank() }
        val directUrl = o.optString("directDownloadUrl").takeIf { it.isNotBlank() }
        val torrentUrl = o.optString("torrentOrMagnetUrl").takeIf { it.isNotBlank() }
        val quality = o.optString("qualityLabel", "HD")

        return DiscoverItem(
            id = id,
            canonicalKey = o.optString("canonicalKey").ifBlank { DiscoverDeduplicatorAndMatcher.normalizeTitle(title) },
            title = title,
            year = o.optInt("year", 0).takeIf { it > 1900 },
            category = cat,
            isSeries = o.optBoolean("isSeries", false),
            isAnime = o.optBoolean("isAnime", false),
            licenseLabel = o.optString("licenseLabel", "Open Access"),
            durationLabel = o.optString("durationLabel", ""),
            rating = o.optDouble("rating", Double.NaN).takeIf { !it.isNaN() && it > 0.0 }?.toFloat(),
            genres = genres,
            synopsis = o.optString("synopsis").takeIf { it.isNotBlank() },
            posterUrl = o.optString("posterUrl").takeIf { it.isNotBlank() },
            backdropUrl = o.optString("backdropUrl").takeIf { it.isNotBlank() },
            archiveIdentifier = o.optString("archiveIdentifier").takeIf { it.isNotBlank() },
            metadataSource = metaSource,
            metadataConfidence = if (metaSource != MetadataSourceType.NONE) 0.9f else 0f,
            sources = if (streamUrl != null || torrentUrl != null) {
                listOf(
                    DiscoverStreamSource(
                        id = "${id}_saved_src",
                        provider = DiscoverProviderId.INTERNET_ARCHIVE,
                        serverLabel = "Saved Stream Mirror",
                        qualityLabel = quality,
                        resolutionRank = 1080,
                        transport = StreamTransportType.DIRECT_MP4,
                        streamUrl = streamUrl,
                        directDownloadUrl = directUrl ?: streamUrl,
                        torrentOrMagnetUrl = torrentUrl,
                        healthScore = 90
                    )
                )
            } else emptyList()
        )
    }

    private fun loadWatchlistInternal(): List<DiscoverItem> {
        val raw = prefs.getString("watchlist_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.let(::deserializeDiscoverItem) }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveWatchlistInternal(items: List<DiscoverItem>) {
        val arr = JSONArray()
        items.forEach { arr.put(serializeDiscoverItem(it)) }
        prefs.edit().putString("watchlist_json", arr.toString()).apply()
    }

    private fun loadProgressInternal(): List<DiscoverWatchProgressEntry> {
        val raw = prefs.getString("progress_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                DiscoverWatchProgressEntry(
                    itemId = o.optString("itemId"),
                    title = o.optString("title"),
                    categoryName = o.optString("categoryName", "Movies"),
                    posterUrl = o.optString("posterUrl").takeIf { it.isNotBlank() },
                    streamUrl = o.optString("streamUrl").takeIf { it.isNotBlank() },
                    torrentUrl = o.optString("torrentUrl").takeIf { it.isNotBlank() },
                    seasonNumber = o.optInt("seasonNumber", 1),
                    episodeNumber = o.optInt("episodeNumber", 1),
                    episodeTitle = o.optString("episodeTitle"),
                    progressFraction = o.optDouble("progressFraction", 0.2).toFloat(),
                    updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun saveProgressInternal(list: List<DiscoverWatchProgressEntry>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("itemId", p.itemId)
                put("title", p.title)
                put("categoryName", p.categoryName)
                put("posterUrl", p.posterUrl ?: "")
                put("streamUrl", p.streamUrl ?: "")
                put("torrentUrl", p.torrentUrl ?: "")
                put("seasonNumber", p.seasonNumber)
                put("episodeNumber", p.episodeNumber)
                put("episodeTitle", p.episodeTitle)
                put("progressFraction", p.progressFraction.toDouble())
                put("updatedAtMs", p.updatedAtMs)
            })
        }
        prefs.edit().putString("progress_json", arr.toString()).apply()
    }

    private fun loadReviewsInternal(): Map<String, DiscoverUserReviewEntry> {
        val raw = prefs.getString("reviews_json", null) ?: return emptyMap()
        return try {
            val arr = JSONArray(raw)
            val map = linkedMapOf<String, DiscoverUserReviewEntry>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("itemId").takeIf { it.isNotBlank() } ?: continue
                val moods = mutableListOf<String>()
                o.optJSONArray("moodTags")?.let { mArr ->
                    for (j in 0 until mArr.length()) {
                        mArr.optString(j).takeIf { it.isNotBlank() }?.let { moods.add(it) }
                    }
                }
                map[id] = DiscoverUserReviewEntry(
                    itemId = id,
                    title = o.optString("title"),
                    ratingOutOfTen = o.optInt("ratingOutOfTen", 8),
                    moodTags = moods,
                    note = o.optString("note"),
                    updatedAtMs = o.optLong("updatedAtMs", System.currentTimeMillis())
                )
            }
            map
        } catch (_: Throwable) {
            emptyMap()
        }
    }

    private fun saveReviewsInternal(list: List<DiscoverUserReviewEntry>) {
        val arr = JSONArray()
        list.forEach { r ->
            arr.put(JSONObject().apply {
                put("itemId", r.itemId)
                put("title", r.title)
                put("ratingOutOfTen", r.ratingOutOfTen)
                put("moodTags", JSONArray(r.moodTags))
                put("note", r.note)
                put("updatedAtMs", r.updatedAtMs)
            })
        }
        prefs.edit().putString("reviews_json", arr.toString()).apply()
    }

    private fun loadPluginsInternal(): List<CustomDiscoverSourcePlugin> {
        val raw = prefs.getString("custom_plugins_json", null) ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                CustomDiscoverSourcePlugin(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    type = o.optString("type", "TORZNAB_RSS"),
                    endpointUrl = o.optString("endpointUrl"),
                    enabled = o.optBoolean("enabled", true)
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun savePluginsInternal(list: List<CustomDiscoverSourcePlugin>) {
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("type", p.type)
                put("endpointUrl", p.endpointUrl)
                put("enabled", p.enabled)
            })
        }
        prefs.edit().putString("custom_plugins_json", arr.toString()).apply()
    }
}
