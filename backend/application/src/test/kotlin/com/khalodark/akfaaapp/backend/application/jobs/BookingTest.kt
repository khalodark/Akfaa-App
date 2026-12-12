package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.BasisPoints
import com.khalodark.akfaaapp.shared.domain.money.CustomerEntryType
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.LedgerEntryType
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

/** Request, negotiate, accept, decline, cancel and assign (REQUIREMENTS.md §4-6). */
class BookingTest {
    private val world = JobWorld()
    private val now get() = world.clock.now()
    private val request = RequestVisit(world.deps)
    private val counter = CounterPropose(world.deps)
    private val accept = AcceptProposal(world.deps)
    private val decline = DeclineRequest(world.deps)
    private val cancel = CancelJob(world.deps)
    private val assign = AssignWorker(world.deps)

    private fun visit(provider: ProviderAccount = world.company, start: kotlin.time.Instant = now + 3.days) =
        VisitRequest(provider.id, world.category, "Jabal Amman", world.home, "Leaking pipe", start)

    private suspend fun requested(provider: ProviderAccount = world.company): Job =
        (request(world.customer, visit(provider)) as JobOutcome.Done).value

    private suspend fun scheduled(provider: ProviderAccount = world.company, start: kotlin.time.Instant = now + 3.days): Job {
        val job = (request(world.customer, visit(provider, start)) as JobOutcome.Done).value
        val ownerOf = if (provider == world.company) world.owner else world.freelancerOwner
        val pending = world.proposals.pending(job.id)!!
        return (accept(ownerOf, job.id, pending.id) as JobOutcome.Done).value
    }

    @Test
    fun `a customer request creates a requested job with a first proposal and a history row`() = runTest {
        val job = requested()

        assertEquals(JobStatus.REQUESTED, job.status)
        assertEquals(world.customer.userId, job.customerId)
        assertEquals(world.company.id, job.providerId)
        val proposal = world.proposals.pending(job.id)!!
        assertEquals(1, proposal.round)
        assertEquals(Party.CUSTOMER, proposal.proposedBy)
        assertEquals(now + 24.hours, proposal.expiresAt)
        assertEquals(listOf(null to JobStatus.REQUESTED), world.jobs.history(job.id).map { it.from to it.to })
        assertEquals(job.id, world.events.updates.single().job.id)
    }

    @Test
    fun `only customers request visits, and only from active providers that offer the service`() = runTest {
        assertEquals(JobOutcome.Forbidden, request(world.owner, visit()))
        world.providers.providers[world.company.id] = world.company.copy(status = ProviderStatus.SUSPENDED)
        assertEquals(JobOutcome.Rejected(JobRule.PROVIDER_UNAVAILABLE), request(world.customer, visit()))
        world.providers.services.clear()
        assertEquals(JobOutcome.Rejected(JobRule.CATEGORY_NOT_OFFERED), request(world.customer, visit(world.freelancer)))
    }

    @Test
    fun `a provider with overdue commission cannot be booked`() = runTest {
        world.ledger.postProvider(
            world.freelancer.id, null, listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-5_000), now - 1.days)), now,
        )
        assertEquals(JobOutcome.Rejected(JobRule.PROVIDER_UNAVAILABLE), request(world.customer, visit(world.freelancer)))
    }

    @Test
    fun `a visit too close to propose, or with no visit fee set, is refused`() = runTest {
        assertEquals(JobOutcome.Rejected(JobRule.PROPOSAL_TOO_SOON), request(world.customer, visit(start = now + 2.hours)))
        world.settings = world.settings.copy(visitFeeFils = null)
        assertEquals(JobOutcome.Rejected(JobRule.BOOKING_CLOSED), request(world.customer, visit()))
    }

    @Test
    fun `a new booking reserves the customer's discount and owed fee once`() = runTest {
        world.ledger.postCustomer(
            world.customer.userId, null,
            listOf(
                CustomerLedgerEntry(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, Money(-2_500)),
                CustomerLedgerEntry(CustomerEntryType.NOT_HOME_FEE_OWED, Money(5_000)),
            ),
            now,
        )
        val first = requested()
        val second = requested(world.freelancer)

        assertEquals(Money(2_500) to Money(5_000), first.discount to first.owedFeeApplied)
        assertEquals(Money.ZERO to Money.ZERO, second.discount to second.owedFeeApplied)
    }

    @Test
    fun `the provider counters, then the customer accepts and the visit fee and rate are recorded`() = runTest {
        val job = requested()
        val first = world.proposals.pending(job.id)!!

        val countered = assertIs<JobOutcome.Done<Job>>(counter(world.owner, job.id, now + 4.days)).value
        assertEquals(JobStatus.NEGOTIATING, countered.status)
        val second = world.proposals.pending(job.id)!!
        assertEquals(2, second.round)
        assertEquals(Party.PROVIDER, second.proposedBy)
        assertEquals(ProposalStatus.COUNTERED, world.proposals.proposals.first { it.id == first.id }.status)

        assertEquals(JobOutcome.Rejected(JobRule.OWN_PROPOSAL), accept(world.owner, job.id, second.id))
        val booked = assertIs<JobOutcome.Done<Job>>(accept(world.customer, job.id, second.id)).value
        assertEquals(JobStatus.SCHEDULED, booked.status)
        assertEquals(now + 4.days, booked.scheduledStart)
        assertEquals(Money(5_000), booked.visitFee)
        assertEquals(BasisPoints(2_000), booked.commissionRate)
        assertEquals(ProposalStatus.ACCEPTED, world.proposals.proposals.first { it.id == second.id }.status)
    }

    @Test
    fun `nobody counters their own pending proposal and a decided proposal cannot be accepted again`() = runTest {
        val job = requested()
        val first = world.proposals.pending(job.id)!!
        assertEquals(JobOutcome.Rejected(JobRule.OWN_PROPOSAL), counter(world.customer, job.id, now + 5.days))
        accept(world.owner, job.id, first.id)
        assertIs<JobOutcome.Conflict>(accept(world.owner, job.id, first.id))
    }

    @Test
    fun `strangers do not see the job and a worker cannot negotiate`() = runTest {
        val job = requested()
        val pending = world.proposals.pending(job.id)!!
        assertEquals(JobOutcome.NotFound, accept(world.otherCustomer, job.id, pending.id))
        assertEquals(JobOutcome.NotFound, accept(world.freelancerOwner, job.id, pending.id))
        assertEquals(JobOutcome.NotFound, counter(world.worker, job.id, now + 4.days), "an unassigned worker does not see it")
        assertEquals(JobOutcome.NotFound, accept(world.customer, kotlin.uuid.Uuid.generateV7(), pending.id))
    }

    @Test
    fun `the owner declines a request and its proposal is withdrawn`() = runTest {
        val job = requested()
        assertEquals(JobOutcome.Forbidden, decline(world.customer, job.id))
        assertEquals(JobStatus.DECLINED, assertIs<JobOutcome.Done<Job>>(decline(world.owner, job.id)).value.status)
        assertEquals(listOf(ProposalStatus.WITHDRAWN), world.proposals.proposals.map { it.status })
    }

    @Test
    fun `a booked visit can be cancelled until two hours before it`() = runTest {
        val job = scheduled(start = now + 3.hours)
        world.clock.advanceBy(61.minutes)
        assertEquals(JobOutcome.Rejected(JobRule.CANCEL_WINDOW_CLOSED), cancel(world.customer, job.id))
        assertEquals(JobOutcome.Rejected(JobRule.CANCEL_WINDOW_CLOSED), cancel(world.owner, job.id))

        val later = scheduled(start = now + 1.days)
        assertEquals(JobStatus.CANCELLED_BY_PROVIDER, assertIs<JobOutcome.Done<Job>>(cancel(world.owner, later.id)).value.status)
    }

    @Test
    fun `a customer cancels a request under negotiation at any time`() = runTest {
        val job = requested()
        assertEquals(JobStatus.CANCELLED_BY_CUSTOMER, assertIs<JobOutcome.Done<Job>>(cancel(world.customer, job.id)).value.status)
        assertEquals(ProposalStatus.WITHDRAWN, world.proposals.proposals.single().status)
    }

    @Test
    fun `a company owner assigns one of their workers, who then sees the job`() = runTest {
        val job = scheduled()
        assertEquals(JobOutcome.Rejected(JobRule.WORKER_INVALID), assign(world.owner, job.id, world.freelancerOwner.userId))
        val assigned = assertIs<JobOutcome.Done<Job>>(assign(world.owner, job.id, world.worker.userId)).value
        assertEquals(JobStatus.WORKER_ASSIGNED, assigned.status)
        assertEquals(world.worker.userId, assigned.assignedWorkerId)
        assertEquals(com.khalodark.akfaaapp.shared.domain.job.JobActor.PROVIDER_WORKER, world.deps.access.actorFor(world.worker, assigned))
    }

    @Test
    fun `freelancers and shops do not assign workers`() = runTest {
        val job = scheduled(world.freelancer)
        assertEquals(JobOutcome.Rejected(JobRule.NOT_A_COMPANY), assign(world.freelancerOwner, job.id, world.freelancerOwner.userId))
    }

    @Test
    fun `the owner re-assigns a worker until the job is on the way`() = runTest {
        val second = com.khalodark.akfaaapp.backend.application.auth.Principal(
            kotlin.uuid.Uuid.generateV7(), kotlin.uuid.Uuid.generateV7(),
            com.khalodark.akfaaapp.backend.application.auth.ClientApp.PROVIDER, setOf(com.khalodark.akfaaapp.backend.application.auth.Role.PROVIDER_WORKER),
        )
        world.providers.members[second.userId] = ProviderMembership(world.company.id, second.userId, owner = false)
        val job = scheduled(start = now + 1.days)
        assign(world.owner, job.id, world.worker.userId)
        assertEquals(second.userId, assertIs<JobOutcome.Done<Job>>(assign(world.owner, job.id, second.userId)).value.assignedWorkerId)
        assertEquals(null, world.deps.access.actorFor(world.worker, world.jobs.findById(job.id)!!), "the first worker no longer sees it")

        world.clock.advanceBy(1.days)
        RecordJobEvent(world.deps)(second, job.id, FieldEvent(FieldEventType.ON_THE_WAY, now, world.home))
        assertIs<JobOutcome.Conflict>(assign(world.owner, job.id, world.worker.userId))
    }
}
