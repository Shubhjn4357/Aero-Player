package com.emptysol.aeroplayer

import android.content.Context
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.emptysol.aeroplayer.core.BatterySaverPolicy
import com.emptysol.aeroplayer.ui.components.BatterySaverModeCard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class BatterySaverPolicyTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        BatterySaverPolicy.setEnabled(context, false)
    }

    @Test
    fun `battery saver persists preference and reduces monitoring and bonding polling frequency`() {
        assertFalse(BatterySaverPolicy.init(context))
        val normal = BatterySaverPolicy.currentIntervals()
        assertFalse(normal.batterySaverEnabled)

        BatterySaverPolicy.setEnabled(context, true)
        assertTrue(BatterySaverPolicy.isEnabled)
        assertTrue(BatterySaverPolicy.isEnabledFlow.value)
        assertTrue(BatterySaverPolicy.init(context))

        val saver = BatterySaverPolicy.currentIntervals()
        assertTrue(saver.batterySaverEnabled)

        // Network monitoring updates must be strictly less frequent in Battery Saver mode
        assertTrue(saver.networkMonitorIntervalMs > normal.networkMonitorIntervalMs)
        assertTrue(saver.networkCallbackThrottleMs > normal.networkCallbackThrottleMs)
        assertTrue(saver.foregroundServicePollIntervalMs > normal.foregroundServicePollIntervalMs)
        assertTrue(saver.directDownloadActivePollIntervalMs > normal.directDownloadActivePollIntervalMs)
        assertTrue(saver.directDownloadIdlePollIntervalMs > normal.directDownloadIdlePollIntervalMs)
        assertTrue(saver.vpnCounterUpdateStride > normal.vpnCounterUpdateStride)

        // Background bonding & peer discovery polling must be strictly less frequent in Battery Saver mode
        assertTrue(saver.backgroundBondingPollIntervalMs > normal.backgroundBondingPollIntervalMs)
        assertTrue(saver.peerDiscoveryLowPeersIntervalMs > normal.peerDiscoveryLowPeersIntervalMs)
        assertTrue(saver.peerDiscoveryHealthyPeersIntervalMs > normal.peerDiscoveryHealthyPeersIntervalMs)
        assertTrue(saver.peerDialerLowPeersIntervalMs > normal.peerDialerLowPeersIntervalMs)
        assertTrue(saver.peerDialerHealthyPeersIntervalMs > normal.peerDialerHealthyPeersIntervalMs)
        assertTrue(saver.webSeedPollIntervalMs > normal.webSeedPollIntervalMs)
        assertTrue(saver.progressReportIntervalMs > normal.progressReportIntervalMs)
        assertTrue(saver.dbPersistIntervalMs > normal.dbPersistIntervalMs)

        assertEquals("5s", BatterySaverPolicy.formatIntervalSeconds(normal.networkMonitorIntervalMs))
        assertEquals("20s", BatterySaverPolicy.formatIntervalSeconds(saver.networkMonitorIntervalMs))
        assertEquals("3s", BatterySaverPolicy.formatIntervalSeconds(normal.backgroundBondingPollIntervalMs))
        assertEquals("15s", BatterySaverPolicy.formatIntervalSeconds(saver.backgroundBondingPollIntervalMs))
    }

    @Test
    fun `battery saver toggle card updates switch state and live interval badges`() {
        var enabledState by mutableStateOf(false)

        composeRule.setContent {
            MaterialTheme {
                BatterySaverModeCard(
                    enabled = enabledState,
                    onToggle = { enabledState = it },
                    bondingSummary = "Bonded (Wi-Fi + VPN)"
                )
            }
        }

        composeRule.waitForIdle()
        composeRule.onNodeWithTag("battery_saver_mode_switch").assertIsDisplayed().assertIsOff()
        composeRule.onNodeWithText("Monitor: 5s").assertIsDisplayed()
        composeRule.onNodeWithText("Bonding: 3s").assertIsDisplayed()

        composeRule.onNodeWithTag("battery_saver_mode_switch").performClick()
        composeRule.waitForIdle()

        assertTrue(enabledState)
        composeRule.onNodeWithTag("battery_saver_mode_switch").assertIsOn()
        composeRule.onNodeWithText("Monitor: 20s").assertIsDisplayed()
        composeRule.onNodeWithText("Bonding: 15s").assertIsDisplayed()
    }
}
