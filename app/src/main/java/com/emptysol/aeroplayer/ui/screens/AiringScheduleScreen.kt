package com.emptysol.aeroplayer.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.emptysol.aeroplayer.discover.AiringCountdownFormatter
import com.emptysol.aeroplayer.discover.AiringDayOfWeek
import com.emptysol.aeroplayer.discover.AiringMediaFormat
import com.emptysol.aeroplayer.discover.AiringScheduleSlot
import com.emptysol.aeroplayer.discover.DiscoverItem
import com.emptysol.aeroplayer.discover.TrackedAiringSubscription
import com.emptysol.aeroplayer.ui.components.DiscoverAsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Compact "Airing Today" live countdown strip embedded on Discover Home.
 */
@Composable
fun DiscoverAiringTodayStrip(
    slots: List<AiringScheduleSlot>,
    trackedKeys: Set<String>,
    onToggleTrack: (AiringScheduleSlot) -> Unit,
    onSearchSlotTitle: (String) -> Unit,
    onOpenFullSchedule: () -> Unit
) {
    if (slots.isEmpty()) return

    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val today = AiringDayOfWeek.today(nowMs)
    val spotlightSlots = remember(slots, today) {
        val todaySlots = slots.filter { it.dayOfWeek == today }
        (if (todaySlots.isNotEmpty()) todaySlots else slots).take(10)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 10.dp)
            .testTag("discover_airing_today_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Schedule,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Airing Live & Countdown",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                Text(
                    text = "AniList Anime + TVMaze Web-Series • ${today.fullLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "7-Day Calendar",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onOpenFullSchedule)
                    .padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("discover_open_full_schedule_btn")
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(spotlightSlots, key = { it.id }) { slot ->
                val isTracked = slot.canonicalKey in trackedKeys
                val countdown = AiringCountdownFormatter.format(slot.airingAtEpochMs, nowMs)
                val isSoon = AiringCountdownFormatter.isAiringSoon(slot.airingAtEpochMs, nowMs)

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 3.dp,
                    modifier = Modifier
                        .width(232.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSearchSlotTitle(slot.title) }
                        .testTag("airing_strip_card_${slot.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DiscoverAsyncImage(
                            imageUrl = slot.posterUrl,
                            title = slot.title,
                            categoryLabel = slot.format.label,
                            modifier = Modifier
                                .width(54.dp)
                                .height(76.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isSoon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
                                ) {
                                    Text(
                                        text = slot.episodeBadge,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isSoon) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = slot.sourceName,
                                    fontSize = 10.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            Text(
                                text = slot.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = countdown,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (isSoon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.tertiary
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = if (isTracked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(50))
                                        .clickable { onToggleTrack(slot) }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isTracked) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                                            contentDescription = "Auto-Track",
                                            tint = if (isTracked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = if (isTracked) "Tracked" else "Track",
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (isTracked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full 7-Day Weekly Airing Calendar, Live Episode Countdowns & Auto-Track Tab.
 */
@Composable
fun DiscoverScheduleTabContent(
    slots: List<AiringScheduleSlot>,
    trackedSubscriptions: List<TrackedAiringSubscription>,
    catalogItems: List<DiscoverItem>,
    isLoading: Boolean,
    isFromCache: Boolean,
    errorMessage: String?,
    onOpenMenuDrawer: () -> Unit = {},
    onRefresh: () -> Unit,
    onToggleTrack: (AiringScheduleSlot) -> Unit,
    onFindOrPlaySlot: (AiringScheduleSlot, DiscoverItem?) -> Unit,
    onMatchCatalog: (AiringScheduleSlot) -> DiscoverItem?
) {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            nowMs = System.currentTimeMillis()
        }
    }

    val today = remember { AiringDayOfWeek.today() }
    var selectedDayFilter by remember { mutableStateOf<AiringDayOfWeek?>(today) }
    var showTrackedOnly by remember { mutableStateOf(false) }
    var selectedFormat by remember { mutableStateOf<AiringMediaFormat?>(null) }
    var formatMenuOpen by remember { mutableStateOf(false) }

    val trackedKeys = remember(trackedSubscriptions) {
        trackedSubscriptions.map { it.canonicalKey }.toSet()
    }

    val filteredSlots = remember(slots, selectedDayFilter, showTrackedOnly, selectedFormat, trackedKeys) {
        slots.filter { slot ->
            val dayMatch = showTrackedOnly || selectedDayFilter == null || slot.dayOfWeek == selectedDayFilter
            val formatMatch = selectedFormat == null || slot.format == selectedFormat
            val trackMatch = !showTrackedOnly || slot.canonicalKey in trackedKeys
            dayMatch && formatMatch && trackMatch
        }.sortedBy { it.airingAtEpochMs }
    }

    val timeFormatter = remember { SimpleDateFormat("hh:mm a", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("discover_schedule_tab_content"),
        contentPadding = PaddingValues(bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Calm, Single-Row Clean Top Bar
        item(key = "schedule_header") {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.emptysol.aeroplayer.ui.components.DiscoverCleanTopBar(
                    title = "Schedule",
                    subtitle = buildString {
                        append(selectedFormat?.label ?: "Anime & Series")
                        if (slots.isNotEmpty()) append(" • ${slots.size} airing")
                    },
                    onOpenMenuDrawer = onOpenMenuDrawer,
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box {
                                IconButton(
                                    onClick = { formatMenuOpen = true },
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .testTag("schedule_format_menu_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Tune,
                                        contentDescription = "Filter Schedule Format",
                                        tint = if (selectedFormat != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onBackground
                                    )
                                }
                                DropdownMenu(
                                    expanded = formatMenuOpen,
                                    onDismissRequest = { formatMenuOpen = false }
                                ) {
                                    listOf(
                                        null to "All Formats",
                                        AiringMediaFormat.ANIME to "Anime (AniList)",
                                        AiringMediaFormat.WEB_SERIES to "Web-Series (TVMaze)"
                                    ).forEach { (fmt, label) ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = label,
                                                    fontWeight = if (selectedFormat == fmt) FontWeight.Bold else FontWeight.Normal,
                                                    color = if (selectedFormat == fmt) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                                )
                                            },
                                            onClick = {
                                                selectedFormat = fmt
                                                formatMenuOpen = false
                                            },
                                            modifier = Modifier.testTag("schedule_format_${fmt?.name ?: "ALL"}")
                                        )
                                    }
                                }
                            }
                            IconButton(
                                onClick = onRefresh,
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .testTag("schedule_refresh_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Refresh Schedule"
                                )
                            }
                        }
                    }
                )

                // Single clean Day-of-Week Selector Strip
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    item {
                        FilterChip(
                            selected = showTrackedOnly,
                            onClick = { showTrackedOnly = !showTrackedOnly },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.NotificationsActive,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                            },
                            label = { Text("Tracked (${trackedSubscriptions.size})", fontWeight = FontWeight.Bold) },
                            modifier = Modifier.testTag("schedule_filter_tracked")
                        )
                    }
                    item {
                        FilterChip(
                            selected = !showTrackedOnly && selectedDayFilter == null,
                            onClick = {
                                showTrackedOnly = false
                                selectedDayFilter = null
                            },
                            label = { Text("All 7 Days") },
                            modifier = Modifier.testTag("schedule_day_all")
                        )
                    }
                    items(AiringDayOfWeek.entries) { day ->
                        val isToday = day == today
                        val count = slots.count { it.dayOfWeek == day }
                        FilterChip(
                            selected = !showTrackedOnly && selectedDayFilter == day,
                            onClick = {
                                showTrackedOnly = false
                                selectedDayFilter = day
                            },
                            label = {
                                Text(
                                    text = if (isToday) "${day.shortLabel} • Today" else "${day.shortLabel} ($count)",
                                    fontWeight = if (isToday) FontWeight.Bold else FontWeight.Medium
                                )
                            },
                            modifier = Modifier.testTag("schedule_day_${day.name}")
                        )
                    }
                }
            }
        }

        if (isLoading && slots.isEmpty()) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Syncing live AniList & TVMaze broadcast times...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (filteredSlots.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = if (showTrackedOnly) Icons.Default.NotificationsNone else Icons.Default.EventBusy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(36.dp)
                        )
                        Text(
                            text = if (showTrackedOnly) "No auto-tracked shows yet"
                            else errorMessage ?: "No scheduled broadcasts for this filter",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (showTrackedOnly) "Tap Auto-Track on any airing anime or series to pin its episode countdown here."
                            else "Switch days or tap Sync Schedule to pull fresh broadcast slots.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!showTrackedOnly) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(onClick = onRefresh, shape = RoundedCornerShape(50)) {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Sync Schedule")
                            }
                        }
                    }
                }
            }
        } else {
            items(filteredSlots, key = { it.id }) { slot ->
                val isTracked = slot.canonicalKey in trackedKeys
                val matchedCatalogItem = remember(slot.id, catalogItems.size) { onMatchCatalog(slot) }
                val countdownText = AiringCountdownFormatter.format(slot.airingAtEpochMs, nowMs)
                val isSoon = AiringCountdownFormatter.isAiringSoon(slot.airingAtEpochMs, nowMs)
                val isAired = AiringCountdownFormatter.isAlreadyAired(slot.airingAtEpochMs, nowMs)
                val formattedTime = remember(slot.airingAtEpochMs) {
                    timeFormatter.format(Date(slot.airingAtEpochMs))
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = if (isTracked) 4.dp else 1.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .clickable { onFindOrPlaySlot(slot, matchedCatalogItem) }
                        .testTag("schedule_slot_card_${slot.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DiscoverAsyncImage(
                            imageUrl = slot.posterUrl,
                            title = slot.title,
                            categoryLabel = slot.format.label,
                            modifier = Modifier
                                .width(68.dp)
                                .height(98.dp)
                                .clip(RoundedCornerShape(14.dp))
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = if (isSoon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = slot.episodeBadge,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (isSoon) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Text(
                                    text = "${slot.dayOfWeek.shortLabel} • $formattedTime",
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                slot.averageScore?.let { score ->
                                    Text(
                                        text = "★ ${"%.1f".format(score)}",
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }

                            Text(
                                text = slot.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            val metaLine = listOfNotNull(
                                slot.studioOrNetwork,
                                slot.genres.take(2).joinToString(" • ").takeIf { it.isNotBlank() },
                                slot.sourceName
                            ).joinToString(" • ")
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }

                            // Countdown + Action Row
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = when {
                                        isSoon -> MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                        isAired -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                                        else -> MaterialTheme.colorScheme.surfaceContainerHigh
                                    }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isAired) Icons.Default.CheckCircle else Icons.Default.Timer,
                                            contentDescription = null,
                                            tint = if (isSoon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(13.dp)
                                        )
                                        Text(
                                            text = countdownText,
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            color = if (isSoon) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }

                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    if (matchedCatalogItem != null) {
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(50))
                                                .clickable { onFindOrPlaySlot(slot, matchedCatalogItem) }
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayArrow,
                                                    contentDescription = "Play Matched",
                                                    tint = MaterialTheme.colorScheme.onPrimary,
                                                    modifier = Modifier.size(14.dp)
                                                )
                                                Text(
                                                    text = "Ready",
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onPrimary
                                                )
                                            }
                                        }
                                    }

                                    Surface(
                                        shape = CircleShape,
                                        color = if (isTracked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .clickable { onToggleTrack(slot) }
                                            .testTag("schedule_track_btn_${slot.id}")
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (isTracked) Icons.Default.NotificationsActive else Icons.Default.NotificationsNone,
                                                contentDescription = if (isTracked) "Untrack Show" else "Auto-Track Show",
                                                tint = if (isTracked) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(17.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
