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
        val boundedDispatcher = okhttp3.Dispatcher().apply {
            maxRequests = 12
            maxRequestsPerHost = 4
        }
        val okHttp = OkHttpClient.Builder()
            .dispatcher(boundedDispatcher)
            .connectTimeout(6, TimeUnit.SECONDS)
            .readTimeout(8, TimeUnit.SECONDS)
            .callTimeout(12, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .addInterceptor { chain ->
                val req = chain.request().newBuilder()
                    .header(
                        "User-Agent",
                        "Mozilla/5.0 (Linux; Android 14; AeroPlayer/${com.emptysol.aeroplayer.BuildConfig.VERSION_NAME}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
                    )
                    .header("Accept", "image/avif,image/webp,image/apng,image/*,*/*;q=0.8")
                    .build()
                chain.proceed(req)
            }
            .build()

        return ImageLoader.Builder(appContext)
            .okHttpClient(okHttp)
            .fetcherDispatcher(com.emptysol.aeroplayer.core.LayerDispatchers.discoverNetworkDispatcher)
            .decoderDispatcher(com.emptysol.aeroplayer.core.LayerDispatchers.discoverNetworkDispatcher)
            .memoryCache {
                MemoryCache.Builder(appContext)
                    .maxSizePercent(0.20)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(File(appContext.cacheDir, "aero_discover_image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .respectCacheHeaders(false)
            .crossfade(180)
            .build()
    }
}

enum class DiscoverAppTab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Default.Home),
    EXPLORE("Explore", Icons.Default.Explore),
    SCHEDULE("Schedule", Icons.Default.CalendarMonth),
    WATCHLIST("Watchlist", Icons.Default.Favorite),
    SOURCES("Sources", Icons.Default.Dns)
}

/**
 * Reusable theme-aware animated Shimmer Skeleton placeholder.
 * Sweeps a smooth GPU-friendly highlight wave across the card without spinning progress bars.
 */
@Composable
fun DiscoverShimmerSkeleton(
    modifier: Modifier = Modifier,
    showLoader: Boolean = false,
    label: String? = null
) {
    val transition = rememberInfiniteTransition(label = "discover_shimmer")
    val shimmerTranslate by transition.animateFloat(
        initialValue = -320f,
        targetValue = 920f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1150, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "shimmer_offset"
    )
    val baseColor = MaterialTheme.colorScheme.surfaceContainerHigh
    val highlightColor = MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.92f)
    val accentTint = MaterialTheme.colorScheme.primary.copy(alpha = 0.09f)
    val brush = Brush.linearGradient(
        colors = listOf(baseColor, highlightColor, accentTint, highlightColor, baseColor),
        start = Offset(shimmerTranslate - 220f, shimmerTranslate * 0.35f),
        end = Offset(shimmerTranslate + 220f, shimmerTranslate * 0.35f + 220f)
    )

    Box(
        modifier = modifier.background(brush),
        contentAlignment = Alignment.Center
    ) {
        if (showLoader && !label.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
            ) {
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

/**
 * Editorial shimmer skeleton card representing a poster + title lines while feeds or pages load.
 */
@Composable
fun DiscoverPosterShimmerCard(
    modifier: Modifier = Modifier,
    posterHeight: Dp = 190.dp
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        DiscoverShimmerSkeleton(
            modifier = Modifier
                .fillMaxWidth()
                .height(posterHeight)
                .clip(RoundedCornerShape(16.dp))
        )
        DiscoverShimmerSkeleton(
            modifier = Modifier
                .fillMaxWidth(0.82f)
                .height(12.dp)
                .clip(RoundedCornerShape(6.dp))
        )
        DiscoverShimmerSkeleton(
            modifier = Modifier
                .fillMaxWidth(0.52f)
                .height(10.dp)
                .clip(RoundedCornerShape(6.dp))
        )
    }
}

/**
 * Animated shimmer skeleton block shown in the Detail view while live streams & episodes resolve.
 */
@Composable
fun DiscoverDetailEnrichingShimmer(
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp)
            .testTag("discover_detail_enriching_shimmer"),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DiscoverShimmerSkeleton(
                modifier = Modifier
                    .width(92.dp)
                    .height(26.dp)
                    .clip(RoundedCornerShape(50))
            )
            DiscoverShimmerSkeleton(
                modifier = Modifier
                    .width(124.dp)
                    .height(26.dp)
                    .clip(RoundedCornerShape(50))
            )
            DiscoverShimmerSkeleton(
                modifier = Modifier
                    .weight(1f)
                    .height(26.dp)
                    .clip(RoundedCornerShape(50))
            )
        }
        repeat(2) {
            DiscoverShimmerSkeleton(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
        }
    }
}

/**
 * Reusable theme-based AsyncImage with custom ImageLoader, lightweight skeleton during fetch,
 * exact poster downsampling (cuts image RAM ~70%), automatic fallback URL retry, and rich Cinema Poster fallback.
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
                .size(480, 720)
                .precision(coil.size.Precision.INEXACT)
                .allowRgb565(true)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .diskCachePolicy(CachePolicy.ENABLED)
                .crossfade(160)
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
    onOpenCustomSources: () -> Unit,
    contentPadding: PaddingValues = PaddingValues(horizontal = 2.dp)
) {
    LazyRow(
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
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
                    .height(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onSelectProvider(prov) }
                    .testTag("discover_brand_${prov.name}"),
                shape = RoundedCornerShape(14.dp),
                color = if (isSelected) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = if (isSelected) 4.dp else 1.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = shortTitle,
                        tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = shortTitle,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        item {
            Surface(
                modifier = Modifier
                    .height(40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { onOpenCustomSources() }
                    .testTag("discover_brand_custom_plugin"),
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.AddLink,
                        contentDescription = "Add Custom Source",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "+ Custom Indexer",
                        fontSize = 11.sp,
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
    cardWidth: Dp = 148.dp,
    posterHeight: Dp = 186.dp,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
    onQuickPlay: (() -> Unit)? = null,
    onToggleWatchlist: (() -> Unit)? = null
) {
    Surface(
        modifier = (if (cardWidth != Dp.Unspecified) Modifier.width(cardWidth) else Modifier)
            .then(modifier)
            .clip(RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .testTag("discover_card_${item.id}"),
        shape = RoundedCornerShape(16.dp),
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
                    showLoader = false,
                    modifier = Modifier.fillMaxSize()
                )

                // Bottom scrim for rank number & play button legibility
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(64.dp)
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
                        .padding(7.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp),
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
                            .padding(7.dp)
                            .size(28.dp)
                            .clip(CircleShape)
                            .clickable { onToggleWatchlist() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isInWatchlist) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Save to Watchlist",
                                tint = if (isInWatchlist) MaterialTheme.colorScheme.primary else Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }

                // Bottom-Left Large Rank Number (Ref 5 "Animax" Top Hits 1, 2, 3...)
                if (rankNumber != null) {
                    Text(
                        text = rankNumber.toString(),
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 9.dp, bottom = 2.dp)
                    )
                } else if (item.isSeries || item.seasons.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.9f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(7.dp)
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
                            .padding(7.dp)
                            .size(30.dp)
                            .clip(CircleShape)
                            .clickable { onQuickPlay() }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = "Quick Play ${item.title}",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = item.title,
                    fontSize = 12.sp,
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
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Open-Source News & Airing Events Horizontal Spotlight Strip (AniList GraphQL, Jikan v4, TVMaze, Blender Studio RSS).
 */
@Composable
fun DiscoverNewsHorizontalStrip(
    articles: List<DiscoverNewsArticle>,
    onSelectArticle: (DiscoverNewsArticle) -> Unit,
    onSeeAllNews: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (articles.isEmpty()) return

    Column(
        modifier = modifier
            .fillMaxWidth()
            .testTag("discover_news_horizontal_strip")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "Anime, Series & Movie News",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = "LIVE FEEDS",
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "AniList GraphQL • Jikan/MAL • TVMaze • Blender Studio RSS",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "See all",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .clickable(onClick = onSeeAllNews)
                    .padding(horizontal = 8.dp, vertical = 4.dp)
                    .testTag("discover_news_see_all")
            )
        }

        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(articles.take(8), key = { it.id }) { article ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    tonalElevation = 2.dp,
                    modifier = Modifier
                        .width(268.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onSelectArticle(article) }
                        .testTag("discover_news_card_${article.id}")
                ) {
                    Column {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(118.dp)
                        ) {
                            DiscoverAsyncImage(
                                imageUrl = article.imageUrl,
                                title = article.title,
                                categoryLabel = article.category.label,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            listOf(
                                                Color.Black.copy(alpha = 0.25f),
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.84f)
                                            )
                                        )
                                    )
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(8.dp)
                                    .align(Alignment.TopCenter),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(50),
                                    color = MaterialTheme.colorScheme.primary
                                ) {
                                    Text(
                                        text = article.sourceName,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                    )
                                }
                                if (!article.eventBadge.isNullOrBlank()) {
                                    Surface(
                                        shape = RoundedCornerShape(50),
                                        color = Color.Black.copy(alpha = 0.68f)
                                    ) {
                                        Text(
                                            text = article.eventBadge,
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = Color(0xFFFFD54F),
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                }
                            }

                            Text(
                                text = article.publishedLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.White.copy(alpha = 0.85f),
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }

                        Column(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = article.title,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 16.sp
                            )
                            Text(
                                text = article.summary,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                lineHeight = 14.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-width News & Airing Event Card for the dedicated News view.
 */
@Composable
fun DiscoverNewsEventCard(
    article: DiscoverNewsArticle,
    onClick: () -> Unit,
    onSearchRelatedTitle: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 5.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("discover_news_feed_item_${article.id}"),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(width = 102.dp, height = 92.dp)
                    .clip(RoundedCornerShape(14.dp))
            ) {
                DiscoverAsyncImage(
                    imageUrl = article.imageUrl,
                    title = article.title,
                    categoryLabel = article.category.label,
                    modifier = Modifier.fillMaxSize()
                )
                if (!article.eventBadge.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color.Black.copy(alpha = 0.72f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(5.dp)
                    ) {
                        Text(
                            text = article.eventBadge,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFFFD54F),
                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                    ) {
                        Text(
                            text = article.sourceName,
                            fontSize = 9.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = article.publishedLabel,
                        fontSize = 10.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = article.title,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 17.sp
                )

                Text(
                    text = article.summary,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    lineHeight = 14.sp
                )

                if (!article.relatedMediaTitle.isNullOrBlank() && onSearchRelatedTitle != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(RoundedCornerShape(50))
                                .clickable { onSearchRelatedTitle(article.relatedMediaTitle) }
                        ) {
                            Text(
                                text = "Find \"${article.relatedMediaTitle.take(22)}\" in Catalogue →",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Modal Reader Bottom Sheet for Open-Source News & Airing Events.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DiscoverNewsArticleSheet(
    article: DiscoverNewsArticle,
    onDismiss: () -> Unit,
    onSearchRelatedInCatalogue: (String) -> Unit,
    onCopyExternalLink: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .navigationBarsPadding()
                .testTag("discover_news_article_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(176.dp)
                    .clip(RoundedCornerShape(20.dp))
            ) {
                DiscoverAsyncImage(
                    imageUrl = article.imageUrl,
                    title = article.title,
                    categoryLabel = article.category.label,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.8f))
                            )
                        )
                )
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary
                    ) {
                        Text(
                            text = article.sourceName,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    if (!article.eventBadge.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.Black.copy(alpha = 0.7f)
                        ) {
                            Text(
                                text = article.eventBadge,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFFFD54F),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Text(
                text = article.title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.ExtraBold,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = article.publishedLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
                if (!article.studioOrAuthor.isNullOrBlank()) {
                    Text(
                        text = "• ${article.studioOrAuthor}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (!article.scoreOrRating.isNullOrBlank()) {
                    Text(
                        text = "• ★ ${article.scoreOrRating}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color(0xFFFFC107),
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Text(
                text = article.summary,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 20.sp
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!article.relatedMediaTitle.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { onSearchRelatedInCatalogue(article.relatedMediaTitle) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Find in Catalogue",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                        }
                    }
                }
                if (!article.externalUrl.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .clip(RoundedCornerShape(50))
                            .clickable { onCopyExternalLink(article.externalUrl) }
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = "Copy Source Link",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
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
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .height(56.dp)
            .widthIn(max = 400.dp)
            .fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        shadowElevation = 12.dp,
        tonalElevation = 6.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 4.dp),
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
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(bgColor)
                        .clickable { onSelectTab(tab) }
                        .padding(horizontal = if (isSelected) 14.dp else 12.dp)
                        .testTag("discover_dock_${tab.name}"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.label,
                            tint = contentColor,
                            modifier = Modifier.size(18.dp)
                        )
                        if (isSelected) {
                            Text(
                                text = if (tab == DiscoverAppTab.WATCHLIST && watchlistCount > 0) {
                                    "${tab.label} ($watchlistCount)"
                                } else {
                                    tab.label
                                },
                                fontSize = 11.sp,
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
 * Adaptive Material 3 NavigationRail for tablets, foldables, and landscape screens (>= 700dp).
 */
@Composable
fun DiscoverNavigationRail(
    selectedTab: DiscoverAppTab,
    watchlistCount: Int,
    activePlayerTitle: String? = null,
    onSelectTab: (DiscoverAppTab) -> Unit,
    onSwitchToLibrary: () -> Unit,
    onResumeActivePlayer: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    NavigationRail(
        modifier = modifier
            .fillMaxHeight()
            .statusBarsPadding()
            .navigationBarsPadding()
            .testTag("discover_navigation_rail"),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        header = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(top = 8.dp, bottom = 6.dp)
            ) {
                FilledTonalIconButton(
                    onClick = onSwitchToLibrary,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("discover_rail_switch_to_library")
                ) {
                    Icon(
                        imageVector = Icons.Default.VideoLibrary,
                        contentDescription = "Switch to Local Player Library",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
                if (!activePlayerTitle.isNullOrBlank()) {
                    FilledIconButton(
                        onClick = onResumeActivePlayer,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("discover_rail_resume_player")
                    ) {
                        Icon(
                            imageVector = Icons.Default.PlayArrow,
                            contentDescription = "Resume Player: $activePlayerTitle"
                        )
                    }
                }
            }
        }
    ) {
        Spacer(modifier = Modifier.height(6.dp))
        DiscoverAppTab.entries.forEach { tab ->
            val isSelected = selectedTab == tab
            NavigationRailItem(
                selected = isSelected,
                onClick = { onSelectTab(tab) },
                icon = {
                    if (tab == DiscoverAppTab.WATCHLIST && watchlistCount > 0) {
                        BadgedBox(
                            badge = {
                                Badge {
                                    Text(
                                        text = watchlistCount.coerceAtMost(99).toString(),
                                        fontSize = 9.sp
                                    )
                                }
                            }
                        ) {
                            Icon(imageVector = tab.icon, contentDescription = tab.label)
                        }
                    } else {
                        Icon(imageVector = tab.icon, contentDescription = tab.label)
                    }
                },
                label = {
                    Text(
                        text = tab.label,
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1
                    )
                },
                modifier = Modifier.testTag("discover_rail_${tab.name}")
            )
        }
    }
}

/**
 * Dynamic Load-On-Demand Pagination Loader with animated shimmer poster cards and one-tap retry.
 */
@Composable
fun DiscoverPaginationFooterLoader(
    isLoadingMore: Boolean,
    hasMorePages: Boolean,
    currentPage: Int,
    loadMoreError: String? = null,
    columns: Int = 2,
    autoLoadOnVisible: Boolean = true,
    onLoadMoreClick: () -> Unit
) {
    val latestOnLoadMore by rememberUpdatedState(onLoadMoreClick)
    if (!hasMorePages && !isLoadingMore && loadMoreError.isNullOrBlank()) return

    // Bulletproof composition-based infinite-scroll trigger:
    // the moment this LazyColumn footer enters the viewport, automatically load the next page.
    LaunchedEffect(autoLoadOnVisible, hasMorePages, isLoadingMore, loadMoreError, currentPage) {
        if (autoLoadOnVisible && hasMorePages && !isLoadingMore && loadMoreError.isNullOrBlank()) {
            latestOnLoadMore()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        when {
            isLoadingMore -> {
                Text(
                    text = "Loading page ${currentPage + 1}...",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("discover_loading_more_indicator")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    repeat(columns.coerceIn(2, 4)) {
                        DiscoverPosterShimmerCard(
                            modifier = Modifier.weight(1f),
                            posterHeight = 168.dp
                        )
                    }
                }
            }
            !loadMoreError.isNullOrBlank() -> {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onLoadMoreClick() }
                        .testTag("discover_load_more_retry_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Retry loading next page",
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "$loadMoreError • Tap to retry",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }
            else -> {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(50))
                        .clickable { onLoadMoreClick() }
                        .testTag("discover_load_more_btn")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.ExpandMore,
                            contentDescription = "Load next page",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Load Page ${currentPage + 1}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
    }
}
