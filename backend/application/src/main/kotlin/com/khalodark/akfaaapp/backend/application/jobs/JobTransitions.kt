package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobEvent
import com.khalodark.akfaaapp.shared.domain.job.JobRules
import com.khalodark.akfaaapp.shared.domain.job.JobStateMachine
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.job.Transition
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedger
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The history actor for a job actor. */
internal fun JobActor.historyActor(): HistoryActor = when (this) {
    JobActor.CUSTOMER -> HistoryActor.CUSTOMER
    JobActor.PROVIDER_OWNER, JobActor.PROVIDER_WORKER -> HistoryActor.PROVIDER
    JobActor.ADMIN -> HistoryActor.ADMIN
    JobActor.SYSTEM -> HistoryActor.SYSTEM
}

/** Where a status change came from, for the history row. */
internal data class ChangeSource(
    val actor: JobActor,
    val userId: Uuid?,
    val occurredAt: Instant,
    val location: GeoPoint? = null,
    val reason: String? = null,
    val idempotencyKey: String? = null,
)

/**
 * The steps every job use case shares: load the job for the caller, run the state machine, save with
 * the version check, append history and publish after commit. Business rules stay in the use cases.
 */
internal class JobTransitions(private val deps: JobDeps) {

    /** The current rules, or null when booking is closed (no visit fee set). */
    suspend fun rules(): JobRules? = deps.settings.load().jobRules()

    /**
     * Loads the job and the caller's role, runs [block] in one transaction and publishes what it
     * changed after the commit. A job the caller may not see is [JobOutcome.NotFound].
     */
    suspend fun <T> onJob(principal: Principal, jobId: Uuid, block: suspend Scope.(Job, JobActor) -> JobOutcome<T>): JobOutcome<T> {
        val scope = Scope()
        val outcome = deps.transactor.transaction {
            val job = deps.jobs.findById(jobId) ?: return@transaction JobOutcome.NotFound
            val actor = deps.access.actorFor(principal, job) ?: return@transaction JobOutcome.NotFound
            scope.block(job, actor)
        }
        if (outcome is JobOutcome.Done<*>) scope.updates.forEach { deps.events.publish(it) }
        return outcome
    }

    /** Runs [block] in a transaction for work that is not on one caller's job (system jobs, admin queues). */
    suspend fun <T> inTransaction(block: suspend Scope.() -> T): T {
        val scope = Scope()
        val result = deps.transactor.transaction { scope.block() }
        scope.updates.forEach { deps.events.publish(it) }
        return result
    }

    /** Collects the updates of one transaction. */
    inner class Scope {
        internal val updates = mutableListOf<JobUpdate>()

        /**
         * Applies [event] for [source]: checks the state machine, saves `change(job, to)` against the
         * version read, and appends the history row. A version clash is a conflict with the latest job.
         */
        suspend fun move(job: Job, event: JobEvent, source: ChangeSource, change: (Job, JobStatus) -> Job = { j, to -> j.copy(status = to) }): JobOutcome<Job> =
            when (val transition = JobStateMachine.transition(job.status, event, source.actor)) {
                Transition.NotFromStatus, Transition.Frozen -> JobOutcome.Conflict(job)
                Transition.RoleNotAllowed -> JobOutcome.Forbidden
                is Transition.Allowed -> save(job, change(job, transition.to), source)
            }

        /** Null when the state machine lets [actor] apply [event] to [job]; otherwise the refusal. */
        fun refusal(job: Job, event: JobEvent, actor: JobActor): JobOutcome<Nothing>? =
            when (JobStateMachine.transition(job.status, event, actor)) {
                Transition.NotFromStatus, Transition.Frozen -> JobOutcome.Conflict(job)
                Transition.RoleNotAllowed -> JobOutcome.Forbidden
                is Transition.Allowed -> null
            }

        /** Saves [updated] (read as [before]) and records the change; used directly when the status may stay the same. */
        suspend fun save(before: Job, updated: Job, source: ChangeSource): JobOutcome<Job> {
            val saved = deps.jobs.update(updated) ?: return JobOutcome.Conflict(deps.jobs.findById(before.id) ?: before)
            val change = StatusChange(
                jobId = saved.id, from = before.status, to = saved.status, actorUserId = source.userId,
                actor = source.actor.historyActor(), occurredAt = source.occurredAt, receivedAt = deps.clock.now(),
                location = source.location, reason = source.reason, idempotencyKey = source.idempotencyKey,
            )
            deps.jobs.recordChange(change)
            updates += JobUpdate(saved, change)
            return JobOutcome.Done(saved)
        }

        /** Publishes a new job after commit. */
        fun created(job: Job, change: StatusChange) {
            updates += JobUpdate(job, change)
        }
    }

    /** Whether the provider can take work now: ACTIVE and not blocked for overdue commission. */
    suspend fun providerAvailable(providerId: Uuid?, now: Instant): Boolean {
        val provider = providerId?.let { deps.providers.findById(it) } ?: return false
        if (provider.status != ProviderStatus.ACTIVE) return false
        return !ProviderLedger(deps.ledger.providerEntries(provider.id)).isBlocked(now)
    }
}

/** The caller as a history source, at server time [now]. */
internal fun Principal.source(actor: JobActor, now: Instant, reason: String? = null) = ChangeSource(actor, userId, now, reason = reason)
