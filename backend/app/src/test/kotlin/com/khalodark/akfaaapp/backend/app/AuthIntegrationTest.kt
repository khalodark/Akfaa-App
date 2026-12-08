package com.khalodark.akfaaapp.backend.app

import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.core.OutputStreamAppender
import com.khalodark.akfaaapp.backend.app.config.AuthConfig
import com.khalodark.akfaaapp.backend.app.config.Environment
import com.khalodark.akfaaapp.backend.infrastructure.logging.RedactingJsonEncoder
import com.khalodark.akfaaapp.backend.infrastructure.persistence.TestDatabase
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.slf4j.Logger
import org.slf4j.LoggerFactory
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Phase 3 acceptance: a phone signs in with an OTP, uses and refreshes its tokens and signs out, through
 * the real application module and PostgreSQL. Codes, tokens and phone numbers never reach the logs.
 */
class AuthIntegrationTest {

    private val typedPhone = "079 123 4567"
    private val e164 = "+962791234567"

    @Test
    fun `a customer signs in with an OTP, refreshes and signs out without secrets in the logs`() =
        TestDatabase.create().use { database ->
            val secrets = mutableListOf(e164, "791234567")
            val logs = captureLogs {
                testApplication {
                    application { module(testAppConfig(database.settings, migrateOnStart = true)) }

                    assertEquals(HttpStatusCode.OK, client.requestOtp("customer").status)
                    val code = client.post("/dev/otp-inbox") { json("""{"phone":"$typedPhone"}""") }
                        .json()["code"]!!.jsonPrimitive.content
                    secrets += code

                    val signedIn = client.post("/api/v1/auth/otp/verify") {
                        header("X-App", "customer")
                        json("""{"phone":"$typedPhone","code":"$code","deviceId":"device-1"}""")
                    }
                    assertEquals(HttpStatusCode.OK, signedIn.status, signedIn.bodyAsText())
                    val tokens = signedIn.json()
                    val access = tokens.string("accessToken")
                    val refresh = tokens.string("refreshToken")
                    secrets += listOf(access, refresh)
                    assertEquals(listOf("CUSTOMER"), tokens["user"]!!.jsonObject["roles"]!!.jsonArray.map { it.jsonPrimitive.content })

                    val me = client.get("/api/v1/me") { bearerAuth(access) }
                    assertEquals(HttpStatusCode.OK, me.status)
                    assertEquals(e164, me.json().string("phone"))

                    val refreshed = client.refresh(refresh)
                    assertEquals(HttpStatusCode.OK, refreshed.status)
                    val newAccess = refreshed.json().string("accessToken")
                    val newRefresh = refreshed.json().string("refreshToken")
                    secrets += listOf(newAccess, newRefresh)

                    assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/auth/logout") { bearerAuth(newAccess) }.status)
                    assertEquals(HttpStatusCode.Unauthorized, client.refresh(newRefresh).status)
                    assertEquals(HttpStatusCode.Unauthorized, client.refresh(refresh).status)
                }
            }

            assertTrue(logs.isNotBlank(), "nothing was logged")
            secrets.forEach { secret -> assertFalse(secret in logs, "leaked a secret in:\n$logs") }
            assertTrue("/api/v1/auth/otp/verify" in logs, logs)
        }

    @Test
    fun `a phone that is not on the admin allowlist cannot sign in to the admin app`() =
        TestDatabase.create().use { database ->
            testApplication {
                application { module(testAppConfig(database.settings, migrateOnStart = true)) }

                client.requestOtp("admin")
                val code = client.post("/dev/otp-inbox") { json("""{"phone":"$typedPhone"}""") }
                    .json()["code"]!!.jsonPrimitive.content
                val response = client.post("/api/v1/auth/otp/verify") {
                    header("X-App", "admin")
                    json("""{"phone":"$typedPhone","code":"$code","deviceId":"device-1"}""")
                }

                assertEquals(HttpStatusCode.Forbidden, response.status)
                assertEquals("auth.app_not_allowed", response.json().string("code"))
            }
        }

    @Test
    fun `in demo mode staging starts, signs in with the demo code and never logs it`() =
        TestDatabase.create().use { database ->
            val base = testAppConfig(database.settings, migrateOnStart = true)
            val demo = base.copy(
                environment = Environment.STAGING,
                auth = AuthConfig(base.auth.otpPepper, base.auth.jwtKeys, 30, 10, otpDemoCode = "123456"),
            )
            val logs = captureLogs {
                testApplication {
                    application { module(demo) }

                    val sent = client.post("/api/v1/auth/otp/request") {
                        header("X-App", "customer")
                        json("""{"phone":"0787654321","deviceId":"device-1"}""")
                    }
                    assertEquals(HttpStatusCode.OK, sent.status, sent.bodyAsText())
                    val signedIn = client.post("/api/v1/auth/otp/verify") {
                        header("X-App", "customer")
                        json("""{"phone":"0787654321","code":"123456","deviceId":"device-1"}""")
                    }
                    assertEquals(HttpStatusCode.OK, signedIn.status, signedIn.bodyAsText())
                    assertEquals(HttpStatusCode.NotFound, client.post("/dev/otp-inbox") { json("""{"phone":"0787654321"}""") }.status)
                }
            }

            assertTrue("OTP demo mode is ON" in logs, logs)
            assertFalse("123456" in logs, "leaked the demo code in:\n$logs")
        }

    @Test
    fun `outside development the server refuses to start while no SMS provider is integrated`() {
        val staging = testAppConfig().copy(environment = Environment.STAGING)

        val failure = runCatching {
            testApplication {
                application { module(staging) }
                client.get("/health/live")
            }
        }.exceptionOrNull() ?: fail("the server started without an SMS provider")

        assertTrue(
            generateSequence(failure) { it.cause }.any { "SMS provider" in (it.message ?: "") },
            failure.stackTraceToString(),
        )
    }

    private suspend fun HttpClient.requestOtp(app: String): HttpResponse = post("/api/v1/auth/otp/request") {
        header("X-App", app)
        json("""{"phone":"$typedPhone","deviceId":"device-1"}""")
    }

    private suspend fun HttpClient.refresh(token: String): HttpResponse =
        post("/api/v1/auth/token/refresh") { json("""{"refreshToken":"$token"}""") }

    private fun io.ktor.client.request.HttpRequestBuilder.json(body: String) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject

    private fun JsonObject.string(name: String) = this[name]!!.jsonPrimitive.content

    /** Runs [block] with the real JSON log encoder attached to the root logger and returns what it wrote. */
    private fun captureLogs(block: () -> Unit): String {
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
            block()
        } finally {
            root.detachAppender(appender)
            appender.stop()
        }
        return output.toString(Charsets.UTF_8)
    }
}
