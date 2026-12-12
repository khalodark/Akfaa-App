package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.api.jobs.installRealtime
import com.khalodark.akfaaapp.backend.api.jobs.realtimeRoutes
import com.khalodark.akfaaapp.backend.api.catalog.catalogRoutes
import com.khalodark.akfaaapp.backend.api.catalog.discoveryRoutes
import com.khalodark.akfaaapp.backend.api.jobs.chatRoutes
import com.khalodark.akfaaapp.backend.api.jobs.jobRoutes
import com.khalodark.akfaaapp.backend.api.auth.authRoutes
import com.khalodark.akfaaapp.backend.api.auth.devOtpRoutes
import com.khalodark.akfaaapp.backend.api.auth.installAccessTokenAuthentication
import com.khalodark.akfaaapp.backend.api.health.healthRoutes
import com.khalodark.akfaaapp.backend.api.http.installCallLogging
import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.api.http.installRequestIds
import com.khalodark.akfaaapp.backend.app.config.AppConfig
import com.khalodark.akfaaapp.backend.app.config.DatabaseConfig
import com.khalodark.akfaaapp.backend.app.config.Environment
import com.khalodark.akfaaapp.backend.application.errors.ErrorReporter
import com.khalodark.akfaaapp.backend.application.scheduling.Scheduler
import com.khalodark.akfaaapp.backend.infrastructure.persistence.DataSources
import com.khalodark.akfaaapp.backend.infrastructure.persistence.DatabaseSettings
import com.khalodark.akfaaapp.backend.infrastructure.persistence.Migrations
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.config.ApplicationConfig
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import io.ktor.server.routing.routing
import org.koin.core.module.Module
import org.koin.ktor.ext.get
import org.koin.ktor.plugin.KoinIsolated
import kotlin.time.Duration.Companion.seconds

/**
 * `run` starts the server. `run --args=migrate` applies the database migrations and exits; deployments
 * run it as a one-off step before the new version takes traffic (docs/CI_CD.md).
 */
fun main(args: Array<String>) {
    val source = ApplicationConfig("application.conf")
    if (args.firstOrNull() == "migrate") {
        migrate(AppConfig.migrationDatabase(source))
        return
    }
    val config = AppConfig.from(source)
    embeddedServer(Netty, port = config.http.port) { module(config) }.start(wait = true)
}

/** [extraModules] lets tests add or override definitions, for example scheduled jobs. */
fun Application.module(config: AppConfig, extraModules: List<Module> = emptyList()) {
    install(KoinIsolated) { modules(backendModules(config) + extraModules) }
    installRequestIds()
    installCallLogging()
    val errorReporter = get<ErrorReporter>()
    installProblemDetails(onUnexpectedError = errorReporter::report)
    installJson()
    installRealtime()
    installAccessTokenAuthentication(tokens = get(), clock = get())
    if (config.auth.otpDemoCode != null) {
        // Loud on purpose: every account can be signed in to with the shared demo code (ADR-019).
        log.warn("OTP demo mode is ON: sign-in codes are not random and no SMS is sent. Never use this with real users.")
    }

    if (config.database.migrateOnStart) {
        get<Migrations>().migrate()
    }

    if (config.scheduler.enabled) {
        // Runs in the application's scope, so it stops when the server stops.
        get<Scheduler>().start(this, config.scheduler.intervalSeconds.seconds)
    }

    routing {
        healthRoutes(readinessProbe = get(), appVersion = config.version)
        authRoutes(get())
        catalogRoutes(get())
        discoveryRoutes(get())
        jobRoutes(get())
        chatRoutes(get())
        realtimeRoutes(get())
        // Reads codes without SMS; never installed outside development.
        if (config.environment == Environment.DEVELOPMENT) devOtpRoutes(get())
    }
}

private fun migrate(database: DatabaseConfig) {
    val settings = with(database) { DatabaseSettings(url, user, password, maxPoolSize) }
    DataSources.create(settings).use { dataSource ->
        val applied = Migrations(dataSource).migrate()
        println("Applied $applied migration(s).")
    }
}
