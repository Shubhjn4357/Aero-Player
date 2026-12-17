package com.emptysol.aeroplayer

import android.Manifest
import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.FolderSpecial
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.emptysol.aeroplayer.data.database.MediaEntity
import com.emptysol.aeroplayer.ui.screens.MainScreen
import com.emptysol.aeroplayer.ui.screens.PlayerScreen
import com.emptysol.aeroplayer.ui.screens.SettingsScreen
import com.emptysol.aeroplayer.ui.screens.OnboardingScreen
import com.emptysol.aeroplayer.ui.theme.MyApplicationTheme
import com.emptysol.aeroplayer.ui.viewmodel.*
import com.google.accompanist.permissions.*
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.IntentSenderRequest
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable

object CrashTracker {
    private var initialized = false

    fun init(context: android.content.Context) {
        if (initialized) return
        initialized = true
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            val stackTrace = android.util.Log.getStackTraceString(throwable)
            android.util.Log.e("CrashTracker", "Uncaught exception on thread ${thread.name}: $stackTrace")
            try {
                val prefs = context.getSharedPreferences("aero_crash_prefs", android.content.Context.MODE_PRIVATE)
                prefs.edit().putString("last_crash_log", stackTrace).commit()
            } catch (e: Throwable) {
                android.util.Log.w("CrashTracker", "Persist crash log skipped: ${e.message}")
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}

class MainActivity : ComponentActivity() {
    private lateinit var mainViewModel: MainViewModel
    private var initError: Throwable? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        CrashTracker.init(applicationContext)
        PlayerControlBridge.attachAppContext(applicationContext)

        try {
            mainViewModel = androidx.lifecycle.ViewModelProvider(this)[MainViewModel::class.java]
        } catch (t: Throwable) {
            initError = t
            android.util.Log.e("MainActivity", "Failed to initialize MainViewModel: ${t.message}", t)
        }

        // Handle direct video/audio file opening from external apps / file manager / browser
        try {
            handleIncomingIntent(intent)
        } catch (t: Throwable) {
            android.util.Log.e("MainActivity", "Failed to handle incoming intent: ${t.message}", t)
        }

        enableEdgeToEdge()
        setContent {
            val context = LocalContext.current
            val crashPrefs = remember { context.getSharedPreferences("aero_crash_prefs", android.content.Context.MODE_PRIVATE) }
            var crashLog by remember {
                mutableStateOf(
                    initError?.let { android.util.Log.getStackTraceString(it) }
                        ?: crashPrefs.getString("last_crash_log", null)
                )
            }

            if (crashLog != null) {
                MyApplicationTheme(themeMode = "Dark", useDynamicColor = false) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        CrashFallbackScreen(
                            crashLog = crashLog ?: "Unknown error occurred",
                            onDismiss = {
                                try {
                                    crashPrefs.edit().remove("last_crash_log").commit()
                                } catch (e: Throwable) {
                                    android.util.Log.w("MainActivity", "Clear crash log skipped: ${e.message}")
                                }
                                crashLog = null
                                finish()
                                startActivity(intent)
                            },
                            onResetDatabase = {
                                try {
                                    crashPrefs.edit().clear().commit()
                                    context.deleteDatabase("aero_player_main.db")
                                    context.deleteDatabase("vlc_player_ai_db")
                                    context.getSharedPreferences("vlc_player_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
                                    context.getSharedPreferences("aero_player_prefs", android.content.Context.MODE_PRIVATE).edit().clear().commit()
                                } catch (e: Throwable) {
                                    android.util.Log.w("MainActivity", "Reset database skipped: ${e.message}")
                                }
                                crashLog = null
                                finish()
                                startActivity(intent)
                            }
                        )
                    }
                }
            } else if (::mainViewModel.isInitialized) {
                val prefs by mainViewModel.preferencesState.collectAsStateWithLifecycle()

                MyApplicationTheme(
                    themeMode = prefs.themeMode,
                    useDynamicColor = prefs.useDynamicColor
                ) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        PermissionAndNavigationContainer(viewModel = mainViewModel)
                    }
                }
            } else {
                MyApplicationTheme(themeMode = "Dark", useDynamicColor = false) {
                    Surface(
                        modifier = Modifier.fillMaxSize(),
                        color = MaterialTheme.colorScheme.background
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .systemBarsPadding()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: android.content.Intent?) {
        if (intent == null || !::mainViewModel.isInitialized) return
        val action = intent.action
        val dataUri = intent.data?.takeIf { it != android.net.Uri.EMPTY }
        val streamUri: android.net.Uri? = if (action == android.content.Intent.ACTION_SEND) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(android.content.Intent.EXTRA_STREAM)
            }
        } else {
            null
        }
        val effectiveUri = dataUri ?: streamUri?.takeIf { it != android.net.Uri.EMPTY }
        val openTabExtra = intent.getStringExtra("open_tab")
        val openTorrentVpnExtra = intent.getBooleanExtra(com.emptysol.aeroplayer.service.AeroVpnService.EXTRA_OPEN_TORRENT_VPN, false)
        val navigateToPlayerExtra = intent.getBooleanExtra("NAVIGATE_TO_PLAYER", false)

        val target = com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.classify(
            action = action,
            dataUri = dataUri?.toString(),
            streamUri = streamUri?.toString(),
            mimeType = intent.type,
            openTabExtra = openTabExtra,
            openTorrentVpnExtra = openTorrentVpnExtra,
            navigateToPlayerExtra = navigateToPlayerExtra
        )

        when (target) {
            is com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.DeepLinkTarget.OpenTorrentInput -> {
                requestedScreenState.value = "Torrents"
                intent.data = null
                intent.removeExtra(android.content.Intent.EXTRA_STREAM)
                lifecycleScope.launch(Dispatchers.IO) {
                    mainViewModel.torrentEngineManager.addTorrentFromInput(target.uriString)
                }
            }
            is com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.DeepLinkTarget.OpenMedia -> {
                val mediaUri = effectiveUri ?: android.net.Uri.parse(target.uriString)
                val mimeType = target.mimeType
                intent.data = null
                intent.action = null
                intent.removeExtra(android.content.Intent.EXTRA_STREAM)
                lifecycleScope.launch(Dispatchers.IO) {
                    try {
                        val mediaEntity = com.emptysol.aeroplayer.util.CategoryMetadataManager.createMediaEntityFromIntent(
                            context = applicationContext,
                            uri = mediaUri,
                            intentMimeType = mimeType
                        )
                        withContext(Dispatchers.Main) {
                            mainViewModel.setPlayingItem(mediaEntity)
                        }
                    } catch (e: Exception) {
                        android.util.Log.e("MainActivity", "Failed to load direct intent file: ${e.message}", e)
                    }
                }
            }
            is com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.DeepLinkTarget.OpenScreen -> {
                if (target.torrentTab != null) {
                    requestedTorrentTabState.value = target.torrentTab
                }
                requestedScreenState.value = target.route
                intent.removeExtra("open_tab")
                intent.removeExtra(com.emptysol.aeroplayer.service.AeroVpnService.EXTRA_OPEN_TORRENT_VPN)
                intent.removeExtra("NAVIGATE_TO_PLAYER")
                intent.removeExtra("MEDIA_URI")
            }
            com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.DeepLinkTarget.None -> Unit
        }
    }

    companion object {
        val requestedScreenState = kotlinx.coroutines.flow.MutableStateFlow<String?>(null)
        val requestedTorrentTabState = kotlinx.coroutines.flow.MutableStateFlow("DOWNLOADS")
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (::mainViewModel.isInitialized) {
            mainViewModel.isEnteringPipPending = false
            mainViewModel.isInPipMode.value = isInPictureInPictureMode
            if (isInPictureInPictureMode) {
                // Release activity orientation lock while in PiP so device & home screen rotate freely
                requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
            }
        }
    }

    override fun onPictureInPictureRequested(): Boolean {
        if (::mainViewModel.isInitialized) {
            val currentItem = mainViewModel.currentPlayingItem.value
            val isPlaying = mainViewModel.isPlaying.value
            val prefs = mainViewModel.preferencesState.value
            val canPip = mainViewModel.currentActiveRoute.value == com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER &&
                currentItem != null &&
                currentItem.isVideo &&
                !(mainViewModel.isAudioOnlyModeActive.value || mainViewModel.audioOnlyPlaybackRequested) &&
                (isPlaying || prefs.backgroundMode.equals("LAUNCH_PIP_MODE", ignoreCase = true) ||
                    prefs.backgroundMode.equals("PiP", ignoreCase = true))
            if (canPip && !prefs.useCustomPipPopup && enterPictureInPictureModeCompat()) {
                return true
            }
        }
        return super.onPictureInPictureRequested()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (::mainViewModel.isInitialized) {
            val prefs = mainViewModel.preferencesState.value
            val currentItem = mainViewModel.currentPlayingItem.value
            val isPlaying = mainViewModel.isPlaying.value
            val shouldEnterPip = com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
                currentRoute = mainViewModel.currentActiveRoute.value,
                isAudioOnly = mainViewModel.isAudioOnlyModeActive.value || mainViewModel.audioOnlyPlaybackRequested,
                hasPlayingItem = currentItem != null,
                isVideo = currentItem?.isVideo == true,
                isPlaying = isPlaying,
                backgroundMode = prefs.backgroundMode
            )
            if (shouldEnterPip) {
                enterPictureInPictureModeCompat()
            }
        }
    }

    internal fun canUseSystemPip(): Boolean {
        return Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
            packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    @androidx.annotation.RequiresApi(Build.VERSION_CODES.O)
    private fun buildPipParams(
        autoEnterEnabled: Boolean,
        isPlaying: Boolean,
        videoDimensions: Pair<Int, Int>?
    ): PictureInPictureParams {
        val builder = PictureInPictureParams.Builder()
        if (videoDimensions != null && videoDimensions.first > 0 && videoDimensions.second > 0) {
            builder.setAspectRatio(Rational(videoDimensions.first, videoDimensions.second))
        }
        val piFlags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        val receiverClass = com.emptysol.aeroplayer.receiver.PlayerActionReceiver::class.java
        val rewIntent = PendingIntent.getBroadcast(
            this,
            101,
            Intent(this, receiverClass).setAction(com.emptysol.aeroplayer.receiver.PlayerActionReceiver.ACTION_SEEK_BACKWARD),
            piFlags
        )
        val playPauseIntent = PendingIntent.getBroadcast(
            this,
            102,
            Intent(this, receiverClass).setAction(com.emptysol.aeroplayer.receiver.PlayerActionReceiver.ACTION_PLAY_PAUSE),
            piFlags
        )
        val fwdIntent = PendingIntent.getBroadcast(
            this,
            103,
            Intent(this, receiverClass).setAction(com.emptysol.aeroplayer.receiver.PlayerActionReceiver.ACTION_SEEK_FORWARD),
            piFlags
        )
        val actions = arrayListOf(
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_rew),
                "Rewind 10s",
                "Rewind 10 seconds",
                rewIntent
            ),
            RemoteAction(
                Icon.createWithResource(
                    this,
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
                ),
                if (isPlaying) "Pause" else "Play",
                if (isPlaying) "Pause playback" else "Resume playback",
                playPauseIntent
            ),
            RemoteAction(
                Icon.createWithResource(this, android.R.drawable.ic_media_ff),
                "Forward 10s",
                "Forward 10 seconds",
                fwdIntent
            )
        )
        builder.setActions(actions)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnterEnabled)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    internal fun syncPipParams(
        shouldAutoEnter: Boolean,
        isPlaying: Boolean,
        videoDimensions: Pair<Int, Int>?
    ) {
        if (!canUseSystemPip()) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                setPictureInPictureParams(
                    buildPipParams(
                        autoEnterEnabled = shouldAutoEnter,
                        isPlaying = isPlaying,
                        videoDimensions = videoDimensions
                    )
                )
            } catch (_: Exception) {
            }
        }
    }

    internal fun enterPictureInPictureModeCompat(): Boolean {
        if (!canUseSystemPip()) return false
        val isPlaying = if (::mainViewModel.isInitialized) mainViewModel.isPlaying.value else true
        val videoDims = if (::mainViewModel.isInitialized) mainViewModel.activeVideoDimensions.value else null
        if (::mainViewModel.isInitialized) {
            mainViewModel.isEnteringPipPending = true
        }
        // Release forced orientation so entering PiP never locks the screen horizontally
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                val entered = enterPictureInPictureMode(
                    buildPipParams(
                        autoEnterEnabled = false,
                        isPlaying = isPlaying,
                        videoDimensions = videoDims
                    )
                )
                if (!entered && ::mainViewModel.isInitialized) {
                    mainViewModel.isEnteringPipPending = false
                }
                entered
            } catch (e: Exception) {
                if (::mainViewModel.isInitialized) {
                    mainViewModel.isEnteringPipPending = false
                }
                android.util.Log.e("MainActivity", "Failed to enter Picture-in-Picture: ${e.message}")
                false
            }
        } else {
            @Suppress("DEPRECATION")
            try {
                enterPictureInPictureMode()
                true
            } catch (e: Exception) {
                if (::mainViewModel.isInitialized) {
                    mainViewModel.isEnteringPipPending = false
                }
                android.util.Log.e("MainActivity", "Failed to enter Picture-in-Picture: ${e.message}")
                false
            }
        }
    }
    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        val keyCode = event.keyCode
        if (event.action == android.view.KeyEvent.ACTION_DOWN) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_HEADSETHOOK -> {
                    PlayerControlBridge.onHeadsetHookClick(applicationContext)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    PlayerControlBridge.playPause(applicationContext)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    PlayerControlBridge.play(applicationContext)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,
                android.view.KeyEvent.KEYCODE_MEDIA_STOP -> {
                    PlayerControlBridge.pause(applicationContext)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_NEXT,
                android.view.KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD -> {
                    PlayerControlBridge.next(applicationContext)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                android.view.KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD -> {
                    PlayerControlBridge.prev(applicationContext)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> {
                    PlayerControlBridge.seekBy(10000L, applicationContext)
                    return true
                }
                android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    PlayerControlBridge.seekBy(-10000L, applicationContext)
                    return true
                }
            }
        } else if (event.action == android.view.KeyEvent.ACTION_UP) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_HEADSETHOOK,
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
                android.view.KeyEvent.KEYCODE_MEDIA_PLAY,
                android.view.KeyEvent.KEYCODE_MEDIA_PAUSE,
                android.view.KeyEvent.KEYCODE_MEDIA_STOP,
                android.view.KeyEvent.KEYCODE_MEDIA_NEXT,
                android.view.KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
                android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                android.view.KeyEvent.KEYCODE_MEDIA_SKIP_BACKWARD,
                android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                android.view.KeyEvent.KEYCODE_MEDIA_REWIND -> {
                    return true
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent?): Boolean {
        if (::mainViewModel.isInitialized) {
            when (keyCode) {
                android.view.KeyEvent.KEYCODE_VOLUME_UP,
                android.view.KeyEvent.KEYCODE_VOLUME_DOWN,
                android.view.KeyEvent.KEYCODE_VOLUME_MUTE -> {
                    if (mainViewModel.onVolumeKeyPressed(keyCode)) {
                        return true
                    }
                }
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}

@Composable
fun PermissionAndNavigationContainer(viewModel: MainViewModel) {
    val context = LocalContext.current
    val activity = context as? ComponentActivity

    // Determine permissions required by Android version
    val permissions = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.READ_MEDIA_AUDIO,
                Manifest.permission.POST_NOTIFICATIONS
            )
        } else {
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val hasAny = grants.values.any { it }
        if (hasAny) {
            viewModel.scanLocalMedia()
        }
    }

    // Observe pending delete intent from ViewModel to request storage deletion permission (Android 10+)
    val pendingDeleteIntent by viewModel.pendingDeleteIntent.collectAsStateWithLifecycle()
    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            viewModel.onDeleteRequestGranted()
            android.widget.Toast.makeText(context, "Storage file physically deleted", android.widget.Toast.LENGTH_SHORT).show()
        } else {
            viewModel.clearPendingDeleteIntent()
            android.widget.Toast.makeText(context, "File deletion permission denied", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(pendingDeleteIntent) {
        pendingDeleteIntent?.let { intentSender ->
            try {
                val intentSenderRequest = IntentSenderRequest.Builder(intentSender).build()
                deleteLauncher.launch(intentSenderRequest)
            } catch (e: Exception) {
                android.util.Log.e("MainActivity", "Failed to launch delete intent sender", e)
            } finally {
                viewModel.clearPendingDeleteIntent()
            }
        }
    }
    val prefs by viewModel.preferencesState.collectAsStateWithLifecycle()
    val appSp = remember { context.getSharedPreferences("app_prefs", android.content.Context.MODE_PRIVATE) }
    var isOnboardingCompleted by remember {
        mutableStateOf(appSp.getBoolean("onboarding_completed", false) || prefs.onboardingCompleted)
    }

    LaunchedEffect(prefs.onboardingCompleted) {
        if (prefs.onboardingCompleted) {
            isOnboardingCompleted = true
            if (!appSp.getBoolean("onboarding_completed", false)) {
                appSp.edit().putBoolean("onboarding_completed", true).apply()
            }
        }
    }

    var showAllFilesAccessDialog by remember { mutableStateOf(false) }

    // Request permissions immediately on app launch
    LaunchedEffect(Unit) {
        try {
            kotlinx.coroutines.delay(200)
            permissionLauncher.launch(permissions)
        } catch (e: Throwable) {
            android.util.Log.e("MainActivity", "Permission request error: ${e.message}")
        }
    }

    LaunchedEffect(isOnboardingCompleted) {
        if (isOnboardingCompleted) {
            viewModel.scanLocalMedia()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
                !android.os.Environment.isExternalStorageManager() &&
                !appSp.getBoolean("all_files_prompt_dismissed", false)
            ) {
                showAllFilesAccessDialog = true
            }
        }
    }

    if (showAllFilesAccessDialog && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !android.os.Environment.isExternalStorageManager()) {
        AlertDialog(
            onDismissRequest = {
                showAllFilesAccessDialog = false
                appSp.edit().putBoolean("all_files_prompt_dismissed", true).apply()
            },
            title = { Text("All Files Access Required", fontWeight = FontWeight.Bold) },
            text = { Text("Aero Player requires All Files Access permission to browse, play, rename, and delete media files seamlessly across your storage.") },
            confirmButton = {
                Button(
                    onClick = {
                        showAllFilesAccessDialog = false
                        appSp.edit().putBoolean("all_files_prompt_dismissed", true).apply()
                        try {
                            val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION).apply {
                                data = android.net.Uri.parse("package:${context.packageName}")
                            }
                            context.startActivity(intent)
                        } catch (e: Exception) {
                            val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                            context.startActivity(intent)
                        }
                    }
                ) {
                    Text("Grant Permission")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showAllFilesAccessDialog = false
                        appSp.edit().putBoolean("all_files_prompt_dismissed", true).apply()
                    }
                ) {
                    Text("Later")
                }
            }
        )
    }

    // Unified Navigation Back Stack (respects prefs.defaultLaunchMode and prefs.lastActiveAppMode)
    val initialLaunchScreen = remember {
        when (prefs.defaultLaunchMode) {
            "DISCOVER" -> com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER
            "LAST_USED" -> if (prefs.lastActiveAppMode == "DISCOVER") {
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER
            } else {
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN
            }
            else -> com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN
        }
    }
    var navStack by remember {
        mutableStateOf(com.emptysol.aeroplayer.ui.navigation.AeroNavBackStack.ofRoot(initialLaunchScreen))
    }
    var discoverSession by remember {
        mutableStateOf(com.emptysol.aeroplayer.ui.navigation.DiscoverSessionState())
    }
    val currentScreen = navStack.current
    var hasAppliedInitialLaunchPref by remember { mutableStateOf(false) }
    var torrentHubInitialTab by remember { mutableStateOf("DOWNLOADS") }
    val currentPlayingItem by viewModel.currentPlayingItem.collectAsStateWithLifecycle()
    val playbackTrigger by viewModel.playbackTrigger.collectAsStateWithLifecycle()
    var lastHandledPlaybackTrigger by remember { mutableLongStateOf(playbackTrigger) }
    val pendingExternalScreen by MainActivity.requestedScreenState.collectAsStateWithLifecycle()
    val pendingTorrentTab by MainActivity.requestedTorrentTabState.collectAsStateWithLifecycle()

    val isPlaying by viewModel.isPlaying.collectAsStateWithLifecycle()
    val isAudioOnly by viewModel.isAudioOnlyModeActive.collectAsStateWithLifecycle()
    val activeVideoDimensions by viewModel.activeVideoDimensions.collectAsStateWithLifecycle()

    LaunchedEffect(currentScreen) {
        viewModel.currentActiveRoute.value = currentScreen
    }

    LaunchedEffect(currentScreen, currentPlayingItem, isPlaying, isAudioOnly, prefs.backgroundMode, activeVideoDimensions) {
        val mainActivity = activity as? MainActivity ?: return@LaunchedEffect
        val shouldAutoEnter = com.emptysol.aeroplayer.ui.navigation.IntentDeepLinkPolicy.shouldEnterPipOnUserLeave(
            currentRoute = currentScreen,
            isAudioOnly = isAudioOnly || viewModel.audioOnlyPlaybackRequested,
            hasPlayingItem = currentPlayingItem != null,
            isVideo = currentPlayingItem?.isVideo == true,
            isPlaying = isPlaying,
            backgroundMode = prefs.backgroundMode
        )
        mainActivity.syncPipParams(
            shouldAutoEnter = shouldAutoEnter,
            isPlaying = isPlaying,
            videoDimensions = activeVideoDimensions
        )
    }

    // Scan local library on app resume only when onboarding is completed and not actively in PlayerScreen
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (isOnboardingCompleted && currentScreen != com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER) {
            viewModel.scanLocalMedia()
        }
    }

    LaunchedEffect(prefs.defaultLaunchMode, prefs.lastActiveAppMode) {
        if (!hasAppliedInitialLaunchPref &&
            (navStack.current == com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN ||
                navStack.current == com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER) &&
            !navStack.canPop
        ) {
            hasAppliedInitialLaunchPref = true
            val desired = when (prefs.defaultLaunchMode) {
                "DISCOVER" -> com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER
                "LAST_USED" -> if (prefs.lastActiveAppMode == "DISCOVER") {
                    com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER
                } else {
                    com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN
                }
                else -> com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN
            }
            if (navStack.current != desired) {
                navStack = com.emptysol.aeroplayer.ui.navigation.AeroNavBackStack.ofRoot(desired)
            }
        }
    }

    LaunchedEffect(pendingExternalScreen, currentPlayingItem) {
        when (pendingExternalScreen) {
            "Player", com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER -> {
                if (currentPlayingItem != null) {
                    navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                    isOnboardingCompleted = true
                }
                MainActivity.requestedScreenState.value = null
            }
            "Torrents", com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS -> {
                torrentHubInitialTab = pendingTorrentTab
                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                isOnboardingCompleted = true
                MainActivity.requestedScreenState.value = null
            }
            "VpnManager", com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER -> {
                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER)
                isOnboardingCompleted = true
                MainActivity.requestedScreenState.value = null
            }
            "DownloadManager", com.emptysol.aeroplayer.ui.navigation.AeroRoute.DOWNLOAD_MANAGER -> {
                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.DOWNLOAD_MANAGER)
                isOnboardingCompleted = true
                MainActivity.requestedScreenState.value = null
            }
        }
    }

    // Open Player cleanly whenever a new playback request fires (external intent, library tap, or Discover stream),
    // without re-hijacking navigation after the user presses Back from Player.
    LaunchedEffect(playbackTrigger, currentPlayingItem) {
        if (currentPlayingItem != null && playbackTrigger != lastHandledPlaybackTrigger) {
            lastHandledPlaybackTrigger = playbackTrigger
            if (navStack.current != com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER) {
                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
            }
            isOnboardingCompleted = true
        }
    }

    // Root BackHandler only activates when there is an actual prior screen to pop to (zero dead-end traps).
    androidx.activity.compose.BackHandler(enabled = navStack.canPop) {
        navStack = navStack.pop()
    }

    val defaultOrientation = prefs.defaultOrientation

    val getOrientationFromPreference = { pref: String ->
        when (pref) {
            "Portrait" -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            "Landscape" -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            "Reverse Portrait" -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_PORTRAIT
            "Reverse Landscape" -> ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE
            else -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // App Navigation Content - Main/Discover are peer roots, Player & hubs push smoothly on top
    Box(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = currentScreen,
            transitionSpec = {
                val enteringPlayer = targetState == com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER
                val exitingPlayer = initialState == com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER
                when {
                    // Never wrap SurfaceView/TextureView PlayerScreen hosts inside alpha fade RenderNodes
                    enteringPlayer || exitingPlayer -> {
                        EnterTransition.None.togetherWith(ExitTransition.None) using null
                    }
                    else -> {
                        fadeIn(animationSpec = androidx.compose.animation.core.tween(150))
                            .togetherWith(fadeOut(animationSpec = androidx.compose.animation.core.tween(110))) using null
                    }
                }
            },
            label = "screen_transition",
            modifier = Modifier.fillMaxSize()
        ) { targetScreen ->
            when (targetScreen) {
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN -> {
                    LaunchedEffect(Unit) {
                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }

                    MainScreen(
                        viewModel = viewModel,
                        onPlayItem = { item ->
                            viewModel.setPlayingItem(item)
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                        },
                        onNavigateToSettings = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.SETTINGS)
                        },
                        onOpenPlayer = {
                            if (currentPlayingItem != null) {
                                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                            }
                        },
                        onOpenTorrents = {
                            torrentHubInitialTab = "DOWNLOADS"
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                        },
                        onOpenTorrentVpnHub = { initialTab ->
                            if (initialTab.equals("REMOTE_VPN", ignoreCase = true) || initialTab.equals("VPN", ignoreCase = true)) {
                                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER)
                            } else {
                                torrentHubInitialTab = initialTab
                                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                            }
                        },
                        onOpenVpnManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER)
                        },
                        onOpenDownloadManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.DOWNLOAD_MANAGER)
                        },
                        onOpenDiscover = {
                            viewModel.updateLastActiveAppMode("DISCOVER")
                            navStack = navStack.switchMode(com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER)
                        }
                    )
                }
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER -> {
                    LaunchedEffect(Unit) {
                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                    }
                    com.emptysol.aeroplayer.ui.screens.DiscoverScreen(
                        sessionState = discoverSession,
                        onSessionStateChange = { discoverSession = it },
                        activePlayerTitle = currentPlayingItem?.title,
                        onResumeActivePlayer = {
                            if (currentPlayingItem != null) {
                                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                            }
                        },
                        onSwitchToLibrary = {
                            viewModel.updateLastActiveAppMode("PLAYER")
                            navStack = navStack.switchMode(com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN)
                        },
                        onOpenTorrents = {
                            torrentHubInitialTab = "DOWNLOADS"
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                        },
                        onPlayStream = { title, streamUrl, subtitleUrl ->
                            val isHls = streamUrl.contains(".m3u8", ignoreCase = true)
                            val media = com.emptysol.aeroplayer.data.database.MediaEntity(
                                uriString = streamUrl,
                                title = title,
                                artist = "Aero Discover",
                                album = "Open Media Stream",
                                duration = 0L,
                                size = 0L,
                                dateAdded = System.currentTimeMillis() / 1000L,
                                isVideo = true,
                                path = streamUrl,
                                mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                                genre = "Discover"
                            )
                            if (!subtitleUrl.isNullOrBlank()) {
                                viewModel.updatePerVideoSubtitle(
                                    uriString = streamUrl,
                                    subtitleGroupIndex = -1,
                                    subtitleTrackIndex = -1,
                                    isDisabled = false,
                                    externalSubtitleUri = subtitleUrl,
                                    subtitleTrackName = "Discover Subtitles"
                                )
                            }
                            viewModel.setPlayingItem(media)
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                        },
                        onPlayStreamQueue = { selectedIndex, episodes ->
                            val nowSec = System.currentTimeMillis() / 1000L
                            val mediaQueue = episodes.mapIndexed { idx, (epTitle, epUrl) ->
                                val isHls = epUrl.contains(".m3u8", ignoreCase = true)
                                com.emptysol.aeroplayer.data.database.MediaEntity(
                                    uriString = epUrl,
                                    title = epTitle,
                                    artist = "Aero Discover",
                                    album = "Episode Queue",
                                    duration = 0L,
                                    size = 0L,
                                    dateAdded = nowSec + idx,
                                    isVideo = true,
                                    path = epUrl,
                                    mimeType = if (isHls) "application/x-mpegURL" else "video/mp4",
                                    genre = "Discover"
                                )
                            }
                            if (mediaQueue.isNotEmpty()) {
                                val safeIndex = selectedIndex.coerceIn(0, mediaQueue.lastIndex)
                                viewModel.setPlayingItemWithQueue(mediaQueue[safeIndex], mediaQueue, safeIndex)
                                navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                            }
                        },
                        onStreamTorrentSequential = { title, torrentOrMagnetUrl ->
                            viewModel.addTorrentFromInput(torrentOrMagnetUrl) { result ->
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    result.onSuccess { task ->
                                        viewModel.setTorrentSequential(task.infoHash, true)
                                        android.widget.Toast.makeText(
                                            context,
                                            "Sequential Live P2P started: $title",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                        torrentHubInitialTab = "DOWNLOADS"
                                        navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                                    }.onFailure { err ->
                                        android.widget.Toast.makeText(
                                            context,
                                            "Live torrent error: ${err.message ?: "Unable to start"}",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        },
                        onDownloadDirect = { title, downloadUrl ->
                            viewModel.downloadFileFromWeb(context, downloadUrl)
                            android.widget.Toast.makeText(
                                context,
                                "Started direct download: $title",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        },
                        onDownloadTorrent = { title, torrentOrMagnetUrl ->
                            viewModel.addTorrentFromInput(torrentOrMagnetUrl) { result ->
                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                    if (result.isSuccess) {
                                        android.widget.Toast.makeText(
                                            context,
                                            "Added to Torrent Queue: $title",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    } else {
                                        android.widget.Toast.makeText(
                                            context,
                                            "Torrent error: ${result.exceptionOrNull()?.message ?: "Unable to add"}",
                                            android.widget.Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                }
                            }
                        }
                    )
                }
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER -> {
                    currentPlayingItem?.let { media ->
                        PlayerScreen(
                            mediaItem = media,
                            viewModel = viewModel,
                            onBack = {
                                navStack = navStack.pop()
                            }
                        )
                    } ?: run {
                        LaunchedEffect(Unit) {
                            navStack = navStack.pop()
                        }
                    }
                }
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS -> {
                    LaunchedEffect(Unit) {
                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    com.emptysol.aeroplayer.ui.screens.TorrentManagerScreen(
                        viewModel = viewModel,
                        onBack = {
                            navStack = navStack.pop()
                        },
                        onPlayMedia = { media ->
                            viewModel.setPlayingItem(media)
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                        },
                        onOpenFolderInApp = { folderPath ->
                            viewModel.openFolderInBrowser(folderPath)
                            viewModel.updateLastActiveAppMode("PLAYER")
                            navStack = navStack.switchMode(com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN)
                        },
                        onOpenVpnManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER)
                        },
                        onOpenDownloadManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.DOWNLOAD_MANAGER)
                        },
                        initialTabKey = torrentHubInitialTab
                    )
                }
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER -> {
                    LaunchedEffect(Unit) {
                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    com.emptysol.aeroplayer.ui.screens.VpnManagerScreen(
                        viewModel = viewModel,
                        onBack = {
                            navStack = navStack.pop()
                        },
                        onOpenTorrentManager = {
                            torrentHubInitialTab = "DOWNLOADS"
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                        },
                        onOpenDownloadManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.DOWNLOAD_MANAGER)
                        }
                    )
                }
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.DOWNLOAD_MANAGER -> {
                    LaunchedEffect(Unit) {
                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }
                    com.emptysol.aeroplayer.ui.screens.DownloadManagerScreen(
                        viewModel = viewModel,
                        onBack = {
                            navStack = navStack.pop()
                        },
                        onPlayMedia = { media ->
                            viewModel.setPlayingItem(media)
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.PLAYER)
                        },
                        onOpenFolderInApp = { folderPath ->
                            viewModel.openFolderInBrowser(folderPath)
                            viewModel.updateLastActiveAppMode("PLAYER")
                            navStack = navStack.switchMode(com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN)
                        },
                        onOpenTorrentManager = {
                            torrentHubInitialTab = "DOWNLOADS"
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                        },
                        onOpenVpnManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER)
                        }
                    )
                }
                com.emptysol.aeroplayer.ui.navigation.AeroRoute.SETTINGS -> {
                    LaunchedEffect(Unit) {
                        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                    }

                    SettingsScreen(
                        viewModel = viewModel,
                        onBack = {
                            navStack = navStack.pop()
                        },
                        onOpenTorrents = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.TORRENTS)
                        },
                        onOpenVpnManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.VPN_MANAGER)
                        },
                        onOpenDownloadManager = {
                            navStack = navStack.push(com.emptysol.aeroplayer.ui.navigation.AeroRoute.DOWNLOAD_MANAGER)
                        },
                        onSwitchAppMode = { targetMode ->
                            viewModel.updateLastActiveAppMode(targetMode)
                            val targetRoute = if (targetMode == "DISCOVER") {
                                com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER
                            } else {
                                com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN
                            }
                            navStack = navStack.switchMode(targetRoute)
                        }
                    )
                }
            }
        }

        if (!isOnboardingCompleted) {
            OnboardingScreen(
                onFinished = {
                    viewModel.completeOnboarding()
                    appSp.edit().putBoolean("onboarding_completed", true).apply()
                    isOnboardingCompleted = true
                    viewModel.scanLocalMedia(showIndicator = true)
                },
                initialDefaultMode = prefs.defaultLaunchMode,
                onSelectDefaultMode = { selectedMode ->
                    viewModel.updateDefaultLaunchMode(selectedMode)
                    if (selectedMode == "DISCOVER") {
                        viewModel.updateLastActiveAppMode("DISCOVER")
                        navStack = navStack.resetToRoot(com.emptysol.aeroplayer.ui.navigation.AeroRoute.DISCOVER)
                    } else if (selectedMode == "PLAYER") {
                        viewModel.updateLastActiveAppMode("PLAYER")
                        navStack = navStack.resetToRoot(com.emptysol.aeroplayer.ui.navigation.AeroRoute.MAIN)
                    }
                }
            )
        }
    }
}

@Composable
fun CrashFallbackScreen(
    crashLog: String,
    onDismiss: () -> Unit,
    onResetDatabase: () -> Unit
) {
    val context = LocalContext.current
    val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .systemBarsPadding()
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "!",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.Black,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Aero Player Error Fallback",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
                Text(
                    text = "The application caught an exception. Traceback details:",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Card(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
            )
        ) {
            Box(modifier = Modifier.fillMaxSize().padding(14.dp)) {
                androidx.compose.foundation.text.selection.SelectionContainer {
                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                        item {
                            Text(
                                text = crashLog,
                                fontSize = 11.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.error.copy(alpha = 0.9f)
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    clipboardManager.setText(androidx.compose.ui.text.AnnotatedString(crashLog))
                    android.widget.Toast.makeText(context, "Copied error log to clipboard!", android.widget.Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Copy Full Error Log", fontWeight = FontWeight.SemiBold)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onResetDatabase,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = MaterialTheme.colorScheme.error
                    )
                ) {
                    Text("Reset Database & Cache", fontSize = 12.sp)
                }

                Button(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                ) {
                    Text("Dismiss & Launch", fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
    }
}

