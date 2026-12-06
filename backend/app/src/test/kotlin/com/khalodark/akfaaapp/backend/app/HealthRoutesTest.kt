package com.khalodark.akfaaapp.backend.app

import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlin.test.Test
import kotlin.test.assertEquals

class HealthRoutesTest {

    @Test
    fun `liveness probe answers 200 OK`() = testApplication {
        application { module() }

        val response = client.get("/health/live")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("OK", response.bodyAsText())
    }

    @Test
    fun `liveness probe only answers GET`() = testApplication {
        application { module() }

        val response = client.post("/health/live")

        assertEquals(HttpStatusCode.MethodNotAllowed, response.status)
    }

    @Test
    fun `unknown paths are not found`() = testApplication {
        application { module() }

        assertEquals(HttpStatusCode.NotFound, client.get("/health/unknown").status)
    }
}
