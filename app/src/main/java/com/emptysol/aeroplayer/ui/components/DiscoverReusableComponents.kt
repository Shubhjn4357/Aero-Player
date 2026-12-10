package com.emptysol.aeroplayer.ui.components

import android.content.Context
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.disk.DiskCache
import coil.memory.MemoryCache
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.emptysol.aeroplayer.discover.*
import kotlinx.coroutines.delay
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.absoluteValue

/**
 * Singleton high-throughput Coil ImageLoader for Aero Discover.
 * Sets a browser-compliant User-Agent so Archive.org, Blender Studio, Jikan, TVMaze,
 * and TMDB CDNs never throttle or reject image requests with HTTP 403/429.
 */
object DiscoverImageLoader {
    @Volatile
    private var instance: ImageLoader? = null

    fun get(context: Context): ImageLoader {
        instance?.let { return it }
        return synchronized(this) {
            instance ?: buildLoader(context.applicationContext).also { instance = it }
        }
    }

    private fun buildLoader(appContext: Context): ImageLoader {
        val okHttp = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; AeroPlayer/1.4.8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .build()
                chain.proceed(req)
            }
            .build()

        return ImageLoader.Builder(appContext)
            .okHttpClient(okHttp)
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(0.25)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appContext.cacheDir, "aero_discover_image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(200)
            .build()
    }
}

enum class DiscoverAppTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    EXPLORE("Explore", Icons.Default.Explore),
    WATCHLIST("Watchlist", Icons.Default.Favorite),
    SOURCES("Sources", Icons.Default.Dns)
}

/**
 * Reusable theme-aware animated Shimmer Skeleton with optional progress loader.
 */
@Composable
fun DiscoverShimmerSkeleton(
    modifier: Modifier = Modifier,
    showLoader: Boolean = true,
    label: String? = null
) {
    val transition = rememberInfiniteTransition(label = "discover_shimmer")
    val translateAnim by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1000f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_translate"
    )

    val baseColor = MaterialTheme.colorScheme.surfaceContainerHighest
    val highlightColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    val brush = Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, baseColor),
        start = Offset(translateAnim - 300f, translateAnim - 300f),
        end = Offset(translateAnim, translateAnim)
    )

    Box(
        modifier = modifier.background(brush),
        contentAlignment = Alignment.Center
    ) {
        if (showLoader) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.2.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.75f)
                )
                if (!label.isNullOrBlank()) {
                    Text(
                        text = label,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Reusable theme-based AsyncImage with custom ImageLoader, shimmer skeleton during fetch,
 * automatic fallback URL retry, and rich Cinema Poster fallback when no image is available.
 */
@Composable
fun DiscoverAsyncImage(
    imageUrl: String?,
    fallbackUrl: String? = null,
    title: String,
    categoryLabel: String = "Cinema",
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
    showLoader: Boolean = true
) {
    val context = LocalContext.current
    val imageLoader = remember(context) { DiscoverImageLoader.get(context) }
    var useFallback by remember(imageUrl, fallbackUrl) { mutableStateOf(false) }

    val activeUrl = remember(imageUrl, fallbackUrl, useFallback) {
        if (!useFallback && !imageUrl.isNullOrBlank()) {
            imageUrl
        } else if (!fallbackUrl.isNullOrBlank() && fallbackUrl != imageUrl) {
            fallbackUrl
        } else {
            null
        }
    }

    if (activeUrl.isNullOrBlank()) {
        DiscoverNoImageArtwork(
            title = title,
            categoryLabel = categoryLabel,
            modifier = modifier
        )
    } else {
        val request = remember(activeUrl, context) {
            ImageRequest.Builder(context)
                .data(activeUrl)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(true)
                .build()
        }

        SubcomposeAsyncImage(
            model = request,
            imageLoader = imageLoader,
            contentDescription = title,
            contentScale = contentScale,
            modifier = modifier,
            loading = {
                DiscoverShimmerSkeleton(
                    modifier = Modifier.fillMaxSize(),
                    showLoader = showLoader
                )
            },
            error = {
                if (!useFallback && !fallbackUrl.isNullOrBlank() && fallbackUrl != imageUrl) {
                    LaunchedEffect(activeUrl) {
                        useFallback = true
                    }
                    DiscoverShimmerSkeleton(
                        modifier = Modifier.fillMaxSize(),
                        showLoader = showLoader
                    )
                } else {
                    DiscoverNoImageArtwork(
                        title = title,
                        categoryLabel = categoryLabel,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        )
    }
}

@Composable
fun DiscoverNoImageArtwork(
    title: String,
    categoryLabel: String,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        MaterialTheme.colorScheme.surfaceContainerHighest,
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                        MaterialTheme.colorScheme.surfaceContainerLow
                    )
                )
            )
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                modifier = Modifier.size(38.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.MovieFilter,
                        contentDescription = "No image available",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            Text(
                text = title,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
            Surface(
                shape = RoundedCornerShape(6.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
            ) {
                Text(
                    text = "No Image • $categoryLabel",
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
        }
    }
}

/**
 * Reference 3 + Reference 7 Blend:
 * 3D Fanned Stacked Hero Carousel with side-peeking scaled cards, centered Year, bold Title,
 * metadata pills (`Genre`, `Duration`, `★ Rating`), glowing `Watch Now` pill, and `+ My List` button.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DiscoverFannedHeroPager(
    items: List<DiscoverItem>,
    watchlistIds: Set<String>,
    onWatchNow: (DiscoverItem) -> Unit,
    onOpenDetails: (DiscoverItem) -> Unit,
    onToggleWatchlist: (DiscoverItem) -> Unit
) {
    if (items.isEmpty()) return
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { items.size })

    // Auto-advance hero spotlight every 6.5s when user isn't dragging
    LaunchedEffect(items.size, pagerState.isScrollInProgress) {
        if (items.size > 1 && !pagerState.isScrollInProgress) {
            delay(6500L)
            val next = (pagerState.currentPage + 1) % items.size
            pagerState.animateScrollToPage(next)
        }
    }

    val currentItem = items[pagerState.currentPage.coerceIn(0, items.lastIndex)]
    val inWatchlist = watchlistIds.contains(currentItem.id)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("discover_hero_card"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HorizontalPager(
            state = pagerState,
            contentPadding = PaddingValues(horizontal = 58.dp),
            pageSpacing = (-18).dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(276.dp)
        ) { page ->
            val item = items[page]
            val pageOffset = ((pagerState.currentPage - page) + pagerState.currentPageOffsetFraction).absoluteValue
            val scale = 1f - (pageOffset.coerceIn(0f, 1f) * 0.16f)
            val alpha = 1f - (pageOffset.coerceIn(0f, 1f) * 0.35f)
            val rotationZ = ((page - pagerState.currentPage) - pagerState.currentPageOffsetFraction).coerceIn(-1f, 1f) * 5.5f

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(266.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        this.alpha = alpha
                        this.rotationZ = rotationZ
                    }
                    .clip(RoundedCornerShape(28.dp))
                    .clickable { onOpenDetails(item) },
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHighest,
                shadowElevation = if (page == pagerState.currentPage) 14.dp else 4.dp
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    val fallbackThumb = item.archiveIdentifier?.let { "https://archive.org/services/img/$it" }
                    DiscoverAsyncImage(
                        imageUrl = item.posterUrl ?: item.backdropUrl,
                        fallbackUrl = fallbackThumb,
                        title = item.title,
                        categoryLabel = item.category.label,
                        modifier = Modifier.fillMaxSize()
                    )

                    // Subtle bottom gradient vignette
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0f to Color.Transparent,
                                    0.6f to Color.Black.copy(alpha = 0.25f),
                                    1f to Color.Black.copy(alpha = 0.82f)
                                )
                            )
                    )

                    // Top badges row inside poster
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .fillMaxWidth()
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Text(
                                text = item.bestSource?.qualityLabel ?: item.category.label,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }

                        if (item.sources.size > 1) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = Color.Black.copy(alpha = 0.68f)
                            ) {
                                Text(
                                    text = "${item.sources.size} Servers",
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }

                    // Bottom sleek compact ghost-glass Watch Now pill overlapping poster edge (Ref 7)
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.Black.copy(alpha = 0.62f),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 12.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { onWatchNow(item) }
                            .testTag("discover_hero_stream_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Watch Now",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "Watch Now",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = Color.White
                            )
                        }
                    }
                }
            }
        }

        // Centered Year + Bold Title + Metadata Pills (Ref 3)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = (currentItem.year?.toString() ?: currentItem.category.label.uppercase()),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Text(
                text = currentItem.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )

            // Metadata Pill Row: [Genre] [Duration] [★ Rating] [+ My List] (Ref 3 & Ref 5)
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val primaryGenre = currentItem.genres.firstOrNull() ?: currentItem.category.label
                DiscoverMetaPill(text = primaryGenre)

                if (currentItem.durationLabel.isNotBlank()) {
                    DiscoverMetaPill(text = currentItem.durationLabel)
                }

                currentItem.rating?.let { r ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = Color(0xFFFFC107),
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "%.1f".format(r),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (inWatchlist) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { onToggleWatchlist(currentItem) }
                        .testTag("discover_hero_watchlist_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (inWatchlist) Icons.Default.Check else Icons.Default.Add,
                            contentDescription = "Toggle Watchlist",
                            tint = if (inWatchlist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = if (inWatchlist) "Saved" else "My List",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (inWatchlist) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            // Pagination Dots
            if (items.size > 1) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    modifier = Modifier.padding(top = 2.dp)
                ) {
                    repeat(items.size) { idx ->
                        val active = idx == pagerState.currentPage
                        Box(
                            modifier = Modifier
                                .width(if (active) 18.dp else 6.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(
                                    if (active) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DiscoverMetaPill(text: String) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

/**
 * Reference 7 Provider Brand Cards Row:
 * Interactive horizontal row of open-source provider & server pills.
 */
@Composable
fun DiscoverProviderBrandRow(
    selectedProvider: DiscoverProviderId,
    onSelectProvider: (DiscoverProviderId) -> Unit,
    onOpenCustomSources: () -> Unit
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(DiscoverProviderId.entries) { prov ->
            val isSelected = selectedProvider == prov
            val shortTitle = when (prov) {
                DiscoverProviderId.ALL_SOURCES -> "All Combined"
                DiscoverProviderId.INTERNET_ARCHIVE -> "Archive Torrents"
                DiscoverProviderId.BLENDER_STUDIO -> "Blender 4K"
                DiscoverProviderId.CUSTOM_TORZNAB_RSS -> "Torznab / RSS"
            }
            val icon = when (prov) {
                DiscoverProviderId.ALL_SOURCES -> Icons.Default.AutoAwesome
                DiscoverProviderId.INTERNET_ARCHIVE -> Icons.Default.Hub
                DiscoverProviderId.BLENDER_STUDIO -> Icons.Default.HighQuality
                DiscoverProviderId.CUSTOM_TORZNAB_RSS -> Icons.Default.RssFeed
            }

            Surface(
                modifier = Modifier
                    .height(50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectProvider(prov) }
                    .testTag("discover_brand_${prov.name}"),
                shape = RoundedCornerShape(16.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = if (isSelected) 6.dp else 1.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = shortTitle,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = shortTitle,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item {
            Surface(
                modifier = Modifier
                    .height(50.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onOpenCustomSources() }
                    .testTag("discover_brand_custom_plugin"),
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AddLink,
                        contentDescription = "Add Custom Source",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "+ Custom Indexer",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }
    }
}

/**
 * Reference 2 + Reference 5 Blend:
 * Poster Card with Top-Left Rating Badge (`★ 8.5`), Top-Right Watchlist Heart,
 * optional large Rank Number (`1, 2, 3` at bottom-left like Animax Ref 5),
 * and quick-play circle button at bottom-right (Ref 2).
 */
@Composable
fun DiscoverRankedPosterCard(
    item: DiscoverItem,
    rankNumber: Int? = null,
    isInWatchlist: Boolean = false,
    posterHeight: Dp = 196.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onQuickPlay: (() -> Unit)? = null,
    onToggleWatchlist: (() -> Unit)? = null
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable { onClick() }
            .testTag("discover_card_${item.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(posterHeight)
            ) {
                val fallbackThumb = item.archiveIdentifier?.let { "https://archive.org/services/img/$it" }
                DiscoverAsyncImage(
                    imageUrl = item.posterUrl,
                    fallbackUrl = fallbackThumb,
                    title = item.title,
                    categoryLabel = item.category.label,
                    modifier = Modifier.fillMaxSize()
                )

                // Bottom scrim for rank number & play button legibility
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(74.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                            )
                        )
                )

                // Top-Left Rating or Quality Badge (Ref 2 & Ref 5)
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (item.rating != null) MaterialTheme.colorScheme.primary
                    else Color.Black.copy(alpha = 0.72f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        if (item.rating != null) {
                            Icon(
                                imageVector = Icons.Default.Star,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(10.dp)
                            )
                            Text(
                                text = "%.1f".format(item.rating),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        } else {
                            Text(
                                text = item.bestSource?.qualityLabel ?: "HD",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                    }
                }

                // Top-Right Watchlist Heart Toggle
                if (onToggleWatchlist != null) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { onToggleWatchlist() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isInWatchlist) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Save to Watchlist",
                                tint = if (isInWatchlist) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // Bottom-Left Large Rank Number (Ref 5 "Animax" Top Hits 1, 2, 3...)
                if (rankNumber != null) {
                    Text(
                        text = rankNumber.toString(),
                        fontSize = 34.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, bottom = 2.dp)
                    )
                } else if (item.isSeries || item.seasons.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        Text(
                            text = "SERIES",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                // Bottom-Right Quick Play Circle Button (Ref 2)
                if (onQuickPlay != null) {
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(32.dp)
                            .clip(CircleShape)
                            .clickable { onQuickPlay() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Quick Play ${item.title}",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = item.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        item.year?.let { append(it).append(" • ") }
                        append(
                            if (item.metadataSource == MetadataSourceType.NONE) "No meta"
                            else item.bestSource?.qualityLabel ?: item.category.label
                        )
                    },
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Reference 2, 4, 7 Floating Glassmorphic 4-Tab Bottom Navigation Dock for the standalone Discover App.
 */
@Composable
fun DiscoverFloatingBottomDock(
    selectedTab: DiscoverAppTab,
    watchlistCount: Int,
    onSelectTab: (DiscoverAppTab) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 24.dp, vertical = 10.dp)
            .height(62.dp)
            .widthIn(max = 420.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(31.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        shadowElevation = 14.dp,
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            DiscoverAppTab.entries.forEach { tab ->
                val isSelected = selectedTab == tab
                val bgColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    label = "dock_bg"
                )
                val contentColor by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "dock_fg"
                )

                Box(
                    modifier = Modifier
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(bgColor)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = if (isSelected) 16.dp else 14.dp)
                        .testTag("discover_dock_${tab.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(20.dp)
                        )
                        if (isSelected) {
                            Text(
                                text = if (tab == DiscoverAppTab.WATCHLIST && watchlistCount > 0) {
                                    "${tab.label} ($watchlistCount)"
                                } else {
                                    tab.label
                                },
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = contentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Dynamic Load-On-Demand Pagination Skeleton + Progress Loader Row.
 */
@Composable
fun DiscoverPaginationFooterLoader(
    isLoadingMore: Boolean,
    hasMorePages: Boolean,
    currentPage: Int,
    onLoadMoreClick: () -> Unit
) {
    if (!hasMorePages && !isLoadingMore) return

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (isLoadingMore) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                repeat(2) {
                    DiscoverShimmerSkeleton(
                        modifier = Modifier
                            .weight(1f)
                            .height(210.dp)
                            .clip(RoundedCornerShape(18.dp)),
                        showLoader = true,
                        label = "Loading page ${currentPage + 1}..."
                    )
                }
            }
        } else {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable { onLoadMoreClick() }
                    .testTag("discover_load_more_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.ExpandMore,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Load More Titles (Page ${currentPage + 1})",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}
