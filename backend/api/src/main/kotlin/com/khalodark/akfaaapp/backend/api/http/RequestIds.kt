package com.khalodark.akfaaapp.backend.api.http

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.callid.CallId
import io.ktor.server.plugins.callid.generate
import java.util.UUID

/** Correlation header (API.md §1). Optional on requests, always set on responses. */
const val REQUEST_ID_HEADER = "X-Request-Id"

/** Safe characters only, so a client-supplied ID cannot break log lines or headers. */
val REQUEST_ID_PATTERN = Regex("[A-Za-z0-9._-]{1,64}")

/**
 * Gives every call a request ID: the client's `X-Request-Id` when it is safe, otherwise a new UUID.
 * The ID is echoed in the response header, added to every log line and returned in problem bodies.
 */
fun Application.installRequestIds() {
    install(CallId) {
        retrieveFromHeader(REQUEST_ID_HEADER)
        generate { UUID.randomUUID().toString() }
        verify { REQUEST_ID_PATTERN.matches(it) }
        replyToHeader(REQUEST_ID_HEADER)
    }
}
