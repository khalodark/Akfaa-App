package com.khalodark.akfaaapp.backend.api.health

import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.application.health.Readiness
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

class HealthRoutesTest {

    private var readiness = Readiness(databaseReachable = true, schemaVersion = "001", expectedSchemaVersion = "001")

    private fun ApplicationTestBuilder.setUp() = application {
        installProblemDetails()
        installJson()
        routing { healthRoutes(readinessProbe = { readiness }, appVersion = "1.2.3") }
    }

    @Test
    fun `liveness probe answers 200 OK`() = testApplication {
        setUp()

        val response = client.get("/health/live")

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("OK", response.bodyAsText())
    }

    @Test
    fun `liveness probe only answers GET`() = testApplication {
        setUp()

        assertEquals(HttpStatusCode.MethodNotAllowed, client.post("/health/live").status)
    }

    @Test
    fun `unknown paths are not found`() = testApplication {
        setUp()

        assertEquals(HttpStatusCode.NotFound, client.get("/health/unknown").status)
    }

    @Test
    fun `readiness reports UP with the build and schema versions`() = testApplication {
        setUp()

        val response = client.get("/health/ready")
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject

        assertEquals(HttpStatusCode.OK, response.status)
        assertEquals("UP", body["status"]!!.jsonPrimitive.content)
        assertEquals("UP", body["database"]!!.jsonPrimitive.content)
        assertEquals("001", body["schemaVersion"]!!.jsonPrimitive.content)
        assertEquals("1.2.3", body["version"]!!.jsonPrimitive.content)
    }

    @Test
    fun `readiness answers 503 when the database is down`() = testApplication {
        readiness = Readiness(databaseReachable = false, schemaVersion = null, expectedSchemaVersion = null)
        setUp()

        val response = client.get("/health/ready")
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("DOWN", body["status"]!!.jsonPrimitive.content)
        assertEquals("DOWN", body["database"]!!.jsonPrimitive.content)
    }

    @Test
    fun `readiness answers 503 while migrations are pending`() = testApplication {
        readiness = Readiness(databaseReachable = true, schemaVersion = "001", expectedSchemaVersion = "002")
        setUp()

        val response = client.get("/health/ready")
        val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject

        assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
        assertEquals("UP", body["database"]!!.jsonPrimitive.content)
        assertEquals("002", body["expectedSchemaVersion"]!!.jsonPrimitive.content)
    }
}
