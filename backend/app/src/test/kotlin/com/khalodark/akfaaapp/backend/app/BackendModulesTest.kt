package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.app.config.DatabaseConfig
import com.khalodark.akfaaapp.backend.app.config.Environment
import com.khalodark.akfaaapp.backend.app.config.HttpConfig
import com.khalodark.akfaaapp.backend.app.config.SchedulerConfig
import com.khalodark.akfaaapp.backend.app.config.SentryConfig
import com.zaxxer.hikari.HikariConfig
import org.koin.dsl.module
import org.koin.test.verify.verify
import kotlin.test.Test

class BackendModulesTest {

    @Test
    fun `the backend dependency graph is complete`() {
        // Configuration values are passed in, and the pool is built by DataSources.create from
        // DatabaseSettings; none of these are resolved from the graph.
        val configTypes = listOf(
            Environment::class, HttpConfig::class, DatabaseConfig::class, SentryConfig::class, SchedulerConfig::class,
            HikariConfig::class,
        )

        module { includes(backendModules(testAppConfig())) }.verify(extraTypes = configTypes)
    }
}
