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
import com.khalodark.akfaaapp.backend.application.jobs.JobOutcome
import com.khalodark.akfaaapp.backend.application.jobs.RequestVisit
import com.khalodark.akfaaapp.backend.application.jobs.VisitRequest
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

/** Chat and media routes over in-memory use cases: shapes, problem codes and who may write or read. */
class ChatRoutesTest {
    private val world = JobWorld()
    private val jwt = JwtAccessTokens(JwtKeys.generate("test"), 3650.days)
    private val chat = ChatEndpoints.create(world.chatDeps)

    private fun routesTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            installRequestIds()
            installProblemDetails()
            installJson()
            installAccessTokenAuthentication(jwt, world.clock)
            routing { chatRoutes(chat) }
        }
        block()
    }

    private suspend fun ApplicationTestBuilder.call(method: HttpMethod, path: String, who: Principal, body: String? = null): HttpResponse =
        client.request(path) {
            this.method = method
            bearerAuth(jwt.issue(who, world.clock.now()).value)
            header("X-App", who.app.name.lowercase())
            body?.let {
                contentType(ContentType.Application.Json)
                setBody(it)
            }
        }

    private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject
    private fun JsonObject.string(name: String) = this[name]!!.jsonPrimitive.content

    private suspend fun job(): String {
        val request = VisitRequest(world.freelancer.id, world.category, "Sweifieh", world.home, null, world.clock.now() + 2.days)
        return (RequestVisit(world.deps)(world.customer, request) as JobOutcome.Done).value.id.toString()
    }

    private fun text(id: Uuid, body: String) = """{"id":"$id","kind":"TEXT","body":"$body"}"""

    @Test
    fun `customer and provider chat over HTTP and admins read the chat`() = routesTest {
        val id = job()
        val first = Uuid.generateV7()
        val sent = call(HttpMethod.Post, "/api/v1/jobs/$id/messages", world.customer, text(first, "Hello"))
        assertEquals(HttpStatusCode.OK, sent.status, sent.bodyAsText())
        assertEquals("CUSTOMER", sent.json().string("senderRole"))
        assertEquals(HttpStatusCode.OK, call(HttpMethod.Post, "/api/v1/jobs/$id/messages", world.customer, text(first, "Hello")).status, "a resend is a replay")
        call(HttpMethod.Post, "/api/v1/jobs/$id/messages", world.freelancerOwner, text(Uuid.generateV7(), "Hi"))

        val page = call(HttpMethod.Get, "/api/v1/jobs/$id/messages?limit=1", world.admin).json()
        assertEquals(listOf("Hello"), page["items"]!!.jsonArray.map { it.jsonObject.string("body") })
        val next = call(HttpMethod.Get, "/api/v1/jobs/$id/messages?after=${page.string("nextCursor")}", world.freelancerOwner).json()
        assertEquals(listOf("Hi"), next["items"]!!.jsonArray.map { it.jsonObject.string("body") })
        assertNull(next["nextCursor"])
    }

    @Test
    fun `chat problems answer with stable codes`() = routesTest {
        val id = job()
        val taken = Uuid.generateV7()
        call(HttpMethod.Post, "/api/v1/jobs/$id/messages", world.customer, text(taken, "Hello"))
        val cases = listOf(
            Triple(world.freelancerOwner, text(taken, "Mine"), "chat.message_id_taken" to 409),
            Triple(world.customer, text(Uuid.generateV7(), " "), "chat.message_invalid" to 422),
            Triple(world.customer, """{"id":"${Uuid.generateV7()}","kind":"IMAGE","blobKey":"chat/x/y"}""", "chat.media_invalid" to 422),
            Triple(world.customer, """{"id":"not-a-uuid","kind":"TEXT","body":"x"}""", "request.malformed" to 400),
            Triple(world.admin, text(Uuid.generateV7(), "x"), "request.forbidden" to 403),
            Triple(world.otherCustomer, text(Uuid.generateV7(), "x"), "request.not_found" to 404),
        )
        cases.forEach { (who, body, expected) ->
            val response = call(HttpMethod.Post, "/api/v1/jobs/$id/messages", who, body)
            assertEquals(expected, response.json().string("code") to response.status.value, body)
        }
        assertEquals(HttpStatusCode.NotFound, call(HttpMethod.Get, "/api/v1/jobs/${Uuid.generateV7()}/messages", world.customer).status)
    }

    @Test
    fun `an upload slot is handed out within the limits`() = routesTest {
        val slot = call(HttpMethod.Post, "/api/v1/media", world.customer, """{"purpose":"CHAT_IMAGE","mime":"image/jpeg","bytes":250000}""")
        assertEquals(HttpStatusCode.Created, slot.status, slot.bodyAsText())
        val json = slot.json()
        assertEquals("PUT", json.string("method"))
        assertEquals("image/jpeg", json["headers"]!!.jsonObject.string("Content-Type"))
        assertTrue(json.string("blobKey").startsWith("chat/"))
        val tooBig = call(HttpMethod.Post, "/api/v1/media", world.customer, """{"purpose":"CHAT_IMAGE","mime":"image/jpeg","bytes":10000001}""")
        assertEquals("chat.media_invalid", tooBig.json().string("code"))
    }
}
