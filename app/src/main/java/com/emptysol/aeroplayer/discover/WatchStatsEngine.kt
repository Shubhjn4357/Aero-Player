package com.emptysol.aeroplayer.discover

import com.emptysol.aeroplayer.data.database.catalogue.LibraryItemWithMedia
import com.emptysol.aeroplayer.data.library.WatchStatus
import java.util.Calendar
import kotlin.math.roundToInt

data class GenreStatSlice(
    val genre: String,
    val count: Int,
    val fraction: Float
)

data class WatchMilestoneBadge(
    val id: String,
    val title: String,
    val subtitle: String,
    val unlocked: Boolean,
    val progressFraction: Float
)

data class WatchAnalyticsSummary(
    val totalHoursWatched: Float,
    val titlesSaved: Int,
    val titlesInProgress: Int,
    val completedCount: Int,
    val trackedAiringCount: Int,
    val activeStreakDays: Int,
    val averageUserRating: Float?,
    val topGenres: List<GenreStatSlice>,
    val milestones: List<WatchMilestoneBadge>
)

data class OfflineSyncQueueProgress(
    val isRunning: Boolean = false,
    val completedItems: Int = 0,
    val totalItems: Int = 0,
    val lastCompletedLabel: String? = null
)

object WatchAnalyticsCalculator {

    fun compute(
        watchlistItems: List<DiscoverItem>,
        watchProgressList: List<DiscoverWatchProgress>,
        roomLibraryItems: List<LibraryItemWithMedia>,
        userReviews: Map<String, DiscoverUserReviewEntry>,
        trackedSubscriptions: List<TrackedAiringSubscription>,
        nowMs: Long = System.currentTimeMillis()
    ): WatchAnalyticsSummary {
        // Estimate watch hours from real progress records + completed room entries
        val progressMinutes = watchProgressList.sumOf { entry ->
            val baseMins = if (entry.categoryName.contains("Anime", ignoreCase = true) ||
                entry.categoryName.contains("Series", ignoreCase = true)
            ) 32.0 else 78.0
            (baseMins * entry.progressFraction.coerceIn(0.05f, 1.0f)).toDouble()
        }
        val completedRoomCount = roomLibraryItems.count { it.libraryEntry.watchStatus == WatchStatus.COMPLETED.name }
        val completedProgressCount = watchProgressList.count { it.progressFraction >= 0.90f }
        val completedCount = maxOf(completedRoomCount, completedProgressCount)
        val totalHours = ((progressMinutes + completedRoomCount * 45.0) / 60.0).toFloat()

        // Compute active daily streak from unique activity day keys
        val activityTimestamps = buildList {
            watchProgressList.forEach { add(it.updatedAtMs) }
            roomLibraryItems.forEach { add(it.libraryEntry.updatedAtMs) }
            trackedSubscriptions.forEach { add(it.trackedAtMs) }
        }
        val activeStreak = computeDailyStreak(activityTimestamps, nowMs)

        // Average rating across user reviews
        val avgRating = if (userReviews.isNotEmpty()) {
            userReviews.values.map { it.ratingOutOfTen }.average().toFloat()
        } else {
            null
        }

        // Genre distribution across watchlist + room library items
        val genreCounts = linkedMapOf<String, Int>()
        watchlistItems.forEach { item ->
            val tags = item.genres.ifEmpty { listOf(item.category.label) }
            tags.forEach { g ->
                val clean = g.trim()
                if (clean.isNotBlank()) genreCounts[clean] = (genreCounts[clean] ?: 0) + 1
            }
        }
        roomLibraryItems.forEach { row ->
            val tags = row.media.genresCsv.split(",").map { it.trim() }.filter { it.isNotBlank() }
            val effective = tags.ifEmpty { listOf(row.media.mediaType.replace('_', ' ')) }
            effective.forEach { g ->
                genreCounts[g] = (genreCounts[g] ?: 0) + 1
            }
        }
        val sortedGenres = genreCounts.entries
            .sortedByDescending { it.value }
            .take(6)
        val maxGenreCount = sortedGenres.firstOrNull()?.value?.coerceAtLeast(1) ?: 1
        val topGenres = sortedGenres.map { (genre, count) ->
            GenreStatSlice(
                genre = genre,
                count = count,
                fraction = (count.toFloat() / maxGenreCount.toFloat()).coerceIn(0.15f, 1f)
            )
        }

        val totalSaved = (watchlistItems.map { it.canonicalKey } + roomLibraryItems.map { it.media.id }).distinct().size

        val milestones = listOf(
            WatchMilestoneBadge(
                id = "cinema_explorer",
                title = "Cinema Explorer",
                subtitle = "Save 5 titles to your library",
                unlocked = totalSaved >= 5,
                progressFraction = (totalSaved / 5f).coerceIn(0f, 1f)
            ),
            WatchMilestoneBadge(
                id = "season_tracker",
                title = "Season Tracker",
                subtitle = "Auto-track 3 airing shows",
                unlocked = trackedSubscriptions.size >= 3,
                progressFraction = (trackedSubscriptions.size / 3f).coerceIn(0f, 1f)
            ),
            WatchMilestoneBadge(
                id = "mood_critic",
                title = "Mood Curator",
                subtitle = "Rate & tag 3 titles",
                unlocked = userReviews.size >= 3,
                progressFraction = (userReviews.size / 3f).coerceIn(0f, 1f)
            ),
            WatchMilestoneBadge(
                id = "marathon_streak",
                title = "Cinema Marathon",
                subtitle = "Watch 3+ hours of media",
                unlocked = totalHours >= 3f,
                progressFraction = (totalHours / 3f).coerceIn(0f, 1f)
            )
        )

        return WatchAnalyticsSummary(
            totalHoursWatched = (totalHours * 10f).roundToInt() / 10f,
            titlesSaved = totalSaved,
            titlesInProgress = watchProgressList.size,
            completedCount = completedCount,
            trackedAiringCount = trackedSubscriptions.size,
            activeStreakDays = activeStreak,
            averageUserRating = avgRating,
            topGenres = topGenres,
            milestones = milestones
        )
    }

    fun computeDailyStreak(timestampsMs: List<Long>, nowMs: Long = System.currentTimeMillis()): Int {
        if (timestampsMs.isEmpty()) return 0
        val dayKeys = timestampsMs
            .filter { it > 0L }
            .map { epochDayKey(it) }
            .toSet()
        if (dayKeys.isEmpty()) return 0

        val todayKey = epochDayKey(nowMs)
        var cursor = if (todayKey in dayKeys) todayKey else todayKey - 1
        var streak = 0
        while (cursor in dayKeys) {
            streak++
            cursor--
        }
        return streak
    }

    private fun epochDayKey(ms: Long): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = ms }
        val year = cal.get(Calendar.YEAR).toLong()
        val dayOfYear = cal.get(Calendar.DAY_OF_YEAR).toLong()
        return year * 366L + dayOfYear
    }
}
