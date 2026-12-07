package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.infrastructure.persistence.TestDatabase
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals

/** Phase 2 acceptance: /health/ready reports the database and migration status, against real PostGIS. */
class ReadinessIntegrationTest {

    @Test
    fun `a freshly migrated database makes the backend ready`() = TestDatabase.create().use { database ->
        testApplication {
            application { module(testAppConfig(database.settings, migrateOnStart = true)) }

            val response = client.get("/health/ready")
            val body = Json.parseToJsonElement(response.bodyAsText()).jsonObject

            assertEquals(HttpStatusCode.OK, response.status, body.toString())
            assertEquals("UP", body["database"]!!.jsonPrimitive.content)
            assertEquals(body["expectedSchemaVersion"], body["schemaVersion"])
        }
    }

    @Test
    fun `an unmigrated database keeps the backend out of traffic`() = TestDatabase.create().use { database ->
        testApplication {
            application { module(testAppConfig(database.settings, migrateOnStart = false)) }

            val response = client.get("/health/ready")

            assertEquals(HttpStatusCode.ServiceUnavailable, response.status)
            assertEquals("UP", Json.parseToJsonElement(response.bodyAsText()).jsonObject["database"]!!.jsonPrimitive.content)
        }
    }

    @Test
    fun `an unreachable database means not ready, but the process stays live`() = testApplication {
        application { module(testAppConfig()) }

        assertEquals(HttpStatusCode.ServiceUnavailable, client.get("/health/ready").status)
        assertEquals(HttpStatusCode.OK, client.get("/health/live").status)
    }
}
