package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.application.errors.ErrorReporter
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import io.ktor.server.testing.testApplication
import org.koin.dsl.module
import kotlin.test.Test
import kotlin.test.assertEquals

class ErrorReportingIntegrationTest {

    @Test
    fun `unexpected errors are reported with the request ID`() = testApplication {
        val reported = mutableListOf<Pair<String?, String?>>()
        application {
            module(
                testAppConfig(),
                extraModules = listOf(module { single<ErrorReporter> { ErrorReporter { e, id -> reported += e.message to id } } }),
            )
            routing { get("/test/crash") { error("kaboom") } }
        }

        val response = client.get("/test/crash") { header("X-Request-Id", "req-99") }

        assertEquals(HttpStatusCode.InternalServerError, response.status)
        assertEquals(listOf<Pair<String?, String?>>("kaboom" to "req-99"), reported)
    }

}
