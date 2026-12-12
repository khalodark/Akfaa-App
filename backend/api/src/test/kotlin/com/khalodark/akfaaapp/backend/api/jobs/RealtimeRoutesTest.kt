package com.khalodark.akfaaapp.backend.api.jobs

import com.khalodark.akfaaapp.backend.api.auth.JwtAccessTokens
import com.khalodark.akfaaapp.backend.api.auth.JwtKeys
import com.khalodark.akfaaapp.backend.api.auth.installAccessTokenAuthentication
import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.api.http.installRequestIds
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.idempotency.InMemoryIdempotencyStore
import com.khalodark.akfaaapp.backend.application.jobs.JobWorld
import com.khalodark.akfaaapp.backend.application.jobs.ProviderAccount
import com.khalodark.akfaaapp.backend.application.jobs.ProviderStatus
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import com.khalodark.akfaaapp.backend.application.jobs.AcceptProposal
import com.khalodark.akfaaapp.backend.application.jobs.FieldEvent
import com.khalodark.akfaaapp.backend.application.jobs.FieldEventType
import com.khalodark.akfaaapp.backend.application.jobs.Job
import com.khalodark.akfaaapp.backend.application.jobs.JobDeps
import com.khalodark.akfaaapp.backend.application.jobs.JobOutcome
import com.khalodark.akfaaapp.backend.application.jobs.RecordJobEvent
import com.khalodark.akfaaapp.backend.application.jobs.RequestVisit
import com.khalodark.akfaaapp.backend.application.jobs.VisitRequest
import com.khalodark.akfaaapp.backend.application.realtime.RealtimeHub
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import kotlin.time.Duration.Companion.seconds

/** The realtime WebSocket: sign-in on upgrade, the events each caller receives and live location sharing. */
class RealtimeRoutesTest {
    private val world = JobWorld()
    private val jwt = JwtAccessTokens(JwtKeys.generate("test"), 3650.days)
    private val hub = RealtimeHub(world.jobs, world.providers, world.clock)
    private val deps = JobDeps(
        world.deps.transactor, world.jobs, world.proposals, world.quotes, world.ledger, world.lateChecks, world.disputes,
        world.ratings, world.providers, world.deps.settings, hub, world.audit, world.messages, world.clock,
    )

    private fun realtimeTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            installRequestIds()
            installProblemDetails()
            installJson()
            installRealtime()
            installAccessTokenAuthentication(jwt, world.clock)
            routing { realtimeRoutes(hub) }
        }
        block()
    }

    private suspend fun ApplicationTestBuilder.connect(who: Principal, block: suspend DefaultClientWebSocketSession.() -> Unit) {
        val ws = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
        ws.webSocket("/api/v1/realtime", request = {
            bearerAuth(jwt.issue(who, world.clock.now()).value)
            header("X-App", who.app.name.lowercase())
        }) {
            assertEquals("ready", next().string("type"))
            block()
        }
    }

    private suspend fun DefaultClientWebSocketSession.next(): JsonObject = withTimeout(5.seconds) {
        val frame = incoming.receive() as Frame.Text
        Json.parseToJsonElement(frame.readText()).jsonObject
    }

    private fun JsonObject.string(name: String) = this[name]!!.jsonPrimitive.content

    private suspend fun requested(): Job {
        val request = VisitRequest(world.freelancer.id, world.category, "Jubeiha", world.home, null, world.clock.now() + 1.days)
        return (RequestVisit(deps)(world.customer, request) as JobOutcome.Done).value
    }

    @Test
    fun `a signed-in customer receives updates on their job without the commission`() = realtimeTest {
        connect(world.customer) {
            val job = requested()
            assertEquals("REQUESTED", next()["job"]!!.jsonObject.string("status"))
            AcceptProposal(deps)(world.freelancerOwner, job.id, world.proposals.pending(job.id)!!.id)
            val scheduled = next()["job"]!!.jsonObject
            assertEquals("SCHEDULED", scheduled.string("status"))
            assertNull(scheduled["commission"])
        }
    }

    @Test
    fun `the provider shares live location with the customer and bad commands get an error frame`() = realtimeTest {
        val job = requested()
        AcceptProposal(deps)(world.freelancerOwner, job.id, world.proposals.pending(job.id)!!.id)
        world.clock.advanceBy(1.days)
        RecordJobEvent(deps)(world.freelancerOwner, job.id, FieldEvent(FieldEventType.ON_THE_WAY, world.clock.now(), null))

        connect(world.customer) {
            val customer = this
            connect(world.freelancerOwner) {
                send(Frame.Text("""{"type":"location.share","jobId":"${job.id}","location":{"lat":31.97,"lng":35.87}}"""))
                val live = customer.next()
                assertEquals("location.update", live.string("type"))
                assertEquals(31.97, live["location"]!!.jsonObject.string("lat").toDouble())

                send(Frame.Text("not json"))
                assertEquals("request.malformed", next().string("code"))
                send(Frame.Text("""{"type":"location.share","jobId":"${Uuid.generateV7()}","location":{"lat":31.97,"lng":35.87}}"""))
                assertEquals("request.not_found", next().string("code"))
            }
            send(Frame.Text("""{"type":"location.share","jobId":"${job.id}","location":{"lat":31.97,"lng":35.87}}"""))
            assertEquals("request.forbidden", next().string("code"))
        }
    }

    @Test
    fun `the upgrade needs a valid access token`() = realtimeTest {
        val ws = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
        val failure = runCatching { ws.webSocket("/api/v1/realtime") { } }.exceptionOrNull()
        assertTrue(failure != null, "the upgrade must fail without a token")
        val forged = runCatching {
            ws.webSocket("/api/v1/realtime", request = { bearerAuth("not-a-token"); header("X-App", "customer") }) { }
        }.exceptionOrNull()
        assertTrue(forged != null, "the upgrade must fail with an invalid token")
    }
}
