package com.khalodark.akfaaapp.backend.api.http

import com.khalodark.akfaaapp.backend.application.idempotency.InMemoryIdempotencyStore
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.request.receiveText
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class IdempotencyTest {

    private val store = InMemoryIdempotencyStore()
    private val alice = UUID.fromString("00000000-0000-7000-8000-00000000a11c")
    private val bob = UUID.fromString("00000000-0000-7000-8000-000000000b0b")
    private var executions = 0
    private var failNext = false

    private fun ApplicationTestBuilder.setUp() = application {
        installRequestIds()
        installProblemDetails()
        installJson()
        routing {
            // Tests identify the caller with a header; Phase 3 takes it from the authenticated principal.
            idempotent(store, scope = { call -> call.request.headers["X-Test-User"]?.let(UUID::fromString) }) {
                post("/orders") {
                    executions++
                    if (failNext) {
                        failNext = false
                        error("database hiccup")
                    }
                    val body = call.receiveText()
                    call.respondText("""{"order":$executions,"echo":$body}""", ContentType.Application.Json, HttpStatusCode.Created)
                }
                get("/orders") { call.respondText("list ${++executions}") }
            }
        }
    }

    private suspend fun ApplicationTestBuilder.order(key: String?, body: String = """{"item":1}""", user: UUID? = alice) =
        client.post("/orders") {
            key?.let { header(IDEMPOTENCY_KEY_HEADER, it) }
            user?.let { header("X-Test-User", it.toString()) }
            contentType(ContentType.Application.Json)
            setBody(body)
        }

    private suspend fun HttpResponse.problemCode() =
        Regex("\"code\":\"([^\"]+)\"").find(bodyAsText())?.groupValues?.get(1)

    @Test
    fun `a repeated key replays the stored response without running the request again`() = testApplication {
        setUp()
        val key = UUID.randomUUID().toString()

        val first = order(key)
        val second = order(key)

        assertEquals(HttpStatusCode.Created, first.status)
        assertEquals(HttpStatusCode.Created, second.status)
        assertEquals(first.bodyAsText(), second.bodyAsText())
        assertEquals(ContentType.Application.Json, second.contentType()?.withoutParameters())
        assertEquals("true", second.headers[IDEMPOTENT_REPLAYED_HEADER])
        assertNull(first.headers[IDEMPOTENT_REPLAYED_HEADER])
        assertEquals(1, executions)
    }

    @Test
    fun `the same key with a different body is rejected`() = testApplication {
        setUp()
        val key = UUID.randomUUID().toString()
        order(key, body = """{"item":1}""")

        val response = order(key, body = """{"item":2}""")

        assertEquals(HttpStatusCode.UnprocessableEntity, response.status)
        assertEquals("request.idempotency_key_reused", response.problemCode())
        assertEquals(1, executions)
    }

    @Test
    fun `a key that is not a UUID is rejected before the request runs`() = testApplication {
        setUp()

        val response = order("not-a-uuid")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("request.idempotency_key_invalid", response.problemCode())
        assertEquals(0, executions)
    }

    @Test
    fun `requests without a key run every time`() = testApplication {
        setUp()

        order(null)
        order(null)

        assertEquals(2, executions)
    }

    @Test
    fun `keys are scoped per caller`() = testApplication {
        setUp()
        val key = UUID.randomUUID().toString()

        order(key, user = alice)
        val bobs = order(key, user = bob)

        assertEquals(HttpStatusCode.Created, bobs.status)
        assertNull(bobs.headers[IDEMPOTENT_REPLAYED_HEADER])
        assertEquals(2, executions)
    }

    @Test
    fun `a failed request is not stored, so a retry runs again`() = testApplication {
        setUp()
        val key = UUID.randomUUID().toString()
        failNext = true

        val failed = order(key)
        val retried = order(key)

        assertEquals(HttpStatusCode.InternalServerError, failed.status)
        assertEquals(HttpStatusCode.Created, retried.status)
        assertEquals(2, executions)
    }

    @Test
    fun `a key whose first request is still running gets a conflict`() = testApplication {
        setUp()
        val key = UUID.randomUUID()
        store.claim(alice, key, "another request in flight")

        val response = order(key.toString())

        assertEquals(HttpStatusCode.Conflict, response.status)
        assertEquals(0, executions)
    }

    @Test
    fun `safe methods ignore the key`() = testApplication {
        setUp()
        val key = UUID.randomUUID().toString()

        val first = client.get("/orders") { header(IDEMPOTENCY_KEY_HEADER, key); header("X-Test-User", alice.toString()) }
        val second = client.get("/orders") { header(IDEMPOTENCY_KEY_HEADER, key); header("X-Test-User", alice.toString()) }

        assertEquals("list 1", first.bodyAsText())
        assertEquals("list 2", second.bodyAsText())
    }
}
