package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.api.http.installCallLogging
import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.api.http.installRequestIds
import com.khalodark.akfaaapp.backend.app.config.AppConfig
import io.ktor.server.application.Application
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.routing

fun main() {
    val config = AppConfig.from(ApplicationConfig("application.conf"))
    embeddedServer(Netty, port = config.http.port, module = Application::module).start(wait = true)
}

fun Application.module() {
    installRequestIds()
    installCallLogging()
    installProblemDetails()
    installJson()
    routing {
        healthRoutes()
    }
}
