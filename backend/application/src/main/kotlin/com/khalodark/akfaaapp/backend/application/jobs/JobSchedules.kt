package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.notifications.Notification
import com.khalodark.akfaaapp.backend.application.notifications.Notifier
import com.khalodark.akfaaapp.backend.application.scheduling.ScheduledJob
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobEvent
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedger
import java.time.ZoneId
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.uuid.Uuid

/** Port: deletes data past its retention period (DATABASE.md §5). */
fun interface RetentionPurges {
    /** Deletes what has expired at [now]. */
    suspend fun purge(now: Instant)
}

/**
 * The scheduler's job-workflow work (ARCHITECTURE.md §4). Each job finds its own due work at the tick's
 * `now` and is safe to run twice: state changes are version-checked and notifications carry dedupe keys.
 * No-show suspension is not here: it is applied when an admin declares the no-show (ResolveLateCheck).
 */
class JobSchedules(private val deps: JobDeps, private val notifier: Notifier, private val purges: RetentionPurges) {
    private val transitions = JobTransitions(deps)

    /** Pending proposals past their lifetime expire the job (REQUESTED or NEGOTIATING → EXPIRED). */
    val expireProposals = job("jobs.expire_proposals") { now ->
        deps.proposals.dueForExpiry(now).forEach { proposal ->
            val expired = transitions.inTransaction {
                if (!deps.proposals.decide(proposal.id, ProposalStatus.EXPIRED, now)) return@inTransaction null
                val job = deps.jobs.findById(proposal.jobId) ?: return@inTransaction null
                (move(job, JobEvent.ExpireProposal, system(now, "proposal_expired")) as? JobOutcome.Done)?.value
            } ?: return@forEach
            notifyAll(listOf(expired.customerId, providerContact(expired)), "proposal_expired", expired, now)
        }
    }

    /** 24 hours and 1 hour before the start, to the customer and the provider's person on the job. */
    val reminders = job("jobs.reminders") { now ->
        deps.jobs.startingBetween(now, now + 1.hours).forEach { remind(it, "reminder_1h", now) }
        deps.jobs.startingBetween(now + 1.hours, now + 1.days).forEach { job ->
            val start = job.scheduledStart ?: return@forEach
            // A booking made inside the last 24 hours gets only the 1-hour reminder.
            val bookedAt = deps.jobs.history(job.id).lastOrNull { it.to == JobStatus.SCHEDULED }?.receivedAt ?: return@forEach
            if (bookedAt <= start - 1.days) remind(job, "reminder_24h", now)
        }
    }

    /** Opens an admin late check 30 minutes after the start, and again when extra time given by an admin runs out. */
    val lateChecks = job("jobs.late_checks") { now ->
        val rules = transitions.rules() ?: return@job
        deps.jobs.notArrivedBy(now - rules.lateThreshold).forEach { job ->
            val latest = deps.lateChecks.latestFor(job.id)
            val due = when {
                latest == null -> true
                latest.closedAt == null -> false
                latest.outcome == LateCheckOutcome.MORE_TIME -> latest.newEta?.let { it <= now } == true
                else -> false
            }
            if (due) deps.lateChecks.open(job.id, now)
        }
    }

    /** Warns the owner a day before commission falls due, then daily (Asia/Amman days) while blocked for it. */
    val commissionNotices = job("jobs.commission_notices") { now ->
        deps.ledger.providersWithDueDebt(now + 1.days).forEach { providerId ->
            val owner = deps.providers.ownerOf(providerId) ?: return@forEach
            val ledger = ProviderLedger(deps.ledger.providerEntries(providerId))
            val data = mapOf("providerId" to providerId.toString())
            when {
                ledger.isBlocked(now) ->
                    notifier.notify(Notification(owner, "commission_blocked", "commission_blocked:$providerId:${ammanDay(now)}", data), now)
                ledger.overdue(now + 1.days) > Money.ZERO ->
                    notifier.notify(Notification(owner, "commission_due_soon", "commission_due_soon:$providerId:${ammanDay(now + 1.days)}", data), now)
            }
        }
    }

    /** Cash payments the customer has not answered for 24 hours become PAID (owner decision, 2026-12-11). */
    val autoConfirmPayments = job("jobs.auto_confirm_payments") { AutoConfirmPayments(deps)() }

    /** Retention purges (OTP challenges, idempotency keys). */
    val retention = job("retention.purge") { now -> purges.purge(now) }

    /** Every job, for the scheduler. */
    val all: List<ScheduledJob> = listOf(expireProposals, reminders, lateChecks, commissionNotices, autoConfirmPayments, retention)

    private suspend fun remind(job: Job, type: String, now: Instant) =
        notifyAll(listOf(job.customerId, job.assignedWorkerId ?: providerContact(job)), type, job, now)

    /** The provider-side person for a job without an assigned worker: the owner. */
    private suspend fun providerContact(job: Job): Uuid? = job.providerId?.let { deps.providers.ownerOf(it) }

    private suspend fun notifyAll(users: List<Uuid?>, type: String, job: Job, now: Instant) {
        val data = mapOf("jobId" to job.id.toString(), "code" to job.publicCode)
        users.filterNotNull().distinct().forEach { notifier.notify(Notification(it, type, "$type:${job.id}", data), now) }
    }

    private fun system(now: Instant, reason: String) = ChangeSource(JobActor.SYSTEM, null, now, reason = reason)

    private fun ammanDay(at: Instant) = at.toJavaInstant().atZone(AMMAN).toLocalDate().toString()

    private fun job(name: String, work: suspend (Instant) -> Unit) = object : ScheduledJob {
        override val name = name
        override suspend fun run(now: Instant) = work(now)
    }

    private companion object {
        val AMMAN: ZoneId = ZoneId.of("Asia/Amman")
    }
}
