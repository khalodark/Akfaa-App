package com.khalodark.akfaaapp.backend.infrastructure.logging

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LogRedactorTest {

    @Test
    fun `Jordanian mobile numbers are masked in every common form, keeping the last two digits`() {
        listOf("+962791234517", "00962791234517", "962791234517", "+962 79 123 4517", "0791234517").forEach { phone ->
            val redacted = LogRedactor.redact("sent to $phone now")

            assertEquals("sent to +962 7X XXX XX17 now", redacted, "for $phone")
        }
    }

    @Test
    fun `other international numbers are masked too`() {
        val redacted = LogRedactor.redact("israel +972541234588")

        assertEquals("israel +XXXXXXXXXX88", redacted)
    }

    @Test
    fun `dates, times, durations, ports and status codes are left alone`() {
        val line = "2026-12-07T09:15:30.123Z GET /health/ready -> 200 in 1500 ms on port 8080 version 18"

        assertEquals(line, LogRedactor.redact(line))
    }

    @Test
    fun `bearer tokens and JWTs are removed`() {
        val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxMjMifQ.c2lnbmF0dXJl"

        val redacted = LogRedactor.redact("Authorization: Bearer abc.def-ghi and $jwt")

        assertFalse("abc.def-ghi" in redacted)
        assertFalse(jwt in redacted)
        assertFalse("eyJ" in redacted)
    }

    @Test
    fun `secrets in key-value and JSON form are removed`() {
        val redacted = LogRedactor.redact(
            """{"refreshToken":"r-123","accessToken": "a-456","password":"p@ss","apiKey":"k-789"} token=t-000&secret=s-111""",
        )

        listOf("r-123", "a-456", "p@ss", "k-789", "t-000", "s-111").forEach { assertFalse(it in redacted, it) }
        assertTrue("\"refreshToken\":\"[REDACTED]\"" in redacted)
    }

    @Test
    fun `OTP codes are removed but error codes are kept`() {
        val redacted = LogRedactor.redact(
            """{"challengeId":"c1","code":"482913"} otp=123456 OTP: 7788 pin 1234 "code":"job.invalid_transition"""",
        )

        listOf("482913", "123456", "7788", "1234").forEach { assertFalse(it in redacted, it) }
        assertTrue("job.invalid_transition" in redacted)
    }

    @Test
    fun `precise coordinates are removed`() {
        val redacted = LogRedactor.redact("""{"lat":31.9539,"lng":35.9106} latitude=31.95 longitude=35.91""")

        listOf("31.9539", "35.9106", "31.95", "35.91").forEach { assertFalse(it in redacted, it) }
    }
}
