package com.khalodark.akfaaapp.client.data.chat

import com.khalodark.akfaaapp.client.core.network.ApiClient
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.shareIn
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * [RealtimeChannel] over `WS /api/v1/realtime`. One socket is shared by every screen that listens,
 * closed a few seconds after the last one stops, and reopened after a drop with a growing wait.
 * Not covered by unit tests: Ktor's mock engine has no WebSocket support.
 */
class WebSocketRealtimeChannel(private val api: ApiClient, scope: CoroutineScope) : RealtimeChannel {

    private val shared = channelFlow {
        var wait = FIRST_RETRY
        while (true) {
            try {
                api.http.webSocket(api.realtimeUrl) {
                    for (frame in incoming) {
                        if (frame !is Frame.Text) continue
                        val event = parseRealtimeFrame(frame.readText()) ?: continue
                        if (event == RealtimeEvent.Connected) wait = FIRST_RETRY
                        send(event)
                    }
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // Offline or refused: wait and try again. The failure is not logged.
            }
            delay(wait)
            wait = (wait * 2).coerceAtMost(LAST_RETRY)
        }
    }.shareIn(scope, SharingStarted.WhileSubscribed(KEEP_OPEN.inWholeMilliseconds))

    override fun events(): Flow<RealtimeEvent> = shared

    private companion object {
        val FIRST_RETRY: Duration = 2.seconds
        val LAST_RETRY: Duration = 60.seconds
        val KEEP_OPEN: Duration = 5.seconds
    }
}
