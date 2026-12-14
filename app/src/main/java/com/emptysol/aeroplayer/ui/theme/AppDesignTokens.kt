package com.emptysol.aeroplayer.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Spacing scale tokens shared across all Aero Player surfaces.
 */
@Immutable
data class AppSpacing(
    val xxs: Dp = 4.dp,
    val xs: Dp = 8.dp,
    val sm: Dp = 12.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 24.dp,
    val xl: Dp = 32.dp,
    val xxl: Dp = 48.dp
)

/**
 * Corner radius scale tokens for posters, backdrops, sheets, controls, and pills.
 */
@Immutable
data class AppRadius(
    val xs: Dp = 6.dp,
    val sm: Dp = 10.dp,
    val md: Dp = 16.dp,
    val lg: Dp = 22.dp,
    val xl: Dp = 28.dp,
    val pill: Dp = 999.dp
)

/**
 * Elevation scale tokens keeping cinematic surfaces calm and non-cluttered.
 */
@Immutable
data class AppElevation(
    val none: Dp = 0.dp,
    val low: Dp = 2.dp,
    val medium: Dp = 6.dp,
    val high: Dp = 12.dp,
    val hero: Dp = 16.dp
)

/**
 * Standardized icon sizes ensuring visual consistency and clear affordances.
 */
@Immutable
data class AppIconSize(
    val xs: Dp = 14.dp,
    val sm: Dp = 18.dp,
    val md: Dp = 22.dp,
    val lg: Dp = 28.dp,
    val xl: Dp = 36.dp
)

/**
 * Motion timing tokens honoring system reduced-motion preferences.
 */
@Immutable
data class AppMotion(
    val reducedMotion: Boolean = false,
    val instantMs: Int = 90,
    val fastMs: Int = 160,
    val mediumMs: Int = 260,
    val slowMs: Int = 420
) {
    /** Returns effective duration scaled to zero when reduced motion is requested. */
    fun duration(targetMs: Int): Int = if (reducedMotion) 0 else targetMs
}

/**
 * Poster, backdrop, and touch target geometry constants.
 */
@Immutable
data class AppMediaGeometry(
    val posterAspectRatio: Float = 0.67f,
    val backdropAspectRatio: Float = 16f / 9f,
    val compactPosterWidth: Dp = 124.dp,
    val standardPosterWidth: Dp = 142.dp,
    val landscapeCardWidth: Dp = 228.dp,
    val minTouchTarget: Dp = 48.dp
)

@Immutable
data class ExtendedColors(
    val success: Color,
    val onSuccess: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val onWarning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val info: Color,
    val onInfo: Color,
    val infoContainer: Color,
    val onInfoContainer: Color
)

val LightExtendedColors = ExtendedColors(
    success = Color(0xFF15803D),
    onSuccess = Color(0xFFFFFFFF),
    successContainer = Color(0xFFDCFCE7),
    onSuccessContainer = Color(0xFF14532D),
    warning = Color(0xFFB45309),
    onWarning = Color(0xFFFFFFFF),
    warningContainer = Color(0xFFFEF3C7),
    onWarningContainer = Color(0xFF78350F),
    info = Color(0xFF0369A1),
    onInfo = Color(0xFFFFFFFF),
    infoContainer = Color(0xFFE0F2FE),
    onInfoContainer = Color(0xFF0C4A6E)
)

val DarkExtendedColors = ExtendedColors(
    success = Color(0xFF4ADE80),
    onSuccess = Color(0xFF052E16),
    successContainer = Color(0xFF14532D),
    onSuccessContainer = Color(0xFFBBF7D0),
    warning = Color(0xFFFBBF24),
    onWarning = Color(0xFF451A03),
    warningContainer = Color(0xFF78350F),
    onWarningContainer = Color(0xFFFEF3C7),
    info = Color(0xFF38BDF8),
    onInfo = Color(0xFF082F49),
    infoContainer = Color(0xFF0C4A6E),
    onInfoContainer = Color(0xFFBAE6FD)
)

val LocalAppSpacing = staticCompositionLocalOf { AppSpacing() }
val LocalAppRadius = staticCompositionLocalOf { AppRadius() }
val LocalAppElevation = staticCompositionLocalOf { AppElevation() }
val LocalAppIconSize = staticCompositionLocalOf { AppIconSize() }
val LocalAppMotion = staticCompositionLocalOf { AppMotion() }
val LocalAppMediaGeometry = staticCompositionLocalOf { AppMediaGeometry() }
val LocalExtendedColors = staticCompositionLocalOf { DarkExtendedColors }

/**
 * Central entrypoint for all centralized visual design tokens across Aero Player.
 */
object AeroTheme {
    val spacing: AppSpacing
        @Composable
        @ReadOnlyComposable
        get() = LocalAppSpacing.current

    val radius: AppRadius
        @Composable
        @ReadOnlyComposable
        get() = LocalAppRadius.current

    val elevation: AppElevation
        @Composable
        @ReadOnlyComposable
        get() = LocalAppElevation.current

    val iconSize: AppIconSize
        @Composable
        @ReadOnlyComposable
        get() = LocalAppIconSize.current

    val motion: AppMotion
        @Composable
        @ReadOnlyComposable
        get() = LocalAppMotion.current

    val mediaGeometry: AppMediaGeometry
        @Composable
        @ReadOnlyComposable
        get() = LocalAppMediaGeometry.current

    val extendedColors: ExtendedColors
        @Composable
        @ReadOnlyComposable
        get() = LocalExtendedColors.current
}
