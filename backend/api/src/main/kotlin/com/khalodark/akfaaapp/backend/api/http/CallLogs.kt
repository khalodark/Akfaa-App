package com.khalodark.akfaaapp.backend.api.http

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.callid.callIdMdc
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.calllogging.processingTimeMillis
import io.ktor.server.request.httpMethod
import io.ktor.server.request.path
import org.slf4j.event.Level

/** MDC key for the request ID. It matches the field the JSON log encoder writes. */
const val REQUEST_ID_MDC_KEY = "requestId"

/**
 * One log line per call: method, path (without the query string, which may carry personal data),
 * status and duration. Health probes are not logged. The request ID is in the MDC of every log line
 * written while the call is handled. Call [installRequestIds] first.
 */
fun Application.installCallLogging() {
    install(CallLogging) {
        level = Level.INFO
        callIdMdc(REQUEST_ID_MDC_KEY)
        disableDefaultColors()
        filter { call -> !call.request.path().startsWith("/health/") }
        format { call ->
            val status = call.response.status()?.value ?: "-"
            "${call.request.httpMethod.value} ${call.request.path()} -> $status in ${call.processingTimeMillis()} ms"
        }
    }
}
