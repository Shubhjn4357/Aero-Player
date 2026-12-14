package com.emptysol.aeroplayer.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.emptysol.aeroplayer.ui.theme.AeroTheme

/**
 * Six primary destinations defining the unified streaming application architecture.
 */
enum class AppPrimarySection(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    HOME("home", "Home", Icons.Default.Home),
    DISCOVER("discover", "Discover", Icons.Default.Explore),
    SEARCH("search", "Search", Icons.Default.Search),
    MY_LIBRARY("library", "Library", Icons.Default.VideoLibrary),
    DOWNLOADS("downloads", "Downloads", Icons.Default.Download),
    SETTINGS("settings", "Settings", Icons.Default.Settings)
}

/**
 * Floating mobile bottom navigation bar with crisp icons, labels, active download badge,
 * haptic feedback, and reduced-motion-aware selection transitions.
 */
@Composable
fun AeroStreamingBottomNav(
    currentSection: AppPrimarySection,
    activeDownloadCount: Int,
    onSelectSection: (AppPrimarySection) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val animMs = AeroTheme.motion.duration(AeroTheme.motion.fastMs)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = AeroTheme.spacing.sm, vertical = AeroTheme.spacing.xs),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            modifier = Modifier
                .widthIn(max = 580.dp)
                .fillMaxWidth()
                .testTag("aero_streaming_bottom_nav"),
            shape = RoundedCornerShape(AeroTheme.radius.xl),
            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f),
            tonalElevation = AeroTheme.elevation.medium,
            shadowElevation = AeroTheme.elevation.high
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = AeroTheme.spacing.xs, vertical = AeroTheme.spacing.xxs),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppPrimarySection.entries.forEach { section ->
                    val selected = section == currentSection
                    val pillColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        animationSpec = tween(animMs),
                        label = "nav_pill"
                    )
                    val tintColor by animateColorAsState(
                        targetValue = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        animationSpec = tween(animMs),
                        label = "nav_tint"
                    )

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = AeroTheme.mediaGeometry.minTouchTarget)
                            .clip(RoundedCornerShape(AeroTheme.radius.lg))
                            .background(pillColor)
                            .clickable {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSelectSection(section)
                            }
                            .padding(vertical = 6.dp, horizontal = 2.dp)
                            .testTag("streaming_nav_${section.route}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        BadgedBox(
                            badge = {
                                if (section == AppPrimarySection.DOWNLOADS && activeDownloadCount > 0) {
                                    Badge { Text(activeDownloadCount.toString()) }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = section.icon,
                                contentDescription = section.label,
                                tint = tintColor,
                                modifier = Modifier.size(AeroTheme.iconSize.sm)
                            )
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = section.label,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = tintColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Adaptive navigation rail used on tablets and wide landscape layouts to preserve horizontal space.
 */
@Composable
fun AeroStreamingNavRail(
    currentSection: AppPrimarySection,
    activeDownloadCount: Int,
    onSelectSection: (AppPrimarySection) -> Unit,
    modifier: Modifier = Modifier
) {
    NavigationRail(
        modifier = modifier
            .statusBarsPadding()
            .testTag("aero_streaming_nav_rail"),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Spacer(modifier = Modifier.height(AeroTheme.spacing.sm))
        AppPrimarySection.entries.forEach { section ->
            val selected = section == currentSection
            NavigationRailItem(
                selected = selected,
                onClick = { onSelectSection(section) },
                icon = {
                    BadgedBox(
                        badge = {
                            if (section == AppPrimarySection.DOWNLOADS && activeDownloadCount > 0) {
                                Badge { Text(activeDownloadCount.toString()) }
                            }
                        }
                    ) {
                        Icon(imageVector = section.icon, contentDescription = section.label)
                    }
                },
                label = { Text(section.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("streaming_rail_${section.route}")
            )
        }
    }
}
