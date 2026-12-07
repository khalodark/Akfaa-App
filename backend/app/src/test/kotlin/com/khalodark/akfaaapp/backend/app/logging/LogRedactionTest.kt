package com.khalodark.akfaaapp.backend.app.logging

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.OutputStreamAppender
import com.khalodark.akfaaapp.backend.app.module
import com.khalodark.akfaaapp.backend.infrastructure.logging.RedactingJsonEncoder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.server.application.log
import io.ktor.server.response.respondText
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import io.ktor.server.request.receiveText
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Phase 2 acceptance criterion: phone numbers, tokens and OTPs never reach the logs. The request goes
 * through the real application module (request IDs, call logging, error handling) and the real JSON
 * encoder that logback.xml configures.
 */
class LogRedactionTest {

    private val phone = "+962791234517"
    private val otp = "482913"
    private val token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2lnbmF0dXJl"

    @Test
    fun `phone numbers, tokens and OTPs never reach the logs`() {
        val output = ByteArrayOutputStream()
        val context = LoggerFactory.getILoggerFactory() as LoggerContext
        val appender = OutputStreamAppender<ILoggingEvent>().apply {
            this.context = context
            encoder = RedactingJsonEncoder().apply { this.context = context; start() }
            outputStream = output
            start()
        }
        val root = context.getLogger(Logger.ROOT_LOGGER_NAME).apply { addAppender(appender) }

        try {
            testApplication {
                application {
                    module(com.khalodark.akfaaapp.backend.app.testAppConfig())
                    routing {
                        post("/test/otp") {
                            val body = call.receiveText()
                            call.application.log.info("OTP {} requested for {} with body {}", otp, phone, body)
                            throw IllegalStateException("SMS failed for $phone code=$otp")
                        }
                    }
                }

                client.post("/test/otp?phone=$phone") {
                    header(HttpHeaders.Authorization, "Bearer $token")
                    header("X-Request-Id", "redaction-test")
                    contentType(ContentType.Application.Json)
                    setBody("""{"phone":"$phone","code":"$otp","refreshToken":"$token"}""")
                }
                client.get("/unknown/$phone")
            }
        } finally {
            root.detachAppender(appender)
            appender.stop()
        }

        val logs = output.toString(Charsets.UTF_8)
        assertTrue(logs.isNotBlank(), "nothing was logged")
        listOf(phone, "791234517", otp, token, "eyJ").forEach { secret ->
            assertFalse(secret in logs, "leaked $secret in:\n$logs")
        }
        val lines = logs.trim().lines().map { Json.parseToJsonElement(it).jsonObject }
        assertTrue(lines.any { it["requestId"]?.jsonPrimitive?.content == "redaction-test" }, logs)
        assertTrue(lines.any { "POST /test/otp" in it["message"]!!.jsonPrimitive.content }, logs)
    }
}
