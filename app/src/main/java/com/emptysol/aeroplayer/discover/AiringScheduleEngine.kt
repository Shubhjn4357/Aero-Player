package com.emptysol.aeroplayer.discover

import android.content.Context
import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.domain.identity.TitleNormalizer
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.supervisorScope
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.math.abs

enum class AiringMediaFormat(val label: String) {
    ANIME("Anime"),
    WEB_SERIES("Web-Series & TV")
}

enum class AiringDayOfWeek(val calendarDay: Int, val shortLabel: String, val fullLabel: String) {
    MONDAY(Calendar.MONDAY, "Mon", "Monday"),
    TUESDAY(Calendar.TUESDAY, "Tue", "Tuesday"),
    WEDNESDAY(Calendar.WEDNESDAY, "Wed", "Wednesday"),
    THURSDAY(Calendar.THURSDAY, "Thu", "Thursday"),
    FRIDAY(Calendar.FRIDAY, "Fri", "Friday"),
    SATURDAY(Calendar.SATURDAY, "Sat", "Saturday"),
    SUNDAY(Calendar.SUNDAY, "Sun", "Sunday");

    companion object {
        fun fromEpochMs(epochMs: Long): AiringDayOfWeek {
            val cal = Calendar.getInstance().apply { timeInMillis = epochMs }
            val day = cal.get(Calendar.DAY_OF_WEEK)
            return entries.firstOrNull { it.calendarDay == day } ?: MONDAY
        }

        fun today(nowMs: Long = System.currentTimeMillis()): AiringDayOfWeek = fromEpochMs(nowMs)
    }
}

data class AiringScheduleSlot(
    val id: String,
    val externalId: String,
    val title: String,
    val episodeNumber: Int,
    val seasonNumber: Int? = null,
    val airingAtEpochMs: Long,
    val format: AiringMediaFormat,
    val posterUrl: String? = null,
    val bannerUrl: String? = null,
    val studioOrNetwork: String? = null,
    val genres: List<String> = emptyList(),
    val averageScore: Float? = null,
    val synopsis: String? = null,
    val sourceName: String,
    val dayOfWeek: AiringDayOfWeek = AiringDayOfWeek.fromEpochMs(airingAtEpochMs)
) {
    val canonicalKey: String
        get() = "${format.name.lowercase(Locale.ROOT)}:${TitleNormalizer.normalize(title)}"

    val episodeBadge: String
        get() = if (seasonNumber != null && seasonNumber > 0) {
            "S${seasonNumber} E${episodeNumber}"
        } else {
            "EP $episodeNumber"
        }
}

data class TrackedAiringSubscription(
    val canonicalKey: String,
    val title: String,
    val format: AiringMediaFormat,
    val nextEpisodeNumber: Int,
    val nextAiringAtMs: Long,
    val posterUrl: String? = null,
    val studioOrNetwork: String? = null,
    val autoCacheSubtitles: Boolean = true,
    val trackedAtMs: Long = System.currentTimeMillis()
)

data class AiringScheduleResult(
    val slots: List<AiringScheduleSlot>,
    val fromCache: Boolean,
    val errorMessage: String? = null
)

object AiringCountdownFormatter {
    fun format(airingAtEpochMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diffSec = (airingAtEpochMs - nowMs) / 1000L
        return when {
            diffSec in -300L..60L -> "LIVE NOW"
            diffSec > 60L -> {
                val days = diffSec / 86_400L
                val hours = (diffSec % 86_400L) / 3_600L
                val minutes = (diffSec % 3_600L) / 60L
                val seconds = diffSec % 60L
                when {
                    days > 0 -> "in ${days}d ${hours}h"
                    hours > 0 -> String.format(Locale.US, "in %02dh %02dm %02ds", hours, minutes, seconds)
                    else -> String.format(Locale.US, "in %02dm %02ds", minutes, seconds)
                }
            }
            else -> {
                val agoSec = abs(diffSec)
                val hours = agoSec / 3_600L
                val minutes = (agoSec % 3_600L) / 60L
                when {
                    hours >= 24 -> "Aired ${hours / 24}d ago"
                    hours > 0 -> "Aired ${hours}h ${minutes}m ago"
                    else -> "Aired ${minutes.coerceAtLeast(1)}m ago"
                }
            }
        }
    }

    fun isAiringSoon(airingAtEpochMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        val diffMs = airingAtEpochMs - nowMs
        return diffMs in -300_000L..7_200_000L
    }

    fun isAlreadyAired(airingAtEpochMs: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
        return airingAtEpochMs < nowMs - 300_000L
    }
}

/**
 * Persists user Auto-Track airing subscriptions and offline schedule cache locally.
 */
class AiringTrackStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(
        "aero_airing_schedule_store",
        Context.MODE_PRIVATE
    )

    private val _tracked = MutableStateFlow(loadTrackedInternal())
    val trackedSubscriptions: StateFlow<List<TrackedAiringSubscription>> = _tracked.asStateFlow()

    fun isTracked(canonicalKey: String): Boolean =
        _tracked.value.any { it.canonicalKey == canonicalKey }

    fun toggleTrack(slot: AiringScheduleSlot): Boolean {
        val current = _tracked.value.toMutableList()
        val existingIdx = current.indexOfFirst { it.canonicalKey == slot.canonicalKey }
        val nowTracked = if (existingIdx >= 0) {
            current.removeAt(existingIdx)
            false
        } else {
            current.add(
                0,
                TrackedAiringSubscription(
                    canonicalKey = slot.canonicalKey,
                    title = slot.title,
                    format = slot.format,
                    nextEpisodeNumber = slot.episodeNumber,
                    nextAiringAtMs = slot.airingAtEpochMs,
                    posterUrl = slot.posterUrl,
                    studioOrNetwork = slot.studioOrNetwork
                )
            )
            true
        }
        _tracked.value = current
        saveTrackedInternal(current)
        return nowTracked
    }

    fun saveCachedSchedule(slots: List<AiringScheduleSlot>) {
        val arr = JSONArray()
        slots.take(160).forEach { slot ->
            arr.put(
                JSONObject().apply {
                    put("id", slot.id)
                    put("externalId", slot.externalId)
                    put("title", slot.title)
                    put("episodeNumber", slot.episodeNumber)
                    if (slot.seasonNumber != null) put("seasonNumber", slot.seasonNumber)
                    put("airingAtEpochMs", slot.airingAtEpochMs)
                    put("format", slot.format.name)
                    put("posterUrl", slot.posterUrl ?: "")
                    put("bannerUrl", slot.bannerUrl ?: "")
                    put("studioOrNetwork", slot.studioOrNetwork ?: "")
                    put("genres", JSONArray(slot.genres))
                    if (slot.averageScore != null) put("averageScore", slot.averageScore.toDouble())
                    put("synopsis", slot.synopsis ?: "")
                    put("sourceName", slot.sourceName)
                }
            )
        }
        prefs.edit()
            .putString(KEY_CACHED_SCHEDULE, arr.toString())
            .putLong(KEY_CACHE_TIMESTAMP, System.currentTimeMillis())
            .apply()
    }

    fun isCacheFresh(maxAgeMs: Long = 2L * 60L * 60L * 1000L): Boolean {
        val ts = prefs.getLong(KEY_CACHE_TIMESTAMP, 0L)
        return ts > 0L && (System.currentTimeMillis() - ts) < maxAgeMs
    }

    fun loadCachedSchedule(): List<AiringScheduleSlot> {
        val raw = prefs.getString(KEY_CACHED_SCHEDULE, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val genresArr = o.optJSONArray("genres")
                    val genres = buildList {
                        if (genresArr != null) {
                            for (g in 0 until genresArr.length()) {
                                val s = genresArr.optString(g)
                                if (s.isNotBlank()) add(s)
                            }
                        }
                    }
                    val format = runCatching {
                        AiringMediaFormat.valueOf(o.optString("format", AiringMediaFormat.ANIME.name))
                    }.getOrDefault(AiringMediaFormat.ANIME)
                    add(
                        AiringScheduleSlot(
                            id = o.optString("id"),
                            externalId = o.optString("externalId"),
                            title = o.optString("title"),
                            episodeNumber = o.optInt("episodeNumber", 1),
                            seasonNumber = if (o.has("seasonNumber")) o.optInt("seasonNumber") else null,
                            airingAtEpochMs = o.optLong("airingAtEpochMs", 0L),
                            format = format,
                            posterUrl = o.optString("posterUrl").takeIf { it.isNotBlank() },
                            bannerUrl = o.optString("bannerUrl").takeIf { it.isNotBlank() },
                            studioOrNetwork = o.optString("studioOrNetwork").takeIf { it.isNotBlank() },
                            genres = genres,
                            averageScore = if (o.has("averageScore")) o.optDouble("averageScore").toFloat() else null,
                            synopsis = o.optString("synopsis").takeIf { it.isNotBlank() },
                            sourceName = o.optString("sourceName", "Cached")
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun loadTrackedInternal(): List<TrackedAiringSubscription> {
        val raw = prefs.getString(KEY_TRACKED, null).orEmpty()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val fmt = runCatching {
                        AiringMediaFormat.valueOf(o.optString("format", AiringMediaFormat.ANIME.name))
                    }.getOrDefault(AiringMediaFormat.ANIME)
                    add(
                        TrackedAiringSubscription(
                            canonicalKey = o.optString("canonicalKey"),
                            title = o.optString("title"),
                            format = fmt,
                            nextEpisodeNumber = o.optInt("nextEpisodeNumber", 1),
                            nextAiringAtMs = o.optLong("nextAiringAtMs", 0L),
                            posterUrl = o.optString("posterUrl").takeIf { it.isNotBlank() },
                            studioOrNetwork = o.optString("studioOrNetwork").takeIf { it.isNotBlank() },
                            autoCacheSubtitles = o.optBoolean("autoCacheSubtitles", true),
                            trackedAtMs = o.optLong("trackedAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveTrackedInternal(list: List<TrackedAiringSubscription>) {
        val arr = JSONArray()
        list.forEach { sub ->
            arr.put(
                JSONObject().apply {
                    put("canonicalKey", sub.canonicalKey)
                    put("title", sub.title)
                    put("format", sub.format.name)
                    put("nextEpisodeNumber", sub.nextEpisodeNumber)
                    put("nextAiringAtMs", sub.nextAiringAtMs)
                    put("posterUrl", sub.posterUrl ?: "")
                    put("studioOrNetwork", sub.studioOrNetwork ?: "")
                    put("autoCacheSubtitles", sub.autoCacheSubtitles)
                    put("trackedAtMs", sub.trackedAtMs)
                }
            )
        }
        prefs.edit().putString(KEY_TRACKED, arr.toString()).apply()
    }

    companion object {
        private const val KEY_TRACKED = "tracked_subscriptions_v1"
        private const val KEY_CACHED_SCHEDULE = "cached_weekly_schedule_v1"
        private const val KEY_CACHE_TIMESTAMP = "cached_weekly_schedule_ts"
    }
}

/**
 * Keyless live aggregator for the Weekly Airing Schedule:
 * - AniList GraphQL (`AiringSchedule` query) for Anime broadcasts
 * - TVMaze Public Schedule API (`/schedule?country=US&date=YYYY-MM-DD`) for Web-Series & TV
 */
class AiringScheduleRepository(
    private val trackStore: AiringTrackStore? = null,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .callTimeout(12, TimeUnit.SECONDS)
        .followRedirects(true)
        .build(),
    private val aniListPostOverride: (suspend (String) -> String)? = null,
    private val tvMazeGetOverride: (suspend (String) -> String)? = null
) {

    suspend fun loadWeeklySchedule(
        forceRefresh: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): AiringScheduleResult = withContext(LayerDispatchers.discoverNetworkDispatcher) {
        val cached = trackStore?.loadCachedSchedule().orEmpty()
        if (!forceRefresh && cached.isNotEmpty() && trackStore?.isCacheFresh() == true) {
            return@withContext AiringScheduleResult(
                slots = cached.sortedBy { it.airingAtEpochMs },
                fromCache = true
            )
        }

        supervisorScope {
            val aniListDeferred = async {
                runCatching { fetchAniListWeeklyAiring(nowMs) }.getOrElse { emptyList() }
            }
            val tvMazeDeferred = async {
                runCatching { fetchTvMazeMultiDaySchedule(nowMs) }.getOrElse { emptyList() }
            }

            val combined = (aniListDeferred.await() + tvMazeDeferred.await())
                .distinctBy { "${it.format.name}:${it.externalId}:${it.episodeNumber}" }
                .sortedBy { it.airingAtEpochMs }

            if (combined.isNotEmpty()) {
                trackStore?.saveCachedSchedule(combined)
                AiringScheduleResult(slots = combined, fromCache = false)
            } else if (cached.isNotEmpty()) {
                AiringScheduleResult(
                    slots = cached.sortedBy { it.airingAtEpochMs },
                    fromCache = true,
                    errorMessage = "Offline — showing cached weekly schedule"
                )
            } else {
                AiringScheduleResult(
                    slots = emptyList(),
                    fromCache = false,
                    errorMessage = "Unable to reach AniList or TVMaze schedule APIs right now."
                )
            }
        }
    }

    fun matchCatalogItemForSlot(
        slot: AiringScheduleSlot,
        catalogItems: List<DiscoverItem>
    ): DiscoverItem? {
        val targetNorm = TitleNormalizer.normalize(slot.title)
        if (targetNorm.length < 3) return null
        return catalogItems.firstOrNull { item ->
            val itemNorm = TitleNormalizer.normalize(item.title)
            itemNorm == targetNorm || itemNorm.contains(targetNorm) || targetNorm.contains(itemNorm)
        }
    }

    private suspend fun fetchAniListWeeklyAiring(nowMs: Long): List<AiringScheduleSlot> {
        val startSec = (nowMs / 1000L) - 12L * 3600L // include episodes aired in last 12 hours
        val endSec = (nowMs / 1000L) + 7L * 86_400L

        val query = """
            query (${'$'}start: Int, ${'$'}end: Int) {
              Page(page: 1, perPage: 50) {
                airingSchedules(airingAt_greater: ${'$'}start, airingAt_lesser: ${'$'}end, sort: TIME) {
                  id
                  episode
                  airingAt
                  media {
                    id
                    isAdult
                    title { english romaji }
                    coverImage { large }
                    bannerImage
                    averageScore
                    genres
                    description(asHtml: false)
                    studios(isMain: true) { nodes { name } }
                  }
                }
              }
            }
        """.trimIndent()

        val payload = JSONObject().apply {
            put("query", query)
            put("variables", JSONObject().apply {
                put("start", startSec)
                put("end", endSec)
            })
        }.toString()

        val bodyStr = if (aniListPostOverride != null) {
            aniListPostOverride.invoke(payload)
        } else {
            val req = Request.Builder()
                .url("https://graphql.anilist.co")
                .header("Accept", "application/json")
                .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME}")
                .post(payload.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return emptyList()
                resp.body?.string().orEmpty()
            }
        }
        return parseAniListAiringResponse(bodyStr)
    }

    private suspend fun fetchTvMazeMultiDaySchedule(nowMs: Long): List<AiringScheduleSlot> {
        val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val collected = mutableListOf<AiringScheduleSlot>()
        for (dayOffset in 0..2) {
            val dayMs = nowMs + dayOffset * 86_400_000L
            val dateStr = dateFmt.format(Date(dayMs))
            val url = "https://api.tvmaze.com/schedule?country=US&date=$dateStr"
            val json = runCatching {
                if (tvMazeGetOverride != null) {
                    tvMazeGetOverride.invoke(url)
                } else {
                    val req = Request.Builder()
                        .url(url)
                        .header("Accept", "application/json")
                        .header("User-Agent", "AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME}")
                        .get()
                        .build()
                    httpClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) "" else resp.body?.string().orEmpty()
                    }
                }
            }.getOrNull().orEmpty()
            if (json.isNotBlank()) {
                collected += parseTvMazeScheduleResponse(json).take(18)
            }
        }
        return collected
    }

    companion object {
        fun parseAniListAiringResponse(json: String): List<AiringScheduleSlot> {
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return emptyList()
            val schedules = root.optJSONObject("data")
                ?.optJSONObject("Page")
                ?.optJSONArray("airingSchedules")
                ?: return emptyList()

            return buildList {
                for (i in 0 until schedules.length()) {
                    val entry = schedules.optJSONObject(i) ?: continue
                    val media = entry.optJSONObject("media") ?: continue
                    if (media.optBoolean("isAdult", false)) continue
                    val titleObj = media.optJSONObject("title")
                    val title = titleObj?.optString("english")?.takeIf { it.isNotBlank() && it != "null" }
                        ?: titleObj?.optString("romaji")?.takeIf { it.isNotBlank() && it != "null" }
                        ?: continue
                    val airingAtSec = entry.optLong("airingAt", 0L)
                    if (airingAtSec <= 0L) continue
                    val airingAtMs = airingAtSec * 1000L
                    val ep = entry.optInt("episode", 1)
                    val scoreInt = media.optInt("averageScore", 0)
                    val score = if (scoreInt > 0) scoreInt / 10f else null
                    val genresArr = media.optJSONArray("genres")
                    val genres = buildList {
                        if (genresArr != null) {
                            for (g in 0 until genresArr.length()) {
                                val s = genresArr.optString(g)
                                if (s.isNotBlank()) add(s)
                            }
                        }
                    }
                    val studio = media.optJSONObject("studios")
                        ?.optJSONArray("nodes")
                        ?.optJSONObject(0)
                        ?.optString("name")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                    val cleanSynopsis = media.optString("description")
                        .replace(Regex("<[^>]*>"), "")
                        .trim()
                        .takeIf { it.isNotBlank() && it != "null" }

                    add(
                        AiringScheduleSlot(
                            id = "anilist_${entry.optLong("id")}",
                            externalId = media.optInt("id").toString(),
                            title = title,
                            episodeNumber = ep,
                            airingAtEpochMs = airingAtMs,
                            format = AiringMediaFormat.ANIME,
                            posterUrl = media.optJSONObject("coverImage")?.optString("large")
                                ?.takeIf { it.isNotBlank() && it != "null" },
                            bannerUrl = media.optString("bannerImage")
                                .takeIf { it.isNotBlank() && it != "null" },
                            studioOrNetwork = studio,
                            genres = genres,
                            averageScore = score,
                            synopsis = cleanSynopsis,
                            sourceName = "AniList"
                        )
                    )
                }
            }
        }

        fun parseTvMazeScheduleResponse(json: String): List<AiringScheduleSlot> {
            val arr = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
            return buildList {
                for (i in 0 until arr.length()) {
                    val epObj = arr.optJSONObject(i) ?: continue
                    val show = epObj.optJSONObject("show") ?: continue
                    val title = show.optString("name").trim()
                    if (title.isBlank()) continue
                    val airstamp = epObj.optString("airstamp")
                    val airingAtMs = parseIso8601Millis(airstamp) ?: continue
                    val epNum = epObj.optInt("number", 1).coerceAtLeast(1)
                    val seasonNum = epObj.optInt("season", 1).coerceAtLeast(1)
                    val rating = show.optJSONObject("rating")?.optDouble("average", Double.NaN)
                        ?.takeIf { !it.isNaN() && it > 0.0 }?.toFloat()
                    val network = show.optJSONObject("network")?.optString("name")
                        ?.takeIf { it.isNotBlank() && it != "null" }
                        ?: show.optJSONObject("webChannel")?.optString("name")
                            ?.takeIf { it.isNotBlank() && it != "null" }
                    val genresArr = show.optJSONArray("genres")
                    val genres = buildList {
                        if (genresArr != null) {
                            for (g in 0 until genresArr.length()) {
                                val s = genresArr.optString(g)
                                if (s.isNotBlank()) add(s)
                            }
                        }
                    }
                    val imageObj = show.optJSONObject("image")
                    val poster = imageObj?.optString("medium")?.takeIf { it.isNotBlank() && it != "null" }
                        ?: imageObj?.optString("original")?.takeIf { it.isNotBlank() && it != "null" }
                    val synopsis = epObj.optString("summary")
                        .ifBlank { show.optString("summary") }
                        .replace(Regex("<[^>]*>"), "")
                        .trim()
                        .takeIf { it.isNotBlank() && it != "null" }

                    add(
                        AiringScheduleSlot(
                            id = "tvmaze_${epObj.optLong("id")}",
                            externalId = show.optInt("id").toString(),
                            title = title,
                            episodeNumber = epNum,
                            seasonNumber = seasonNum,
                            airingAtEpochMs = airingAtMs,
                            format = AiringMediaFormat.WEB_SERIES,
                            posterUrl = poster,
                            studioOrNetwork = network,
                            genres = genres,
                            averageScore = rating,
                            synopsis = synopsis,
                            sourceName = "TVMaze"
                        )
                    )
                }
            }
        }

        fun parseIso8601Millis(iso: String?): Long? {
            if (iso.isNullOrBlank()) return null
            val patterns = listOf(
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ssZ",
                "yyyy-MM-dd'T'HH:mm:ss'Z'"
            )
            for (pattern in patterns) {
                val parsed = runCatching {
                    val sdf = SimpleDateFormat(pattern, Locale.US)
                    sdf.timeZone = TimeZone.getTimeZone("UTC")
                    sdf.parse(iso)?.time
                }.getOrNull()
                if (parsed != null) return parsed
            }
            return null
        }
    }
}
