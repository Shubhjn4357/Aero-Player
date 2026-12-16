package com.emptysol.aeroplayer.player

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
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
import okhttp3.ConnectionPool
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Collections
import java.util.concurrent.TimeUnit
import kotlin.math.min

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
 * Shared HTTP/2 + TLS socket pool reused across ExoPlayer playback and NextMediaPrewarmer
 * so episode/stream transitions skip redundant TCP/TLS handshakes.
 */
object AeroStreamHttpClientHolder {
    const val DEFAULT_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 14; AeroPlayer/${BuildConfig.VERSION_NAME}) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"

    val client: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectionPool(ConnectionPool(8, 2, TimeUnit.MINUTES))
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(18, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }
}

/**
 * Lightweight Media3 DataSource backed by AeroStreamHttpClientHolder's HTTP/2 OkHttpClient.
 * Respects per-URL StreamHeaderRegistry headers and HTTP byte-range seeking.
 */
@OptIn(UnstableApi::class)
internal class OkHttpStreamDataSource(
    private val client: OkHttpClient,
    private val userAgent: String = AeroStreamHttpClientHolder.DEFAULT_USER_AGENT
) : BaseDataSource(/* isNetwork= */ true) {

    private var currentDataSpec: DataSpec? = null
    private var response: Response? = null
    private var responseStream: InputStream? = null
    private var opened = false
    private var bytesToRead: Long = C.LENGTH_UNSET.toLong()
    private var bytesRead: Long = 0L

    override fun open(dataSpec: DataSpec): Long {
        currentDataSpec = dataSpec
        bytesRead = 0L
        transferInitializing(dataSpec)

        val url = dataSpec.uri.toString()
        val reqBuilder = Request.Builder().url(url)

        val headers = LinkedHashMap<String, String>()
        headers["User-Agent"] = userAgent
        dataSpec.httpRequestHeaders.forEach { (k, v) -> headers[k] = v }
        StreamHeaderRegistry.getHeadersForUrl(url).forEach { (k, v) -> headers[k] = v }
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }

        val pos = dataSpec.position
        val len = dataSpec.length
        if (pos != 0L || len != C.LENGTH_UNSET.toLong()) {
            val rangeHeader = buildString {
                append("bytes=").append(pos).append('-')
                if (len != C.LENGTH_UNSET.toLong()) {
                    append(pos + len - 1L)
                }
            }
            reqBuilder.header("Range", rangeHeader)
        }

        val httpBody = dataSpec.httpBody?.toRequestBody(null)
        when (dataSpec.httpMethod) {
            DataSpec.HTTP_METHOD_POST -> reqBuilder.post(httpBody ?: ByteArray(0).toRequestBody(null))
            DataSpec.HTTP_METHOD_HEAD -> reqBuilder.head()
            else -> reqBuilder.get()
        }

        val executed = try {
            client.newCall(reqBuilder.build()).execute()
        } catch (ioe: IOException) {
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                ioe,
                dataSpec,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        response = executed
        val code = executed.code
        if (!executed.isSuccessful) {
            executed.close()
            response = null
            if (code == 416) {
                throw DataSourceException(DataSourceException.POSITION_OUT_OF_RANGE)
            }
            throw HttpDataSource.HttpDataSourceException(
                "HTTP $code",
                dataSpec,
                code,
                HttpDataSource.HttpDataSourceException.TYPE_OPEN
            )
        }

        val body = executed.body
        responseStream = body?.byteStream()
        val contentLength = body?.contentLength() ?: C.LENGTH_UNSET.toLong()
        bytesToRead = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.length
        } else if (contentLength >= 0L) {
            contentLength
        } else {
            C.LENGTH_UNSET.toLong()
        }

        opened = true
        transferStarted(dataSpec)
        return bytesToRead
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        val stream = responseStream ?: return C.RESULT_END_OF_INPUT
        if (bytesToRead != C.LENGTH_UNSET.toLong()) {
            val remaining = bytesToRead - bytesRead
            if (remaining <= 0L) return C.RESULT_END_OF_INPUT
        }
        val toRead = if (bytesToRead == C.LENGTH_UNSET.toLong()) {
            length
        } else {
            min(length.toLong(), bytesToRead - bytesRead).toInt().coerceAtLeast(0)
        }
        if (toRead == 0) return C.RESULT_END_OF_INPUT

        val readCount = try {
            stream.read(buffer, offset, toRead)
        } catch (ioe: IOException) {
            val spec = currentDataSpec ?: DataSpec(Uri.EMPTY)
            throw HttpDataSource.HttpDataSourceException.createForIOException(
                ioe,
                spec,
                HttpDataSource.HttpDataSourceException.TYPE_READ
            )
        }
        if (readCount == -1) return C.RESULT_END_OF_INPUT
        bytesRead += readCount
        bytesTransferred(readCount)
        return readCount
    }

    override fun getUri(): Uri? {
        val finalUrl = response?.request?.url?.toString()
        return if (finalUrl != null) Uri.parse(finalUrl) else currentDataSpec?.uri
    }

    override fun getResponseHeaders(): Map<String, List<String>> {
        return response?.headers?.toMultimap() ?: Collections.emptyMap()
    }

    override fun close() {
        currentDataSpec = null
        try {
            responseStream?.close()
        } catch (_: Throwable) {
        } finally {
            responseStream = null
            try {
                response?.close()
            } catch (_: Throwable) {
            } finally {
                response = null
                if (opened) {
                    opened = false
                    transferEnded()
                }
            }
        }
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
    private val warmupScope = CoroutineScope(SupervisorJob() + LayerDispatchers.playerIoDispatcher)

    @Volatile
    private var cacheInstance: SimpleCache? = null

    fun prewarmAsync(context: Context) {
        if (cacheInstance != null) return
        val appContext = context.applicationContext
        warmupScope.launch {
            getOrNull(appContext)
        }
    }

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

    internal fun buildUpstreamDataSourceFactory(context: Context): DataSource.Factory {
        val appContext = context.applicationContext
        val pooledHttpFactory = DataSource.Factory {
            OkHttpStreamDataSource(
                client = AeroStreamHttpClientHolder.client,
                userAgent = AeroStreamHttpClientHolder.DEFAULT_USER_AGENT
            )
        }
        return DefaultDataSource.Factory(appContext, pooledHttpFactory)
    }

    fun buildDataSourceFactory(context: Context): DataSource.Factory {
        val appContext = context.applicationContext
        val upstreamFactory = buildUpstreamDataSourceFactory(appContext)
        val cache = getOrNull(appContext) ?: return upstreamFactory
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }
}

/**
 * Lightweight pre-warmer for the next item in the play queue during the final seconds of playback.
 * Pre-caches opening stream chunks into ExoStreamCacheHolder when available and keeps HTTP/2 connections warm.
 */
@OptIn(UnstableApi::class)
object NextMediaPrewarmer {
    private const val PRECACHE_BYTES = 512L * 1024L // Pre-cache first 512 KB into SimpleCache
    private val prewarmScope = CoroutineScope(SupervisorJob() + LayerDispatchers.playerIoDispatcher)

    @Volatile
    private var lastPrewarmedUri: String? = null

    fun prewarmNext(uriString: String?, localPath: String?, context: Context? = null) {
        val target = uriString?.trim().orEmpty()
        if (target.isEmpty() || target == lastPrewarmedUri) return
        lastPrewarmedUri = target

        val appContext = context?.applicationContext
        prewarmScope.launch {
            try {
                if (target.startsWith("http://", ignoreCase = true) ||
                    target.startsWith("https://", ignoreCase = true)
                ) {
                    val lower = target.substringBefore('?').lowercase()
                    val isManifest = lower.endsWith(".m3u8") || lower.endsWith(".mpd")
                    val cache = if (!isManifest && appContext != null) ExoStreamCacheHolder.getOrNull(appContext) else null
                    if (cache != null && appContext != null) {
                        val cacheDataSource = CacheDataSource.Factory()
                            .setCache(cache)
                            .setUpstreamDataSourceFactory(ExoStreamCacheHolder.buildUpstreamDataSourceFactory(appContext))
                            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
                            .createDataSource()
                        val dataSpec = DataSpec.Builder()
                            .setUri(target)
                            .setPosition(0L)
                            .setLength(PRECACHE_BYTES)
                            .build()
                        CacheWriter(cacheDataSource, dataSpec, ByteArray(64 * 1024), null).cache()
                    } else {
                        val reqBuilder = Request.Builder()
                            .url(target)
                            .header("Range", "bytes=0-4095")
                            .header("User-Agent", AeroStreamHttpClientHolder.DEFAULT_USER_AGENT)
                            .get()
                        StreamHeaderRegistry.getHeadersForUrl(target).forEach { (k, v) ->
                            reqBuilder.header(k, v)
                        }
                        AeroStreamHttpClientHolder.client.newCall(reqBuilder.build()).execute().use { resp ->
                            resp.body?.bytes()
                        }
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

    /**
     * Hysteresis-latched surface selection: immediately switches to TextureView when scaling/transforms
     * begin, and avoids tearing/rebuilding back to SurfaceView until zoom gestures finish cleanly near 1.0x.
     */
    fun shouldUseZeroCopySurfaceWithHysteresis(
        preferenceEnabled: Boolean,
        videoScale: Float,
        rotateAngle: Float,
        hasActiveColorGrading: Boolean,
        isPipOrPopup: Boolean,
        isZoomGestureActive: Boolean,
        currentlyUsingZeroCopy: Boolean
    ): Boolean {
        if (!preferenceEnabled || isPipOrPopup || hasActiveColorGrading) return false
        if (kotlin.math.abs(rotateAngle % 360f) > 0.5f) return false
        if (videoScale > 1.02f || videoScale < 0.98f) return false
        if (!currentlyUsingZeroCopy) {
            if (isZoomGestureActive || videoScale > 1.005f || videoScale < 0.995f) {
                return false
            }
        }
        return true
    }
}
