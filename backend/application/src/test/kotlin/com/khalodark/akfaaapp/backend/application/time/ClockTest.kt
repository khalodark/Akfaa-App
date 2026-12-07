package com.khalodark.akfaaapp.backend.application.time

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ClockTest {

    @Test
    fun `the system clock follows real time`() {
        val before = kotlin.time.Clock.System.now()
        val now = Clock.System.now()
        val after = kotlin.time.Clock.System.now()

        assertTrue(now in before..after)
    }

    @Test
    fun `a mutable clock stays put until advanced`() {
        val start = Instant.parse("2026-12-07T09:00:00Z")
        val clock = MutableClock(start)

        assertEquals(start, clock.now())
        clock.advanceBy(15.minutes)
        assertEquals(Instant.parse("2026-12-07T09:15:00Z"), clock.now())
        clock.setTo(start + 30.seconds)
        assertEquals(Instant.parse("2026-12-07T09:00:30Z"), clock.now())
    }
}
