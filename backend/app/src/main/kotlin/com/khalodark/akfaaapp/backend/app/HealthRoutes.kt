package com.khalodark.akfaaapp.backend.app

import io.ktor.server.response.respondText
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route

/**
 * Liveness: the process is up and serving HTTP. It checks no dependencies, so the platform restarts
 * only a stuck process. Readiness (database and migrations) arrives with Phase 2 at /health/ready.
 */
fun Route.healthRoutes() {
    route("/health") {
        get("/live") {
            call.respondText("OK")
        }
    }
}
