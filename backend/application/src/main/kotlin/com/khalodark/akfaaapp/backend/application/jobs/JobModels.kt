package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.BasisPoints
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A job (DATABASE.md `jobs`). Money fields are filled as the job advances: the visit fee and rate when
 * it is scheduled, the repair when a quote is approved, the rest when it is paid. [version] drives
 * optimistic locking: an update only succeeds against the version it read.
 */
data class Job(
    val id: Uuid,
    val publicCode: String,
    val customerId: Uuid,
    val providerId: Uuid?,
    val categoryId: Uuid,
    val status: JobStatus,
    val assignedWorkerId: Uuid? = null,
    val addressText: String? = null,
    val location: GeoPoint? = null,
    val description: String? = null,
    val scheduledStart: Instant? = null,
    val visitFee: Money? = null,
    val repair: Money? = null,
    val total: Money? = null,
    val commissionRate: BasisPoints? = null,
    val commission: Money? = null,
    val discount: Money = Money.ZERO,
    val owedFeeApplied: Money = Money.ZERO,
    val arrivedAt: Instant? = null,
    val cashReceivedAt: Instant? = null,
    val paymentConfirmedAt: Instant? = null,
    val version: Int = 0,
)

/** Who caused a history row (`job_status_history.actor_role`). */
enum class HistoryActor { CUSTOMER, PROVIDER, ADMIN, SYSTEM }

/**
 * One append-only history row. [occurredAt] is the client's time (it may be earlier than [receivedAt]
 * for events queued offline); [idempotencyKey] makes a retried event a no-op.
 */
data class StatusChange(
    val jobId: Uuid,
    val from: JobStatus?,
    val to: JobStatus,
    val actorUserId: Uuid?,
    val actor: HistoryActor,
    val occurredAt: Instant,
    val receivedAt: Instant,
    val location: GeoPoint? = null,
    val reason: String? = null,
    val idempotencyKey: String? = null,
)

/** Which side made a date proposal. */
enum class Party { CUSTOMER, PROVIDER }

/** A proposal's state; only PENDING ones can be accepted, countered, expired or withdrawn. */
enum class ProposalStatus { PENDING, ACCEPTED, COUNTERED, EXPIRED, WITHDRAWN }

/** A proposed visit time (`job_proposals`). */
data class Proposal(
    val id: Uuid,
    val jobId: Uuid,
    val round: Int,
    val proposedBy: Party,
    val proposedStart: Instant,
    val status: ProposalStatus,
    val expiresAt: Instant,
    val createdBy: Uuid?,
    val decidedAt: Instant? = null,
)

/** A quote's state. A price increase marks the approved quote SUPERSEDED and adds a new version. */
enum class QuoteStatus { PENDING, APPROVED, REJECTED, SUPERSEDED }

/** A repair quote (`job_quotes`). */
data class Quote(
    val id: Uuid,
    val jobId: Uuid,
    val version: Int,
    val amount: Money,
    val description: String?,
    val status: QuoteStatus,
    val createdBy: Uuid?,
    val decidedAt: Instant? = null,
)

/** How an admin closed a late check. */
enum class LateCheckOutcome { MORE_TIME, NO_SHOW, ARRIVED }

/** An admin late check (`late_checks`); open while [closedAt] is null. */
data class LateCheck(
    val id: Uuid,
    val jobId: Uuid,
    val openedAt: Instant,
    val outcome: LateCheckOutcome? = null,
    val adminId: Uuid? = null,
    val newEta: Instant? = null,
    val closedAt: Instant? = null,
)

/** A dispute's state; one OPEN dispute per job. */
enum class DisputeStatus { OPEN, RESOLVED, CLOSED }

/** A dispute (`disputes`). [previousJobStatus] is where "resolve to previous" returns. */
data class Dispute(
    val id: Uuid,
    val jobId: Uuid,
    val openedBy: Uuid,
    val reason: String,
    val status: DisputeStatus,
    val previousJobStatus: JobStatus,
    val resolvedBy: Uuid? = null,
    val resolvedAt: Instant? = null,
    val resolutionNote: String? = null,
)

/** Who is rated. */
enum class RateeKind { PROVIDER, CUSTOMER }

/** A rating (`ratings`), once per rater and job. */
data class Rating(
    val jobId: Uuid,
    val raterUserId: Uuid,
    val rateeKind: RateeKind,
    val rateeId: Uuid,
    val stars: Int,
    val tags: List<String> = emptyList(),
    val comment: String? = null,
)

/** Provider account state (`providers.status`, V004). Only ACTIVE providers appear in search and take jobs. */
enum class ProviderStatus { PENDING_APPROVAL, ACTIVE, REJECTED, SUSPENDED, BLOCKED, DISABLED }

/** Provider business type; companies assign jobs to workers. */
enum class ProviderType { FREELANCER, SHOP, COMPANY }

/** The provider facts the job use cases need. */
data class ProviderAccount(val id: Uuid, val type: ProviderType, val status: ProviderStatus, val statusReason: String? = null, val version: Int = 0)

/** A user's provider membership. */
data class ProviderMembership(val providerId: Uuid, val userId: Uuid, val owner: Boolean)

/** A sanction kind (`provider_sanctions`). */
enum class SanctionKind { WARNING, SUSPENSION, BLOCK }

/** Whether a sanction was automatic (no-shows, overdue commission) or set by an admin. */
enum class SanctionSource { AUTO, ADMIN }

/** A sanction row. */
data class Sanction(
    val providerId: Uuid,
    val kind: SanctionKind,
    val reason: String,
    val source: SanctionSource,
    val startsAt: Instant,
    val endsAt: Instant? = null,
)
