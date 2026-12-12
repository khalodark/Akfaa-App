package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.CustomerEntryType
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.LedgerEntryType
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Provider no-shows and late checks (§7.4, O-4), ratings and disputes (§4). */
class AftercareTest {
    private val world = JobWorld()
    private val now get() = world.clock.now()
    private val request = RequestVisit(world.deps)
    private val accept = AcceptProposal(world.deps)
    private val event = RecordJobEvent(world.deps)
    private val confirm = ConfirmPayment(world.deps)
    private val report = ReportProviderNoShow(world.deps)
    private val resolveLate = ResolveLateCheck(world.deps)
    private val rate = RateJob(world.deps)
    private val openDispute = OpenDispute(world.deps)
    private val resolveDispute = ResolveDispute(world.deps)

    private fun done(outcome: JobOutcome<Job>) = assertIs<JobOutcome.Done<Job>>(outcome).value

    /** A freelancer job for [customer], scheduled a day ahead, with time moved to its start. */
    private suspend fun visitDay(customer: Principal = world.customer): Job {
        val start = now + 1.days
        val job = done(request(customer, VisitRequest(world.freelancer.id, world.category, "Sweifieh", world.home, null, start)))
        val booked = done(accept(world.freelancerOwner, job.id, world.proposals.pending(job.id)!!.id))
        world.clock.setTo(start)
        return booked
    }

    private suspend fun paidJob(): Job {
        val job = visitDay()
        listOf(FieldEventType.ON_THE_WAY, FieldEventType.ARRIVED, FieldEventType.COMPLETED).forEach {
            done(event(world.freelancerOwner, job.id, FieldEvent(it, now, world.home)))
        }
        done(event(world.freelancerOwner, job.id, FieldEvent(FieldEventType.CASH_RECEIVED, now, world.home, Money(5_000))))
        return done(confirm(world.customer, job.id))
    }

    private suspend fun noShow(customer: Principal = world.customer): Job {
        val job = visitDay(customer)
        world.clock.advanceBy(30.minutes)
        done(report(customer, job.id))
        return done(resolveLate(world.admin, job.id, LateCheckOutcome.NO_SHOW))
    }

    @Test
    fun `the customer reports a late provider only from 30 minutes after the start, once`() = runTest {
        val job = visitDay()
        world.clock.advanceBy(29.minutes)
        assertEquals(JobOutcome.Rejected(JobRule.NOT_LATE_YET), report(world.customer, job.id))
        world.clock.advanceBy(1.minutes)
        done(report(world.customer, job.id))
        done(report(world.customer, job.id))
        assertEquals(1, world.lateChecks.checks.size)
        assertEquals(JobOutcome.Forbidden, report(world.freelancerOwner, job.id))
    }

    @Test
    fun `the admin gives more time and the check closes with the new ETA`() = runTest {
        val job = visitDay()
        world.clock.advanceBy(31.minutes)
        done(report(world.customer, job.id))
        val eta = now + 20.minutes
        assertEquals(JobStatus.SCHEDULED, done(resolveLate(world.admin, job.id, LateCheckOutcome.MORE_TIME, eta)).status)
        val check = world.lateChecks.checks.single()
        assertEquals(eta, check.newEta)
        assertEquals(world.admin.userId, check.adminId)
        assertIs<JobOutcome.Conflict>(resolveLate(world.admin, job.id, LateCheckOutcome.NO_SHOW), "no open check left")
        assertEquals(JobOutcome.Forbidden, resolveLate(world.customer, job.id, LateCheckOutcome.NO_SHOW))
    }

    @Test
    fun `a first no-show gives the customer half the visit fee off and charges the provider`() = runTest {
        val job = noShow()
        assertEquals(JobStatus.PROVIDER_NO_SHOW, job.status)
        assertEquals(
            listOf(ProviderLedgerEntry(LedgerEntryType.NO_SHOW_DISCOUNT_CHARGE, Money(-2_500), now + 3.days)),
            world.ledger.providerEntries(world.freelancer.id),
        )
        assertEquals(listOf(CustomerLedgerEntry(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, Money(-2_500))), world.ledger.customerEntries(world.customer.userId))
        assertEquals("late_check.no_show", world.audit.entries.single().action)
    }

    @Test
    fun `from the second no-show the next visit is free, and the third in 30 days suspends the provider`() = runTest {
        noShow()
        noShow(world.otherCustomer)
        assertEquals(Money(-5_000), world.ledger.customerEntries(world.otherCustomer.userId).single().amount)
        assertEquals(ProviderStatus.ACTIVE, world.providers.providers.getValue(world.freelancer.id).status)

        world.clock.advanceBy(1.hours)
        val third = visitDay(world.otherCustomer)
        world.clock.advanceBy(30.minutes)
        done(report(world.otherCustomer, third.id))
        done(resolveLate(world.admin, third.id, LateCheckOutcome.NO_SHOW))

        assertEquals(ProviderStatus.SUSPENDED, world.providers.providers.getValue(world.freelancer.id).status)
        val sanction = world.providers.sanctions.single()
        assertEquals(SanctionKind.SUSPENSION to SanctionSource.AUTO, sanction.kind to sanction.source)
    }

    @Test
    fun `ratings go both ways once each after payment`() = runTest {
        val job = paidJob()
        assertEquals(JobOutcome.Rejected(JobRule.RATING_INVALID), rate(world.customer, job.id, 6, emptyList(), null))
        done(rate(world.customer, job.id, 5, listOf("on_time"), "Great"))
        assertEquals(JobOutcome.Rejected(JobRule.ALREADY_RATED), rate(world.customer, job.id, 4, emptyList(), null))
        done(rate(world.freelancerOwner, job.id, 4, emptyList(), null))

        val (byCustomer, byProvider) = world.ratings.ratings
        assertEquals(RateeKind.PROVIDER to world.freelancer.id, byCustomer.rateeKind to byCustomer.rateeId)
        assertEquals(RateeKind.CUSTOMER to world.customer.userId, byProvider.rateeKind to byProvider.rateeId)
    }

    @Test
    fun `a job is rated only once paid`() = runTest {
        val job = visitDay()
        assertIs<JobOutcome.Conflict>(rate(world.customer, job.id, 5, emptyList(), null))
    }

    @Test
    fun `a dispute freezes the job until an admin resolves it`() = runTest {
        val job = visitDay()
        assertEquals(JobOutcome.Rejected(JobRule.REASON_REQUIRED), openDispute(world.customer, job.id, " "))
        assertEquals(JobStatus.DISPUTED, done(openDispute(world.customer, job.id, "He asked for more money")).status)
        assertIs<JobOutcome.Conflict>(event(world.freelancerOwner, job.id, FieldEvent(FieldEventType.ON_THE_WAY, now, world.home)))
        assertNotNull(world.disputes.openFor(job.id))

        assertEquals(JobOutcome.Forbidden, resolveDispute(world.customer, job.id, JobStatus.SCHEDULED, "closing"))
        assertIs<JobOutcome.Conflict>(resolveDispute(world.admin, job.id, JobStatus.ON_THE_WAY, "not allowed"))
        assertEquals(JobStatus.SCHEDULED, done(resolveDispute(world.admin, job.id, JobStatus.SCHEDULED, "Talked to both")).status)
        assertNull(world.disputes.openFor(job.id))
        assertEquals("Talked to both", world.disputes.disputes.single().resolutionNote)
        assertTrue(world.audit.entries.any { it.action == "dispute.resolve" })
    }
}
