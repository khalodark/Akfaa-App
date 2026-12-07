package com.khalodark.akfaaapp.backend.infrastructure.errors

import com.khalodark.akfaaapp.backend.application.errors.ErrorReporter
import io.sentry.Sentry
import io.sentry.SentryEvent
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertSame
import kotlin.test.assertTrue

class SentryErrorReportingTest {

    private val sent = mutableListOf<SentryEvent>()

    @AfterTest
    fun closeSentry() = Sentry.close()

    @Test
    fun `without a DSN Sentry stays off and reporting does nothing`() {
        val reporter = SentryErrorReporting.start(dsn = null, environment = "development", release = "test")

        assertSame(ErrorReporter.None, reporter)
        assertFalse(Sentry.isEnabled())
    }

    @Test
    fun `with a DSN errors are sent with the request ID and without personal data`() {
        val reporter = SentryErrorReporting.start(
            dsn = "https://publickey@o0.ingest.example.invalid/1",
            environment = "staging",
            release = "1.2.3",
            // Capture the scrubbed event instead of sending it.
            afterScrub = { event -> sent += event; null },
        )

        reporter.report(
            IllegalStateException("SMS to +962791234517 failed, code=482913, token=eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiIxIn0.c2ln"),
            requestId = "req-7",
        )

        assertTrue(Sentry.isEnabled())
        val event = sent.single()
        val text = event.exceptions.orEmpty().joinToString { it.value.orEmpty() }
        assertFalse("791234517" in text, text)
        assertFalse("482913" in text, text)
        assertFalse("eyJ" in text, text)
        assertEquals("req-7", event.getTag("requestId"))
        assertEquals("staging", event.environment)
        assertEquals("1.2.3", event.release)
    }
}
