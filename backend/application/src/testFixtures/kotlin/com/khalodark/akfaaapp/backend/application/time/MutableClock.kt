package com.khalodark.akfaaapp.backend.application.time

import kotlin.time.Duration
import kotlin.time.Instant

/** A [Clock] for tests: time stands still until the test moves it. */
class MutableClock(start: Instant) : Clock {
    @Volatile
    private var current: Instant = start

    override fun now(): Instant = current

    fun advanceBy(duration: Duration) {
        current += duration
    }

    fun setTo(instant: Instant) {
        current = instant
    }
}
