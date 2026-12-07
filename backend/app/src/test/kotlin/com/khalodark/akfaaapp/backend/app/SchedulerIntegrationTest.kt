package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.application.scheduling.ScheduledJob
import com.khalodark.akfaaapp.backend.infrastructure.persistence.TestDatabase
import io.ktor.client.request.get
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class SchedulerIntegrationTest {

    @Test
    fun `when enabled, the app runs scheduled jobs under the database lock`() = TestDatabase.create().use { database ->
        val ran = CompletableDeferred<Instant>()
        val job = object : ScheduledJob {
            override val name = "integration-probe"

            override suspend fun run(now: Instant) {
                ran.complete(now)
            }
        }

        testApplication {
            application {
                module(
                    testAppConfig(database.settings, migrateOnStart = true, schedulerEnabled = true),
                    extraModules = listOf(module { single<ScheduledJob> { job } }),
                )
            }
            client.get("/health/live") // starts the application

            withTimeout(10.seconds) { ran.await() }
            assertEquals(true, ran.isCompleted)
        }
    }
}
