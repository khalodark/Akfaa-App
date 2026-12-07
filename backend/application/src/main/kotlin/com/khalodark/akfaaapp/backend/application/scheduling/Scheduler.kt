package com.khalodark.akfaaapp.backend.application.scheduling

import com.khalodark.akfaaapp.backend.application.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.time.Duration
import kotlin.time.Instant

/**
 * Background work run by the in-backend scheduler (ARCHITECTURE.md §4): proposal expiry, reminders,
 * late checks, commission-due blocking, no-show suspension and retention purges. Each job finds its
 * own due work at [run]'s `now`, so a tick can be skipped or repeated safely.
 */
interface ScheduledJob {
    /** Stable and unique: it names the job's lock. */
    val name: String

    suspend fun run(now: Instant)
}

/** Port: a lock shared by all backend instances, so each job runs on one instance at a time. */
interface DistributedLock {
    /** Runs [block] if the lock is free and returns true; returns false without waiting otherwise. */
    suspend fun tryWithLock(name: String, block: suspend () -> Unit): Boolean
}

enum class JobOutcome { RAN, SKIPPED_LOCKED, FAILED }

class Scheduler(
    private val jobs: List<ScheduledJob>,
    private val lock: DistributedLock,
    private val clock: Clock,
    private val onFailure: (job: ScheduledJob, cause: Throwable) -> Unit = { _, _ -> },
) {
    init {
        require(jobs.map { it.name }.toSet().size == jobs.size) { "Scheduled job names must be unique." }
    }

    /** One tick: every job, each under its own lock. A failing job does not stop the others. */
    suspend fun runOnce(): Map<String, JobOutcome> = jobs.associate { job ->
        job.name to try {
            val ran = lock.tryWithLock("scheduler:${job.name}") { job.run(clock.now()) }
            if (ran) JobOutcome.RAN else JobOutcome.SKIPPED_LOCKED
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onFailure(job, e)
            JobOutcome.FAILED
        }
    }

    /** Ticks now and then every [interval] until the returned job (or [scope]) is cancelled. */
    fun start(scope: CoroutineScope, interval: Duration): Job = scope.launch {
        while (isActive) {
            runOnce()
            delay(interval)
        }
    }
}
