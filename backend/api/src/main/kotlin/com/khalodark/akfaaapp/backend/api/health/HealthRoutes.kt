package com.khalodark.akfaaapp.backend.api.health

import com.khalodark.akfaaapp.backend.application.health.ReadinessProbe
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respond
import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route
import kotlinx.serialization.Serializable

/** JSON body of `/health/ready`: overall status, build version and database and schema state. */
@Serializable
data class ReadinessReport(
    val status: String,
    val version: String,
    val database: String,
    val schemaVersion: String? = null,
    val expectedSchemaVersion: String? = null,
)

/**
 * Probes for the hosting platform (API.md, "System"). Not versioned and not public.
 * - Liveness checks no dependencies, so the platform restarts only a stuck process.
 * - Readiness checks the database and the schema version; 503 keeps traffic away.
 */
fun Route.healthRoutes(readinessProbe: ReadinessProbe, appVersion: String) {
    route("/health") {
        get("/live") {
            call.respondText("OK")
        }
        get("/ready") {
            val readiness = readinessProbe.check()
            val report = ReadinessReport(
                status = if (readiness.ready) UP else DOWN,
                version = appVersion,
                database = if (readiness.databaseReachable) UP else DOWN,
                schemaVersion = readiness.schemaVersion,
                expectedSchemaVersion = readiness.expectedSchemaVersion,
            )
            call.respond(if (readiness.ready) HttpStatusCode.OK else HttpStatusCode.ServiceUnavailable, report)
        }
    }
}

private const val UP = "UP"
private const val DOWN = "DOWN"
