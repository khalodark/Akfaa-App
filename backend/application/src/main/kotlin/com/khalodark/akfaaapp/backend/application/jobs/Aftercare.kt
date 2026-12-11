package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobEvent
import com.khalodark.akfaaapp.shared.domain.job.JobRules
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Settlement
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** True for an admin signed in to the admin app; the backend's only test for admin actions. */
internal fun Principal.isAdmin(): Boolean = app == ClientApp.ADMIN && Role.ADMIN in roles

/** Writes one audit row for an admin action. */
internal suspend fun JobDeps.audit(principal: Principal, action: String, entity: String, entityId: Uuid, detail: String? = null) =
    audit.record(AuditEntry(principal.userId, Role.ADMIN.name, action, entity, entityId.toString(), detail), clock.now())

/** Statuses in which the provider is still expected to turn up. */
private val AWAITING_PROVIDER = setOf(JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED, JobStatus.ON_THE_WAY)

/**
 * The customer reports that the provider has not arrived (O-4). Allowed from 30 minutes after the
 * start; it opens the admin late check, once. The job's status does not change.
 */
class ReportProviderNoShow(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid): JobOutcome<Job> {
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            if (actor != JobActor.CUSTOMER) return@onJob JobOutcome.Forbidden
            val start = job.scheduledStart
            if (job.status !in AWAITING_PROVIDER || start == null) return@onJob JobOutcome.Conflict(job)
            if (!rules.isLate(start, now)) return@onJob JobOutcome.Rejected(JobRule.NOT_LATE_YET)
            deps.lateChecks.open(job.id, now)
            JobOutcome.Done(job)
        }
    }
}

/**
 * An admin closes a late check (§4.5, O-4): more time (with a new ETA), arrived, or no-show. A no-show
 * ends the job, gives the customer the discount charged to the provider (§7.4) and suspends the
 * provider automatically at the third no-show in 30 days.
 */
class ResolveLateCheck(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, outcome: LateCheckOutcome, newEta: Instant? = null): JobOutcome<Job> {
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            if (actor != JobActor.ADMIN) return@onJob JobOutcome.Forbidden
            if (deps.lateChecks.openFor(job.id) == null) return@onJob JobOutcome.Conflict(job)
            val result = when (outcome) {
                LateCheckOutcome.NO_SHOW -> noShow(job, principal, rules, now)
                LateCheckOutcome.MORE_TIME, LateCheckOutcome.ARRIVED -> JobOutcome.Done(job)
            }
            if (result is JobOutcome.Done) {
                check(deps.lateChecks.close(job.id, outcome, principal.userId, newEta.takeIf { outcome == LateCheckOutcome.MORE_TIME }, now))
                deps.audit(principal, "late_check.${outcome.name.lowercase()}", "job", job.id)
            }
            result
        }
    }

    private suspend fun JobTransitions.Scope.noShow(job: Job, principal: Principal, rules: JobRules, now: Instant): JobOutcome<Job> {
        val providerId = job.providerId ?: return JobOutcome.Conflict(job)
        refusal(job, JobEvent.DeclareProviderNoShow, JobActor.ADMIN)?.let { return it }
        val earlier = deps.jobs.providerNoShowTimes(providerId, since = null).size
        val moved = move(job, JobEvent.DeclareProviderNoShow, principal.source(JobActor.ADMIN, now))
        if (moved !is JobOutcome.Done) return moved
        val entries = Settlement(rules).providerNoShow(job.visitFee ?: rules.visitFee, earlier, now)
        postEntries(deps, job, entries.provider, entries.customer, principal.source(JobActor.ADMIN, now))
        suspendIfRepeated(providerId, rules, now)
        return moved
    }

    /** Auto-suspension after [JobRules.noShowSuspendCount] no-shows within the window (§7.4). */
    private suspend fun suspendIfRepeated(providerId: Uuid, rules: JobRules, now: Instant) {
        val provider = deps.providers.findById(providerId) ?: return
        if (provider.status != ProviderStatus.ACTIVE) return
        val recent = deps.jobs.providerNoShowTimes(providerId, since = now - rules.noShowSuspendWindow)
        if (!rules.shouldSuspend(recent, now)) return
        val reason = "${recent.size} no-shows in ${rules.noShowSuspendWindow.inWholeDays} days"
        checkNotNull(deps.providers.setStatus(provider, ProviderStatus.SUSPENDED, reason, now)) { "provider changed during auto-suspension" }
        deps.providers.addSanction(Sanction(providerId, SanctionKind.SUSPENSION, reason, SanctionSource.AUTO, now))
        deps.audit.record(AuditEntry(null, "SYSTEM", "provider.auto_suspend", "provider", providerId.toString(), reason), now)
    }
}

/**
 * Rates the other side of a paid job (§4.12): the customer rates the provider, the provider side rates
 * the customer. One rating per person and job; 1 to 5 stars with optional tags.
 */
class RateJob(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, stars: Int, tags: List<String>, comment: String?): JobOutcome<Job> {
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            val (kind, ratee) = when (actor) {
                JobActor.CUSTOMER -> RateeKind.PROVIDER to (job.providerId ?: return@onJob JobOutcome.Conflict(job))
                JobActor.PROVIDER_OWNER, JobActor.PROVIDER_WORKER -> RateeKind.CUSTOMER to job.customerId
                else -> return@onJob JobOutcome.Forbidden
            }
            if (job.status != JobStatus.PAID) return@onJob JobOutcome.Conflict(job)
            if (stars !in 1..5) return@onJob JobOutcome.Rejected(JobRule.RATING_INVALID)
            val added = deps.ratings.add(Rating(job.id, principal.userId, kind, ratee, stars, tags, comment), now)
            if (added) JobOutcome.Done(job) else JobOutcome.Rejected(JobRule.ALREADY_RATED)
        }
    }
}

/** The customer or the provider owner opens a dispute (§4.13); the job is frozen in DISPUTED. */
class OpenDispute(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, reason: String): JobOutcome<Job> {
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            refusal(job, JobEvent.OpenDispute, actor)?.let { return@onJob it }
            if (reason.isBlank()) return@onJob JobOutcome.Rejected(JobRule.REASON_REQUIRED)
            val moved = move(job, JobEvent.OpenDispute, principal.source(actor, now))
            if (moved is JobOutcome.Done) {
                val dispute = Dispute(Uuid.generateV7(), job.id, principal.userId, reason.trim(), DisputeStatus.OPEN, job.status)
                checkNotNull(deps.disputes.open(dispute, now)) { "a dispute was already open on a non-disputed job" }
            }
            moved
        }
    }
}

/**
 * An admin resolves the open dispute (§10): back to the status before it, or to a terminal status.
 * Money is settled separately with ledger adjustments, as the admin decides.
 */
class ResolveDispute(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, to: JobStatus, note: String?): JobOutcome<Job> {
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            if (actor != JobActor.ADMIN) return@onJob JobOutcome.Forbidden
            val dispute = deps.disputes.openFor(job.id) ?: return@onJob JobOutcome.Conflict(job)
            val moved = move(job, JobEvent.ResolveDispute(to, dispute.previousJobStatus), principal.source(actor, now, note))
            if (moved is JobOutcome.Done) {
                check(deps.disputes.resolve(dispute.id, principal.userId, note, now))
                deps.audit(principal, "dispute.resolve", "job", job.id, "to=${to.name}")
            }
            moved
        }
    }
}

