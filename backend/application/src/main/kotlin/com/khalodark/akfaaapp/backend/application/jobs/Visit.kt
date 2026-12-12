package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobEvent
import com.khalodark.akfaaapp.shared.domain.job.JobRules
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.job.NotHomeCheck
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.Settlement
import com.khalodark.akfaaapp.shared.domain.money.SettlementInput
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The provider-side visit events a device sends (`POST /jobs/{id}/events`), possibly queued offline. */
enum class FieldEventType { ON_THE_WAY, ARRIVED, CUSTOMER_NOT_HOME, COMPLETED, CASH_RECEIVED }

/** One visit event: when it happened on the device, where, and the cash amount for CASH_RECEIVED. */
data class FieldEvent(
    val type: FieldEventType,
    val occurredAt: Instant,
    val location: GeoPoint? = null,
    val amount: Money? = null,
)

/** How far ahead of the server a device clock may be before its time is replaced (OFFLINE_SYNC.md). */
internal val CLOCK_TOLERANCE = 10.minutes

/** History reason written when the device time was replaced by the server time. */
internal const val CLOCK_ADJUSTED = "clock_adjusted"

/** The job's money once the work is known: total = visit fee + repair, commission at the job's rate. */
internal fun Job.priced(repair: Money?): Job {
    val fee = visitFee ?: Money.ZERO
    val total = fee + (repair ?: Money.ZERO)
    return copy(repair = repair, total = total, commission = commissionRate?.let { total.share(it) })
}

/** What the customer pays in cash, after the reserved discount and plus any owed not-home fee. */
internal fun Job.settlementInput() = SettlementInput(
    visitFee = visitFee ?: Money.ZERO,
    repair = repair ?: Money.ZERO,
    commissionRate = requireNotNull(commissionRate) { "a booked job has a commission rate" },
    owedFee = owedFeeApplied,
    discount = discount,
)

/**
 * Records a visit event from the provider side (§5.4, §7). Each carries an optional idempotency key: a
 * retried key returns the job unchanged. The device's occurredAt is kept when it is not in the future
 * beyond [CLOCK_TOLERANCE] and not before the job's last change; otherwise the server time is used and
 * the history row is flagged. Arrival and not-home need a position at the address.
 */
class RecordJobEvent(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, event: FieldEvent, idempotencyKey: String? = null): JobOutcome<Job> {
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        return transitions.onJob(principal, jobId) { job, actor ->
            if (idempotencyKey != null && deps.jobs.hasChange(job.id, idempotencyKey)) return@onJob JobOutcome.Done(job)
            val source = source(job, actor, principal, event, idempotencyKey)
            when (event.type) {
                FieldEventType.ON_THE_WAY -> startTravel(job, source)
                FieldEventType.ARRIVED -> arrive(job, source, rules)
                FieldEventType.CUSTOMER_NOT_HOME -> notHome(job, source, rules)
                FieldEventType.COMPLETED -> refusal(job, JobEvent.Complete, actor)
                    ?: move(job, JobEvent.Complete, source) { current, to -> current.priced(current.repair).copy(status = to) }
                FieldEventType.CASH_RECEIVED -> cashReceived(job, source, event.amount, rules)
            }
        }
    }

    /** The history source, with the device time accepted or replaced (see the class KDoc). */
    private suspend fun source(job: Job, actor: JobActor, principal: Principal, event: FieldEvent, key: String?): ChangeSource {
        val now = deps.clock.now()
        val lastChange = deps.jobs.history(job.id).maxOfOrNull { it.occurredAt }
        val plausible = event.occurredAt <= now + CLOCK_TOLERANCE && (lastChange == null || event.occurredAt >= lastChange)
        return ChangeSource(
            actor = actor,
            userId = principal.userId,
            occurredAt = if (plausible) minOf(event.occurredAt, now) else now,
            location = event.location,
            reason = if (plausible) null else CLOCK_ADJUSTED,
            idempotencyKey = key,
        )
    }

    private suspend fun JobTransitions.Scope.startTravel(job: Job, source: ChangeSource): JobOutcome<Job> {
        refusal(job, JobEvent.StartTravel, source.actor)?.let { return it }
        val provider = job.providerId?.let { deps.providers.findById(it) }
        if (provider?.type == ProviderType.COMPANY && job.assignedWorkerId == null) return JobOutcome.Rejected(JobRule.WORKER_REQUIRED)
        return move(job, JobEvent.StartTravel, source)
    }

    private suspend fun JobTransitions.Scope.arrive(job: Job, source: ChangeSource, rules: JobRules): JobOutcome<Job> {
        refusal(job, JobEvent.Arrive, source.actor)?.let { return it }
        val position = source.location ?: return JobOutcome.Rejected(JobRule.LOCATION_REQUIRED)
        val address = job.location ?: return JobOutcome.Rejected(JobRule.NOT_AT_ADDRESS)
        if (!rules.isAtAddress(address, position)) return JobOutcome.Rejected(JobRule.NOT_AT_ADDRESS)
        return move(job, JobEvent.Arrive, source) { current, to -> current.copy(status = to, arrivedAt = source.occurredAt) }
    }

    private suspend fun JobTransitions.Scope.notHome(job: Job, source: ChangeSource, rules: JobRules): JobOutcome<Job> {
        refusal(job, JobEvent.MarkCustomerNotHome, source.actor)?.let { return it }
        val position = source.location ?: return JobOutcome.Rejected(JobRule.LOCATION_REQUIRED)
        val arrivedAt = job.arrivedAt ?: return JobOutcome.Conflict(job)
        val address = job.location ?: return JobOutcome.Rejected(JobRule.NOT_AT_ADDRESS)
        val messaged = deps.messages.providerMessagedSince(job.id, arrivedAt)
        when (rules.checkNotHome(arrivedAt, source.occurredAt, address, position, messaged)) {
            is NotHomeCheck.TooEarly -> return JobOutcome.Rejected(JobRule.NOT_HOME_TOO_EARLY)
            NotHomeCheck.NotAtAddress -> return JobOutcome.Rejected(JobRule.NOT_AT_ADDRESS)
            NotHomeCheck.NoMessage -> return JobOutcome.Rejected(JobRule.NO_MESSAGE_SENT)
            NotHomeCheck.Allowed -> Unit
        }
        val moved = move(job, JobEvent.MarkCustomerNotHome, source)
        if (moved is JobOutcome.Done) {
            val entries = Settlement(rules).customerNotHome(job.visitFee ?: Money.ZERO, job.settlementInput().commissionRate)
            postEntries(deps, job, entries.provider, entries.customer, source)
        }
        return moved
    }

    private suspend fun JobTransitions.Scope.cashReceived(job: Job, source: ChangeSource, amount: Money?, rules: JobRules): JobOutcome<Job> {
        refusal(job, JobEvent.ConfirmPayment, source.actor)?.let { return it }
        if (job.cashReceivedAt != null) return JobOutcome.Conflict(job)
        if (amount == null || amount <= Money.ZERO) return JobOutcome.Rejected(JobRule.AMOUNT_INVALID)
        if (amount != Settlement(rules).paid(job.settlementInput(), source.occurredAt).customerPays) {
            return JobOutcome.Rejected(JobRule.AMOUNT_MISMATCH)
        }
        return payment(deps, job.copy(cashReceivedAt = source.occurredAt), job, source, rules)
    }

}

/** Posts a job's ledger entries for both sides, skipping empty lists. */
internal suspend fun postEntries(
    deps: JobDeps,
    job: Job,
    provider: List<ProviderLedgerEntry>,
    customer: List<CustomerLedgerEntry>,
    source: ChangeSource,
) {
    val providerId = job.providerId
    if (provider.isNotEmpty() && providerId != null) deps.ledger.postProvider(providerId, job.id, provider, source.occurredAt, source.userId)
    if (customer.isNotEmpty()) deps.ledger.postCustomer(job.customerId, job.id, customer, source.occurredAt, source.userId)
}

/**
 * Saves one side of the payment ([updated] carries the cash or confirmation time). When both sides are
 * in, the job becomes PAID and the settlement is posted (§7.2, O-4: commission due in 3 days).
 */
internal suspend fun JobTransitions.Scope.payment(deps: JobDeps, updated: Job, before: Job, source: ChangeSource, rules: JobRules): JobOutcome<Job> {
    if (updated.cashReceivedAt == null || updated.paymentConfirmedAt == null) return save(before, updated, source)
    val paid = move(before, JobEvent.ConfirmPayment, source) { _, to -> updated.copy(status = to) }
    if (paid is JobOutcome.Done) {
        val entries = Settlement(rules).paid(before.settlementInput(), source.occurredAt)
        postEntries(deps, before, entries.provider, entries.customer, source)
    }
    return paid
}

/** The customer confirms they paid (§7.2); with the provider's cash receipt the job becomes PAID. */
class ConfirmPayment(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid): JobOutcome<Job> {
        val rules = transitions.rules() ?: return JobOutcome.Rejected(JobRule.BOOKING_CLOSED)
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            if (actor != JobActor.CUSTOMER) return@onJob JobOutcome.Forbidden
            refusal(job, JobEvent.ConfirmPayment, actor)?.let { return@onJob it }
            if (job.paymentConfirmedAt != null) return@onJob JobOutcome.Conflict(job)
            payment(deps, job.copy(paymentConfirmedAt = now), job, principal.source(actor, now), rules)
        }
    }
}

/**
 * The provider side sends a quote for the repair (§5.4). Once a quote is approved, a new quote must be
 * a price increase and needs a fresh approval; it supersedes the approved one only when approved.
 */
class SendQuote(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, amount: Money, description: String?): JobOutcome<Job> {
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            refusal(job, JobEvent.SendQuote, actor)?.let { return@onJob it }
            if (amount <= Money.ZERO) return@onJob JobOutcome.Rejected(JobRule.AMOUNT_INVALID)
            val existing = deps.quotes.forJob(job.id)
            val approved = existing.lastOrNull { it.status == QuoteStatus.APPROVED }
            if (approved != null && amount <= approved.amount) return@onJob JobOutcome.Rejected(JobRule.QUOTE_NOT_INCREASE)
            val moved = move(job, JobEvent.SendQuote, principal.source(actor, now))
            if (moved is JobOutcome.Done) {
                checkNotNull(deps.quotes.create(Quote(Uuid.generateV7(), job.id, existing.size + 1, amount, description, QuoteStatus.PENDING, principal.userId))) {
                    "a quote was already pending while the job was locked"
                }
            }
            moved
        }
    }
}

/**
 * The customer approves or rejects the pending quote (§5.4). Approval sets the repair amount and
 * supersedes an earlier approved quote; rejection leaves the visit fee only (QUOTE_REJECTED, §6.1).
 */
class DecideQuote(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(principal: Principal, jobId: Uuid, quoteId: Uuid, approve: Boolean): JobOutcome<Job> {
        val now = deps.clock.now()
        return transitions.onJob(principal, jobId) { job, actor ->
            val event = if (approve) JobEvent.ApproveQuote else JobEvent.RejectQuote
            refusal(job, event, actor)?.let { return@onJob it }
            val quotes = deps.quotes.forJob(job.id)
            val pending = quotes.singleOrNull { it.id == quoteId && it.status == QuoteStatus.PENDING } ?: return@onJob JobOutcome.Conflict(job)
            val moved = move(job, event, principal.source(actor, now)) { current, to ->
                if (approve) current.priced(pending.amount).copy(status = to) else current.priced(null).copy(status = to)
            }
            if (moved is JobOutcome.Done) {
                if (approve) {
                    quotes.filter { it.status == QuoteStatus.APPROVED }.forEach { deps.quotes.decide(it.id, QuoteStatus.APPROVED, QuoteStatus.SUPERSEDED, now) }
                }
                check(deps.quotes.decide(pending.id, QuoteStatus.PENDING, if (approve) QuoteStatus.APPROVED else QuoteStatus.REJECTED, now))
            }
            moved
        }
    }
}

/** Statuses in which a cash payment may wait for the customer's confirmation. */
val AWAITING_CONFIRMATION = setOf(JobStatus.COMPLETED, JobStatus.QUOTE_REJECTED)

/**
 * System job (M4 scheduler): a cash payment the customer neither confirmed nor disputed within
 * [JobRules.paymentConfirmWindow] counts as confirmed, and the job becomes PAID with its settlement
 * (approved 2026-12-11). Each job is settled in its own transaction. Returns how many became PAID.
 */
class AutoConfirmPayments(private val deps: JobDeps) {
    private val transitions = JobTransitions(deps)

    suspend operator fun invoke(): Int {
        val rules = transitions.rules() ?: return 0
        val now = deps.clock.now()
        return deps.jobs.awaitingConfirmation(now - rules.paymentConfirmWindow).count { candidate ->
            transitions.inTransaction {
                val job = deps.jobs.findById(candidate.id)
                val cash = job?.cashReceivedAt
                if (job == null || cash == null || job.paymentConfirmedAt != null || job.status !in AWAITING_CONFIRMATION) return@inTransaction false
                if (!rules.isPaymentAutoConfirmed(cash, now)) return@inTransaction false
                val source = ChangeSource(JobActor.SYSTEM, null, now, reason = "payment_auto_confirmed")
                payment(deps, job.copy(paymentConfirmedAt = now), job, source, rules) is JobOutcome.Done
            }
        }
    }
}
