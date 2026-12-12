package com.khalodark.akfaaapp.backend.api.jobs

import com.khalodark.akfaaapp.backend.api.auth.ACCESS_TOKEN_AUTH
import com.khalodark.akfaaapp.backend.api.auth.requirePrincipal
import com.khalodark.akfaaapp.backend.api.http.ApiJson
import com.khalodark.akfaaapp.backend.api.http.ProblemCode
import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.jobs.JobOutcome
import com.khalodark.akfaaapp.backend.application.realtime.RealtimeEvent
import com.khalodark.akfaaapp.backend.application.realtime.RealtimeHub
import com.khalodark.akfaaapp.shared.apicontract.jobs.LocationDto
import com.khalodark.akfaaapp.shared.apicontract.realtime.RealtimeCommandDto
import com.khalodark.akfaaapp.shared.apicontract.realtime.RealtimeEventDto
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.websocket.WebSockets
import io.ktor.server.websocket.pingPeriod
import io.ktor.server.websocket.timeout
import io.ktor.server.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/** Client frames are small JSON commands; larger frames close the connection. */
private const val MAX_FRAME_BYTES = 16L * 1024

/** Installs WebSockets with pings, so dead mobile connections are noticed and dropped. */
fun Application.installRealtime() {
    install(WebSockets) {
        pingPeriod = 30.seconds
        timeout = 60.seconds
        maxFrameSize = MAX_FRAME_BYTES
    }
}

/**
 * `WS /api/v1/realtime` (API.md, ADR-013), signed in with the access token on the upgrade request.
 * Sends `ready`, then the caller's events; accepts `location.share` from the provider on the way.
 * Positions are forwarded only, never stored or logged.
 */
fun Route.realtimeRoutes(hub: RealtimeHub) {
    authenticate(ACCESS_TOKEN_AUTH) {
        webSocket("/api/v1/realtime") {
            val principal = call.requirePrincipal()
            val connection = hub.connect(principal)
            val showCommission = principal.app != ClientApp.CUSTOMER
            try {
                val writer = launch {
                    send(RealtimeEventDto(type = "ready"))
                    for (event in connection.events) send(event.toDto(showCommission))
                }
                for (frame in incoming) {
                    if (frame !is Frame.Text) continue
                    handle(hub, principal, frame.readText())?.let { send(RealtimeEventDto(type = "error", code = it.code)) }
                }
                writer.cancel()
            } finally {
                hub.disconnect(connection)
            }
        }
    }
}

/** Runs one client command; returns the problem to report, or null when it was accepted. */
private suspend fun handle(hub: RealtimeHub, principal: Principal, text: String): ProblemCode? {
    val command = runCatching { ApiJson.decodeFromString(RealtimeCommandDto.serializer(), text) }.getOrNull()
        ?.takeIf { it.type == "location.share" } ?: return ProblemCode.MALFORMED_REQUEST
    val target = runCatching { command.jobId.uuidField("jobId") to command.location.toGeoPoint() }.getOrNull()
        ?: return ProblemCode.MALFORMED_REQUEST
    return when (val outcome = hub.shareLocation(principal, target.first, target.second)) {
        is JobOutcome.Done -> null
        JobOutcome.NotFound -> ProblemCode.NOT_FOUND
        JobOutcome.Forbidden -> ProblemCode.REQUEST_FORBIDDEN
        is JobOutcome.Conflict -> ProblemCode.JOB_INVALID_TRANSITION
        is JobOutcome.Rejected -> outcome.rule.problem()
    }
}

private suspend fun WebSocketSession.send(event: RealtimeEventDto) =
    send(Frame.Text(ApiJson.encodeToString(RealtimeEventDto.serializer(), event)))

/** The wire form of a hub event; customers do not see the platform's commission. */
private fun RealtimeEvent.toDto(showCommission: Boolean): RealtimeEventDto = when (this) {
    is RealtimeEvent.JobUpdated -> RealtimeEventDto(type = "job.updated", job = job.toResponse(showCommission))
    is RealtimeEvent.MessageNew -> RealtimeEventDto(type = "message.new", message = message.toDto())
    is RealtimeEvent.LocationUpdate ->
        RealtimeEventDto(type = "location.update", jobId = jobId.toString(), location = LocationDto(location.latitude, location.longitude), at = at.toString())
}
