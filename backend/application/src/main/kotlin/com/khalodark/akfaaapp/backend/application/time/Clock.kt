package com.khalodark.akfaaapp.backend.application.time

import kotlin.time.Instant

/**
 * The source of "now" for every use case and background job (ARCHITECTURE.md §5). Code never reads
 * the system time directly, so tests can pin or advance time.
 */
fun interface Clock {
    /** The current instant. */
    fun now(): Instant

    companion object {
        /** Real UTC time, bound in production. */
        val System: Clock = Clock { kotlin.time.Clock.System.now() }
    }
}
