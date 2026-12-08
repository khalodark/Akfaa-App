package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.app.config.AuthConfig
import com.khalodark.akfaaapp.backend.app.config.DatabaseConfig
import com.khalodark.akfaaapp.backend.app.config.Environment
import com.khalodark.akfaaapp.backend.app.config.HttpConfig
import com.khalodark.akfaaapp.backend.app.config.SchedulerConfig
import com.khalodark.akfaaapp.backend.app.config.SentryConfig
import com.khalodark.akfaaapp.backend.application.scheduling.Scheduler
import com.zaxxer.hikari.HikariConfig
import org.koin.dsl.module
import org.koin.test.verify.definition
import org.koin.test.verify.injectedParameters
import org.koin.test.verify.verify
import kotlin.test.Test

class BackendModulesTest {

    @Test
    fun `the backend dependency graph is complete`() {
        // Configuration values are passed in, the pool is built by DataSources.create from
        // DatabaseSettings, and the scheduler gets its jobs from getAll() and a logging callback;
        // none of these are single definitions in the graph.
        val configTypes = listOf(
            Environment::class, HttpConfig::class, DatabaseConfig::class, SentryConfig::class, SchedulerConfig::class,
            AuthConfig::class,
            HikariConfig::class,
        )

        module { includes(backendModules(testAppConfig())) }.verify(
            extraTypes = configTypes,
            injections = injectedParameters(definition<Scheduler>(List::class, Function2::class)),
        )
    }
}
