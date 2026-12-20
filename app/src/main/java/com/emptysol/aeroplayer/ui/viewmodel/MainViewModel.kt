package com.emptysol.aeroplayer.ui.viewmodel

import android.app.Application
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.view.KeyEvent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.ExoPlayer
import com.emptysol.aeroplayer.core.LayerDispatchers
import com.emptysol.aeroplayer.data.database.AppDatabase
import com.emptysol.aeroplayer.data.database.HistoryEntity
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.data.database.PreferenceEntity
import com.emptysol.aeroplayer.data.repository.HistoryRepository
import com.emptysol.aeroplayer.data.repository.MediaRepository
import com.emptysol.aeroplayer.data.repository.PreferenceRepository
import com.emptysol.aeroplayer.data.cache.MediaCacheManager
import com.emptysol.aeroplayer.util.downloadFileFromWeb as utilDownloadFileFromWeb
import com.emptysol.aeroplayer.util.setAsRingtone as utilSetAsRingtone
import com.emptysol.aeroplayer.util.shareMediaItems as utilShareMediaItems
import java.lang.ref.WeakReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

data class EqualizerBand(
    val index: Short,
    val centerFrequencyHz: Int,
    val minLevelMilliBel: Short = -1500,
    val maxLevelMilliBel: Short = 1500,
    val currentLevelMilliBel: Short = 0
) {
    val centerFreq: Int get() = centerFrequencyHz
    val minLevel: Short get() = minLevelMilliBel
    val maxLevel: Short get() = maxLevelMilliBel
    val currentLevel: Short get() = currentLevelMilliBel
}

data class SelectionState(
    val isInSelectionMode: Boolean = false,
    val selectedFolderPaths: Set<String> = emptySet(),
    val selectedVideoIds: Set<String> = emptySet()
)

data class BrowseScreenState(
    val currentBrowsePath: String = "",
    val folderGroupingStyle: String = "flat"
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    val database = AppDatabase.getDatabase(application)
    val mediaRepository = MediaRepository(database.mediaDao())
    val historyRepository = HistoryRepository(database.historyDao())
    val preferenceRepository = PreferenceRepository(database.preferenceDao())

    val torrentEngineManager = com.emptysol.aeroplayer.torrent.TorrentEngineHolder.getOrCreate(application)
    val torrentsFlow = torrentEngineManager.torrentsFlow
    val rssFeedsFlow = torrentEngineManager.rssFeedsFlow
    val torrentEngineStatus = torrentEngineManager.engineStatus
    val rssPreviewItemsFlow = torrentEngineManager.lastRssPreviewItems

    val subtitleEngine = com.emptysol.aeroplayer.player.subtitle.UnifiedSubtitleEngine(viewModelScope)

    val preferencesState: StateFlow<PreferenceEntity> = preferenceRepository.getPreferencesFlow()
        .stateIn(viewModelScope, SharingStarted.Eagerly, PreferenceEntity())

    private val _mediaList = MutableStateFlow<List<MediaEntity>>(emptyList())
    val mediaList: StateFlow<List<MediaEntity>> = _mediaList.asStateFlow()

    val historyList: StateFlow<List<HistoryEntity>> = historyRepository.getHistoryFlow()
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val historyState: StateFlow<List<HistoryEntity>> get() = historyList

    private val _selectedTab = MutableStateFlow("Play")
    val selectedTab: StateFlow<String> = _selectedTab.asStateFlow()

    private val _playSubTab = MutableStateFlow("Video")
    val playSubTab: StateFlow<String> = _playSubTab.asStateFlow()

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val filteredMediaList: StateFlow<List<MediaEntity>> = combine(
        _mediaList,
        _searchQuery
    ) { list, query ->
        if (query.isBlank()) {
            list
        } else {
            list.filter {
                it.title.contains(query, ignoreCase = true) ||
                (it.artist?.contains(query, ignoreCase = true) == true) ||
                (it.album?.contains(query, ignoreCase = true) == true) ||
                (it.genre?.contains(query, ignoreCase = true) == true) ||
                it.path.contains(query, ignoreCase = true)
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _selectionState = MutableStateFlow(SelectionState())
    val selectionState: StateFlow<SelectionState> = _selectionState.asStateFlow()

    private val _browseScreenState = MutableStateFlow(BrowseScreenState())
    val browseScreenState: StateFlow<BrowseScreenState> = _browseScreenState.asStateFlow()

    private val _currentPlayingItem = MutableStateFlow<MediaEntity?>(null)
    val currentPlayingItem: StateFlow<MediaEntity?> = _currentPlayingItem.asStateFlow()

    private val _playbackTrigger = MutableStateFlow<Long>(0L)
    val playbackTrigger: StateFlow<Long> = _playbackTrigger.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _playQueue = MutableStateFlow<List<MediaEntity>>(emptyList())
    val playQueue: StateFlow<List<MediaEntity>> = _playQueue.asStateFlow()

    private val _currentQueueIndex = MutableStateFlow(0)
    val currentQueueIndex: StateFlow<Int> = _currentQueueIndex.asStateFlow()

    private val _isMediaScanning = MutableStateFlow(false)
    val isMediaScanning: StateFlow<Boolean> = _isMediaScanning.asStateFlow()
    val isScanning: StateFlow<Boolean> get() = _isMediaScanning

    private val _isRefreshing = MutableStateFlow(false)
    val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()

    val isInPipMode = MutableStateFlow(false)
    val currentActiveRoute = MutableStateFlow(com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN)
    val isAudioOnlyModeActive = MutableStateFlow(false)

    val volumeOverlayPercent = MutableStateFlow<Float?>(null)
    val volumeOverlayTime = MutableStateFlow<Long>(0L)
    var audioOnlyPlaybackRequested: Boolean = false

    private val _activeFolder = MutableStateFlow<String?>(null)
    val activeFolder: StateFlow<String?> = _activeFolder.asStateFlow()

    private val _activeBrowsePath = MutableStateFlow<String?>(null)
    val activeBrowsePath: StateFlow<String?> = _activeBrowsePath.asStateFlow()

    private val _folderPathSegments = MutableStateFlow<List<String>>(emptyList())
    val folderPathSegments: StateFlow<List<String>> = _folderPathSegments.asStateFlow()

    fun setActiveFolder(folder: String?) {
        _activeFolder.value = folder
    }

    fun setActiveBrowsePath(path: String?) {
        _activeBrowsePath.value = path
    }

    fun setFolderPathSegments(segments: List<String>) {
        _folderPathSegments.value = segments
    }

    fun clearFolderNavigation() {
        _activeFolder.value = null
        _activeBrowsePath.value = null
        _folderPathSegments.value = emptyList()
    }

    private val _exoPlayerGeneration = MutableStateFlow(0)
    val exoPlayerGeneration: StateFlow<Int> = _exoPlayerGeneration.asStateFlow()

    private val _preferSoftwareVideoDecoder = MutableStateFlow(false)
    val preferSoftwareVideoDecoder: StateFlow<Boolean> = _preferSoftwareVideoDecoder.asStateFlow()

    private val _activeVideoDimensions = MutableStateFlow<Pair<Int, Int>?>(null)
    val activeVideoDimensions: StateFlow<Pair<Int, Int>?> = _activeVideoDimensions.asStateFlow()

    fun updateActiveVideoDimensions(width: Int, height: Int, pixelWidthHeightRatio: Float = 1.0f) {
        val safeDims = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy
            .computeSafePipAspectRatio(width, height, pixelWidthHeightRatio)
        if (safeDims != null && _activeVideoDimensions.value != safeDims) {
            _activeVideoDimensions.value = safeDims
        }
    }

    fun clearActiveVideoDimensions() {
        _activeVideoDimensions.value = null
    }

    @Volatile
    var isEnteringPipPending: Boolean = false

    @Volatile
    var activePlayerSessionToken: Long = 0L

    @Volatile
    var isExoSurfaceCleared: Boolean = false

    private var _exoPlayerInstance: ExoPlayer? = null
    val isExoInitialized: Boolean
        get() = _exoPlayerInstance != null
    val exoPlayer: ExoPlayer
        get() {
            val current = _exoPlayerInstance
            if (current != null) return current
            val created = buildExoPlayer(_preferSoftwareVideoDecoder.value)
            _exoPlayerInstance = created
            isExoSurfaceCleared = false
            PlayerControlBridge.exoPlayerRef = WeakReference(created)
            return created
        }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun buildExoPlayer(preferSoftwareVideoDecoder: Boolean): ExoPlayer {
        return try {
            val audioAttributes = AudioAttributes.Builder()
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .setUsage(C.USAGE_MEDIA)
                .build()
            val appContext: android.content.Context = getApplication()
            val bufferProfile = com.emptysol.aeroplayer.player.AdaptiveBufferPolicy.resolveProfileForContext(appContext)
            val loadControl = com.emptysol.aeroplayer.player.AdaptiveBufferPolicy.buildExoLoadControl(bufferProfile)
            val effectivePreferSoftware = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy
                .shouldPreferSoftwareVideoDecoder(preferencesState.value.hwAcceleration, preferSoftwareVideoDecoder)
            val renderersFactory = object : androidx.media3.exoplayer.DefaultRenderersFactory(appContext) {
                override fun buildAudioRenderers(
                    context: android.content.Context,
                    extensionRendererMode: Int,
                    mediaCodecSelector: androidx.media3.exoplayer.mediacodec.MediaCodecSelector,
                    enableDecoderFallback: Boolean,
                    audioSink: androidx.media3.exoplayer.audio.AudioSink,
                    eventHandler: android.os.Handler,
                    eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
                    out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
                ) {
                    super.buildAudioRenderers(
                        context,
                        extensionRendererMode,
                        mediaCodecSelector,
                        enableDecoderFallback,
                        audioSink,
                        eventHandler,
                        eventListener,
                        out
                    )
                    val hasFfmpeg = out.any { it is androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer }
                    if (!hasFfmpeg && androidx.media3.decoder.ffmpeg.FfmpegLibrary.isAvailable()) {
                        try {
                            out.add(0, androidx.media3.decoder.ffmpeg.FfmpegAudioRenderer(eventHandler, eventListener, audioSink))
                            android.util.Log.i("MainViewModel", "Attached FfmpegAudioRenderer extension to ExoPlayer renderers")
                        } catch (e: Throwable) {
                            android.util.Log.w("MainViewModel", "Failed to explicitly instantiate FfmpegAudioRenderer: ${e.message}", e)
                        }
                    }
                }
            }
                .setExtensionRendererMode(androidx.media3.exoplayer.DefaultRenderersFactory.EXTENSION_RENDERER_MODE_PREFER)
                .setEnableDecoderFallback(true)
                .setEnableAudioFloatOutput(false)

            if (effectivePreferSoftware) {
                renderersFactory.forceDisableMediaCodecAsynchronousQueueing()
                renderersFactory.setMediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                    val allCodecs = androidx.media3.exoplayer.mediacodec.MediaCodecSelector.DEFAULT
                        .getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                    if (mimeType.startsWith("video/", ignoreCase = true) && allCodecs.size > 1) {
                        val (swCodecs, hwCodecs) = allCodecs.partition { info ->
                            val lower = info.name.lowercase()
                            !info.hardwareAccelerated ||
                                lower.startsWith("c2.android.") ||
                                lower.startsWith("omx.google.") ||
                                lower.contains(".sw.")
                        }
                        if (swCodecs.isNotEmpty()) swCodecs + hwCodecs else allCodecs
                    } else {
                        allCodecs
                    }
                }
            }

            try {
                if (androidx.media3.decoder.ffmpeg.FfmpegLibrary.isAvailable()) {
                    android.util.Log.i("MainViewModel", "Media3 FFmpeg extension active. Version: ${androidx.media3.decoder.ffmpeg.FfmpegLibrary.getVersion()}, supports TrueHD: ${androidx.media3.decoder.ffmpeg.FfmpegLibrary.supportsFormat("audio/true-hd")}")
                }
            } catch (e: Throwable) {
                android.util.Log.w("MainViewModel", "FFmpegLibrary check: ${e.message}")
            }
            val dataSourceFactory = com.emptysol.aeroplayer.player.ExoStreamCacheHolder
                .buildDataSourceFactory(appContext)
            val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
                .setConstantBitrateSeekingEnabled(true)
            val mediaSourceFactory = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(
                dataSourceFactory,
                extractorsFactory
            )
            ExoPlayer.Builder(appContext, renderersFactory, mediaSourceFactory)
                .setAudioAttributes(audioAttributes, true)
                .setHandleAudioBecomingNoisy(true)
                .setLoadControl(loadControl)
                .setWakeMode(androidx.media3.common.C.WAKE_MODE_LOCAL)
                .build().apply {
                    volume = 1.0f
                    playWhenReady = true
                    addListener(object : androidx.media3.common.Player.Listener {
                        override fun onAudioSessionIdChanged(audioSessionId: Int) {
                            attachEqualizerToAudioSession(audioSessionId)
                        }
                    })
                }
        } catch (e: Throwable) {
            android.util.Log.e("MainViewModel", "Failed to build ExoPlayer with custom attributes: ${e.message}", e)
            val fallbackContext: android.content.Context = getApplication()
            ExoPlayer.Builder(fallbackContext).build().apply {
                playWhenReady = true
            }
        }
    }

    /**
     * Fully tears down and recreates ExoPlayer so a wedged vendor hardware MediaCodec
     * or stale surface session can recover cleanly (optionally prioritizing software video decoders).
     */
    fun resetExoPlayer(preferSoftwareVideoDecoder: Boolean = false): ExoPlayer {
        _preferSoftwareVideoDecoder.value = preferSoftwareVideoDecoder
        try {
            exoEqualizer?.release()
        } catch (_: Throwable) {}
        exoEqualizer = null
        attachedAudioSessionId = 0
        try {
            _exoPlayerInstance?.apply {
                stop()
                clearVideoSurface()
                clearMediaItems()
                release()
            }
        } catch (e: Throwable) {
            android.util.Log.w("MainViewModel", "Error tearing down previous ExoPlayer during reset: ${e.message}")
        }
        _exoPlayerInstance = null
        isExoSurfaceCleared = false
        lastLoadedPlayerUri = null
        lastLoadedEngineType = null
        val fresh = buildExoPlayer(preferSoftwareVideoDecoder)
        _exoPlayerInstance = fresh
        PlayerControlBridge.exoPlayerRef = WeakReference(fresh)
        _exoPlayerGeneration.value = _exoPlayerGeneration.value + 1
        return fresh
    }

    /**
     * Clears any transient software-video decoder fallback flag when moving to a new video
     * (unless the user explicitly selected Software/Disabled in preferences).
     */
    fun clearSoftwareVideoFallbackIfNeeded() {
        if (!_preferSoftwareVideoDecoder.value) return
        val userForcesSw = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy
            .shouldPreferSoftwareVideoDecoder(preferencesState.value.hwAcceleration, forceFallback = false)
        if (!userForcesSw) {
            _preferSoftwareVideoDecoder.value = false
        }
    }

    /**
     * Releases hardware video decoder and surface held by the inactive engine when switching engines.
     */
    fun releaseInactiveVideoDecoder(activeEngine: String) {
        if (activeEngine == "VLC") {
            _exoPlayerInstance?.let { exo ->
                try {
                    exo.stop()
                    exo.clearVideoSurface()
                    isExoSurfaceCleared = true
                    exo.clearMediaItems()
                } catch (_: Throwable) {}
            }
        } else {
            _vlcPlayerInstance?.let { vlc ->
                try {
                    vlc.stop()
                    vlc.detachAllViews()
                } catch (_: Throwable) {}
            }
        }
    }

    /**
     * Releases hardware MediaCodec pipelines and video surfaces when leaving the video player
     * (not in PiP or background audio) so Android's codec HAL pool is never exhausted across sessions.
     */
    fun releaseVideoDecodersOnExit() {
        _exoPlayerInstance?.let { exo ->
            try {
                exo.stop()
                exo.clearVideoSurface()
                isExoSurfaceCleared = true
                exo.clearMediaItems()
            } catch (_: Throwable) {}
        }
        _vlcPlayerInstance?.let { vlc ->
            try {
                vlc.stop()
                vlc.detachAllViews()
            } catch (_: Throwable) {}
        }
        lastLoadedPlayerUri = null
        lastLoadedEngineType = null
        _isPlaying.value = false
        clearActiveVideoDimensions()
    }

    private var exoEqualizer: android.media.audiofx.Equalizer? = null
    private var attachedAudioSessionId: Int = 0

    private var _vlcPlayerInstance: com.emptysol.aeroplayer.player.VlcPlayerWrapper? = null
    val isVlcInitialized: Boolean
        get() = _vlcPlayerInstance != null
    val vlcPlayer: com.emptysol.aeroplayer.player.VlcPlayerWrapper
        get() {
            val current = _vlcPlayerInstance
            if (current != null) return current
            val created = com.emptysol.aeroplayer.player.VlcPlayerWrapper(getApplication())
            _vlcPlayerInstance = created
            PlayerControlBridge.vlcPlayerRef = WeakReference(created)
            return created
        }

    fun prewarmVlcIfNeeded(uriOrPath: String? = null, mimeType: String? = null) {
        val defaultVlc = preferencesState.value.defaultPlayerEngine.contains("VLC", ignoreCase = true)
        val requiresVlc = com.emptysol.aeroplayer.player.PlaybackReliabilityPolicy.isVlcRequiredFormat(uriOrPath, mimeType)
        if (defaultVlc || requiresVlc || isVlcInitialized) {
            vlcPlayer.ensureInitializedAsync()
        }
    }

    private fun prewarmVlcForQueueLookahead(currentItem: MediaEntity?, queue: List<MediaEntity>, currentIndex: Int) {
        if (currentItem == null) return
        prewarmVlcIfNeeded(currentItem.path.ifBlank { currentItem.uriString }, currentItem.mimeType)
        val nextItem = queue.getOrNull(currentIndex + 1)
        if (nextItem != null) {
            prewarmVlcIfNeeded(nextItem.path.ifBlank { nextItem.uriString }, nextItem.mimeType)
        }
    }

    var lastLoadedPlayerUri: String? = null
    var lastLoadedEngineType: String? = null

    private val _equalizerEnabled = MutableStateFlow(false)
    val equalizerEnabled: StateFlow<Boolean> = _equalizerEnabled.asStateFlow()

    private val _currentEqualizerPreset = MutableStateFlow("Flat")
    val currentEqualizerPreset: StateFlow<String> = _currentEqualizerPreset.asStateFlow()

    private val _equalizerBands = MutableStateFlow<List<EqualizerBand>>(
        listOf(
            EqualizerBand(0, 60, -1500, 1500, 0),
            EqualizerBand(1, 230, -1500, 1500, 0),
            EqualizerBand(2, 910, -1500, 1500, 0),
            EqualizerBand(3, 3600, -1500, 1500, 0),
            EqualizerBand(4, 14000, -1500, 1500, 0)
        )
    )
    val equalizerBands: StateFlow<List<EqualizerBand>> = _equalizerBands.asStateFlow()

    private val _pendingDeleteIntent = MutableStateFlow<PendingIntent?>(null)
    val pendingDeleteIntent: StateFlow<PendingIntent?> = _pendingDeleteIntent.asStateFlow()

    val selectedCastDevice = MutableStateFlow("")
    val isCasting = MutableStateFlow(false)

    @Volatile
    private var cachedPlaylistsRaw: String? = null
    @Volatile
    private var cachedFavoriteSet: Set<String> = emptySet()

    fun getCachedFavoriteUris(playlistsJson: String): Set<String> {
        if (playlistsJson == cachedPlaylistsRaw) return cachedFavoriteSet
        val parsed = try {
            if (playlistsJson.isBlank()) {
                emptySet()
            } else {
                val jsonObj = JSONObject(playlistsJson)
                if (!jsonObj.has("Favorites")) {
                    emptySet()
                } else {
                    val arr = jsonObj.getJSONArray("Favorites")
                    buildSet(arr.length()) {
                        for (i in 0 until arr.length()) {
                            add(arr.getString(i))
                        }
                    }
                }
            }
        } catch (_: Exception) {
            emptySet()
        }
        cachedPlaylistsRaw = playlistsJson
        cachedFavoriteSet = parsed
        return parsed
    }

    @Volatile
    private var cachedPerVideoRaw: String? = null
    @Volatile
    private var cachedPerVideoRoot: JSONObject = JSONObject()

    fun getCachedPerVideoSettingsObject(uriString: String, rawJson: String = preferencesState.value.perVideoSettingsJson): JSONObject? {
        if (rawJson != cachedPerVideoRaw) {
            cachedPerVideoRoot = try {
                if (rawJson.isBlank()) JSONObject() else JSONObject(rawJson)
            } catch (_: Exception) {
                JSONObject()
            }
            cachedPerVideoRaw = rawJson
        }
        return cachedPerVideoRoot.optJSONObject(uriString)
    }

    init {
        com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy.init(application)
        viewModelScope.launch(Dispatchers.IO) {
            val cached = MediaCacheManager.loadCachedMedia(getApplication())
            if (cached.isNotEmpty() && _mediaList.value.isEmpty()) {
                _mediaList.value = cached
            }
        }
        // Defer background torrent/network monitoring, stream cache SQLite warmup, and optional LibVLC warmup until after the first UI frame renders
        com.emptysol.aeroplayer.player.ExoStreamCacheHolder.prewarmAsync(application)
        viewModelScope.launch(LayerDispatchers.playerIoDispatcher) {
            kotlinx.coroutines.delay(650L)
            if (preferencesState.value.defaultPlayerEngine.contains("VLC", ignoreCase = true)) {
                vlcPlayer.ensureInitializedAsync()
            }
        }
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            kotlinx.coroutines.delay(1200L)
            torrentEngineManager.startMonitoring()
        }
        PlayerControlBridge.attachAppContext(application)
        PlayerControlBridge.viewModelRef = WeakReference(this)
        PlayerControlBridge.isPlayingListener = { playing ->
            _isPlaying.value = playing
        }
        PlayerControlBridge.onPlayPauseListener = {
            try {
                val isVlc = PlayerControlBridge.activeEngineType == "VLC"
                if (isVlc) {
                    if (vlcPlayer.isPlaying) {
                        vlcPlayer.pause()
                        _isPlaying.value = false
                    } else {
                        vlcPlayer.play()
                        _isPlaying.value = true
                    }
                } else {
                    val isExoActive = exoPlayer.isPlaying || exoPlayer.playWhenReady
                    if (isExoActive) {
                        exoPlayer.pause()
                        _isPlaying.value = false
                    } else {
                        exoPlayer.play()
                        _isPlaying.value = true
                    }
                }
            } catch (e: Throwable) {
                android.util.Log.w("MainViewModel", "Toggle play/pause failed: ${e.message}")
            }
        }
        PlayerControlBridge.onPlayListener = {
            try {
                val isVlc = PlayerControlBridge.activeEngineType == "VLC"
                if (isVlc) {
                    vlcPlayer.play()
                } else {
                    exoPlayer.play()
                }
                _isPlaying.value = true
            } catch (e: Throwable) {
                android.util.Log.w("MainViewModel", "Play listener failed: ${e.message}")
            }
        }
        PlayerControlBridge.onPauseListener = {
            try {
                val isVlc = PlayerControlBridge.activeEngineType == "VLC"
                if (isVlc) {
                    vlcPlayer.pause()
                } else {
                    exoPlayer.pause()
                }
                _isPlaying.value = false
            } catch (e: Throwable) {
                android.util.Log.w("MainViewModel", "Pause listener failed: ${e.message}")
            }
        }
        PlayerControlBridge.onNextListener = {
            requestNextTrack()
        }
        PlayerControlBridge.onPrevListener = {
            requestPreviousTrack()
        }

        // Collect reactive Room updates to keep memory and disk cache in sync
        viewModelScope.launch(Dispatchers.IO) {
            mediaRepository.getMediaFlow().collect { list ->
                if (list.isNotEmpty() || _mediaList.value.isEmpty()) {
                    _mediaList.value = list
                    MediaCacheManager.saveCachedMedia(application, list)
                }
            }
        }

        viewModelScope.launch(Dispatchers.IO) {
            try {
                scanLocalMedia()
            } catch (e: Throwable) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Initial local media scan failed: ${e.message}")
            }
        }
    }

    fun setPlaying(playing: Boolean) {
        _isPlaying.value = playing
    }

    fun selectTab(tab: String) {
        _selectedTab.value = tab
    }

    fun selectLibraryVideoHome() {
        _selectedTab.value = "Play"
        _playSubTab.value = "Video"
        clearFolderNavigation()
    }

    fun openFolderInBrowser(folderPath: String) {
        _selectedTab.value = "Play"
        _playSubTab.value = "Folder"
        _activeFolder.value = null
        _activeBrowsePath.value = folderPath
        val rel = folderPath
            .removePrefix("/storage/emulated/0")
            .trim('/')
            .split('/')
            .filter { it.isNotEmpty() }
        _folderPathSegments.value = rel
    }

    fun selectPlaySubTab(subTab: String) {
        if (_playSubTab.value != subTab) {
            _playSubTab.value = subTab
            clearFolderNavigation()
        }
    }

    fun updateSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun updateListStyle(style: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = preferencesState.value
            preferenceRepository.updatePreferences(current.copy(listStyle = style))
        }
    }

    fun clearSelection() {
        _selectionState.value = SelectionState()
    }

    fun toggleFolderSelection(path: String) {
        val current = _selectionState.value
        val paths = current.selectedFolderPaths.toMutableSet()
        if (paths.contains(path)) {
            paths.remove(path)
        } else {
            paths.add(path)
        }
        val inMode = paths.isNotEmpty() || current.selectedVideoIds.isNotEmpty()
        _selectionState.value = current.copy(
            isInSelectionMode = inMode,
            selectedFolderPaths = paths
        )
    }

    fun toggleVideoSelection(id: String) {
        val current = _selectionState.value
        val ids = current.selectedVideoIds.toMutableSet()
        if (ids.contains(id)) {
            ids.remove(id)
        } else {
            ids.add(id)
        }
        val inMode = ids.isNotEmpty() || current.selectedFolderPaths.isNotEmpty()
        _selectionState.value = current.copy(
            isInSelectionMode = inMode,
            selectedVideoIds = ids
        )
    }

    fun selectAllFoldersAndFiles(folderPaths: List<String>, videoIds: List<String>) {
        _selectionState.value = SelectionState(
            isInSelectionMode = true,
            selectedFolderPaths = folderPaths.toSet(),
            selectedVideoIds = videoIds.toSet()
        )
    }

    fun getDirectoryFiles(path: String): List<MediaEntity> {
        return mediaList.value.filter {
            it.path.startsWith(path)
        }
    }

    private var scanJob: Job? = null
    @Volatile
    private var pendingRescan = false

    private var lastScanTimeMs = 0L

    fun scanLocalMedia(showIndicator: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!showIndicator) {
            if (_isPlaying.value) {
                // Defer background media scanning during active playback to preserve hardware decoder bandwidth
                pendingRescan = true
                return
            }
            if (now - lastScanTimeMs < 3500L) {
                return // Suppress redundant scans within 3.5 seconds
            }
        }
        lastScanTimeMs = now

        if (showIndicator) {
            _isMediaScanning.value = true
        }
        if (scanJob?.isActive == true) {
            pendingRescan = true
            return
        }

        scanJob = viewModelScope.launch(Dispatchers.IO) {
            val shouldIndicate = showIndicator || _mediaList.value.isEmpty()
            if (shouldIndicate) {
                _isMediaScanning.value = true
            }
            val startTime = System.currentTimeMillis()
            try {
                do {
                    pendingRescan = false
                    mediaRepository.scanMedia(getApplication())
                } while (pendingRescan)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Local media scan failed: ${e.message}")
            } finally {
                if (shouldIndicate) {
                    val elapsed = System.currentTimeMillis() - startTime
                    if (elapsed < 650) {
                        kotlinx.coroutines.delay(650 - elapsed)
                    }
                }
                _isMediaScanning.value = false
            }
        }
    }

    fun refreshMedia() {
        viewModelScope.launch {
            _isRefreshing.value = true
            _isMediaScanning.value = true
            val startTime = System.currentTimeMillis()
            try {
                kotlinx.coroutines.withContext(Dispatchers.IO) {
                    pendingRescan = false
                    mediaRepository.scanMedia(getApplication())
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Media refresh failed: ${e.message}")
            } finally {
                val elapsed = System.currentTimeMillis() - startTime
                if (elapsed < 900) {
                    kotlinx.coroutines.delay(900 - elapsed)
                }
                _isRefreshing.value = false
                _isMediaScanning.value = false
            }
        }
    }

    fun setPlayingItem(item: MediaEntity?) {
        _currentPlayingItem.value = item
        _playbackTrigger.value = System.currentTimeMillis()
        PlayerControlBridge.updateActiveMedia(
            hasMedia = item != null,
            isVideo = item?.isVideo ?: false,
            uri = item?.uriString
        )
        if (item != null) {
            val currentQueue = _playQueue.value
            val existingIndex = currentQueue.indexOfFirst { it.uriString == item.uriString }
            if (existingIndex >= 0) {
                _currentQueueIndex.value = existingIndex
            } else if (currentQueue.isEmpty()) {
                // Auto-load all files from the same folder or same type into queue in natural episode order
                val allList = mediaList.value
                val itemFolder = item.path.substringBeforeLast('/', missingDelimiterValue = "")
                val folderItems = if (itemFolder.isNotBlank()) {
                    allList.filter { it.isVideo == item.isVideo && it.path.substringBeforeLast('/', missingDelimiterValue = "") == itemFolder }
                } else {
                    allList.filter { it.isVideo == item.isVideo }
                }.distinctBy { it.uriString }
                    .sortedWith { a, b -> compareNaturalStrings(a.title, b.title) }

                val queueToSet = if (folderItems.isNotEmpty() && folderItems.any { it.uriString == item.uriString }) {
                    folderItems
                } else {
                    listOf(item)
                }
                _playQueue.value = queueToSet
                val newIndex = queueToSet.indexOfFirst { it.uriString == item.uriString }.coerceAtLeast(0)
                _currentQueueIndex.value = newIndex
            } else {
                _playQueue.value = currentQueue + item
                _currentQueueIndex.value = _playQueue.value.size - 1
            }
            prewarmVlcForQueueLookahead(item, _playQueue.value, _currentQueueIndex.value)
        } else {
            clearActiveVideoDimensions()
        }
    }

    fun setPlayingItemWithQueue(item: MediaEntity, queue: List<MediaEntity>, index: Int = -1) {
        val dedupQueue = queue.distinctBy { it.uriString }
        val finalQueue = if (dedupQueue.any { it.uriString == item.uriString }) {
            dedupQueue
        } else {
            dedupQueue + item
        }
        _playQueue.value = finalQueue
        val safeIndex = if (index in finalQueue.indices && finalQueue[index].uriString == item.uriString) {
            index
        } else {
            finalQueue.indexOfFirst { it.uriString == item.uriString }.coerceAtLeast(0)
        }
        _currentQueueIndex.value = safeIndex
        _currentPlayingItem.value = item
        _playbackTrigger.value = System.currentTimeMillis()
        PlayerControlBridge.updateActiveMedia(hasMedia = true, isVideo = item.isVideo, uri = item.uriString)
        prewarmVlcForQueueLookahead(item, finalQueue, safeIndex)
    }

    fun autoLoadFolderToQueue(item: MediaEntity) {
        val allList = mediaList.value
        val itemFolder = item.path.substringBeforeLast('/', missingDelimiterValue = "")
        val folderItems = if (itemFolder.isNotBlank()) {
            allList.filter { it.isVideo == item.isVideo && it.path.substringBeforeLast('/', missingDelimiterValue = "") == itemFolder }
        } else {
            allList.filter { it.isVideo == item.isVideo }
        }.distinctBy { it.uriString }
            .sortedWith { a, b -> compareNaturalStrings(a.title, b.title) }

        val targetQueue = if (folderItems.isNotEmpty()) folderItems else listOf(item)
        _playQueue.value = targetQueue
        val newIndex = targetQueue.indexOfFirst { it.uriString == item.uriString }.coerceAtLeast(0)
        _currentQueueIndex.value = newIndex
        _currentPlayingItem.value = item
        _playbackTrigger.value = System.currentTimeMillis()
        PlayerControlBridge.updateActiveMedia(hasMedia = true, isVideo = item.isVideo, uri = item.uriString)
        prewarmVlcForQueueLookahead(item, targetQueue, newIndex)
    }

    fun autoLoadAllMediaToQueue(isVideo: Boolean) {
        val allList = mediaList.value.filter { it.isVideo == isVideo }
        if (allList.isNotEmpty()) {
            val current = _currentPlayingItem.value
            _playQueue.value = allList
            val idx = if (current != null) allList.indexOfFirst { it.uriString == current.uriString }.coerceAtLeast(0) else 0
            _currentQueueIndex.value = idx
            if (current == null) {
                _currentPlayingItem.value = allList[0]
            }
        }
    }

    fun deloadQueue() {
        _playQueue.value = emptyList()
        _currentQueueIndex.value = 0
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        val list = _playQueue.value.toMutableList()
        if (fromIndex in list.indices && toIndex in list.indices && fromIndex != toIndex) {
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            _playQueue.value = list
            val currentItem = _currentPlayingItem.value
            if (currentItem != null) {
                _currentQueueIndex.value = list.indexOfFirst { it.uriString == currentItem.uriString }.coerceAtLeast(0)
            }
        }
    }

    fun playAll(items: List<MediaEntity>) {
        if (items.isNotEmpty()) {
            setPlayingItemWithQueue(items[0], items, 0)
        }
    }

    fun insertNext(item: MediaEntity) {
        insertNext(listOf(item))
    }

    fun insertNext(items: List<MediaEntity>) {
        val currentQueue = _playQueue.value.toMutableList()
        val currentIndex = _currentQueueIndex.value
        val insertAt = (currentIndex + 1).coerceAtMost(currentQueue.size)
        val existingUris = currentQueue.map { it.uriString }.toSet()
        val toAdd = items.filter { !existingUris.contains(it.uriString) }
        currentQueue.addAll(insertAt, toAdd)
        _playQueue.value = currentQueue
    }

    fun clearPlayingItem() {
        _currentPlayingItem.value = null
        _isPlaying.value = false
        PlayerControlBridge.updateActiveMedia(hasMedia = false, isVideo = false, uri = null)
        PlayerControlBridge.onPlayerStateChanged(false)
    }

    fun setPlayingState(playing: Boolean) {
        _isPlaying.value = playing
        PlayerControlBridge.onPlayerStateChanged(playing)
    }

    fun clearQueue() {
        _playQueue.value = emptyList()
        _currentQueueIndex.value = 0
    }

    fun addToQueue(item: MediaEntity) {
        val list = _playQueue.value.toMutableList()
        if (list.none { it.uriString == item.uriString }) {
            list.add(item)
            _playQueue.value = list
        }
    }

    fun addToQueue(items: List<MediaEntity>) {
        val list = _playQueue.value.toMutableList()
        val existingUris = list.map { it.uriString }.toSet()
        val newItems = items.filter { !existingUris.contains(it.uriString) }
        list.addAll(newItems)
        _playQueue.value = list
    }

    fun removeFromQueue(index: Int) {
        val list = _playQueue.value.toMutableList()
        if (index in list.indices) {
            list.removeAt(index)
            _playQueue.value = list
            if (_currentQueueIndex.value >= list.size) {
                _currentQueueIndex.value = maxOf(0, list.size - 1)
            }
        }
    }

    fun setQueue(items: List<MediaEntity>, startIndex: Int = 0) {
        _playQueue.value = items
        val safeIndex = startIndex.coerceIn(0, maxOf(0, items.size - 1))
        _currentQueueIndex.value = safeIndex
        if (items.isNotEmpty()) {
            setPlayingItem(items[safeIndex])
        }
    }

    private val lastQueueStepTimeMs = java.util.concurrent.atomic.AtomicLong(-1_000_000L)

    /**
     * Debounced queue step for UI taps, hardware buttons, and playback completion events.
     * Prevents duplicate/rapid triggers from skipping an episode (e.g., jumping from 1st directly to 3rd).
     */
    fun requestNextTrack(minIntervalMs: Long = 650L): MediaEntity? {
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = lastQueueStepTimeMs.get()
        if ((now - prev) in 0L until minIntervalMs) {
            return _currentPlayingItem.value
        }
        if (!lastQueueStepTimeMs.compareAndSet(prev, now)) {
            return _currentPlayingItem.value
        }
        return playNextInQueue()
    }

    fun requestPreviousTrack(minIntervalMs: Long = 650L): MediaEntity? {
        val now = android.os.SystemClock.elapsedRealtime()
        val prev = lastQueueStepTimeMs.get()
        if ((now - prev) in 0L until minIntervalMs) {
            return _currentPlayingItem.value
        }
        if (!lastQueueStepTimeMs.compareAndSet(prev, now)) {
            return _currentPlayingItem.value
        }
        return playPreviousInQueue()
    }

    fun playNext(): MediaEntity? = playNextInQueue()
    fun playPrevious(): MediaEntity? = playPreviousInQueue()

    @Synchronized
    fun playNextInQueue(): MediaEntity? {
        val queue = _playQueue.value
        if (queue.isEmpty()) return null
        val currentUri = _currentPlayingItem.value?.uriString
        val resolvedCurrentIndex = if (currentUri != null) {
            val found = queue.indexOfFirst { it.uriString == currentUri }
            if (found >= 0) found else _currentQueueIndex.value.coerceIn(0, queue.lastIndex)
        } else {
            _currentQueueIndex.value.coerceIn(0, queue.lastIndex)
        }
        val nextIndex = (resolvedCurrentIndex + 1) % queue.size
        _currentQueueIndex.value = nextIndex
        val nextItem = queue[nextIndex]
        _currentPlayingItem.value = nextItem
        _playbackTrigger.value = System.currentTimeMillis()
        PlayerControlBridge.updateActiveMedia(hasMedia = true, isVideo = nextItem.isVideo, uri = nextItem.uriString)
        if (!nextItem.isVideo && PlayerControlBridge.isEffectiveScreenAsleep(getApplication())) {
            loadAudioTrackDirectWhileAsleep(nextItem)
        }
        return nextItem
    }

    @Synchronized
    fun playPreviousInQueue(): MediaEntity? {
        val queue = _playQueue.value
        if (queue.isEmpty()) return null
        val currentUri = _currentPlayingItem.value?.uriString
        val resolvedCurrentIndex = if (currentUri != null) {
            val found = queue.indexOfFirst { it.uriString == currentUri }
            if (found >= 0) found else _currentQueueIndex.value.coerceIn(0, queue.lastIndex)
        } else {
            _currentQueueIndex.value.coerceIn(0, queue.lastIndex)
        }
        val prevIndex = if (resolvedCurrentIndex - 1 < 0) queue.size - 1 else resolvedCurrentIndex - 1
        _currentQueueIndex.value = prevIndex
        val prevItem = queue[prevIndex]
        _currentPlayingItem.value = prevItem
        _playbackTrigger.value = System.currentTimeMillis()
        PlayerControlBridge.updateActiveMedia(hasMedia = true, isVideo = prevItem.isVideo, uri = prevItem.uriString)
        if (!prevItem.isVideo && PlayerControlBridge.isEffectiveScreenAsleep(getApplication())) {
            loadAudioTrackDirectWhileAsleep(prevItem)
        }
        return prevItem
    }

    private fun loadAudioTrackDirectWhileAsleep(item: MediaEntity) {
        if (item.isVideo) return
        val appCtx = getApplication<Application>()
        val useVlc = PlayerControlBridge.activeEngineType == "VLC"
        viewModelScope.launch(Dispatchers.Main) {
            try {
                if (useVlc) {
                    vlcPlayer.markSwitchingMedia()
                    vlcPlayer.loadMedia(
                        uriString = item.uriString,
                        path = item.path,
                        initialSeekMs = 0L,
                        hardwareAccelerated = false
                    )
                    lastLoadedEngineType = "VLC"
                } else {
                    val uri = com.emptysol.aeroplayer.util.ContentResolverUtils.resolvePlayableUri(
                        appCtx,
                        item.uriString,
                        item.path
                    )
                    val mediaItem = androidx.media3.common.MediaItem.Builder()
                        .setUri(uri)
                        .setMediaId(item.uriString)
                        .build()
                    exoPlayer.setMediaItem(mediaItem)
                    exoPlayer.prepare()
                    exoPlayer.playWhenReady = true
                    exoPlayer.play()
                    lastLoadedEngineType = "ExoPlayer"
                }
                lastLoadedPlayerUri = item.uriString
                _isPlaying.value = true
                PlayerControlBridge.onPlayerStateChanged(true)
                com.emptysol.aeroplayer.service.MediaPlaybackService.updateNotification(
                    context = appCtx,
                    item = item,
                    isPlaying = true,
                    seekButtonsEnabled = preferencesState.value.seekButtonsInNotification
                )
            } catch (t: Throwable) {
                android.util.Log.e("MainViewModel", "Failed direct audio track switch while asleep: ${t.message}")
            }
        }
    }

    var sleepTimerJob: Job? = null
    val sleepTimerRemainingSeconds = MutableStateFlow<Int?>(null)

    suspend fun getHistoryByUri(uriString: String): HistoryEntity? = historyRepository.getHistoryByUri(uriString)

    fun addPlaybackHistory(item: MediaEntity, progressMs: Long, knownDurationMs: Long = 0L) {
        recordPlaybackHistory(item, progressMs, knownDurationMs)
    }

    fun recordPlaybackHistory(item: MediaEntity, progressMs: Long, knownDurationMs: Long = 0L) {
        val prefs = preferencesState.value
        if (prefs.incognitoMode || !prefs.playHistoryEnabled) {
            return
        }
        val effectiveDuration = maxOf(knownDurationMs, item.duration)
        viewModelScope.launch(Dispatchers.IO) {
            try {
                historyRepository.addHistory(
                    uriString = item.uriString,
                    title = item.title,
                    isVideo = item.isVideo,
                    duration = effectiveDuration,
                    progressMs = progressMs
                )
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Failed to record playback history: ${e.message}")
            }
        }
    }

    fun clearPlaybackHistory() {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                historyRepository.clearHistory()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Failed to clear playback history: ${e.message}")
            }
        }
    }

    fun clearHistory() {
        clearPlaybackHistory()
    }

    fun deletePlaybackHistoryItem(uriString: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                historyRepository.deleteHistory(uriString)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Failed to delete history item: ${e.message}")
            }
        }
    }

    fun deleteHistory(uriString: String) {
        deletePlaybackHistoryItem(uriString)
    }

    fun completeOnboarding() {
        viewModelScope.launch(Dispatchers.IO) {
            val current = preferencesState.value
            preferenceRepository.updatePreferences(current.copy(onboardingCompleted = true))
        }
    }

    fun updateDefaultLaunchMode(mode: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = preferencesState.value
            preferenceRepository.updatePreferences(current.copy(defaultLaunchMode = mode))
        }
    }

    fun updateLastActiveAppMode(mode: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = preferencesState.value
            if (current.lastActiveAppMode != mode) {
                preferenceRepository.updatePreferences(current.copy(lastActiveAppMode = mode))
            }
        }
    }

    private var pendingDeleteItemsList: List<MediaEntity> = emptyList()

    fun clearPendingDeleteIntent() {
        _pendingDeleteIntent.value = null
        pendingDeleteItemsList = emptyList()
    }

    private fun deletePhysicalAndProviderEntry(context: Context, item: MediaEntity) {
        try {
            val uri = android.net.Uri.parse(item.uriString)
            if (uri.scheme == "content") {
                val docDeleted = try {
                    if (android.provider.DocumentsContract.isDocumentUri(context, uri)) {
                        android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri)
                    } else {
                        false
                    }
                } catch (_: Exception) {
                    false
                }
                if (!docDeleted) {
                    try {
                        context.contentResolver.delete(uri, null, null)
                    } catch (_: Exception) {
                    }
                }
            } else if (uri.scheme == "file" || uri.scheme == null) {
                val path = uri.path ?: item.path
                if (path.isNotBlank()) {
                    val f = java.io.File(path)
                    if (f.exists()) f.delete()
                }
            }
        } catch (e: Exception) {
            android.util.Log.e("MainViewModel", "Error deleting URI ${item.uriString}", e)
        }
        try {
            if (item.path.isNotBlank()) {
                val f = java.io.File(item.path)
                if (f.exists()) f.delete()
            }
        } catch (_: Exception) {
        }
    }

    fun onDeleteRequestGranted() {
        viewModelScope.launch(Dispatchers.IO) {
            val context: Context = getApplication()
            val toDelete = pendingDeleteItemsList.toList()
            pendingDeleteItemsList = emptyList()
            toDelete.forEach { item ->
                deletePhysicalAndProviderEntry(context, item)
                mediaRepository.deleteMedia(item.uriString)
                historyRepository.deleteHistory(item.uriString)
            }
            scanLocalMedia()
        }
    }

    fun deleteMedia(item: MediaEntity) {
        deleteMediaItem(item)
    }

    fun deleteMedia(uriString: String) {
        val found = mediaList.value.find { it.uriString == uriString }
        if (found != null) {
            deleteMediaItem(found)
        } else {
            viewModelScope.launch(Dispatchers.IO) {
                try {
                    val uri = android.net.Uri.parse(uriString)
                    if (uri.scheme == "content") {
                        val ctx: Context = getApplication()
                        try {
                            if (android.provider.DocumentsContract.isDocumentUri(ctx, uri)) {
                                android.provider.DocumentsContract.deleteDocument(ctx.contentResolver, uri)
                            } else {
                                ctx.contentResolver.delete(uri, null, null)
                            }
                        } catch (_: Exception) {
                        }
                    } else if (uri.scheme == "file" || uri.scheme == null) {
                        val path = uri.path ?: uriString
                        val f = java.io.File(path)
                        if (f.exists()) f.delete()
                    }
                } catch (_: Exception) {
                }
                mediaRepository.deleteMedia(uriString)
                historyRepository.deleteHistory(uriString)
            }
        }
    }

    fun deleteMediaBatch(items: List<MediaEntity>) {
        deleteMediaItems(items)
    }

    fun deleteMediaItem(item: MediaEntity) {
        deleteMediaItems(listOf(item))
    }

    fun deleteMediaItems(items: List<MediaEntity>) {
        viewModelScope.launch(Dispatchers.IO) {
            val context: Context = getApplication()
            val contentUris = mutableListOf<android.net.Uri>()
            val pendingContentItems = mutableListOf<MediaEntity>()
            val nonContentItems = mutableListOf<MediaEntity>()

            items.forEach { item ->
                val uri = android.net.Uri.parse(item.uriString)
                if (uri.scheme == "content" && (item.uriString.contains("media", ignoreCase = true) || item.uriString.contains("providers", ignoreCase = true))) {
                    contentUris.add(uri)
                    pendingContentItems.add(item)
                } else {
                    nonContentItems.add(item)
                }
            }

            // Immediately delete physical files, SAF docs, and local DB entries for non-MediaStore items
            nonContentItems.forEach { item ->
                deletePhysicalAndProviderEntry(context, item)
                mediaRepository.deleteMedia(item.uriString)
                historyRepository.deleteHistory(item.uriString)
            }

            if (contentUris.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    try {
                        val pi = MediaStore.createDeleteRequest(context.contentResolver, contentUris)
                        pendingDeleteItemsList = pendingContentItems
                        _pendingDeleteIntent.value = pi
                    } catch (e: Exception) {
                        pendingContentItems.forEach { item ->
                            deletePhysicalAndProviderEntry(context, item)
                            mediaRepository.deleteMedia(item.uriString)
                            historyRepository.deleteHistory(item.uriString)
                        }
                    }
                } else {
                    pendingContentItems.forEach { item ->
                        deletePhysicalAndProviderEntry(context, item)
                        mediaRepository.deleteMedia(item.uriString)
                        historyRepository.deleteHistory(item.uriString)
                    }
                }
            }
        }
    }

    fun addMediaItem(item: MediaEntity) {
        viewModelScope.launch(Dispatchers.IO) {
            mediaRepository.addMediaItem(item)
        }
    }

    fun loadDemoMediaPack() {
        viewModelScope.launch(Dispatchers.IO) {
            val samples = listOf(
                MediaEntity(
                    uriString = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    title = "Big Buck Bunny (1080p)",
                    artist = "Blender Open Movie",
                    album = "Sample Media Pack",
                    duration = 596000L,
                    size = 158008374L,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = true,
                    path = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4",
                    mimeType = "video/mp4",
                    genre = "Animation"
                ),
                MediaEntity(
                    uriString = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    title = "Elephants Dream (4K)",
                    artist = "Orange Open Movie",
                    album = "Sample Media Pack",
                    duration = 653000L,
                    size = 178008374L,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = true,
                    path = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ElephantsDream.mp4",
                    mimeType = "video/mp4",
                    genre = "Sci-Fi"
                ),
                MediaEntity(
                    uriString = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                    title = "Sintel (Fantasy Adventure)",
                    artist = "Durian Open Movie",
                    album = "Sample Media Pack",
                    duration = 888000L,
                    size = 208008374L,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = true,
                    path = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/Sintel.mp4",
                    mimeType = "video/mp4",
                    genre = "Fantasy"
                ),
                MediaEntity(
                    uriString = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                    title = "Tears of Steel (VFX Demo)",
                    artist = "Mango Open Movie",
                    album = "Sample Media Pack",
                    duration = 734000L,
                    size = 168008374L,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = true,
                    path = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/TearsOfSteel.mp4",
                    mimeType = "video/mp4",
                    genre = "Sci-Fi"
                ),
                MediaEntity(
                    uriString = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
                    title = "For Bigger Blazes (Action Trailer)",
                    artist = "Chromecast Demos",
                    album = "Sample Media Pack",
                    duration = 15000L,
                    size = 15000000L,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = true,
                    path = "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/ForBiggerBlazes.mp4",
                    mimeType = "video/mp4",
                    genre = "Trailer"
                ),
                MediaEntity(
                    uriString = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3",
                    title = "SoundHelix Acoustic Flow 1",
                    artist = "SoundHelix Studio",
                    album = "Nordic Lounge",
                    duration = 372000L,
                    size = 8900000L,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = false,
                    path = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3",
                    mimeType = "audio/mpeg",
                    genre = "Electronic"
                ),
                MediaEntity(
                    uriString = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3",
                    title = "SoundHelix Melodic Horizon 2",
                    artist = "SoundHelix Studio",
                    album = "Nordic Lounge",
                    duration = 423000L,
                    size = 10100000L,
                    dateAdded = System.currentTimeMillis() / 1000,
                    isVideo = false,
                    path = "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-2.mp3",
                    mimeType = "audio/mpeg",
                    genre = "Ambient"
                )
            )
            mediaRepository.addMediaItems(samples)
        }
    }

    fun addNetworkStream(title: String, url: String, isVideo: Boolean, group: String = "Live Stream") {
        addCustomStream(title, url, isVideo, group)
    }

    fun addCustomStream(title: String, url: String, isVideo: Boolean, group: String = "Live Stream") {
        viewModelScope.launch(Dispatchers.IO) {
            val entity = MediaEntity(
                uriString = url,
                title = title,
                artist = "Custom Stream",
                album = group,
                duration = 0L,
                size = 0L,
                dateAdded = System.currentTimeMillis() / 1000,
                isVideo = isVideo,
                path = url,
                mimeType = if (isVideo) "video/x-stream" else "audio/x-stream",
                genre = group
            )
            mediaRepository.addMediaItem(entity)
        }
    }

    fun renameMediaFile(context: Context, item: MediaEntity, newDisplayName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val file = java.io.File(item.path)
                if (file.exists()) {
                    val ext = file.extension
                    val newName = if (ext.isNotBlank() && !newDisplayName.endsWith(".$ext")) "$newDisplayName.$ext" else newDisplayName
                    val newFile = java.io.File(file.parentFile, newName)
                    if (file.renameTo(newFile)) {
                        val updated = item.copy(
                            title = newDisplayName,
                            path = newFile.absolutePath,
                            uriString = if (item.uriString.startsWith("file://")) android.net.Uri.fromFile(newFile).toString() else item.uriString
                        )
                        mediaRepository.addMediaItem(updated)
                    }
                }
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Rename media failed: ${e.message}")
            }
        }
    }

    private fun attachEqualizerToAudioSession(audioSessionId: Int) {
        if (audioSessionId <= 0 || audioSessionId == C.AUDIO_SESSION_ID_UNSET) return
        if (attachedAudioSessionId == audioSessionId && exoEqualizer != null) {
            syncEqualizerToActiveEngines()
            return
        }
        try {
            exoEqualizer?.release()
            exoEqualizer = android.media.audiofx.Equalizer(0, audioSessionId)
            attachedAudioSessionId = audioSessionId
            syncEqualizerToActiveEngines()
        } catch (e: Throwable) {
            android.util.Log.w("MainViewModel", "Hardware Equalizer attach skipped: ${e.message}")
        }
    }

    fun syncEqualizerToActiveEngines() {
        val enabled = _equalizerEnabled.value
        val bands = _equalizerBands.value
        // 1. Apply to ExoPlayer Android AudioFX Equalizer
        try {
            val eq = exoEqualizer
            if (eq != null) {
                eq.enabled = enabled
                val numHardwareBands = eq.numberOfBands.toInt()
                val range = eq.bandLevelRange
                val minHardware = range.getOrNull(0) ?: (-1500).toShort()
                val maxHardware = range.getOrNull(1) ?: 1500.toShort()
                for (i in 0 until minOf(numHardwareBands, bands.size)) {
                    val lvl = bands[i].currentLevelMilliBel.coerceIn(minHardware, maxHardware)
                    eq.setBandLevel(i.toShort(), lvl)
                }
            }
        } catch (e: Throwable) {
            android.util.Log.w("MainViewModel", "ExoPlayer Equalizer sync skipped: ${e.message}")
        }
        // 2. Apply to LibVLC DSP Equalizer
        try {
            _vlcPlayerInstance?.applyEqualizer(
                enabled = enabled,
                bandsMilliBel = bands.map { it.currentLevelMilliBel.toInt() }
            )
        } catch (_: Throwable) {}
    }

    fun setEqualizerEnabled(enabled: Boolean) {
        _equalizerEnabled.value = enabled
        syncEqualizerToActiveEngines()
    }

    fun applyPreset(presetName: String) {
        val normalized = when (presetName) {
            "Normal", "Studio Flat" -> "Flat"
            "Bass Booster" -> "Bass Boost"
            "Vocal Enhancer", "Vocal" -> "Vocal Boost"
            "Jazz Stage" -> "Jazz"
            "Classic Room" -> "Classical"
            "Treble" -> "Treble Boost"
            else -> presetName
        }
        _currentEqualizerPreset.value = normalized
        val presetBands = when (normalized) {
            "Bass Boost" -> listOf(600, 350, 0, 0, 0)
            "Vocal Boost" -> listOf(-200, 200, 600, 300, -100)
            "Treble Boost" -> listOf(-300, 0, 100, 500, 800)
            "Rock" -> listOf(500, 250, -100, 300, 500)
            "Pop" -> listOf(-150, 200, 500, 200, -150)
            "Jazz" -> listOf(300, 100, -200, 200, 400)
            "Classical" -> listOf(400, 200, -100, 250, 350)
            else -> listOf(0, 0, 0, 0, 0)
        }
        val current = _equalizerBands.value
        _equalizerBands.value = current.mapIndexed { idx, band ->
            val lvl = presetBands.getOrElse(idx) { 0 }.toShort()
            band.copy(currentLevelMilliBel = lvl)
        }
        syncEqualizerToActiveEngines()
    }

    companion object {
        val EQUALIZER_PRESETS = listOf(
            "Flat",
            "Bass Boost",
            "Vocal Boost",
            "Treble Boost",
            "Rock",
            "Pop",
            "Jazz",
            "Classical"
        )
    }

    fun setEqualizerBandLevel(bandIndex: Short, level: Short) {
        setEqualizerBandLevel(bandIndex.toInt(), level)
    }

    fun setEqualizerBandLevel(bandIndex: Int, level: Short) {
        val current = _equalizerBands.value.toMutableList()
        if (bandIndex in current.indices) {
            current[bandIndex] = current[bandIndex].copy(currentLevelMilliBel = level)
            _equalizerBands.value = current
            _currentEqualizerPreset.value = "Custom"
            syncEqualizerToActiveEngines()
        }
    }

    fun ensureDefaultBands() {
        if (_equalizerBands.value.isEmpty()) {
            _equalizerBands.value = listOf(
                EqualizerBand(0, 60, -1500, 1500, 0),
                EqualizerBand(1, 230, -1500, 1500, 0),
                EqualizerBand(2, 910, -1500, 1500, 0),
                EqualizerBand(3, 3600, -1500, 1500, 0),
                EqualizerBand(4, 14000, -1500, 1500, 0)
            )
        }
        syncEqualizerToActiveEngines()
    }

    fun updatePerVideoAudio(uriString: String, volume: Float, audioDelayMs: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = preferencesState.value
            try {
                val json = if (current.perVideoSettingsJson.isBlank()) JSONObject() else JSONObject(current.perVideoSettingsJson)
                val videoObj = json.optJSONObject(uriString) ?: JSONObject()
                videoObj.put("volume", volume.toDouble())
                videoObj.put("audioDelayMs", audioDelayMs)
                json.put(uriString, videoObj)
                preferenceRepository.updatePreferences(current.copy(perVideoSettingsJson = json.toString()))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Update per-video audio failed: ${e.message}")
            }
        }
    }

    fun updatePerVideoSubtitle(uriString: String, subUri: String?, subDelayMs: Long, subTrackIndex: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = preferencesState.value
            try {
                val json = if (current.perVideoSettingsJson.isBlank()) JSONObject() else JSONObject(current.perVideoSettingsJson)
                val videoObj = json.optJSONObject(uriString) ?: JSONObject()
                if (subUri != null) videoObj.put("subUri", subUri)
                videoObj.put("subDelayMs", subDelayMs)
                videoObj.put("subTrackIndex", subTrackIndex)
                json.put(uriString, videoObj)
                preferenceRepository.updatePreferences(current.copy(perVideoSettingsJson = json.toString()))
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                android.util.Log.w("MainViewModel", "Update per-video subtitle failed: ${e.message}")
            }
        }
    }

    fun updateSubtitlePreferences(
        subtitleSize: Float? = null,
        subtitleTextColor: String? = null,
        subtitleBackground: String? = null,
        subtitleFontStyle: String? = null,
        subtitleOutlineColor: String? = null,
        subtitleOutlineWidth: Float? = null,
        subtitleShadowColor: String? = null,
        subtitleShadowRadius: Float? = null,
        subtitleShadowOpacity: Float? = null,
        subtitleOutlineOpacity: Float? = null,
        subtitleOpacity: Float? = null,
        subtitlePreset: String? = null,
        subtitleEncoding: String? = null,
        subtitleVerticalOffset: Float? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = preferencesState.value
            val updated = current.copy(
                subtitleSize = subtitleSize ?: current.subtitleSize,
                subtitleTextColor = subtitleTextColor ?: current.subtitleTextColor,
                subtitleBackground = subtitleBackground ?: current.subtitleBackground,
                subtitleFontStyle = subtitleFontStyle ?: current.subtitleFontStyle,
                subtitleOutlineColor = subtitleOutlineColor ?: current.subtitleOutlineColor,
                subtitleOutlineWidth = subtitleOutlineWidth ?: current.subtitleOutlineWidth,
                subtitleShadowColor = subtitleShadowColor ?: current.subtitleShadowColor,
                subtitleShadowRadius = subtitleShadowRadius ?: current.subtitleShadowRadius,
                subtitleShadowOpacity = subtitleShadowOpacity ?: current.subtitleShadowOpacity,
                subtitleOutlineOpacity = subtitleOutlineOpacity ?: current.subtitleOutlineOpacity,
                subtitleOpacity = subtitleOpacity ?: current.subtitleOpacity,
                subtitlePreset = subtitlePreset ?: current.subtitlePreset,
                subtitleEncoding = subtitleEncoding ?: current.subtitleEncoding,
                subtitleVerticalOffset = subtitleVerticalOffset ?: current.subtitleVerticalOffset
            )
            preferenceRepository.updatePreferences(updated)
        }
    }

    fun applySubtitlePreset(presetName: String) {
        when (presetName) {
            "White on Black" -> {
                updateSubtitlePreferences(
                    subtitleTextColor = "#FFFFFF",
                    subtitleBackground = "#CC000000",
                    subtitleOutlineColor = "#00000000",
                    subtitleOutlineWidth = 0f,
                    subtitleShadowColor = "#00000000",
                    subtitleShadowRadius = 0f,
                    subtitlePreset = "White on Black"
                )
            }
            "Yellow on Black" -> {
                updateSubtitlePreferences(
                    subtitleTextColor = "#FFFF00",
                    subtitleBackground = "#CC000000",
                    subtitleOutlineColor = "#00000000",
                    subtitleOutlineWidth = 0f,
                    subtitleShadowColor = "#00000000",
                    subtitleShadowRadius = 0f,
                    subtitlePreset = "Yellow on Black"
                )
            }
            "White Outline" -> {
                updateSubtitlePreferences(
                    subtitleTextColor = "#FFFFFF",
                    subtitleBackground = "#00000000",
                    subtitleOutlineColor = "#FF000000",
                    subtitleOutlineWidth = 2f,
                    subtitleShadowColor = "#80000000",
                    subtitleShadowRadius = 3f,
                    subtitlePreset = "White Outline"
                )
            }
            "Yellow Outline" -> {
                updateSubtitlePreferences(
                    subtitleTextColor = "#FFFF00",
                    subtitleBackground = "#00000000",
                    subtitleOutlineColor = "#FF000000",
                    subtitleOutlineWidth = 2f,
                    subtitleShadowColor = "#80000000",
                    subtitleShadowRadius = 3f,
                    subtitlePreset = "Yellow Outline"
                )
            }
            "Soft Shadow" -> {
                updateSubtitlePreferences(
                    subtitleTextColor = "#FFFFFF",
                    subtitleBackground = "#00000000",
                    subtitleOutlineColor = "#00000000",
                    subtitleOutlineWidth = 0f,
                    subtitleShadowColor = "#CC000000",
                    subtitleShadowRadius = 6f,
                    subtitlePreset = "Soft Shadow"
                )
            }
            else -> {
                updateSubtitlePreferences(subtitlePreset = "Custom")
            }
        }
    }

    fun onVolumeKeyPressed(keyCode: Int): Boolean {
        return when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> {
                PlayerControlBridge.onVolumeKeyPressed(true)
                false
            }
            KeyEvent.KEYCODE_VOLUME_DOWN -> {
                PlayerControlBridge.onVolumeKeyPressed(false)
                false
            }
            else -> false
        }
    }

    fun downloadFileFromWeb(item: MediaEntity) {
        utilDownloadFileFromWeb(getApplication(), item.uriString)
    }

    fun downloadFileFromWeb(context: Context, url: String) {
        utilDownloadFileFromWeb(context, url)
    }

    fun shareMediaItems(context: Context, items: List<MediaEntity>) {
        utilShareMediaItems(context, items)
    }

    fun setAsRingtone(context: Context, item: MediaEntity) {
        utilSetAsRingtone(context, item)
    }

    // -------------------------------------------------------------
    // BITTORRENT P2P ENGINE & SETTINGS ACTIONS
    // -------------------------------------------------------------

    fun addTorrentFromInput(input: String, onResult: ((Result<com.emptysol.aeroplayer.data.database.TorrentTaskEntity>) -> Unit)? = null) {
        viewModelScope.launch {
            val res = torrentEngineManager.addTorrentFromInput(input)
            onResult?.invoke(res)
        }
    }

    fun addTorrentBytes(bytes: ByteArray, sourceUri: String = "", onResult: ((Result<com.emptysol.aeroplayer.data.database.TorrentTaskEntity>) -> Unit)? = null) {
        viewModelScope.launch {
            val res = torrentEngineManager.enqueueTorrentBytes(bytes, sourceUri)
            onResult?.invoke(res)
        }
    }

    fun pauseTorrent(infoHash: String) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.pauseTorrent(infoHash) }
    }

    fun resumeTorrent(infoHash: String) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.resumeTorrent(infoHash) }
    }

    fun pauseAllTorrents() {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.pauseAllTorrents() }
    }

    fun resumeAllTorrents() {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.resumeAllTorrents() }
    }

    fun removeTorrent(infoHash: String, deleteFiles: Boolean) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.removeTorrent(infoHash, deleteFiles) }
    }

    fun setTorrentSequential(infoHash: String, sequential: Boolean) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.setTorrentSequential(infoHash, sequential) }
    }

    fun setTorrentCapsAndEncryption(infoHash: String, dlCapKbps: Int, ulCapKbps: Int, encryptionMode: String) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            torrentEngineManager.setTorrentSpeedCaps(infoHash, dlCapKbps, ulCapKbps, encryptionMode)
        }
    }

    fun updateTorrentFilePriority(infoHash: String, fileIndex: Int, priority: String) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            torrentEngineManager.updateFilePriority(infoHash, fileIndex, priority)
        }
    }

    fun removeTorrentFile(infoHash: String, fileIndex: Int, deleteFromDisk: Boolean) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            torrentEngineManager.removeTorrentFile(infoHash, fileIndex, deleteFromDisk)
        }
    }

    fun moveTorrentQueueOrder(infoHash: String, delta: Int) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.moveQueueOrder(infoHash, delta) }
    }

    fun scanTorrentSafety(infoHash: String, onDone: ((com.emptysol.aeroplayer.torrent.TorrentScanReport) -> Unit)? = null) {
        viewModelScope.launch(LayerDispatchers.torrentDiskDispatcher) {
            val report = torrentEngineManager.scanTorrentFiles(infoHash)
            withContext(Dispatchers.Main) { onDone?.invoke(report) }
        }
    }

    fun addRssFeed(title: String, feedUrl: String, includeFilter: String, excludeFilter: String, autoDownload: Boolean) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            torrentEngineManager.addRssFeed(title, feedUrl, includeFilter, excludeFilter, autoDownload)
        }
    }

    fun deleteRssFeed(feedId: Long) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.deleteRssFeed(feedId) }
    }

    fun refreshRssFeed(feed: com.emptysol.aeroplayer.data.database.RssFeedEntity) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.refreshSingleFeed(feed) }
    }

    fun refreshAllRssFeeds() {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) { torrentEngineManager.pollEnabledRssFeeds() }
    }

    fun updateTorrentDownloadFolder(uriString: String, label: String) {
        viewModelScope.launch(LayerDispatchers.settingsDispatcher) {
            val current = preferenceRepository.getPreferencesDirect()
            preferenceRepository.updatePreferences(
                current.copy(
                    torrentDownloadFolderUri = uriString,
                    torrentDownloadFolderLabel = label
                )
            )
        }
    }

    fun updateTorrentPreferences(transform: (PreferenceEntity) -> PreferenceEntity) {
        viewModelScope.launch(LayerDispatchers.settingsDispatcher) {
            val current = preferenceRepository.getPreferencesDirect()
            preferenceRepository.updatePreferences(transform(current))
        }
    }

    fun setTorrentSpeedBoostEnabled(enabled: Boolean) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            torrentEngineManager.setSpeedBoostEnabled(enabled)
        }
    }

    val batterySaverEnabled: StateFlow<Boolean> =
        com.emptysol.aeroplayer.core.BatterySaverPolicy.isEnabledFlow

    fun setBatterySaverEnabled(enabled: Boolean) {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            torrentEngineManager.setBatterySaverEnabled(enabled)
        }
    }

    val zeroCopySurfaceEnabled: StateFlow<Boolean> =
        com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy.isEnabledFlow

    fun setZeroCopySurfaceEnabled(enabled: Boolean) {
        com.emptysol.aeroplayer.player.ZeroCopySurfacePolicy.setEnabled(getApplication(), enabled)
    }

    fun refreshVpnAndNetworkStatus() {
        viewModelScope.launch(LayerDispatchers.torrentControlDispatcher) {
            torrentEngineManager.refreshVpnStatusOnly()
        }
    }

    val inbuiltVpnState: StateFlow<com.emptysol.aeroplayer.service.BuiltInVpnState> =
        com.emptysol.aeroplayer.service.AeroVpnService.state

    private val _vpnConfigFlow = MutableStateFlow(
        com.emptysol.aeroplayer.torrent.VpnAndCyberGhostHelper.loadConfig(application)
    )
    val vpnConfigFlow: StateFlow<com.emptysol.aeroplayer.torrent.AeroVpnConfig> = _vpnConfigFlow.asStateFlow()

    fun updateVpnConfig(transform: (com.emptysol.aeroplayer.torrent.AeroVpnConfig) -> com.emptysol.aeroplayer.torrent.AeroVpnConfig) {
        val next = transform(_vpnConfigFlow.value)
        com.emptysol.aeroplayer.torrent.VpnAndCyberGhostHelper.saveConfig(getApplication(), next)
        _vpnConfigFlow.value = next
    }

    fun addCustomVpnAddon(packageName: String) {
        val updated = com.emptysol.aeroplayer.torrent.VpnAndCyberGhostHelper.addCustomAddonPackage(
            getApplication(),
            packageName
        )
        _vpnConfigFlow.value = updated
        refreshVpnAndNetworkStatus()
    }

    fun removeCustomVpnAddon(packageName: String) {
        val updated = com.emptysol.aeroplayer.torrent.VpnAndCyberGhostHelper.removeCustomAddonPackage(
            getApplication(),
            packageName
        )
        _vpnConfigFlow.value = updated
        refreshVpnAndNetworkStatus()
    }

    fun startInbuiltVpn(): Boolean {
        val started = com.emptysol.aeroplayer.torrent.VpnAndCyberGhostHelper.startInbuiltVpn(
            getApplication(),
            _vpnConfigFlow.value
        )
        refreshVpnAndNetworkStatus()
        return started
    }

    fun stopInbuiltVpn(): Boolean {
        val stopped = com.emptysol.aeroplayer.torrent.VpnAndCyberGhostHelper.stopInbuiltVpn(getApplication())
        refreshVpnAndNetworkStatus()
        return stopped
    }

    override fun onCleared() {
        super.onCleared()
        // Keep background TorrentEngineHolder active across configuration/screen changes
        try {
            exoEqualizer?.release()
            exoEqualizer = null
        } catch (_: Exception) {}
        try {
            _exoPlayerInstance?.release()
        } catch (e: Exception) {
            android.util.Log.w("MainViewModel", "ExoPlayer release skipped: ${e.message}")
        }
        try {
            _vlcPlayerInstance?.release()
        } catch (e: Exception) {
            android.util.Log.w("MainViewModel", "VlcPlayer release skipped: ${e.message}")
        }
    }
}

/**
 * Natural alphanumeric comparator so episode filenames sort as Ep 1, Ep 2, ..., Ep 10
 * instead of Ep 1, Ep 10, Ep 2.
 */
fun compareNaturalStrings(a: String, b: String): Int {
    var i = 0
    var j = 0
    val lenA = a.length
    val lenB = b.length
    while (i < lenA && j < lenB) {
        val ca = a[i]
        val cb = b[j]
        if (ca.isDigit() && cb.isDigit()) {
            // Skip leading zeros for numeric value comparison
            var startA = i
            while (startA < lenA && a[startA] == '0') startA++
            var endA = startA
            while (endA < lenA && a[endA].isDigit()) endA++

            var startB = j
            while (startB < lenB && b[startB] == '0') startB++
            var endB = startB
            while (endB < lenB && b[endB].isDigit()) endB++

            val numLenA = endA - startA
            val numLenB = endB - startB
            if (numLenA != numLenB) return numLenA.compareTo(numLenB)
            for (k in 0 until numLenA) {
                val diff = a[startA + k].compareTo(b[startB + k])
                if (diff != 0) return diff
            }
            val rawLenA = endA - i
            val rawLenB = endB - j
            if (rawLenA != rawLenB) return rawLenA.compareTo(rawLenB)
            i = endA
            j = endB
        } else {
            val la = ca.lowercaseChar()
            val lb = cb.lowercaseChar()
            if (la != lb) return la.compareTo(lb)
            i++
            j++
        }
    }
    return (lenA - i).compareTo(lenB - j)
}

