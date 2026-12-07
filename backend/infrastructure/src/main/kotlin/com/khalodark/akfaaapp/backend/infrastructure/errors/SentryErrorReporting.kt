package com.khalodark.akfaaapp.backend.infrastructure.errors

import com.khalodark.akfaaapp.backend.application.errors.ErrorReporter
import com.khalodark.akfaaapp.backend.infrastructure.logging.LogRedactor
import io.sentry.Sentry
import io.sentry.SentryEvent
import io.sentry.SentryOptions

/**
 * Sentry for the backend (ADR-012). The DSN comes from the environment (SENTRY_DSN); without one,
 * Sentry is not started. Events are scrubbed with [LogRedactor] before they leave the process, and
 * Sentry's own collection of personal data is off.
 */
object SentryErrorReporting {

    /**
     * @param afterScrub for tests: receives each scrubbed event and may drop it by returning null.
     */
    fun start(
        dsn: String?,
        environment: String,
        release: String,
        afterScrub: (SentryEvent) -> SentryEvent? = { it },
    ): ErrorReporter {
        if (dsn.isNullOrBlank()) return ErrorReporter.None

        Sentry.init { options ->
            options.dsn = dsn
            options.environment = environment
            options.release = release
            options.isSendDefaultPii = false
            options.beforeSend = SentryOptions.BeforeSendCallback { event, _ -> afterScrub(scrub(event)) }
        }
        return ErrorReporter { cause, requestId ->
            Sentry.withScope { scope ->
                requestId?.let { scope.setTag(REQUEST_ID_TAG, it) }
                Sentry.captureException(cause)
            }
        }
    }

    /** Flushes pending events and stops Sentry, on shutdown. A no-op when Sentry was not started. */
    fun stop() {
        if (Sentry.isEnabled()) Sentry.close()
    }

    private fun scrub(event: SentryEvent): SentryEvent = event.apply {
        message?.let { message ->
            message.formatted = message.formatted?.let(LogRedactor::redact)
            message.message = message.message?.let(LogRedactor::redact)
        }
        exceptions?.forEach { exception -> exception.value = exception.value?.let(LogRedactor::redact) }
        breadcrumbs?.forEach { breadcrumb -> breadcrumb.message = breadcrumb.message?.let(LogRedactor::redact) }
    }

    private const val REQUEST_ID_TAG = "requestId"
}
