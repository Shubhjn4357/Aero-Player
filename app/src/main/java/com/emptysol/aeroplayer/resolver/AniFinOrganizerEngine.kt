package com.emptysol.aeroplayer.resolver

import android.content.Context
import android.content.SharedPreferences
import com.emptysol.aeroplayer.discover.DiscoverEpisode
import com.emptysol.aeroplayer.discover.DiscoverItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

/**
 * Native Kotlin port of AniFin's Anime-to-Jellyfin Library Organizer & Queue workflow.
 *
 * Google Play Policy & Legal Compliance:
 * - Zero third-party site scraping or unauthorized stream sources.
 * - Uses user-connected legal streams / Seanime / Jellyfin / Internet Archive / user Torznab links
 *   to structure standard Jellyfin folders (`Anime/Show (Year)/Season 01/Show - S01E01.mp4`)
 *   plus Jellyfin-compatible `.nfo` metadata for zero-permission SAF export or library matching.
 */
class AniFinQueueStore(context: Context) {

    private val prefs: SharedPreferences = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private val _queue = MutableStateFlow(loadQueue())
    val queue: StateFlow<List<AniFinOrganizationQueueItem>> = _queue.asStateFlow()

    fun enqueueItem(item: AniFinOrganizationQueueItem) {
        val deduped = _queue.value.filterNot {
            it.id == item.id ||
                (it.animeTitle.equals(item.animeTitle, ignoreCase = true) &&
                    it.seasonNumber == item.seasonNumber &&
                    it.episodeNumber == item.episodeNumber)
        }
        val updated = listOf(item) + deduped
        _queue.value = updated.take(MAX_QUEUE_ITEMS)
        saveQueue(_queue.value)
    }

    fun enqueueFromDiscoverEpisode(
        item: DiscoverItem,
        episode: DiscoverEpisode,
        streamType: String = "SUB"
    ): AniFinOrganizationQueueItem {
        val built = AniFinOrganizerEngine.buildQueueItem(
            animeTitle = item.title,
            year = item.year,
            seasonNumber = episode.seasonNumber,
            episodeNumber = episode.episodeNumber,
            episodeTitle = episode.title,
            synopsis = episode.synopsis ?: item.synopsis,
            sourceUrl = episode.directDownloadUrl ?: episode.streamUrl ?: episode.torrentOrMagnetUrl,
            streamType = streamType
        )
        enqueueItem(built)
        return built
    }

    fun enqueueFromDiscoverItem(
        item: DiscoverItem,
        streamType: String = "SUB"
    ): List<AniFinOrganizationQueueItem> {
        val firstSeason = item.seasons.firstOrNull()
        val created = if (firstSeason != null && firstSeason.episodes.isNotEmpty()) {
            firstSeason.episodes.take(24).map { ep ->
                AniFinOrganizerEngine.buildQueueItem(
                    animeTitle = item.title,
                    year = item.year,
                    seasonNumber = ep.seasonNumber,
                    episodeNumber = ep.episodeNumber,
                    episodeTitle = ep.title,
                    synopsis = ep.synopsis ?: item.synopsis,
                    sourceUrl = ep.directDownloadUrl ?: ep.streamUrl ?: ep.torrentOrMagnetUrl,
                    streamType = streamType
                )
            }
        } else {
            listOf(
                AniFinOrganizerEngine.buildQueueItem(
                    animeTitle = item.title,
                    year = item.year,
                    seasonNumber = 1,
                    episodeNumber = 1,
                    episodeTitle = if (item.isSeries) "Episode 1" else item.title,
                    synopsis = item.synopsis,
                    sourceUrl = item.bestSource?.directDownloadUrl ?: item.bestStreamUrl ?: item.bestTorrentOrMagnet,
                    streamType = streamType
                )
            )
        }
        created.reversed().forEach { enqueueItem(it) }
        return created
    }

    fun updateStatus(itemId: String, status: AniFinQueueStatus) {
        val updated = _queue.value.map {
            if (it.id == itemId) it.copy(status = status) else it
        }
        _queue.value = updated
        saveQueue(updated)
    }

    fun syncAgainstLibraryItems(libraryItems: List<DiscoverItem>): Int {
        if (libraryItems.isEmpty()) return 0
        val matched = AniFinOrganizerEngine.reconcileWithLibrary(_queue.value, libraryItems)
        _queue.value = matched
        saveQueue(matched)
        return matched.count { it.status == AniFinQueueStatus.SYNCED }
    }

    fun removeItem(itemId: String) {
        val updated = _queue.value.filterNot { it.id == itemId }
        _queue.value = updated
        saveQueue(updated)
    }

    fun clearCompletedOrExported() {
        val updated = _queue.value.filterNot {
            it.status == AniFinQueueStatus.SYNCED || it.status == AniFinQueueStatus.EXPORTED
        }
        _queue.value = updated
        saveQueue(updated)
    }

    fun exportManifestJson(): String {
        val root = JSONObject()
        root.put("format", "anifin-jellyfin-organizer-v1")
        root.put("generatedAtMs", System.currentTimeMillis())
        val arr = JSONArray()
        _queue.value.forEach { entry ->
            arr.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("animeTitle", entry.animeTitle)
                    .put("year", entry.year ?: JSONObject.NULL)
                    .put("seasonNumber", entry.seasonNumber)
                    .put("episodeNumber", entry.episodeNumber)
                    .put("episodeTitle", entry.episodeTitle)
                    .put("relativeFolderPath", entry.relativeFolderPath)
                    .put("compliantFilename", entry.compliantFilename)
                    .put("fullJellyfinPath", "${entry.relativeFolderPath}/${entry.compliantFilename}")
                    .put("streamType", entry.streamType)
                    .put("status", entry.status.name)
                    .put("nfoXml", entry.nfoPreview)
            )
        }
        root.put("items", arr)
        return root.toString(2)
    }

    private fun loadQueue(): List<AniFinOrganizationQueueItem> {
        val raw = prefs.getString(KEY_QUEUE, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val status = runCatching {
                        AniFinQueueStatus.valueOf(o.optString("status", AniFinQueueStatus.READY_FOR_JELLYFIN.name))
                    }.getOrDefault(AniFinQueueStatus.READY_FOR_JELLYFIN)
                    add(
                        AniFinOrganizationQueueItem(
                            id = o.optString("id"),
                            animeTitle = o.optString("animeTitle"),
                            year = o.optInt("year", 0).takeIf { it > 1900 },
                            seasonNumber = o.optInt("seasonNumber", 1).coerceAtLeast(1),
                            episodeNumber = o.optInt("episodeNumber", 1).coerceAtLeast(1),
                            episodeTitle = o.optString("episodeTitle"),
                            relativeFolderPath = o.optString("relativeFolderPath"),
                            compliantFilename = o.optString("compliantFilename"),
                            sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() },
                            streamType = o.optString("streamType", "SUB"),
                            status = status,
                            nfoPreview = o.optString("nfoPreview"),
                            addedAtMs = o.optLong("addedAtMs", 0L)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun saveQueue(list: List<AniFinOrganizationQueueItem>) {
        val arr = JSONArray()
        list.forEach { item ->
            arr.put(
                JSONObject()
                    .put("id", item.id)
                    .put("animeTitle", item.animeTitle)
                    .put("year", item.year ?: 0)
                    .put("seasonNumber", item.seasonNumber)
                    .put("episodeNumber", item.episodeNumber)
                    .put("episodeTitle", item.episodeTitle)
                    .put("relativeFolderPath", item.relativeFolderPath)
                    .put("compliantFilename", item.compliantFilename)
                    .put("sourceUrl", item.sourceUrl.orEmpty())
                    .put("streamType", item.streamType)
                    .put("status", item.status.name)
                    .put("nfoPreview", item.nfoPreview)
                    .put("addedAtMs", item.addedAtMs)
            )
        }
        prefs.edit().putString(KEY_QUEUE, arr.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "aero_anifin_organizer_prefs"
        private const val KEY_QUEUE = "anifin_organizer_queue_json"
        private const val MAX_QUEUE_ITEMS = 120
    }
}

object AniFinOrganizerEngine {

    fun sanitizePathSegment(raw: String): String {
        return raw
            .replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1F]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trimEnd('.')
            .ifBlank { "Untitled" }
    }

    fun buildJellyfinAnimeFolder(
        animeTitle: String,
        year: Int? = null,
        seasonNumber: Int = 1,
        rootFolder: String = "Anime"
    ): String {
        val cleanTitle = sanitizePathSegment(animeTitle)
        val yearSuffix = year?.takeIf { it in 1920..2100 }?.let { " ($it)" }.orEmpty()
        val s2 = seasonNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val cleanRoot = sanitizePathSegment(rootFolder)
        return "$cleanRoot/$cleanTitle$yearSuffix/Season $s2"
    }

    fun buildJellyfinEpisodeFilename(
        animeTitle: String,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        episodeTitle: String? = null,
        extension: String = "mp4"
    ): String {
        val cleanTitle = sanitizePathSegment(animeTitle)
        val s2 = seasonNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val e2 = episodeNumber.coerceAtLeast(1).toString().padStart(2, '0')
        val cleanEpTitle = episodeTitle
            ?.takeIf { it.isNotBlank() && !it.equals("Episode $episodeNumber", ignoreCase = true) }
            ?.let { " - ${sanitizePathSegment(it)}" }
            .orEmpty()
        val cleanExt = extension.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }.ifBlank { "mp4" }
        return "$cleanTitle - S${s2}E$e2$cleanEpTitle.$cleanExt"
    }

    fun inferExtensionFromUrl(url: String?): String {
        if (url.isNullOrBlank()) return "mp4"
        val cleanPath = url.substringBefore('?').substringBefore('#').lowercase(Locale.ROOT)
        return when {
            cleanPath.endsWith(".mkv") -> "mkv"
            cleanPath.endsWith(".webm") -> "webm"
            cleanPath.endsWith(".m4v") -> "m4v"
            cleanPath.endsWith(".mov") -> "mov"
            else -> "mp4"
        }
    }

    fun buildJellyfinEpisodeNfo(
        animeTitle: String,
        seasonNumber: Int,
        episodeNumber: Int,
        episodeTitle: String,
        synopsis: String? = null,
        year: Int? = null
    ): String {
        fun esc(v: String): String = v
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("'", "&apos;")

        val epName = episodeTitle.ifBlank { "Episode $episodeNumber" }
        val plot = synopsis.orEmpty().trim()
        return buildString {
            appendLine("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
            appendLine("<episodedetails>")
            appendLine("  <title>${esc(epName)}</title>")
            appendLine("  <showtitle>${esc(animeTitle)}</showtitle>")
            appendLine("  <season>${seasonNumber.coerceAtLeast(1)}</season>")
            appendLine("  <episode>${episodeNumber.coerceAtLeast(1)}</episode>")
            if (year != null && year > 1920) {
                appendLine("  <year>$year</year>")
            }
            if (plot.isNotBlank()) {
                appendLine("  <plot>${esc(plot)}</plot>")
            }
            append("</episodedetails>")
        }
    }

    fun buildQueueItem(
        animeTitle: String,
        year: Int? = null,
        seasonNumber: Int = 1,
        episodeNumber: Int = 1,
        episodeTitle: String = "",
        synopsis: String? = null,
        sourceUrl: String? = null,
        streamType: String = "SUB"
    ): AniFinOrganizationQueueItem {
        val safeSeason = seasonNumber.coerceAtLeast(1)
        val safeEp = episodeNumber.coerceAtLeast(1)
        val folder = buildJellyfinAnimeFolder(
            animeTitle = animeTitle,
            year = year,
            seasonNumber = safeSeason
        )
        val ext = inferExtensionFromUrl(sourceUrl)
        val filename = buildJellyfinEpisodeFilename(
            animeTitle = animeTitle,
            seasonNumber = safeSeason,
            episodeNumber = safeEp,
            episodeTitle = episodeTitle,
            extension = ext
        )
        val nfo = buildJellyfinEpisodeNfo(
            animeTitle = animeTitle,
            seasonNumber = safeSeason,
            episodeNumber = safeEp,
            episodeTitle = episodeTitle.ifBlank { "Episode $safeEp" },
            synopsis = synopsis,
            year = year
        )
        val normalizedKey = animeTitle.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_")
        return AniFinOrganizationQueueItem(
            id = "anifin_${normalizedKey}_s${safeSeason}_e$safeEp",
            animeTitle = animeTitle,
            year = year,
            seasonNumber = safeSeason,
            episodeNumber = safeEp,
            episodeTitle = episodeTitle.ifBlank { "Episode $safeEp" },
            relativeFolderPath = folder,
            compliantFilename = filename,
            sourceUrl = sourceUrl,
            streamType = streamType,
            status = if (!sourceUrl.isNullOrBlank()) AniFinQueueStatus.READY_FOR_JELLYFIN else AniFinQueueStatus.QUEUED,
            nfoPreview = nfo
        )
    }

    fun reconcileWithLibrary(
        queue: List<AniFinOrganizationQueueItem>,
        libraryItems: List<DiscoverItem>
    ): List<AniFinOrganizationQueueItem> {
        fun norm(raw: String): String = raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "")
        val libraryNormTitles = libraryItems.map { norm(it.title) }.toSet()
        return queue.map { entry ->
            val key = norm(entry.animeTitle)
            if (key.isNotBlank() && libraryNormTitles.any { it.contains(key) || key.contains(it) }) {
                entry.copy(status = AniFinQueueStatus.SYNCED)
            } else {
                entry
            }
        }
    }
}
