package com.emptysol.aeroplayer.resolver

import java.util.Collections
import java.util.concurrent.ConcurrentHashMap

/**
 * Native Kotlin domain models translated from the Jellyfin / Streamyfin / Findroid / AniFin ecosystem.
 */

data class JellyfinQuickConnectSession(
    val secret: String,
    val code: String,
    val authenticated: Boolean = false
)

data class JellyfinLibraryView(
    val id: String,
    val name: String,
    val collectionType: String
)

enum class JellyfinSegmentType(val label: String) {
    INTRO("Intro"),
    OUTRO("Outro"),
    RECAP("Recap"),
    PREVIEW("Preview"),
    COMMERCIAL("Break"),
    UNKNOWN("Segment");

    companion object {
        fun fromApi(raw: String?): JellyfinSegmentType = when (raw?.trim()?.lowercase()) {
            "intro" -> INTRO
            "outro", "credits" -> OUTRO
            "recap" -> RECAP
            "preview" -> PREVIEW
            "commercial" -> COMMERCIAL
            else -> UNKNOWN
        }
    }
}

data class JellyfinMediaSegment(
    val id: String,
    val itemId: String,
    val type: JellyfinSegmentType,
    val startMs: Long,
    val endMs: Long
) {
    val startLabel: String get() = formatMillis(startMs)
    val endLabel: String get() = formatMillis(endMs)

    companion object {
        fun formatMillis(ms: Long): String {
            val totalSecs = (ms / 1000L).coerceAtLeast(0L)
            val mins = totalSecs / 60L
            val secs = totalSecs % 60L
            return "%d:%02d".format(mins, secs)
        }
    }
}

data class JellyfinTrickplayInfo(
    val width: Int,
    val height: Int,
    val tileWidth: Int,
    val tileHeight: Int,
    val thumbnailCount: Int,
    val intervalMs: Int
) {
    fun thumbsPerTile(): Int = (tileWidth * tileHeight).coerceAtLeast(1)

    fun tileCount(): Int {
        val perTile = thumbsPerTile()
        return ((thumbnailCount + perTile - 1) / perTile).coerceAtLeast(1)
    }

    /**
     * Maps playback position in ms to (tileIndex, frameIndexWithinTile).
     */
    fun computeTileAndFrameForPosition(positionMs: Long): Pair<Int, Int> {
        val safeInterval = intervalMs.coerceAtLeast(1000)
        val thumbIdx = (positionMs.coerceAtLeast(0L) / safeInterval.toLong())
            .toInt()
            .coerceIn(0, (thumbnailCount - 1).coerceAtLeast(0))
        val perTile = thumbsPerTile()
        return (thumbIdx / perTile) to (thumbIdx % perTile)
    }

    fun buildTileUrl(baseUrl: String, itemId: String, index: Int): String {
        val cleanBase = baseUrl.trimEnd('/')
        return "$cleanBase/Videos/$itemId/Trickplay/$width/${index.coerceAtLeast(0)}.jpg"
    }
}

data class JellyfinPlaybackMediaInfo(
    val itemId: String,
    val playSessionId: String,
    val directStreamUrl: String? = null,
    val hlsTranscodeUrl: String? = null,
    val supportsDirectPlay: Boolean = true,
    val trickplay: JellyfinTrickplayInfo? = null
)

data class JellyfinActiveSession(
    val sessionId: String,
    val deviceName: String,
    val clientName: String,
    val userName: String,
    val nowPlayingTitle: String? = null,
    val nowPlayingType: String? = null,
    val positionTicks: Long = 0L,
    val runTimeTicks: Long = 0L,
    val isPaused: Boolean = false
) {
    val progressFraction: Float
        get() = if (runTimeTicks > 0L) {
            (positionTicks.toFloat() / runTimeTicks.toFloat()).coerceIn(0f, 1f)
        } else 0f
}

/**
 * Streamyfin-style Jellyseerr / Overseerr item & request models.
 */
data class SeerrDiscoverItem(
    val tmdbId: Int,
    val mediaType: String, // "movie" or "tv"
    val title: String,
    val year: Int? = null,
    val overview: String = "",
    val posterUrl: String? = null,
    val backdropUrl: String? = null,
    val rating: Float? = null,
    val mediaStatus: Int = 1 // 1=Not Requested, 2=Pending, 3=Processing, 4=Partial, 5=Available
) {
    val statusBadge: String
        get() = when (mediaStatus) {
            5 -> "Available"
            4 -> "Partial"
            3 -> "Processing"
            2 -> "Requested"
            else -> "Requestable"
        }
}

data class SeerrRequestResult(
    val requestId: Int,
    val mediaId: Int,
    val mediaType: String,
    val statusLabel: String
)

/**
 * AniFin native workflow models (legal Anime-to-Jellyfin Naming & Organization Queue).
 */
enum class AniFinQueueStatus(val label: String) {
    QUEUED("Queued"),
    READY_FOR_JELLYFIN("Jellyfin Ready"),
    EXPORTED("SAF Exported"),
    SYNCED("In Library")
}

data class AniFinOrganizationQueueItem(
    val id: String,
    val animeTitle: String,
    val year: Int? = null,
    val seasonNumber: Int = 1,
    val episodeNumber: Int = 1,
    val episodeTitle: String = "",
    val relativeFolderPath: String,
    val compliantFilename: String,
    val sourceUrl: String? = null,
    val streamType: String = "SUB",
    val status: AniFinQueueStatus = AniFinQueueStatus.READY_FOR_JELLYFIN,
    val nfoPreview: String = "",
    val addedAtMs: Long = System.currentTimeMillis()
)

data class JellyfinPlaybackSessionContext(
    val server: SelfHostedServerConfig,
    val itemId: String,
    val playSessionId: String = "",
    val segments: List<JellyfinMediaSegment> = emptyList(),
    val trickplay: JellyfinTrickplayInfo? = null
)

/**
 * Thread-safe registry pairing playable Jellyfin stream URLs with active server metadata
 * (MediaSegments for Intro/Outro Skip & live progress reporting back to Jellyfin).
 */
object JellyfinPlaybackSessionRegistry {
    private const val MAX_ITEMS = 48
    private val contextByUrl = ConcurrentHashMap<String, JellyfinPlaybackSessionContext>()
    private val insertionOrder = Collections.synchronizedList(mutableListOf<String>())

    fun register(streamUrl: String, context: JellyfinPlaybackSessionContext) {
        val key = streamUrl.trim()
        if (key.isEmpty()) return
        contextByUrl[key] = context
        synchronized(insertionOrder) {
            insertionOrder.remove(key)
            insertionOrder.add(key)
            while (insertionOrder.size > MAX_ITEMS) {
                val oldest = insertionOrder.removeAt(0)
                contextByUrl.remove(oldest)
            }
        }
    }

    fun getForUrl(streamUrl: String?): JellyfinPlaybackSessionContext? {
        val key = streamUrl?.trim().orEmpty()
        if (key.isEmpty()) return null
        contextByUrl[key]?.let { return it }
        val base = key.substringBefore('?')
        return contextByUrl.entries.firstOrNull { it.key.substringBefore('?') == base }?.value
    }

    fun updateSegments(streamUrl: String, segments: List<JellyfinMediaSegment>) {
        val key = streamUrl.trim()
        val existing = getForUrl(key) ?: return
        register(key, existing.copy(segments = segments))
    }

    fun clearAll() {
        contextByUrl.clear()
        insertionOrder.clear()
    }
}

data class SeanimePlaybackContext(
    val server: SelfHostedServerConfig,
    val mediaId: Int,
    val episodeNumber: Int
)

/**
 * Thread-safe registry pairing playable Seanime stream URLs with server continuity tracking fields.
 */
object SeanimePlaybackSessionRegistry {
    private const val MAX_ITEMS = 48
    private val contextByUrl = ConcurrentHashMap<String, SeanimePlaybackContext>()
    private val insertionOrder = Collections.synchronizedList(mutableListOf<String>())

    fun register(streamUrl: String, context: SeanimePlaybackContext) {
        val key = streamUrl.trim()
        if (key.isEmpty()) return
        contextByUrl[key] = context
        synchronized(insertionOrder) {
            insertionOrder.remove(key)
            insertionOrder.add(key)
            while (insertionOrder.size > MAX_ITEMS) {
                val oldest = insertionOrder.removeAt(0)
                contextByUrl.remove(oldest)
            }
        }
    }

    fun getForUrl(streamUrl: String?): SeanimePlaybackContext? {
        val key = streamUrl?.trim().orEmpty()
        if (key.isEmpty()) return null
        contextByUrl[key]?.let { return it }
        val base = key.substringBefore('?')
        return contextByUrl.entries.firstOrNull { it.key.substringBefore('?') == base }?.value
    }

    fun clearAll() {
        contextByUrl.clear()
        insertionOrder.clear()
    }
}
