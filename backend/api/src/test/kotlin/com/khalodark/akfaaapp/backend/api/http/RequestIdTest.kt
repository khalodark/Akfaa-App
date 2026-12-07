package com.khalodark.akfaaapp.backend.api.http

import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.server.application.Application
import io.ktor.server.plugins.callid.callId
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class RequestIdTest {

    private fun Application.echoApp() {
        installRequestIds()
        routing { get("/echo") { call.respondText(call.callId.orEmpty()) } }
    }

    @Test
    fun `a valid client request ID is kept and echoed back`() = testApplication {
        application { echoApp() }

        val response = client.get("/echo") { header(REQUEST_ID_HEADER, "client-abc_123.4") }

        assertEquals("client-abc_123.4", response.headers[REQUEST_ID_HEADER])
        assertEquals("client-abc_123.4", response.bodyAsText())
    }

    @Test
    fun `a request without an ID gets a generated one`() = testApplication {
        application { echoApp() }

        val first = client.get("/echo").headers[REQUEST_ID_HEADER]
        val second = client.get("/echo").headers[REQUEST_ID_HEADER]

        assertNotNull(first)
        assertNotNull(second)
        assertNotEquals(first, second)
    }

    @Test
    fun `an unsafe or oversized client ID is replaced, so it cannot inject into logs`() = testApplication {
        application { echoApp() }

        listOf("bad id with spaces", "x".repeat(65), "line\\nbreak", "<script>").forEach { unsafe ->
            val echoed = client.get("/echo") { header(REQUEST_ID_HEADER, unsafe) }.headers[REQUEST_ID_HEADER]

            assertNotNull(echoed)
            assertNotEquals(unsafe, echoed)
            assertTrue(REQUEST_ID_PATTERN.matches(echoed))
        }
    }
}
