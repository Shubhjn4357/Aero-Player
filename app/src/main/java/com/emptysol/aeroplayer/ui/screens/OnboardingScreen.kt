package com.emptysol.aeroplayer.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

private enum class RefOnboardingArtwork {
    POPCORN_BUCKET,
    CINEMA_CLAPPERBOARD,
    PLAY_TROPHY
}

private data class RefOnboardingPage(
    val title: String,
    val subtitle: String,
    val artwork: RefOnboardingArtwork
)

/**
 * Ref 1 Onboarding (`original-36f3e3d1bd16c4da192f7749af4b0b93.png`) adapted to Aero Player's
 * signature purplish icon-matched theme (`#7C4DFF` / `#B69DF8`):
 *  - Page 1: "Binge. Enjoy. Repeat" — "Endless movies. Your screen, your story." (3D-style Popcorn Bucket)
 *  - Page 2: "Streaming. Cinema. Anywhere" — "Unlimited entertainment. Your cinematic world awaits." (3D-style Clapperboard)
 *  - Page 3: "Unleash Mobile Movie Magic" — "Cinema at your fingertips. Dive in." (3D-style Play Trophy + Mode Selector)
 *  - Curved perspective globe grid lines behind the central illustration
 *  - Skip / Dot Indicators / Next footer on pages 1-2, and full-width pill "Get Started" CTA on page 3.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnboardingScreen(
    onFinished: () -> Unit,
    initialDefaultMode: String = "PLAYER",
    onSelectDefaultMode: (String) -> Unit = {}
) {
    val pages = remember {
        listOf(
            RefOnboardingPage(
                title = "Binge. Enjoy.\nRepeat",
                subtitle = "Endless movies. Your screen,\nyour story.",
                artwork = RefOnboardingArtwork.POPCORN_BUCKET
            ),
            RefOnboardingPage(
                title = "Streaming.\nCinema. Anywhere",
                subtitle = "Unlimited entertainment. Your\ncinematic world awaits.",
                artwork = RefOnboardingArtwork.CINEMA_CLAPPERBOARD
            ),
            RefOnboardingPage(
                title = "Unleash Mobile\nMovie Magic",
                subtitle = "Cinema at your fingertips.\nDive in.",
                artwork = RefOnboardingArtwork.PLAY_TROPHY
            )
        )
    }

    val pagerState = rememberPagerState(pageCount = { pages.size })
    val scope = rememberCoroutineScope()
    var selectedLaunchMode by remember(initialDefaultMode) { mutableStateOf(initialDefaultMode) }

    BackHandler(enabled = pagerState.currentPage > 0) {
        scope.launch {
            pagerState.animateScrollToPage(pagerState.currentPage - 1)
        }
    }

    val primaryColor = MaterialTheme.colorScheme.primary
    val surfaceCardColor = MaterialTheme.colorScheme.surfaceContainerLow

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Subtle top step badge preserving testTag("onboarding_step_label")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Step ${pagerState.currentPage + 1} of ${pages.size}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("onboarding_step_label")
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = primaryColor.copy(alpha = 0.14f)
                ) {
                    Text(
                        text = "Aero Cinema & OTT",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = primaryColor,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Main Ref 1 Rounded Card Container with Curved Perspective Globe Grid
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(34.dp),
                color = surfaceCardColor,
                tonalElevation = 0.dp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Curved perspective globe grid lines matching Ref 1 in purplish theme accent
                    PerspectiveGlobeGridBackground(
                        gridColor = primaryColor.copy(alpha = 0.22f),
                        modifier = Modifier.fillMaxSize()
                    )

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp, vertical = 28.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) { pageIndex ->
                            val page = pages[pageIndex]
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                // Top Centered Bold Headline + Subtitle (Ref 1)
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(top = 8.dp)
                                ) {
                                    Text(
                                        text = page.title,
                                        fontSize = 28.sp,
                                        lineHeight = 34.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        textAlign = TextAlign.Center
                                    )
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text(
                                        text = page.subtitle,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = TextAlign.Center
                                    )
                                }

                                // Central 3D-Inspired Cinema Artwork (Popcorn / Clapperboard / Play Trophy)
                                Box(
                                    modifier = Modifier
                                        .weight(1f, fill = false)
                                        .sizeIn(minWidth = 110.dp, minHeight = 110.dp, maxWidth = 196.dp, maxHeight = 196.dp)
                                        .aspectRatio(1f)
                                        .padding(8.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    RefOnboarding3DArtwork(
                                        artwork = page.artwork,
                                        primaryAccent = primaryColor,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }

                                // On Page 3, let user pick their preferred Default Launch Mode (Player vs Discover)
                                if (pageIndex == pages.lastIndex) {
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text(
                                            text = "Choose default startup experience",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            listOf(
                                                "PLAYER" to "Player Mode",
                                                "DISCOVER" to "Discover OTT",
                                                "LAST_USED" to "Last Used"
                                            ).forEach { (modeKey, label) ->
                                                val isSelected = selectedLaunchMode == modeKey
                                                Surface(
                                                    onClick = {
                                                        selectedLaunchMode = modeKey
                                                        onSelectDefaultMode(modeKey)
                                                    },
                                                    shape = RoundedCornerShape(50),
                                                    color = if (isSelected) primaryColor else MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.7f),
                                                    modifier = Modifier.testTag("onboarding_mode_$modeKey")
                                                ) {
                                                    Text(
                                                        text = label,
                                                        fontSize = 11.sp,
                                                        fontWeight = if (isSelected) FontWeight.ExtraBold else FontWeight.Medium,
                                                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                            }
                        }

                        // Ref 1 Footer: Pages 1 & 2 show "Skip | • • • | Next", Page 3 shows full-width pill "Get Started"
                        if (pagerState.currentPage < pages.lastIndex) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    onClick = onFinished,
                                    shape = RoundedCornerShape(50),
                                    color = Color.Transparent,
                                    modifier = Modifier.testTag("onboarding_skip_btn")
                                ) {
                                    Text(
                                        text = "Skip",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = primaryColor.copy(alpha = 0.75f),
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                    )
                                }

                                // 3 Dot Indicators
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(7.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    repeat(pages.size) { idx ->
                                        val active = pagerState.currentPage == idx
                                        Box(
                                            modifier = Modifier
                                                .size(if (active) 9.dp else 7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (active) primaryColor
                                                    else primaryColor.copy(alpha = 0.28f)
                                                )
                                        )
                                    }
                                }

                                Surface(
                                    onClick = {
                                        scope.launch {
                                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = primaryColor.copy(alpha = 0.14f),
                                    modifier = Modifier.testTag("onboarding_next_btn")
                                ) {
                                    Text(
                                        text = "Next",
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = primaryColor,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                            }
                        } else {
                            // Full-width rounded pill "Get Started" CTA (Ref 1 Page 3)
                            Surface(
                                onClick = {
                                    onSelectDefaultMode(selectedLaunchMode)
                                    onFinished()
                                },
                                shape = RoundedCornerShape(50),
                                color = primaryColor,
                                shadowElevation = 6.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(54.dp)
                                    .testTag("onboarding_next_btn")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "Get Started",
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimary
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

@Composable
private fun PerspectiveGlobeGridBackground(
    gridColor: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val centerX = w * 0.5f
        val sphereCenterY = h * 0.62f
        val sphereRadius = minOf(w, h) * 0.58f
        val stroke = Stroke(width = 1.2.dp.toPx())

        // Concentric latitude arcs
        for (i in 1..6) {
            val r = sphereRadius * (i / 6f)
            drawCircle(
                color = gridColor.copy(alpha = (0.28f - i * 0.03f).coerceAtLeast(0.06f)),
                radius = r,
                center = Offset(centerX, sphereCenterY),
                style = stroke
            )
        }

        // Curved longitude ovals
        for (i in 1..4) {
            val rx = sphereRadius * (i / 4.2f)
            drawOval(
                color = gridColor.copy(alpha = 0.16f),
                topLeft = Offset(centerX - rx, sphereCenterY - sphereRadius),
                size = Size(rx * 2f, sphereRadius * 2f),
                style = stroke
            )
        }

        // Horizontal latitude curves
        for (offsetFactor in listOf(-0.6f, -0.3f, 0f, 0.3f, 0.6f)) {
            val y = sphereCenterY + sphereRadius * offsetFactor
            val path = Path().apply {
                moveTo(0f, y)
                quadraticTo(centerX, y - 28.dp.toPx() * offsetFactor, w, y)
            }
            drawPath(
                path = path,
                color = gridColor.copy(alpha = 0.18f),
                style = stroke
            )
        }
    }
}

@Composable
private fun RefOnboarding3DArtwork(
    artwork: RefOnboardingArtwork,
    primaryAccent: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f

        // Soft ambient purple glow under the 3D object
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(primaryAccent.copy(alpha = 0.32f), Color.Transparent),
                center = Offset(cx, cy),
                radius = minOf(w, h) * 0.52f
            ),
            radius = minOf(w, h) * 0.52f,
            center = Offset(cx, cy)
        )

        when (artwork) {
            RefOnboardingArtwork.POPCORN_BUCKET -> {
                // 3D Popcorn puffs at the top
                val goldLight = Color(0xFFFFD54F)
                val goldDeep = Color(0xFFFFA000)
                val kernelOffsets = listOf(
                    Offset(cx - w * 0.16f, cy - h * 0.14f) to w * 0.10f,
                    Offset(cx + w * 0.15f, cy - h * 0.13f) to w * 0.10f,
                    Offset(cx, cy - h * 0.22f) to w * 0.12f,
                    Offset(cx - w * 0.08f, cy - h * 0.18f) to w * 0.11f,
                    Offset(cx + w * 0.08f, cy - h * 0.18f) to w * 0.11f,
                    Offset(cx, cy - h * 0.10f) to w * 0.13f,
                    Offset(cx - w * 0.22f, cy - h * 0.24f) to w * 0.06f,
                    Offset(cx + w * 0.22f, cy + h * 0.06f) to w * 0.065f
                )
                kernelOffsets.forEach { (center, radius) ->
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(goldLight, goldDeep),
                            center = Offset(center.x - radius * 0.25f, center.y - radius * 0.25f),
                            radius = radius * 1.2f
                        ),
                        radius = radius,
                        center = center
                    )
                }

                // Striped Cinema Bucket (Purple + Cream stripes)
                val topW = w * 0.52f
                val botW = w * 0.38f
                val bucketTop = cy - h * 0.06f
                val bucketBot = cy + h * 0.34f
                val bucketPath = Path().apply {
                    moveTo(cx - topW / 2f, bucketTop)
                    lineTo(cx + topW / 2f, bucketTop)
                    lineTo(cx + botW / 2f, bucketBot)
                    lineTo(cx - botW / 2f, bucketBot)
                    close()
                }
                drawPath(
                    path = bucketPath,
                    brush = Brush.linearGradient(
                        colors = listOf(primaryAccent, Color(0xFF5E35B1))
                    )
                )

                // Vertical cream stripes
                for (stripe in -1..1 step 2) {
                    val sxTop = cx + stripe * (topW * 0.18f)
                    val sxBot = cx + stripe * (botW * 0.18f)
                    val stripePath = Path().apply {
                        moveTo(sxTop - topW * 0.07f, bucketTop)
                        lineTo(sxTop + topW * 0.07f, bucketTop)
                        lineTo(sxBot + botW * 0.07f, bucketBot)
                        lineTo(sxBot - botW * 0.07f, bucketBot)
                        close()
                    }
                    drawPath(path = stripePath, color = Color(0xFFF3E5F5))
                }
            }

            RefOnboardingArtwork.CINEMA_CLAPPERBOARD -> {
                val boardW = w * 0.62f
                val boardH = h * 0.42f
                val left = cx - boardW / 2f
                val top = cy - boardH * 0.25f

                // Clapperboard dark slate body
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF2B253A), Color(0xFF171324))
                    ),
                    topLeft = Offset(left, top),
                    size = Size(boardW, boardH),
                    cornerRadius = CornerRadius(16.dp.toPx(), 16.dp.toPx())
                )

                // Top angled clapper bar
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(primaryAccent, Color(0xFFB388FF))
                    ),
                    topLeft = Offset(left, top - boardH * 0.28f),
                    size = Size(boardW, boardH * 0.22f),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                )

                // Center glowing golden-purple play triangle
                val playPath = Path().apply {
                    moveTo(cx - boardW * 0.10f, top + boardH * 0.30f)
                    lineTo(cx + boardW * 0.14f, top + boardH * 0.50f)
                    lineTo(cx - boardW * 0.10f, top + boardH * 0.70f)
                    close()
                }
                drawPath(
                    path = playPath,
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFFFFD54F), Color(0xFFFFA000))
                    )
                )
            }

            RefOnboardingArtwork.PLAY_TROPHY -> {
                // Dark 3D podium base
                val baseW = w * 0.54f
                val baseH = h * 0.11f
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(Color(0xFF322C42), Color(0xFF1A1625))
                    ),
                    topLeft = Offset(cx - baseW / 2f, cy + h * 0.22f),
                    size = Size(baseW, baseH),
                    cornerRadius = CornerRadius(14.dp.toPx(), 14.dp.toPx())
                )

                // Outer 3D golden-purple play prism
                val outerPlay = Path().apply {
                    moveTo(cx - w * 0.22f, cy - h * 0.32f)
                    lineTo(cx + w * 0.26f, cy - h * 0.04f)
                    lineTo(cx - w * 0.14f, cy + h * 0.22f)
                    close()
                }
                drawPath(
                    path = outerPlay,
                    brush = Brush.linearGradient(
                        colors = listOf(primaryAccent, Color(0xFFFFB300))
                    )
                )

                // Inner crisp white play symbol
                val innerPlay = Path().apply {
                    moveTo(cx - w * 0.10f, cy - h * 0.15f)
                    lineTo(cx + w * 0.11f, cy - h * 0.03f)
                    lineTo(cx - w * 0.07f, cy + h * 0.09f)
                    close()
                }
                drawPath(path = innerPlay, color = Color.White)
            }
        }
    }
}
