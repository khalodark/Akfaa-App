package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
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
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/** The visit: travel, arrival, quotes, completion, payment and customer not home (§5-7). */
class VisitTest {
    private val world = JobWorld()
    private val now get() = world.clock.now()
    private val request = RequestVisit(world.deps)
    private val accept = AcceptProposal(world.deps)
    private val assign = AssignWorker(world.deps)
    private val event = RecordJobEvent(world.deps)
    private val confirm = ConfirmPayment(world.deps)
    private val sendQuote = SendQuote(world.deps)
    private val decide = DecideQuote(world.deps)
    private val far = GeoPoint(31.99, 35.95)

    /** A freelancer job scheduled for [hoursAhead] hours from now, with time moved to the visit. */
    private suspend fun visitDay(provider: ProviderAccount = world.freelancer, hoursAhead: Int = 26): Job {
        val start = now + hoursAhead.hours
        val job = (request(world.customer, VisitRequest(provider.id, world.category, "Abdoun", world.home, null, start)) as JobOutcome.Done).value
        val ownerOf = if (provider == world.company) world.owner else world.freelancerOwner
        val scheduled = (accept(ownerOf, job.id, world.proposals.pending(job.id)!!.id) as JobOutcome.Done).value
        world.clock.setTo(start)
        return scheduled
    }

    private suspend fun step(job: Job, type: FieldEventType, location: GeoPoint? = world.home, amount: Money? = null, key: String? = null, by: com.khalodark.akfaaapp.backend.application.auth.Principal = world.freelancerOwner) =
        event(by, job.id, FieldEvent(type, occurredAt = now, location = location, amount = amount), key)

    private fun done(outcome: JobOutcome<Job>) = assertIs<JobOutcome.Done<Job>>(outcome).value

    @Test
    fun `a freelancer job goes from travel to paid and books 20 percent commission due in 3 days`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        world.clock.advanceBy(20.minutes)
        val arrived = done(step(job, FieldEventType.ARRIVED))
        assertEquals(now, arrived.arrivedAt)

        val quote = done(sendQuote(world.freelancerOwner, job.id, Money(20_000), "New mixer tap"))
        assertEquals(JobStatus.QUOTE_SENT, quote.status)
        val quoteId = world.quotes.forJob(job.id).single().id
        assertEquals(JobStatus.IN_PROGRESS, done(decide(world.customer, job.id, quoteId, approve = true)).status)

        val completed = done(step(job, FieldEventType.COMPLETED))
        assertEquals(Money(20_000), completed.repair)
        assertEquals(Money(25_000), completed.total)
        assertEquals(Money(5_000), completed.commission)

        assertEquals(JobStatus.COMPLETED, done(step(job, FieldEventType.CASH_RECEIVED, amount = Money(25_000))).status, "waits for the customer")
        val paid = done(confirm(world.customer, job.id))
        assertEquals(JobStatus.PAID, paid.status)
        assertEquals(
            listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-5_000), now + 3.days)),
            world.ledger.providerEntries(world.freelancer.id),
        )
        assertEquals(
            listOf(JobStatus.REQUESTED, JobStatus.SCHEDULED, JobStatus.ON_THE_WAY, JobStatus.ARRIVED, JobStatus.QUOTE_SENT, JobStatus.IN_PROGRESS, JobStatus.COMPLETED, JobStatus.COMPLETED, JobStatus.PAID),
            world.jobs.history(job.id).map { it.to },
        )
    }

    @Test
    fun `arrival needs a position within 150 metres of the address`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        assertEquals(JobOutcome.Rejected(JobRule.LOCATION_REQUIRED), step(job, FieldEventType.ARRIVED, location = null))
        assertEquals(JobOutcome.Rejected(JobRule.NOT_AT_ADDRESS), step(job, FieldEventType.ARRIVED, location = far))
    }

    @Test
    fun `a company job needs a worker before travel and the assigned worker records the visit`() = runTest {
        val job = visitDay(world.company)
        assertEquals(JobOutcome.Rejected(JobRule.WORKER_REQUIRED), step(job, FieldEventType.ON_THE_WAY, by = world.owner))
        done(assign(world.owner, job.id, world.worker.userId))
        assertEquals(JobStatus.ON_THE_WAY, done(step(job, FieldEventType.ON_THE_WAY, by = world.worker)).status)
        assertEquals(JobOutcome.Forbidden, step(job, FieldEventType.ARRIVED, by = world.customer))
    }

    @Test
    fun `a retried event with the same key changes nothing`() = runTest {
        val job = visitDay()
        val first = done(step(job, FieldEventType.ON_THE_WAY, key = "evt-1"))
        val again = done(step(job, FieldEventType.ON_THE_WAY, key = "evt-1"))
        assertEquals(first, again)
        assertEquals(1, world.jobs.history(job.id).count { it.to == JobStatus.ON_THE_WAY })
    }

    @Test
    fun `an offline event keeps its earlier time but a device clock far ahead is replaced and flagged`() = runTest {
        val job = visitDay()
        world.clock.advanceBy(30.minutes)
        done(event(world.freelancerOwner, job.id, FieldEvent(FieldEventType.ON_THE_WAY, now - 25.minutes, world.home)))
        assertEquals(now - 25.minutes, world.jobs.history(job.id).last().occurredAt)

        world.clock.advanceBy(10.minutes)
        done(event(world.freelancerOwner, job.id, FieldEvent(FieldEventType.ARRIVED, now + 11.minutes, world.home)))
        val arrival = world.jobs.history(job.id).last()
        assertEquals(now, arrival.occurredAt)
        assertEquals("clock_adjusted", arrival.reason)
    }

    @Test
    fun `cash received must match the amount due`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        done(step(job, FieldEventType.ARRIVED))
        val completed = done(step(job, FieldEventType.COMPLETED))
        assertEquals(Money(5_000), completed.total, "nothing to repair: the visit fee only")
        assertEquals(JobOutcome.Rejected(JobRule.AMOUNT_INVALID), step(job, FieldEventType.CASH_RECEIVED))
        assertEquals(JobOutcome.Rejected(JobRule.AMOUNT_MISMATCH), step(job, FieldEventType.CASH_RECEIVED, amount = Money(4_000)))
    }

    @Test
    fun `a rejected quote leaves only the visit fee, with commission on it`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        done(step(job, FieldEventType.ARRIVED))
        done(sendQuote(world.freelancerOwner, job.id, Money(40_000), "Replace heater"))
        val rejected = done(decide(world.customer, job.id, world.quotes.forJob(job.id).single().id, approve = false))
        assertEquals(JobStatus.QUOTE_REJECTED, rejected.status)
        assertEquals(Money(5_000), rejected.total)

        done(confirm(world.customer, job.id))
        assertEquals(JobStatus.PAID, done(step(job, FieldEventType.CASH_RECEIVED, amount = Money(5_000))).status)
        assertEquals(Money(-1_000), world.ledger.providerEntries(world.freelancer.id).single().amount)
    }

    @Test
    fun `a price increase needs a new approval and supersedes the old quote`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        done(step(job, FieldEventType.ARRIVED))
        done(sendQuote(world.freelancerOwner, job.id, Money(20_000), "Valve"))
        done(decide(world.customer, job.id, world.quotes.forJob(job.id).single().id, approve = true))

        assertEquals(JobOutcome.Rejected(JobRule.QUOTE_NOT_INCREASE), sendQuote(world.freelancerOwner, job.id, Money(20_000), "Same"))
        assertEquals(JobStatus.QUOTE_SENT, done(sendQuote(world.freelancerOwner, job.id, Money(30_000), "Also the pipe")).status)
        done(decide(world.customer, job.id, world.quotes.forJob(job.id).last().id, approve = true))

        assertEquals(listOf(QuoteStatus.SUPERSEDED, QuoteStatus.APPROVED), world.quotes.forJob(job.id).map { it.status })
        assertEquals(Money(30_000), world.jobs.findById(job.id)!!.repair)
        assertEquals(JobOutcome.Rejected(JobRule.AMOUNT_INVALID), sendQuote(world.freelancerOwner, job.id, Money(0), null))
    }

    @Test
    fun `only the customer decides a quote, and only the pending one`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        done(step(job, FieldEventType.ARRIVED))
        done(sendQuote(world.freelancerOwner, job.id, Money(20_000), "Valve"))
        val quoteId = world.quotes.forJob(job.id).single().id
        assertEquals(JobOutcome.Forbidden, decide(world.freelancerOwner, job.id, quoteId, approve = true))
        assertIs<JobOutcome.Conflict>(decide(world.customer, job.id, Uuid.generateV7(), approve = true))
    }

    @Test
    fun `customer not home needs 15 minutes on site and a message, then credits the provider`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        val arrived = done(step(job, FieldEventType.ARRIVED))
        world.clock.advanceBy(10.minutes)
        assertEquals(JobOutcome.Rejected(JobRule.NOT_HOME_TOO_EARLY), step(job, FieldEventType.CUSTOMER_NOT_HOME))
        world.clock.advanceBy(6.minutes)
        assertEquals(JobOutcome.Rejected(JobRule.NO_MESSAGE_SENT), step(job, FieldEventType.CUSTOMER_NOT_HOME))
        assertEquals(JobOutcome.Rejected(JobRule.NOT_AT_ADDRESS), step(job, FieldEventType.CUSTOMER_NOT_HOME, location = far))

        world.messages.providerMessages[job.id] = mutableListOf(arrived.arrivedAt!! + 1.minutes)
        assertEquals(JobStatus.CUSTOMER_NOT_HOME, done(step(job, FieldEventType.CUSTOMER_NOT_HOME)).status)
        assertEquals(listOf(ProviderLedgerEntry(LedgerEntryType.NO_SHOW_CREDIT, Money(4_000))), world.ledger.providerEntries(world.freelancer.id))
        assertEquals(listOf(CustomerLedgerEntry(CustomerEntryType.NOT_HOME_FEE_OWED, Money(5_000))), world.ledger.customerEntries(world.customer.userId))
    }

    @Test
    fun `a reserved no-show discount lowers the cash due and is reimbursed to this provider`() = runTest {
        world.ledger.postCustomer(world.customer.userId, null, listOf(CustomerLedgerEntry(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, Money(-2_500))), now)
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        done(step(job, FieldEventType.ARRIVED))
        done(step(job, FieldEventType.COMPLETED))
        done(step(job, FieldEventType.CASH_RECEIVED, amount = Money(2_500)))
        done(confirm(world.customer, job.id))

        assertEquals(Money(1_500), world.ledger.providerEntries(world.freelancer.id).fold(Money.ZERO) { sum, it -> sum + it.amount })
        assertEquals(
            listOf(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, CustomerEntryType.DISCOUNT_APPLIED),
            world.ledger.customerEntries(world.customer.userId).map { it.type },
        )
    }

    @Test
    fun `only the customer confirms payment from the customer side`() = runTest {
        val job = visitDay()
        assertEquals(JobOutcome.Forbidden, confirm(world.freelancerOwner, job.id))
        assertIs<JobOutcome.Conflict>(confirm(world.customer, job.id), "nothing to confirm before completion")
    }

    @Test
    fun `an unanswered cash payment becomes paid 24 hours after the receipt`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        done(step(job, FieldEventType.ARRIVED))
        done(step(job, FieldEventType.COMPLETED))
        done(step(job, FieldEventType.CASH_RECEIVED, amount = Money(5_000)))
        val autoConfirm = AutoConfirmPayments(world.deps)

        world.clock.advanceBy(23.hours)
        assertEquals(0, autoConfirm())
        world.clock.advanceBy(1.hours)
        assertEquals(1, autoConfirm())

        val paid = world.jobs.findById(job.id)!!
        assertEquals(JobStatus.PAID, paid.status)
        assertEquals(now, paid.paymentConfirmedAt)
        assertEquals(HistoryActor.SYSTEM, world.jobs.history(job.id).last().actor)
        assertEquals(listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-1_000), now + 3.days)), world.ledger.providerEntries(world.freelancer.id))
        assertEquals(0, autoConfirm(), "nothing left to confirm")
    }

    @Test
    fun `a dispute inside the 24 hours stops the automatic confirmation`() = runTest {
        val job = visitDay()
        done(step(job, FieldEventType.ON_THE_WAY))
        done(step(job, FieldEventType.ARRIVED))
        done(step(job, FieldEventType.COMPLETED))
        done(step(job, FieldEventType.CASH_RECEIVED, amount = Money(5_000)))
        done(OpenDispute(world.deps)(world.customer, job.id, "I paid less than that"))
        world.clock.advanceBy(25.hours)
        assertEquals(0, AutoConfirmPayments(world.deps)())
        assertEquals(JobStatus.DISPUTED, world.jobs.findById(job.id)!!.status)
    }
}
