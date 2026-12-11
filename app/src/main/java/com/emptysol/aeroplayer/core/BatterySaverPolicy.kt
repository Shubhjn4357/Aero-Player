package com.emptysol.aeroplayer.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Concrete polling and telemetry intervals governed by Battery Saver Mode.
 * When Battery Saver is enabled, network monitoring updates and background
 * link-bonding / peer discovery polling run at significantly reduced cadence
 * to minimize mobile CPU wakeups and radio power drain.
 */
data class BatterySaverPollingIntervals(
    val batterySaverEnabled: Boolean,
    val networkMonitorIntervalMs: Long,
    val networkCallbackThrottleMs: Long,
    val backgroundBondingPollIntervalMs: Long,
    val foregroundServicePollIntervalMs: Long,
    val peerDiscoveryLowPeersIntervalMs: Long,
    val peerDiscoveryHealthyPeersIntervalMs: Long,
    val peerDialerLowPeersIntervalMs: Long,
    val peerDialerHealthyPeersIntervalMs: Long,
    val webSeedPollIntervalMs: Long,
    val progressReportIntervalMs: Long,
    val dbPersistIntervalMs: Long,
    val directDownloadActivePollIntervalMs: Long,
    val directDownloadIdlePollIntervalMs: Long,
    val vpnCounterUpdateStride: Long
)

/**
 * Application-wide Battery Saver state & polling interval controller.
 * Persists preference in SharedPreferences so background services (AeroVpnService,
 * TorrentDownloadService, TorrentEngineManager) and UI screens stay strictly in sync.
 */
object BatterySaverPolicy {

    private const val PREFS_NAME = "aero_battery_saver_prefs"
    private const val KEY_BATTERY_SAVER_ENABLED = "battery_saver_mode_enabled"

    val normalIntervals = BatterySaverPollingIntervals(
        batterySaverEnabled = false,
        networkMonitorIntervalMs = 5_000L,
        networkCallbackThrottleMs = 1_000L,
        backgroundBondingPollIntervalMs = 3_000L,
        foregroundServicePollIntervalMs = 1_500L,
        peerDiscoveryLowPeersIntervalMs = 10_000L,
        peerDiscoveryHealthyPeersIntervalMs = 28_000L,
        peerDialerLowPeersIntervalMs = 250L,
        peerDialerHealthyPeersIntervalMs = 700L,
        webSeedPollIntervalMs = 2_000L,
        progressReportIntervalMs = 1_000L,
        dbPersistIntervalMs = 6_000L,
        directDownloadActivePollIntervalMs = 1_200L,
        directDownloadIdlePollIntervalMs = 4_000L,
        vpnCounterUpdateStride = 5L
    )

    val batterySaverIntervals = BatterySaverPollingIntervals(
        batterySaverEnabled = true,
        networkMonitorIntervalMs = 20_000L,
        networkCallbackThrottleMs = 10_000L,
        backgroundBondingPollIntervalMs = 15_000L,
        foregroundServicePollIntervalMs = 5_000L,
        peerDiscoveryLowPeersIntervalMs = 30_000L,
        peerDiscoveryHealthyPeersIntervalMs = 75_000L,
        peerDialerLowPeersIntervalMs = 1_500L,
        peerDialerHealthyPeersIntervalMs = 3_000L,
        webSeedPollIntervalMs = 8_000L,
        progressReportIntervalMs = 3_000L,
        dbPersistIntervalMs = 15_000L,
        directDownloadActivePollIntervalMs = 4_000L,
        directDownloadIdlePollIntervalMs = 15_000L,
        vpnCounterUpdateStride = 25L
    )

    private val _isEnabledFlow = MutableStateFlow(false)
    val isEnabledFlow: StateFlow<Boolean> = _isEnabledFlow.asStateFlow()

    val isEnabled: Boolean
        get() = _isEnabledFlow.value

    fun init(context: Context): Boolean {
        val saved = try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getBoolean(KEY_BATTERY_SAVER_ENABLED, false)
        } catch (_: Throwable) {
            false
        }
        _isEnabledFlow.value = saved
        return saved
    }

    fun setEnabled(context: Context, enabled: Boolean) {
        _isEnabledFlow.value = enabled
        try {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putBoolean(KEY_BATTERY_SAVER_ENABLED, enabled)
                .apply()
        } catch (_: Throwable) {
        }
    }

    fun currentIntervals(enabled: Boolean = isEnabled): BatterySaverPollingIntervals {
        return if (enabled) batterySaverIntervals else normalIntervals
    }

    fun formatIntervalSeconds(ms: Long): String {
        return if (ms >= 1_000L && ms % 1_000L == 0L) {
            "${ms / 1_000L}s"
        } else {
            val sec = ms / 1000.0
            String.format(java.util.Locale.US, "%.1fs", sec)
        }
    }
}
