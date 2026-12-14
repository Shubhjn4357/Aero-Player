package com.emptysol.aeroplayer.openscreen

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/**
 * Native Kotlin translation of openScreen's React contexts & hooks:
 * - MediaTypeContext (strict Anime / Movies / TV Series isolation)
 * - WatchlistContext (5-status state machine + auto-completion + aired episode syncing)
 * - ContinueWatchingContext (resume carousel + per-episode watched map)
 * - useRecentSearches (per-media-type recent searches)
 */
class OpenScreenStateStore(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _activeMediaType = MutableStateFlow(
        OpenScreenMediaType.fromKey(prefs.getString(KEY_ACTIVE_MEDIA_TYPE, "anime"))
    )
    val activeMediaType: StateFlow<OpenScreenMediaType> = _activeMediaType.asStateFlow()

    private val _watchlist = MutableStateFlow(loadWatchlist())
    val watchlist: StateFlow<List<OpenScreenWatchlistItem>> = _watchlist.asStateFlow()

    private val _continueWatching = MutableStateFlow(loadContinueWatching())
    val continueWatching: StateFlow<List<OpenScreenContinueWatchingItem>> = _continueWatching.asStateFlow()

    // Map<mediaKey, Map<episodeKey, progressPercent>> where episodeKey = "S{season}E{ep}" or "{ep}"
    private val _watchedMap = MutableStateFlow(loadWatchedMap())
    val watchedMap: StateFlow<Map<String, Map<String, Int>>> = _watchedMap.asStateFlow()

    private val _recentSearches = MutableStateFlow(loadAllRecentSearches())
    val recentSearches: StateFlow<Map<OpenScreenMediaType, List<String>>> = _recentSearches.asStateFlow()

    // ---- Media Type Isolation ----

    fun setActiveMediaType(type: OpenScreenMediaType) {
        _activeMediaType.value = type
        prefs.edit().putString(KEY_ACTIVE_MEDIA_TYPE, type.key).apply()
    }

    // ---- Watchlist State Machine (exact openScreen semantics) ----

    fun addOrUpdateWatchlist(item: OpenScreenMediaItem, status: OpenScreenWatchStatus = OpenScreenWatchStatus.PLAN_TO_WATCH) {
        val current = _watchlist.value
        val existing = current.firstOrNull { it.id == item.id && it.mediaType == item.mediaType }
        val updated = if (existing != null) {
            updateWatchlistStatusInternal(current, item.id, item.mediaType, status)
        } else {
            val totalEps = item.totalEpisodes?.takeIf { it > 0 }
            val initialProgress = when {
                status == OpenScreenWatchStatus.COMPLETED && totalEps != null -> totalEps
                status == OpenScreenWatchStatus.WATCHING -> 1
                else -> 0
            }
            val newEntry = OpenScreenWatchlistItem(
                id = item.id,
                title = item.title,
                subtitle = item.subtitle,
                imageUrl = item.imageUrl,
                score = item.score,
                typeLabel = item.typeLabel,
                mediaType = item.mediaType,
                status = status,
                addedAtMs = System.currentTimeMillis(),
                progressEp = initialProgress,
                totalEps = totalEps
            )
            listOf(newEntry) + current
        }
        _watchlist.value = updated
        saveWatchlist(updated)
    }

    fun updateWatchlistStatus(id: String, mediaType: OpenScreenMediaType, status: OpenScreenWatchStatus) {
        val updated = updateWatchlistStatusInternal(_watchlist.value, id, mediaType, status)
        _watchlist.value = updated
        saveWatchlist(updated)
    }

    fun updateWatchlistProgress(id: String, mediaType: OpenScreenMediaType, newEp: Int) {
        val updated = _watchlist.value.map { entry ->
            if (entry.id != id || entry.mediaType != mediaType) return@map entry
            val maxEps = entry.totalEps?.takeIf { it > 0 } ?: Int.MAX_VALUE
            val clamped = newEp.coerceIn(0, maxEps)
            val newStatus = when {
                entry.totalEps != null && entry.totalEps > 0 && clamped >= entry.totalEps -> OpenScreenWatchStatus.COMPLETED
                entry.totalEps != null && clamped < entry.totalEps && entry.status == OpenScreenWatchStatus.COMPLETED -> OpenScreenWatchStatus.WATCHING
                clamped > 0 && entry.status == OpenScreenWatchStatus.PLAN_TO_WATCH -> OpenScreenWatchStatus.WATCHING
                else -> entry.status
            }
            entry.copy(progressEp = clamped, status = newStatus)
        }
        _watchlist.value = updated
        saveWatchlist(updated)
    }

    fun syncWatchlistProgress(item: OpenScreenMediaItem, epNumber: Int, totalEpsOverride: Int? = null) {
        val safeEp = epNumber.coerceAtLeast(1)
        val current = _watchlist.value
        val existing = current.firstOrNull { it.id == item.id && it.mediaType == item.mediaType }
        val effectiveTotal = maxOf(
            totalEpsOverride ?: 0,
            item.totalEpisodes ?: 0,
            existing?.totalEps ?: 0
        ).takeIf { it > 0 }

        val updated = if (existing != null) {
            val newProgress = maxOf(existing.progressEp, safeEp)
            val newStatus = when {
                effectiveTotal != null && newProgress >= effectiveTotal -> OpenScreenWatchStatus.COMPLETED
                existing.status == OpenScreenWatchStatus.COMPLETED && effectiveTotal != null && effectiveTotal > newProgress -> OpenScreenWatchStatus.WATCHING
                existing.status in setOf(
                    OpenScreenWatchStatus.PLAN_TO_WATCH,
                    OpenScreenWatchStatus.ON_HOLD,
                    OpenScreenWatchStatus.DROPPED
                ) -> OpenScreenWatchStatus.WATCHING
                else -> existing.status
            }
            current.map { e ->
                if (e.id == item.id && e.mediaType == item.mediaType) {
                    e.copy(
                        title = item.title.ifBlank { e.title },
                        subtitle = item.subtitle.ifBlank { e.subtitle },
                        imageUrl = item.imageUrl.ifBlank { e.imageUrl },
                        progressEp = newProgress,
                        totalEps = effectiveTotal ?: e.totalEps,
                        status = newStatus
                    )
                } else e
            }
        } else {
            val initialStatus = if (effectiveTotal != null && safeEp >= effectiveTotal) {
                OpenScreenWatchStatus.COMPLETED
            } else {
                OpenScreenWatchStatus.WATCHING
            }
            listOf(
                OpenScreenWatchlistItem(
                    id = item.id,
                    title = item.title,
                    subtitle = item.subtitle,
                    imageUrl = item.imageUrl,
                    score = item.score,
                    typeLabel = item.typeLabel,
                    mediaType = item.mediaType,
                    status = initialStatus,
                    addedAtMs = System.currentTimeMillis(),
                    progressEp = safeEp,
                    totalEps = effectiveTotal
                )
            ) + current
        }

        _watchlist.value = updated
        saveWatchlist(updated)
    }

    fun syncAiredTotal(id: String, mediaType: OpenScreenMediaType, totalEps: Int) {
        if (totalEps <= 0) return
        val updated = _watchlist.value.map { entry ->
            if (entry.id != id || entry.mediaType != mediaType) return@map entry
            val newTotal = maxOf(entry.totalEps ?: 0, totalEps)
            val newStatus = if (entry.status == OpenScreenWatchStatus.COMPLETED && entry.progressEp < newTotal) {
                OpenScreenWatchStatus.WATCHING
            } else {
                entry.status
            }
            entry.copy(totalEps = newTotal, status = newStatus)
        }
        _watchlist.value = updated
        saveWatchlist(updated)
    }

    fun removeFromWatchlist(id: String, mediaType: OpenScreenMediaType) {
        val updated = _watchlist.value.filterNot { it.id == id && it.mediaType == mediaType }
        _watchlist.value = updated
        saveWatchlist(updated)
    }

    fun getWatchlistItem(id: String, mediaType: OpenScreenMediaType): OpenScreenWatchlistItem? =
        _watchlist.value.firstOrNull { it.id == id && it.mediaType == mediaType }

    // ---- Continue Watching & Episode Watched Map ----

    fun markEpisodeWatched(
        mediaId: String,
        mediaType: OpenScreenMediaType,
        seasonNumber: Int = 1,
        epNumber: Int,
        progressPercent: Int = 100
    ) {
        val key = mediaCompositeKey(mediaType, mediaId)
        val epKey = episodeCompositeKey(seasonNumber, epNumber)
        val currentMap = _watchedMap.value.toMutableMap()
        val mediaEpisodes = currentMap[key].orEmpty().toMutableMap()
        mediaEpisodes[epKey] = progressPercent.coerceIn(0, 100)
        currentMap[key] = mediaEpisodes
        _watchedMap.value = currentMap
        saveWatchedMap(currentMap)
    }

    fun toggleEpisodeWatched(
        mediaId: String,
        mediaType: OpenScreenMediaType,
        seasonNumber: Int = 1,
        epNumber: Int
    ): Boolean {
        val alreadyWatched = isEpisodeWatched(mediaId, mediaType, seasonNumber, epNumber)
        markEpisodeWatched(
            mediaId = mediaId,
            mediaType = mediaType,
            seasonNumber = seasonNumber,
            epNumber = epNumber,
            progressPercent = if (alreadyWatched) 0 else 100
        )
        return !alreadyWatched
    }

    fun isEpisodeWatched(
        mediaId: String,
        mediaType: OpenScreenMediaType,
        seasonNumber: Int = 1,
        epNumber: Int
    ): Boolean {
        val key = mediaCompositeKey(mediaType, mediaId)
        val epKey = episodeCompositeKey(seasonNumber, epNumber)
        val prog = _watchedMap.value[key]?.get(epKey) ?: 0
        return prog > 0
    }

    fun saveContinueWatching(
        item: OpenScreenMediaItem,
        seasonNumber: Int = 1,
        epNumber: Int = 1,
        epTitle: String = "",
        streamType: String = "sub",
        progressPercent: Int = 25
    ) {
        markEpisodeWatched(
            mediaId = item.id,
            mediaType = item.mediaType,
            seasonNumber = seasonNumber,
            epNumber = epNumber,
            progressPercent = progressPercent.coerceAtLeast(25)
        )
        syncWatchlistProgress(item = item, epNumber = epNumber, totalEpsOverride = item.totalEpisodes)

        val filtered = _continueWatching.value.filterNot {
            it.mediaId == item.id && it.mediaType == item.mediaType
        }
        val entry = OpenScreenContinueWatchingItem(
            mediaId = item.id,
            title = item.title,
            subtitle = item.subtitle,
            imageUrl = item.imageUrl,
            mediaType = item.mediaType,
            seasonNumber = seasonNumber,
            epNumber = epNumber,
            epTitle = epTitle,
            streamType = streamType,
            updatedAtMs = System.currentTimeMillis(),
            totalEps = item.totalEpisodes,
            progressPercent = progressPercent.coerceIn(5, 100)
        )
        val updated = (listOf(entry) + filtered).take(MAX_CONTINUE_WATCHING)
        _continueWatching.value = updated
        saveContinueWatchingList(updated)
    }

    fun removeFromContinueWatching(mediaId: String, mediaType: OpenScreenMediaType) {
        val updated = _continueWatching.value.filterNot { it.mediaId == mediaId && it.mediaType == mediaType }
        _continueWatching.value = updated
        saveContinueWatchingList(updated)
    }

    // ---- Per-MediaType Recent Searches ----

    fun addRecentSearch(mediaType: OpenScreenMediaType, query: String) {
        val clean = query.trim()
        if (clean.length < 2) return
        val map = _recentSearches.value.toMutableMap()
        val existing = map[mediaType].orEmpty().filterNot { it.equals(clean, ignoreCase = true) }
        map[mediaType] = (listOf(clean) + existing).take(MAX_RECENT_SEARCHES)
        _recentSearches.value = map
        saveRecentSearches(mediaType, map[mediaType].orEmpty())
    }

    fun removeRecentSearch(mediaType: OpenScreenMediaType, query: String) {
        val map = _recentSearches.value.toMutableMap()
        map[mediaType] = map[mediaType].orEmpty().filterNot { it.equals(query, ignoreCase = true) }
        _recentSearches.value = map
        saveRecentSearches(mediaType, map[mediaType].orEmpty())
    }

    fun clearRecentSearches(mediaType: OpenScreenMediaType) {
        val map = _recentSearches.value.toMutableMap()
        map[mediaType] = emptyList()
        _recentSearches.value = map
        saveRecentSearches(mediaType, emptyList())
    }

    // ---- Private Helpers & Persistence ----

    private fun updateWatchlistStatusInternal(
        list: List<OpenScreenWatchlistItem>,
        id: String,
        mediaType: OpenScreenMediaType,
        status: OpenScreenWatchStatus
    ): List<OpenScreenWatchlistItem> {
        return list.map { entry ->
            if (entry.id != id || entry.mediaType != mediaType) return@map entry
            var prog = entry.progressEp
            when {
                status == OpenScreenWatchStatus.COMPLETED && entry.totalEps != null && entry.totalEps > 0 -> prog = entry.totalEps
                status == OpenScreenWatchStatus.WATCHING && prog == 0 -> prog = 1
                status == OpenScreenWatchStatus.PLAN_TO_WATCH && entry.totalEps != null && prog >= entry.totalEps -> prog = 0
            }
            entry.copy(status = status, progressEp = prog)
        }
    }

    private fun loadWatchlist(): List<OpenScreenWatchlistItem> {
        val raw = prefs.getString(KEY_WATCHLIST, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        OpenScreenWatchlistItem(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            subtitle = o.optString("subtitle"),
                            imageUrl = o.optString("imageUrl"),
                            score = o.optDouble("score", Double.NaN).takeIf { !it.isNaN() },
                            typeLabel = o.optString("typeLabel", "TV"),
                            mediaType = OpenScreenMediaType.fromKey(o.optString("mediaType")),
                            status = OpenScreenWatchStatus.fromLabel(o.optString("status")),
                            addedAtMs = o.optLong("addedAtMs", 0L),
                            progressEp = o.optInt("progressEp", 0),
                            totalEps = o.optInt("totalEps", 0).takeIf { it > 0 }
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveWatchlist(items: List<OpenScreenWatchlistItem>) {
        val arr = JSONArray()
        items.forEach { w ->
            arr.put(
                JSONObject()
                    .put("id", w.id)
                    .put("title", w.title)
                    .put("subtitle", w.subtitle)
                    .put("imageUrl", w.imageUrl)
                    .put("score", w.score ?: JSONObject.NULL)
                    .put("typeLabel", w.typeLabel)
                    .put("mediaType", w.mediaType.key)
                    .put("status", w.status.label)
                    .put("addedAtMs", w.addedAtMs)
                    .put("progressEp", w.progressEp)
                    .put("totalEps", w.totalEps ?: 0)
            )
        }
        prefs.edit().putString(KEY_WATCHLIST, arr.toString()).apply()
    }

    private fun loadContinueWatching(): List<OpenScreenContinueWatchingItem> {
        val raw = prefs.getString(KEY_CONTINUE_WATCHING, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        OpenScreenContinueWatchingItem(
                            mediaId = o.optString("mediaId"),
                            title = o.optString("title"),
                            subtitle = o.optString("subtitle"),
                            imageUrl = o.optString("imageUrl"),
                            mediaType = OpenScreenMediaType.fromKey(o.optString("mediaType")),
                            seasonNumber = o.optInt("seasonNumber", 1),
                            epNumber = o.optInt("epNumber", 1),
                            epTitle = o.optString("epTitle"),
                            streamType = o.optString("streamType", "sub"),
                            updatedAtMs = o.optLong("updatedAtMs", 0L),
                            totalEps = o.optInt("totalEps", 0).takeIf { it > 0 },
                            progressPercent = o.optInt("progressPercent", 25)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveContinueWatchingList(items: List<OpenScreenContinueWatchingItem>) {
        val arr = JSONArray()
        items.forEach { c ->
            arr.put(
                JSONObject()
                    .put("mediaId", c.mediaId)
                    .put("title", c.title)
                    .put("subtitle", c.subtitle)
                    .put("imageUrl", c.imageUrl)
                    .put("mediaType", c.mediaType.key)
                    .put("seasonNumber", c.seasonNumber)
                    .put("epNumber", c.epNumber)
                    .put("epTitle", c.epTitle)
                    .put("streamType", c.streamType)
                    .put("updatedAtMs", c.updatedAtMs)
                    .put("totalEps", c.totalEps ?: 0)
                    .put("progressPercent", c.progressPercent)
            )
        }
        prefs.edit().putString(KEY_CONTINUE_WATCHING, arr.toString()).apply()
    }

    private fun loadWatchedMap(): Map<String, Map<String, Int>> {
        val raw = prefs.getString(KEY_WATCHED_MAP, null) ?: return emptyMap()
        return runCatching {
            val root = JSONObject(raw)
            val result = linkedMapOf<String, Map<String, Int>>()
            val keys = root.keys()
            while (keys.hasNext()) {
                val mediaKey = keys.next()
                val inner = root.optJSONObject(mediaKey) ?: continue
                val epMap = linkedMapOf<String, Int>()
                val epKeys = inner.keys()
                while (epKeys.hasNext()) {
                    val ek = epKeys.next()
                    epMap[ek] = inner.optInt(ek, 0)
                }
                result[mediaKey] = epMap
            }
            result
        }.getOrDefault(emptyMap())
    }

    private fun saveWatchedMap(map: Map<String, Map<String, Int>>) {
        val root = JSONObject()
        map.forEach { (mediaKey, epMap) ->
            val inner = JSONObject()
            epMap.forEach { (ek, pct) ->
                if (pct > 0) inner.put(ek, pct)
            }
            if (inner.length() > 0) root.put(mediaKey, inner)
        }
        prefs.edit().putString(KEY_WATCHED_MAP, root.toString()).apply()
    }

    private fun loadAllRecentSearches(): Map<OpenScreenMediaType, List<String>> {
        return OpenScreenMediaType.entries.associateWith { type ->
            val raw = prefs.getString("${KEY_RECENT_PREFIX}${type.key}", null) ?: return@associateWith emptyList()
            runCatching {
                val arr = JSONArray(raw)
                buildList {
                    for (i in 0 until arr.length()) {
                        val s = arr.optString(i).trim()
                        if (s.isNotBlank()) add(s)
                    }
                }
            }.getOrDefault(emptyList())
        }
    }

    private fun saveRecentSearches(type: OpenScreenMediaType, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs.edit().putString("${KEY_RECENT_PREFIX}${type.key}", arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "aero_openscreen_state_prefs"
        private const val KEY_ACTIVE_MEDIA_TYPE = "active_media_type"
        private const val KEY_WATCHLIST = "watchlist_v1"
        private const val KEY_CONTINUE_WATCHING = "continue_watching_v1"
        private const val KEY_WATCHED_MAP = "watched_map_v1"
        private const val KEY_RECENT_PREFIX = "recent_searches_"
        private const val MAX_CONTINUE_WATCHING = 20
        private const val MAX_RECENT_SEARCHES = 10

        fun mediaCompositeKey(type: OpenScreenMediaType, id: String): String = "${type.key}:$id"
        fun episodeCompositeKey(season: Int, ep: Int): String = "S${season}E${ep}"
    }
}
