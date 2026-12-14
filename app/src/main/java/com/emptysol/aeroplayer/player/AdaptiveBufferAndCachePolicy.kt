package com.emptysol.aeroplayer.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.DefaultLoadControl
import com.emptysol.aeroplayer.BuildConfig
import com.emptysol.aeroplayer.core.BatterySaverPolicy
import com.emptysol.aeroplayer.core.LayerDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

enum class NetworkLinkTier {
    WIFI_UNMETERED,
    CELLULAR_STANDARD,
    METERED_OR_CONSTRAINED,
    OFFLINE
}

data class AdaptiveBufferProfile(
    val tier: NetworkLinkTier,
    val minBufferMs: Int,
    val maxBufferMs: Int,
    val bufferForPlaybackMs: Int,
    val bufferForPlaybackAfterRebufferMs: Int,
    val backBufferDurationMs: Int,
    val vlcNetworkCachingMs: Int,
    val vlcFileCachingMs: Int,
    val capResolutionTo720p: Boolean
)

/**
 * Computes network- and battery-aware buffering parameters for both ExoPlayer and LibVLC.
 */
object AdaptiveBufferPolicy {

    fun detectNetworkTier(context: Context): NetworkLinkTier {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return NetworkLinkTier.WIFI_UNMETERED
            val active = cm.activeNetwork ?: return NetworkLinkTier.OFFLINE
            val caps = cm.getNetworkCapabilities(active) ?: return NetworkLinkTier.OFFLINE
            val hasInternet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            if (!hasInternet && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) {
                return NetworkLinkTier.OFFLINE
            }
            val isUnmetered = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
            val isWifiOrEth = caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
                caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
            when {
                isWifiOrEth && isUnmetered -> NetworkLinkTier.WIFI_UNMETERED
                cm.isActiveNetworkMetered || !isUnmetered -> NetworkLinkTier.METERED_OR_CONSTRAINED
                else -> NetworkLinkTier.CELLULAR_STANDARD
            }
        } catch (_: Throwable) {
            NetworkLinkTier.WIFI_UNMETERED
        }
    }

    fun resolveProfile(tier: NetworkLinkTier, batterySaverEnabled: Boolean): AdaptiveBufferProfile {
        if (batterySaverEnabled) {
            return AdaptiveBufferProfile(
                tier = tier,
                minBufferMs = 12_000,
                maxBufferMs = 30_000,
                bufferForPlaybackMs = 1_500,
                bufferForPlaybackAfterRebufferMs = 3_000,
                backBufferDurationMs = 4_000,
                vlcNetworkCachingMs = 2_500,
                vlcFileCachingMs = 1_200,
                capResolutionTo720p = true
            )
        }
        return when (tier) {
            NetworkLinkTier.WIFI_UNMETERED -> AdaptiveBufferProfile(
                tier = tier,
                minBufferMs = 15_000,
                maxBufferMs = 50_000,
                bufferForPlaybackMs = 600,
                bufferForPlaybackAfterRebufferMs = 1_500,
                backBufferDurationMs = 8_000,
                vlcNetworkCachingMs = 1_600,
                vlcFileCachingMs = 1_200,
                capResolutionTo720p = false
            )
            NetworkLinkTier.CELLULAR_STANDARD -> AdaptiveBufferProfile(
                tier = tier,
                minBufferMs = 20_000,
                maxBufferMs = 60_000,
                bufferForPlaybackMs = 1_500,
                bufferForPlaybackAfterRebufferMs = 3_000,
                backBufferDurationMs = 6_000,
                vlcNetworkCachingMs = 2_800,
                vlcFileCachingMs = 1_500,
                capResolutionTo720p = false
            )
            NetworkLinkTier.METERED_OR_CONSTRAINED -> AdaptiveBufferProfile(
                tier = tier,
                minBufferMs = 18_000,
                maxBufferMs = 45_000,
                bufferForPlaybackMs = 1_800,
                bufferForPlaybackAfterRebufferMs = 3_500,
                backBufferDurationMs = 5_000,
                vlcNetworkCachingMs = 3_200,
                vlcFileCachingMs = 1_500,
                capResolutionTo720p = false
            )
            NetworkLinkTier.OFFLINE -> AdaptiveBufferProfile(
                tier = tier,
                minBufferMs = 12_000,
                maxBufferMs = 35_000,
                bufferForPlaybackMs = 500,
                bufferForPlaybackAfterRebufferMs = 1_000,
                backBufferDurationMs = 6_000,
                vlcNetworkCachingMs = 1_500,
                vlcFileCachingMs = 1_200,
                capResolutionTo720p = false
            )
        }
    }

    fun resolveProfileForContext(
        context: Context,
        batterySaverEnabled: Boolean = BatterySaverPolicy.isEnabledFlow.value
    ): AdaptiveBufferProfile {
        return resolveProfile(detectNetworkTier(context), batterySaverEnabled)
    }

    @OptIn(UnstableApi::class)
    fun buildExoLoadControl(profile: AdaptiveBufferProfile): DefaultLoadControl {
        return DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                profile.minBufferMs,
                profile.maxBufferMs,
                profile.bufferForPlaybackMs,
                profile.bufferForPlaybackAfterRebufferMs
            )
            .setBackBuffer(profile.backBufferDurationMs, true)
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()
    }
}

/**
 * Bounded 200 MB LRU disk cache for Media3 ExoPlayer network streams.
 * Speeds up scrubbing, instant replay, and resilience across brief internet hiccups.
 */
@OptIn(UnstableApi::class)
object ExoStreamCacheHolder {
    private const val MAX_CACHE_BYTES = 200L * 1024L * 1024L // 200 MB LRU cap
    private const val CACHE_DIR_NAME = "aero_exo_stream_cache"

    @Volatile
    private var cacheInstance: SimpleCache? = null

    fun getOrNull(context: Context): SimpleCache? {
        cacheInstance?.let { return it }
        return synchronized(this) {
            cacheInstance?.let { return it }
            try {
                val appContext = context.applicationContext
                val cacheDir = File(appContext.cacheDir, CACHE_DIR_NAME)
                if (!cacheDir.exists()) {
                    cacheDir.mkdirs()
                }
                val evictor = LeastRecentlyUsedCacheEvictor(MAX_CACHE_BYTES)
                val dbProvider = StandaloneDatabaseProvider(appContext)
                SimpleCache(cacheDir, evictor, dbProvider).also { cacheInstance = it }
            } catch (t: Throwable) {
                android.util.Log.w("ExoStreamCache", "Disk cache unavailable, continuing without cache: ${t.message}")
                null
            }
        }
    }

    fun buildDataSourceFactory(context: Context): DataSource.Factory {
        val appContext = context.applicationContext
        val baseHttpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(18_000)
            .setUserAgent(
                "Mozilla/5.0 (Linux; Android 14; AeroPlayer/${BuildConfig.VERSION_NAME}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
            )
        val headerAwareHttpFactory = DataSource.Factory {
            val delegate = baseHttpFactory.createDataSource()
            object : DataSource by delegate {
                override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                    val customHeaders = StreamHeaderRegistry.getHeadersForUrl(dataSpec.uri.toString())
                    if (customHeaders.isEmpty()) {
                        return delegate.open(dataSpec)
                    }
                    val merged = LinkedHashMap<String, String>(dataSpec.httpRequestHeaders)
                    customHeaders.forEach { (k, v) -> merged[k] = v }
                    val updatedSpec = dataSpec.buildUpon()
                        .setHttpRequestHeaders(merged)
                        .build()
                    return delegate.open(updatedSpec)
                }
            }
        }
        val upstreamFactory = DefaultDataSource.Factory(appContext, headerAwareHttpFactory)
        val cache = getOrNull(appContext) ?: return upstreamFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}

/**
 * Lightweight pre-warmer for the next item in the play queue during the final seconds of playback.
 * Warms DNS/TLS and inspects sidecar subtitles off the main thread without mutating active player state.
 */
object NextMediaPrewarmer {
    private val prewarmScope = CoroutineScope(SupervisorJob() + LayerDispatchers.playerIoDispatcher)
    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(4, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(6, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    @Volatile
    private var lastPrewarmedUri: String? = null

    fun prewarmNext(uriString: String?, localPath: String?) {
        val target = uriString?.trim().orEmpty()
        if (target.isEmpty() || target == lastPrewarmedUri) return
        lastPrewarmedUri = target

        prewarmScope.launch {
            try {
                if (target.startsWith("http://", ignoreCase = true) ||
                    target.startsWith("https://", ignoreCase = true)
                ) {
                    val req = Request.Builder()
                        .url(target)
                        .header("Range", "bytes=0-1023")
                        .get()
                        .build()
                    probeClient.newCall(req).execute().use { resp ->
                        // Read small range so TCP/TLS connection stays hot in OkHttp pool
                        resp.body?.bytes()
                    }
                } else if (!localPath.isNullOrBlank()) {
                    // Touch file metadata so kernel page cache warms inode lookup
                    val f = File(localPath)
                    if (f.exists()) f.length()
                }
            } catch (_: Throwable) {
                // Best-effort prewarm only
            }
        }
    }

    fun reset() {
        lastPrewarmedUri = null
    }
}

/**
 * User-configurable toggle for Zero-Copy HDR SurfaceView rendering.
 * Default is false (TextureView) for maximum compatibility with Compose scaling, rotation,
 * Cinema Pro color grading, and PiP. When enabled and no Compose transforms are active,
 * SurfaceView bypasses GPU composition for lower power draw and native HDR10 output.
 */
object ZeroCopySurfacePolicy {
    private const val PREFS_NAME = "aero_player_perf_prefs"
    private const val KEY_ZERO_COPY_HDR = "zero_copy_hdr_surface_enabled"

    private val _isEnabledFlow = MutableStateFlow(false)
    val isEnabledFlow: StateFlow<Boolean> = _isEnabledFlow.asStateFlow()

    @Volatile
    private var initialized = false

    fun init(context: Context): Boolean {
        if (initialized) return _isEnabledFlow.value
        val enabled = try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_ZERO_COPY_HDR, false)
        } catch (_: Throwable) {
            false
        }
        _isEnabledFlow.value = enabled
        initialized = true
        return enabled
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        _isEnabledFlow.value = enabled
        initialized = true
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_ZERO_COPY_HDR, enabled)
                .apply()
        } catch (_: Throwable) {
        }
    }

    /**
     * Only activates SurfaceView zero-copy path when the user enabled it AND no Compose
     * transform/overlay (pinch-zoom, rotation, color grading, or PiP) requires TextureView compositing.
     */
    fun shouldUseZeroCopySurface(
        preferenceEnabled: Boolean,
        videoScale: Float,
        rotateAngle: Float,
        hasActiveColorGrading: Boolean,
        isPipOrPopup: Boolean
    ): Boolean {
        if (!preferenceEnabled) return false
        if (isPipOrPopup) return false
        if (videoScale > 1.02f || videoScale < 0.98f) return false
        if (kotlin.math.abs(rotateAngle % 360f) > 0.5f) return false
        if (hasActiveColorGrading) return false
        return true
    }
}
