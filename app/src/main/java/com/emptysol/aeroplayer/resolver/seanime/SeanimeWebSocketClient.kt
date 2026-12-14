package com.emptysol.aeroplayer.resolver.seanime

import com.emptysol.aeroplayer.core.security.SourceUrlValidator
import com.emptysol.aeroplayer.resolver.SelfHostedServerClient
import com.emptysol.aeroplayer.resolver.SelfHostedServerConfig
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener

/**
 * Live WebSocket client for Seanime's `/events` stream.
 * Translates `seanime-web/src/app/websocket-provider.tsx` into reactive Kotlin flows.
 */
data class SeanimeLiveHubState(
    val connected: Boolean = false,
    val scanProgressPercent: Int? = null,
    val scanStatusText: String = "",
    val activeTorrentCount: Int = 0,
    val liveStreamMessage: String = "",
    val watchPartyState: SeanimeNakamaWatchPartyState = SeanimeNakamaWatchPartyState(),
    val chatMessages: List<SeanimeNakamaChatMessage> = emptyList(),
    val latestToast: String? = null
)

class SeanimeWebSocketClient(
    private val httpClient: OkHttpClient = SelfHostedServerClient.defaultHttpClient()
) {
    private var activeSocket: WebSocket? = null
    private var connectedServerId: String? = null

    private val _liveState = MutableStateFlow(SeanimeLiveHubState())
    val liveState: StateFlow<SeanimeLiveHubState> = _liveState.asStateFlow()

    private val _events = MutableSharedFlow<SeanimeServerEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<SeanimeServerEvent> = _events.asSharedFlow()

    fun connect(config: SelfHostedServerConfig) {
        val validation = SourceUrlValidator.validateSelfHostedServerUrl(config.baseUrl)
        val base = validation.normalizedUrl?.trimEnd('/') ?: return
        if (connectedServerId == config.id && activeSocket != null) return

        disconnect()
        connectedServerId = config.id

        val wsUrl = when {
            base.startsWith("https://", ignoreCase = true) -> "wss://${base.removePrefix("https://")}/events"
            base.startsWith("http://", ignoreCase = true) -> "ws://${base.removePrefix("http://")}/events"
            else -> return
        }

        val headers = SelfHostedServerClient.buildSeanimeHeaders(config)
        val req = Request.Builder()
            .url(wsUrl)
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .build()

        activeSocket = httpClient.newWebSocket(req, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                _liveState.value = _liveState.value.copy(connected = true)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val event = SeanimeStreamingAndEventParsers.parseWebSocketEventJson(text) ?: return
                _events.tryEmit(event)
                applyEvent(event)
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                _liveState.value = _liveState.value.copy(connected = false)
                if (activeSocket === webSocket) activeSocket = null
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                _liveState.value = _liveState.value.copy(connected = false)
                if (activeSocket === webSocket) activeSocket = null
            }
        })
    }

    fun disconnect() {
        activeSocket?.close(1000, "Closed by client")
        activeSocket = null
        connectedServerId = null
        _liveState.value = SeanimeLiveHubState(connected = false)
    }

    internal fun applyEvent(event: SeanimeServerEvent) {
        val cur = _liveState.value
        _liveState.value = when (event) {
            is SeanimeServerEvent.ScanProgress -> cur.copy(
                scanProgressPercent = event.percentage.coerceIn(0, 100),
                scanStatusText = event.message
            )
            is SeanimeServerEvent.ScanStatus -> cur.copy(
                scanStatusText = event.status,
                scanProgressPercent = if (event.status.contains("done", ignoreCase = true)) null else cur.scanProgressPercent
            )
            is SeanimeServerEvent.ActiveTorrentCount -> cur.copy(activeTorrentCount = event.count)
            is SeanimeServerEvent.StreamStatus -> cur.copy(
                liveStreamMessage = "${event.source}: ${event.message}"
            )
            is SeanimeServerEvent.ToastMessage -> cur.copy(latestToast = event.message)
            is SeanimeServerEvent.WatchPartyUpdated -> cur.copy(watchPartyState = event.state)
            is SeanimeServerEvent.WatchPartyChat -> cur.copy(
                chatMessages = (cur.chatMessages + event.chat).takeLast(50)
            )
            is SeanimeServerEvent.GenericEvent -> cur
        }
    }
}
