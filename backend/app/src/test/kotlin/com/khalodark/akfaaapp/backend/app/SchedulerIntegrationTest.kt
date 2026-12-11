package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.application.scheduling.ScheduledJob
import com.khalodark.akfaaapp.backend.infrastructure.persistence.TestDatabase
import io.ktor.client.request.get
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeout
import org.koin.dsl.module
import kotlin.test.Test
import org.koin.ktor.ext.getKoin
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

    @Test
    fun `the scheduler runs the job workflow schedules and the retention purge`() = TestDatabase.create().use { database ->
        var names = emptyList<String>()
        testApplication {
            application {
                module(testAppConfig(database.settings, migrateOnStart = true))
                names = getKoin().getAll<ScheduledJob>().map { it.name }.sorted()
            }
            client.get("/health/live")
        }
        assertEquals(
            listOf("jobs.auto_confirm_payments", "jobs.commission_notices", "jobs.expire_proposals", "jobs.late_checks", "jobs.reminders", "retention.purge"),
            names,
        )
    }
}
