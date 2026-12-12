package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobEvent
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.job.ProposalCheck
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedger
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** What a customer sends to book a visit (`POST /jobs`). */
data class VisitRequest(
    val providerId: Uuid,
    val categoryId: Uuid,
    val addressText: String,
    val location: GeoPoint,
    val description: String?,
    val proposedStart: Instant,
)

/** The side a job actor proposes for; admins and the system never propose. */
private fun JobActor.party(): Party? = when (this) {
    JobActor.CUSTOMER -> Party.CUSTOMER
    JobActor.PROVIDER_OWNER -> Party.PROVIDER
    else -> null
}

/**
 * A customer requests a visit from one provider (REQUIREMENTS.md §4.5). The provider must be ACTIVE,
 * not blocked and offer the category; the time must leave room to answer (O-1). Any discount or owed
 * fee in the customer's ledger not yet reserved by another open job is reserved on this one.
 */
class RequestVisit(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, request: VisitRequest): JobOutcome<Job> {
        if (principal.app != ClientApp.CUSTOMER || Role.CUSTOMER !in principal.roles) return JobOutcome.Forbidden
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        val now = deps.clock.now()
        if (!transitions.providerAvailable(request.providerId, now)) return JobOutcome.Rejected(JobRule.PROVIDER_UNAVAILABLE)
        if (!deps.providers.offers(request.providerId, request.categoryId)) return JobOutcome.Rejected(JobRule.CATEGORY_NOT_OFFERED)
        val expiresAt = when (val check = rules.checkProposal(request.proposedStart, now)) {
            ProposalCheck.TooSoon -> return JobOutcome.Rejected(JobRule.PROPOSAL_TOO_SOON)
            is ProposalCheck.Valid -> check.expiresAt
        }
        return transitions.inTransaction {
            val ledger = CustomerLedger(deps.ledger.customerEntries(principal.userId))
            val reserved = deps.jobs.reservedForCustomer(principal.userId)
            val job = deps.jobs.create(
                Job(
                    id = Uuid.generateV7(),
                    publicCode = deps.jobs.nextPublicCode(),
                    customerId = principal.userId,
                    providerId = request.providerId,
                    categoryId = request.categoryId,
                    status = JobStatus.REQUESTED,
                    addressText = request.addressText,
                    location = request.location,
                    description = request.description,
                    discount = Money.atLeastZero(ledger.discount - reserved.discount),
                    owedFeeApplied = Money.atLeastZero(ledger.owedFee - reserved.owedFee),
                ),
            )
            deps.proposals.create(
                Proposal(Uuid.generateV7(), job.id, 1, Party.CUSTOMER, request.proposedStart, ProposalStatus.PENDING, expiresAt, principal.userId),
            )
            val change = StatusChange(job.id, null, JobStatus.REQUESTED, principal.userId, HistoryActor.CUSTOMER, now, now)
            deps.jobs.recordChange(change)
            created(job, change)
            JobOutcome.Done(job)
        }
    }
}

/**
 * Either side answers the other's pending proposal with a new time (§6.3). The pending proposal is
 * marked COUNTERED and the new one becomes the job's pending proposal; the job is NEGOTIATING.
 */
class CounterPropose(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, proposedStart: Instant): JobOutcome<Job> {
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            val party = actor.party() ?: return@onJob JobOutcome.Forbidden
            val pending = deps.proposals.pending(job.id) ?: return@onJob JobOutcome.Conflict(job)
            if (pending.proposedBy == party) return@onJob JobOutcome.Rejected(JobRule.OWN_PROPOSAL)
            val expiresAt = when (val check = rules.checkProposal(proposedStart, now)) {
                ProposalCheck.TooSoon -> return@onJob JobOutcome.Rejected(JobRule.PROPOSAL_TOO_SOON)
                is ProposalCheck.Valid -> check.expiresAt
            }
            val moved = move(job, JobEvent.CounterPropose, principal.source(actor, now))
            if (moved is JobOutcome.Done) {
                check(deps.proposals.decide(pending.id, ProposalStatus.COUNTERED, now)) { "proposal changed during counter" }
                deps.proposals.create(
                    Proposal(Uuid.generateV7(), job.id, deps.proposals.lastRound(job.id) + 1, party, proposedStart, ProposalStatus.PENDING, expiresAt, principal.userId),
                )
            }
            moved
        }
    }
}

/**
 * The other side accepts the pending proposal: the job is SCHEDULED at its time, with the visit fee
 * and commission rate in force recorded on the job (§6.3, §7.1). The provider must still be available.
 * A second, concurrent accept loses on the proposal or the job version and gets a conflict.
 */
class AcceptProposal(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, proposalId: Uuid): JobOutcome<Job> {
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            val party = actor.party() ?: return@onJob JobOutcome.Forbidden
            val pending = deps.proposals.pending(job.id)?.takeIf { it.id == proposalId } ?: return@onJob JobOutcome.Conflict(job)
            if (pending.proposedBy == party) return@onJob JobOutcome.Rejected(JobRule.OWN_PROPOSAL)
            if (!transitions.providerAvailable(job.providerId, now)) return@onJob JobOutcome.Rejected(JobRule.PROVIDER_UNAVAILABLE)
            // The version-checked job update decides a race: the loser gets a conflict and writes nothing.
            val moved = move(job, JobEvent.AcceptProposal, principal.source(actor, now)) { current, to ->
                current.copy(status = to, scheduledStart = pending.proposedStart, visitFee = rules.visitFee, commissionRate = rules.commissionRate)
            }
            if (moved is JobOutcome.Done) {
                check(deps.proposals.decide(pending.id, ProposalStatus.ACCEPTED, now)) { "proposal changed while the job was locked" }
            }
            moved
        }
    }
}

/** The provider owner declines a request (§6.2); the pending proposal is withdrawn. */
class DeclineRequest(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, reason: String? = null): JobOutcome<Job> {
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            val moved = move(job, JobEvent.Decline, principal.source(actor, now, reason))
            if (moved is JobOutcome.Done) deps.proposals.pending(job.id)?.let { deps.proposals.decide(it.id, ProposalStatus.WITHDRAWN, now) }
            moved
        }
    }
}

/**
 * The customer or the provider owner cancels (§6.2, §7.4). Requests under negotiation can always be
 * cancelled by the customer; a booked visit only up to the cutoff (2 hours) before it.
 */
class CancelJob(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, reason: String? = null): JobOutcome<Job> {
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            val event = when (actor) {
                JobActor.CUSTOMER -> JobEvent.CancelByCustomer
                JobActor.PROVIDER_OWNER -> JobEvent.CancelByProvider
                else -> return@onJob JobOutcome.Forbidden
            }
            val start = job.scheduledStart
            if (start != null && job.status in setOf(JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED) && !rules.canCancel(job.status, start, now)) {
                return@onJob JobOutcome.Rejected(JobRule.CANCEL_WINDOW_CLOSED)
            }
            val moved = move(job, event, principal.source(actor, now, reason))
            if (moved is JobOutcome.Done) deps.proposals.pending(job.id)?.let { deps.proposals.decide(it.id, ProposalStatus.WITHDRAWN, now) }
            moved
        }
    }
}

/** A company owner assigns a scheduled job to one of the company's members (§5.3). */
class AssignWorker(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, workerUserId: Uuid): JobOutcome<Job> {
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            if (actor != JobActor.PROVIDER_OWNER) return@onJob JobOutcome.Forbidden
            val provider = job.providerId?.let { deps.providers.findById(it) } ?: return@onJob JobOutcome.NotFound
            if (provider.type != ProviderType.COMPANY) return@onJob JobOutcome.Rejected(JobRule.NOT_A_COMPANY)
            if (deps.providers.membership(workerUserId)?.providerId != provider.id) return@onJob JobOutcome.Rejected(JobRule.WORKER_INVALID)
            move(job, JobEvent.AssignWorker, principal.source(actor, now)) { current, to -> current.copy(status = to, assignedWorkerId = workerUserId) }
        }
    }
}
