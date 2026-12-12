package com.khalodark.akfaaapp.backend.api.http

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.application.Application
import io.ktor.server.request.receive
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ProblemDetailsTest {

    @Serializable
    private data class Ping(val name: String)

    private val unexpected = IllegalStateException("boom: +962791234567 secret detail")
    private val reported = mutableListOf<Throwable>()

    private fun Application.testApp() {
        installRequestIds()
        installProblemDetails(onUnexpectedError = { cause, _ -> reported += cause })
        installJson()
        routing {
            get("/ok") { call.respondText("fine") }
            get("/conflict") { throw ProblemException(ProblemCode.IDEMPOTENCY_IN_PROGRESS, "try again later") }
            get("/crash") { throw unexpected }
            post("/ping") { call.respondText(call.receive<Ping>().name) }
        }
    }

    private suspend fun HttpResponse.problem(): JsonObject {
        assertEquals(ContentType("application", "problem+json"), contentType()?.withoutParameters())
        return Json.parseToJsonElement(bodyAsText()).jsonObject
    }

    private fun ApplicationTestBuilder.setUp() = application { testApp() }

    @Test
    fun `unknown routes return a not-found problem with the request ID`() = testApplication {
        setUp()

        val response = client.get("/nope") { header(REQUEST_ID_HEADER, "req-1") }
        val problem = response.problem()

        assertEquals(HttpStatusCode.NotFound, response.status)
        assertEquals("request.not_found", problem.string("code"))
        assertEquals(404, problem["status"]!!.jsonPrimitive.int)
        assertEquals("/problems/request.not_found", problem.string("type"))
        assertEquals("Not found", problem.string("title"))
        assertEquals("req-1", problem.string("requestId"))
    }

    @Test
    fun `a wrong method returns a method-not-allowed problem`() = testApplication {
        setUp()

        val response = client.post("/ok")

        assertEquals(HttpStatusCode.MethodNotAllowed, response.status)
        assertEquals("request.method_not_allowed", response.problem().string("code"))
    }

    @Test
    fun `a ProblemException becomes its problem with the detail`() = testApplication {
        setUp()

        val response = client.get("/conflict")
        val problem = response.problem()

        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals("request.idempotency_in_progress", problem.string("code"))
        assertEquals("try again later", problem.string("detail"))
    }

    @Test
    fun `a malformed JSON body returns a malformed-request problem`() = testApplication {
        setUp()

        val response = client.post("/ping") {
            contentType(ContentType.Application.Json)
            setBody("{ not json")
        }

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("request.malformed", response.problem().string("code"))
    }

    @Test
    fun `an unsupported content type returns an unsupported-media-type problem`() = testApplication {
        setUp()

        val response = client.post("/ping") {
            header(HttpHeaders.ContentType, ContentType.Text.Plain.toString())
            setBody("name")
        }

        assertTrue(reported.isEmpty(), reported.joinToString { it::class.qualifiedName + ": " + it.message })
        assertEquals(HttpStatusCode.UnsupportedMediaType, response.status)
        assertEquals("request.unsupported_media_type", response.problem().string("code"))
    }

    @Test
    fun `an unexpected error returns a generic problem, hides the cause and reports it`() = testApplication {
        setUp()

        val response = client.get("/crash")
        val body = response.bodyAsText()

        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertEquals("internal.unexpected", Json.parseToJsonElement(body).jsonObject.string("code"))
        assertFalse("boom" in body)
        // The whole number: "962" alone also turns up in random request IDs and made this test flaky.
        assertFalse("+962791234567" in body)
        assertFalse("secret detail" in body)
        // Coroutine stack-trace recovery may hand over a copy, so compare type and message.
        val cause = reported.single()
        assertEquals(unexpected::class, cause::class)
        assertEquals(unexpected.message, cause.message)
    }

    @Test
    fun `problem codes are stable`() {
        // Clients map these codes to localized messages. Renaming one is a breaking API change.
        assertEquals(
            mapOf(
                "request.malformed" to 400,
                "request.not_found" to 404,
                "request.method_not_allowed" to 405,
                "request.unsupported_media_type" to 415,
                "request.idempotency_key_invalid" to 400,
                "request.idempotency_key_reused" to 422,
                "request.idempotency_in_progress" to 409,
                "auth.phone_invalid" to 400,
                "auth.otp_too_soon" to 429,
                "auth.otp_rate_limited" to 429,
                "auth.otp_locked" to 429,
                "auth.otp_wrong" to 400,
                "auth.otp_expired" to 400,
                "auth.otp_not_found" to 400,
                "auth.app_not_allowed" to 403,
                "auth.refresh_invalid" to 401,
                "auth.unauthenticated" to 401,
                "account.blocked" to 403,
                "profile.name_invalid" to 422,
                "profile.terms_required" to 422,
                "request.forbidden" to 403,
                "request.reason_required" to 422,
                "job.invalid_transition" to 409,
                "job.cancel_window_closed" to 422,
                "job.proposal_too_soon" to 422,
                "job.own_proposal" to 422,
                "job.provider_unavailable" to 422,
                "job.category_not_offered" to 422,
                "job.booking_closed" to 422,
                "job.not_a_company" to 422,
                "job.worker_invalid" to 422,
                "job.worker_required" to 422,
                "job.location_required" to 422,
                "job.not_at_address" to 422,
                "job.not_home_too_early" to 422,
                "job.no_message_sent" to 422,
                "job.quote_not_increase" to 422,
                "job.amount_mismatch" to 422,
                "job.not_late_yet" to 422,
                "job.already_rated" to 422,
                "job.rating_invalid" to 422,
                "money.amount_invalid" to 422,
                "provider.status_invalid" to 422,
                "chat.message_invalid" to 422,
                "chat.media_invalid" to 422,
                "chat.message_id_taken" to 409,
                "discovery.radius_invalid" to 422,
                "service.unavailable" to 503,
                "internal.unexpected" to 500,
            ),
            ProblemCode.entries.associate { it.code to it.status.value },
        )
        assertTrue(ProblemCode.entries.all { it.title.isNotBlank() })
    }

    private fun JsonObject.string(key: String) = this[key]!!.jsonPrimitive.content
}
