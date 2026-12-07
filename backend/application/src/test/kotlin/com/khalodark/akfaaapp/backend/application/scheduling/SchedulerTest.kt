package com.khalodark.akfaaapp.backend.application.scheduling

import com.khalodark.akfaaapp.backend.application.time.MutableClock
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SchedulerTest {

    private val clock = MutableClock(Instant.parse("2026-12-07T09:00:00Z"))

    private class RecordingJob(override val name: String, val fail: Boolean = false) : ScheduledJob {
        val runs = mutableListOf<Instant>()

        override suspend fun run(now: Instant) {
            runs += now
            if (fail) error("job failed")
        }
    }

    /** A lock that some other instance may be holding. */
    private class FakeLock(val heldElsewhere: Set<String> = emptySet()) : DistributedLock {
        val acquired = mutableListOf<String>()

        override suspend fun tryWithLock(name: String, block: suspend () -> Unit): Boolean {
            if (name in heldElsewhere) return false
            acquired += name
            block()
            return true
        }
    }

    @Test
    fun `each tick runs every job under its own lock with the clock's time`() = runTest {
        val proposals = RecordingJob("proposal-expiry")
        val reminders = RecordingJob("reminders")
        val lock = FakeLock()

        val outcomes = Scheduler(listOf(proposals, reminders), lock, clock).runOnce()

        assertEquals(listOf(clock.now()), proposals.runs)
        assertEquals(listOf(clock.now()), reminders.runs)
        assertEquals(listOf("scheduler:proposal-expiry", "scheduler:reminders"), lock.acquired)
        assertEquals(mapOf("proposal-expiry" to JobOutcome.RAN, "reminders" to JobOutcome.RAN), outcomes)
    }

    @Test
    fun `a job locked by another instance is skipped`() = runTest {
        val job = RecordingJob("proposal-expiry")

        val outcomes = Scheduler(listOf(job), FakeLock(heldElsewhere = setOf("scheduler:proposal-expiry")), clock).runOnce()

        assertEquals(emptyList(), job.runs)
        assertEquals(JobOutcome.SKIPPED_LOCKED, outcomes["proposal-expiry"])
    }

    @Test
    fun `a failing job does not stop the others`() = runTest {
        val broken = RecordingJob("broken", fail = true)
        val healthy = RecordingJob("healthy")

        val outcomes = Scheduler(listOf(broken, healthy), FakeLock(), clock).runOnce()

        assertEquals(JobOutcome.FAILED, outcomes["broken"])
        assertEquals(JobOutcome.RAN, outcomes["healthy"])
    }

    @Test
    fun `started, it ticks every interval until stopped`() = runTest {
        val job = RecordingJob("tick")
        val running = Scheduler(listOf(job), FakeLock(), clock).start(this, interval = 30.seconds)

        runCurrent()
        assertEquals(1, job.runs.size)
        advanceTimeBy(30.seconds)
        runCurrent()
        assertEquals(2, job.runs.size)

        running.cancel()
        advanceTimeBy(150.seconds)
        assertEquals(2, job.runs.size)
    }
}
