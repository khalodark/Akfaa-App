package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.LedgerEntryType
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** The scheduler's job-workflow work (M4), driven by a fake clock. Every job is safe to run twice. */
class JobSchedulesTest {
    private val world = JobWorld()
    private val now get() = world.clock.now()
    private val request = RequestVisit(world.deps)
    private val accept = AcceptProposal(world.deps)
    private val assign = AssignWorker(world.deps)
    private val schedules = JobSchedules(world.deps, world.notifier, world.purges)

    private fun done(outcome: JobOutcome<Job>) = assertIs<JobOutcome.Done<Job>>(outcome).value

    private suspend fun requested(provider: ProviderAccount = world.freelancer, startIn: kotlin.time.Duration = 3.days) =
        done(request(world.customer, VisitRequest(provider.id, world.category, "Marj Al Hamam", world.home, null, now + startIn)))

    private suspend fun scheduled(provider: ProviderAccount = world.freelancer, startIn: kotlin.time.Duration = 3.days): Job {
        val job = requested(provider, startIn)
        val owner = if (provider == world.company) world.owner else world.freelancerOwner
        return done(accept(owner, job.id, world.proposals.pending(job.id)!!.id))
    }

    private fun sent(type: String) = world.notifications.sent.filter { it.type == type }

    @Test
    fun `an unanswered proposal expires the request and tells both sides`() = runTest {
        val job = requested()
        world.clock.advanceBy(24.hours - 1.minutes)
        schedules.expireProposals.run(now)
        assertEquals(JobStatus.REQUESTED, world.jobs.findById(job.id)!!.status)

        world.clock.advanceBy(1.minutes)
        schedules.expireProposals.run(now)
        schedules.expireProposals.run(now)
        assertEquals(JobStatus.EXPIRED, world.jobs.findById(job.id)!!.status)
        assertEquals(ProposalStatus.EXPIRED, world.proposals.proposals.single().status)
        assertEquals(setOf(world.customer.userId, world.freelancerOwner.userId), sent("proposal_expired").map { it.userId }.toSet())
        assertEquals(HistoryActor.SYSTEM, world.jobs.history(job.id).last().actor)
    }

    @Test
    fun `reminders go out 24 hours and 1 hour before, once each, to the customer and the assigned worker`() = runTest {
        val job = scheduled(world.company, startIn = 2.days)
        done(assign(world.owner, job.id, world.worker.userId))

        world.clock.advanceBy(1.days - 1.minutes)
        schedules.reminders.run(now)
        assertEquals(emptyList(), sent("reminder_24h"))
        world.clock.advanceBy(1.minutes)
        schedules.reminders.run(now)
        schedules.reminders.run(now)
        assertEquals(setOf(world.customer.userId, world.worker.userId), sent("reminder_24h").map { it.userId }.toSet())
        assertEquals(2, sent("reminder_24h").size)

        world.clock.advanceBy(23.hours)
        schedules.reminders.run(now)
        assertEquals(2, sent("reminder_1h").size)
        assertEquals(2, world.push.pushes.count { it.type == "reminder_1h" })
    }

    @Test
    fun `a booking made inside 24 hours gets only the 1-hour reminder`() = runTest {
        scheduled(startIn = 5.hours)
        schedules.reminders.run(now)
        assertEquals(emptyList(), sent("reminder_24h"))
        world.clock.advanceBy(4.hours)
        schedules.reminders.run(now)
        assertEquals(2, sent("reminder_1h").size, "customer and the freelancer owner")
    }

    @Test
    fun `a late check opens 30 minutes after the start and again after the extra time runs out`() = runTest {
        val job = scheduled(startIn = 1.days)
        world.clock.advanceBy(1.days + 29.minutes)
        schedules.lateChecks.run(now)
        assertEquals(0, world.lateChecks.checks.size)

        world.clock.advanceBy(1.minutes)
        schedules.lateChecks.run(now)
        schedules.lateChecks.run(now)
        assertEquals(1, world.lateChecks.checks.size)

        done(ResolveLateCheck(world.deps)(world.admin, job.id, LateCheckOutcome.MORE_TIME, now + 20.minutes))
        world.clock.advanceBy(19.minutes)
        schedules.lateChecks.run(now)
        assertEquals(1, world.lateChecks.checks.size)
        world.clock.advanceBy(1.minutes)
        schedules.lateChecks.run(now)
        assertEquals(2, world.lateChecks.checks.size)
        assertEquals(1, world.lateChecks.openChecks().size)
    }

    @Test
    fun `no late check once the provider has arrived or the check said arrived`() = runTest {
        val job = scheduled(startIn = 1.days)
        world.clock.advanceBy(1.days)
        done(RecordJobEvent(world.deps)(world.freelancerOwner, job.id, FieldEvent(FieldEventType.ON_THE_WAY, now, world.home)))
        done(RecordJobEvent(world.deps)(world.freelancerOwner, job.id, FieldEvent(FieldEventType.ARRIVED, now, world.home)))
        world.clock.advanceBy(2.hours)
        schedules.lateChecks.run(now)
        assertEquals(0, world.lateChecks.checks.size)

        val other = scheduled(startIn = 1.days)
        world.clock.advanceBy(1.days + 31.minutes)
        schedules.lateChecks.run(now)
        done(ResolveLateCheck(world.deps)(world.admin, other.id, LateCheckOutcome.ARRIVED))
        world.clock.advanceBy(1.hours)
        schedules.lateChecks.run(now)
        assertEquals(1, world.lateChecks.checks.size)
    }

    @Test
    fun `commission notices warn a day before the due date and when the provider is blocked, once a day`() = runTest {
        val id = world.freelancer.id
        world.ledger.postProvider(id, null, listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-2_000), now + 3.days)), now)
        world.clock.advanceBy(2.days - 1.minutes)
        schedules.commissionNotices.run(now)
        assertEquals(emptyList(), sent("commission_due_soon"))
        world.clock.advanceBy(2.minutes)
        schedules.commissionNotices.run(now)
        schedules.commissionNotices.run(now)
        assertEquals(listOf(world.freelancerOwner.userId), sent("commission_due_soon").map { it.userId })

        world.clock.advanceBy(1.days)
        schedules.commissionNotices.run(now)
        schedules.commissionNotices.run(now)
        assertEquals(listOf(world.freelancerOwner.userId), sent("commission_blocked").map { it.userId })
        world.clock.advanceBy(1.days)
        schedules.commissionNotices.run(now)
        assertEquals(2, sent("commission_blocked").size, "reminded again the next day while still blocked")
    }

    @Test
    fun `a CliQ payment before the due date means no notice`() = runTest {
        val id = world.freelancer.id
        world.ledger.postProvider(id, null, listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-2_000), now + 3.days)), now)
        RecordCliqPayment(world.deps)(world.admin, id, Money(2_000), "CLIQ-5")
        world.clock.advanceBy(5.days)
        schedules.commissionNotices.run(now)
        assertTrue(world.notifications.sent.isEmpty())
    }

    @Test
    fun `retention purges run with the scheduler's time`() = runTest {
        schedules.retention.run(now)
        assertEquals(listOf(now), world.purges.calls)
    }

    @Test
    fun `every job has a unique name`() {
        val names = schedules.all.map { it.name }
        assertEquals(names.toSet().size, names.size)
        assertEquals(listOf("jobs.expire_proposals", "jobs.reminders", "jobs.late_checks", "jobs.commission_notices", "jobs.auto_confirm_payments", "retention.purge"), names)
    }
}
