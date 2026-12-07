package com.khalodark.akfaaapp.backend.infrastructure.logging

import ch.qos.logback.classic.Logger
import ch.qos.logback.classic.LoggerContext
import ch.qos.logback.classic.spi.ILoggingEvent
import ch.qos.logback.classic.util.LogbackMDCAdapter
import ch.qos.logback.core.OutputStreamAppender
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.ByteArrayOutputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RedactingJsonEncoderTest {

    private val phone = "+962791234517"
    private val otp = "482913"
    private val token = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2lnbmF0dXJl"

    // A private LoggerContext keeps the test independent of logback.xml. It has its own MDC adapter.
    private val context = LoggerContext().apply {
        mdcAdapter = LogbackMDCAdapter()
        start()
    }
    private val mdc get() = context.mdcAdapter

    private fun capture(block: (Logger) -> Unit): String {
        val output = ByteArrayOutputStream()
        val encoder = RedactingJsonEncoder().apply { this.context = context; start() }
        val appender = OutputStreamAppender<ILoggingEvent>().apply {
            this.context = context
            this.encoder = encoder
            outputStream = output
            start()
        }
        val logger = context.getLogger("test").apply { addAppender(appender) }
        block(logger)
        appender.stop()
        return output.toString(Charsets.UTF_8)
    }

    @Test
    fun `each event is one JSON line with level, logger, message and request ID`() {
        val output = capture { logger ->
            mdc.put("requestId", "req-42")
            try {
                logger.info("job {} scheduled", "AK-2041")
            } finally {
                mdc.clear()
            }
        }

        val line = Json.parseToJsonElement(output.trim().lines().single()).jsonObject
        assertEquals("INFO", line["level"]!!.jsonPrimitive.content)
        assertEquals("test", line["logger"]!!.jsonPrimitive.content)
        assertEquals("job AK-2041 scheduled", line["message"]!!.jsonPrimitive.content)
        assertEquals("req-42", line["requestId"]!!.jsonPrimitive.content)
        assertTrue("timestamp" in line)
    }

    @Test
    fun `phone numbers, tokens and OTPs never reach the output`() {
        val output = capture { logger ->
            mdc.put("phone", phone)
            try {
                logger.info("OTP {} sent to {}", otp, phone)
                logger.info("refresh with Bearer {}", token)
                logger.info("""request body {"phone":"$phone","code":"$otp"}""")
                logger.error("verification failed", IllegalStateException("bad code=$otp for $phone, token=$token"))
            } finally {
                mdc.clear()
            }
        }

        listOf(phone, "791234517", otp, token, "eyJ").forEach { secret ->
            assertFalse(secret in output, "leaked $secret in:\n$output")
        }
        assertTrue("+962 7X XXX XX17" in output)
        output.trim().lines().forEach { Json.parseToJsonElement(it) }
    }
}
