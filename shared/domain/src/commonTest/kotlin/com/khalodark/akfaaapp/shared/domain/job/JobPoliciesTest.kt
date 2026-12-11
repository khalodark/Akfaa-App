package com.khalodark.akfaaapp.shared.domain.job

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** Time and place rules with the approved defaults (REQUIREMENTS.md §6-7, open items O-1, O-3, O-4, O-10). */
class JobPoliciesTest {
    private val rules = JobRules()
    private val visit = Instant.parse("2026-12-20T07:00:00Z") // 10:00 in Amman

    @Test
    fun `the approved defaults are the documented platform settings`() {
        assertEquals(Money(5_000), rules.visitFee)
        assertEquals(2_000, rules.commissionRate.value)
        assertEquals(2.hours, rules.cancelCutoff)
        assertEquals(30.minutes, rules.lateThreshold)
        assertEquals(15.minutes, rules.notHomeWait)
        assertEquals(3.days, rules.commissionDue)
        assertEquals(3, rules.noShowSuspendCount)
        assertEquals(30.days, rules.noShowSuspendWindow)
        assertEquals(150.0, rules.arrivalRadiusMetres)
        assertEquals(24.hours, rules.proposalLifetime)
    }

    @Test
    fun `a booked visit can be cancelled up to exactly two hours before it and not later`() {
        assertTrue(rules.canCancel(JobStatus.SCHEDULED, visit, now = visit - 2.hours))
        assertFalse(rules.canCancel(JobStatus.SCHEDULED, visit, now = visit - 2.hours + 1.seconds))
        assertFalse(rules.canCancel(JobStatus.WORKER_ASSIGNED, visit, now = visit - 1.hours))
    }

    @Test
    fun `a request still being negotiated can be cancelled at any time`() {
        assertTrue(rules.canCancel(JobStatus.REQUESTED, visit, now = visit - 10.minutes))
        assertTrue(rules.canCancel(JobStatus.NEGOTIATING, visit, now = visit - 10.minutes))
    }

    @Test
    fun `a proposal expires after 24 hours or 2 hours before the visit whichever is first`() {
        val now = Instant.parse("2026-12-10T07:00:00Z")
        assertEquals(ProposalCheck.Valid(now + 24.hours), rules.checkProposal(proposedStart = now + 10.days, now = now))
        assertEquals(ProposalCheck.Valid(now + 3.hours), rules.checkProposal(proposedStart = now + 5.hours, now = now))
    }

    @Test
    fun `a visit less than two hours away cannot be proposed`() {
        val now = Instant.parse("2026-12-10T07:00:00Z")
        assertEquals(ProposalCheck.TooSoon, rules.checkProposal(proposedStart = now + 2.hours, now = now))
        assertEquals(ProposalCheck.TooSoon, rules.checkProposal(proposedStart = now - 1.hours, now = now))
    }

    @Test
    fun `the late check opens 30 minutes after the visit start`() {
        assertEquals(visit + 30.minutes, rules.lateCheckAt(visit))
        assertFalse(rules.isLate(visit, now = visit + 30.minutes - 1.seconds))
        assertTrue(rules.isLate(visit, now = visit + 30.minutes))
    }

    @Test
    fun `arrival counts only within 150 metres of the job address`() {
        val home = GeoPoint(31.9539, 35.9106)
        assertTrue(rules.isAtAddress(home, GeoPoint(31.9549, 35.9106))) // about 111 m north
        assertFalse(rules.isAtAddress(home, GeoPoint(31.9559, 35.9106))) // about 222 m north
    }

    @Test
    fun `customer not home needs 15 minutes on site a position at the address and a message`() {
        val home = GeoPoint(31.9539, 35.9106)
        val arrived = visit + 5.minutes
        val ok = rules.checkNotHome(arrived, now = arrived + 15.minutes, home, position = home, messagedAfterArrival = true)
        assertEquals(NotHomeCheck.Allowed, ok)
        assertEquals(
            NotHomeCheck.TooEarly(arrived + 15.minutes),
            rules.checkNotHome(arrived, now = arrived + 14.minutes, home, position = home, messagedAfterArrival = true),
        )
        assertEquals(
            NotHomeCheck.NotAtAddress,
            rules.checkNotHome(arrived, now = arrived + 20.minutes, home, position = GeoPoint(31.96, 35.92), messagedAfterArrival = true),
        )
        assertEquals(
            NotHomeCheck.NoMessage,
            rules.checkNotHome(arrived, now = arrived + 20.minutes, home, position = home, messagedAfterArrival = false),
        )
    }

    @Test
    fun `the first provider no-show gives half the visit fee off and later ones a free visit`() {
        assertEquals(Money(2_500), rules.noShowDiscount(visitFee = Money(5_000), earlierNoShows = 0))
        assertEquals(Money(5_000), rules.noShowDiscount(visitFee = Money(5_000), earlierNoShows = 1))
        assertEquals(Money(5_000), rules.noShowDiscount(visitFee = Money(5_000), earlierNoShows = 4))
    }

    @Test
    fun `three no-shows within 30 days suspend the provider`() {
        val now = Instant.parse("2026-12-30T12:00:00Z")
        assertFalse(rules.shouldSuspend(listOf(now - 1.days, now), now))
        assertTrue(rules.shouldSuspend(listOf(now - 29.days, now - 1.days, now), now))
        assertFalse(rules.shouldSuspend(listOf(now - 30.days, now - 1.days, now), now))
    }

    @Test
    fun `a payment the customer does not answer counts as confirmed 24 hours after the cash receipt`() {
        val cash = Instant.parse("2026-12-20T10:00:00Z")
        assertEquals(cash + 24.hours, rules.paymentAutoConfirmAt(cash))
        assertFalse(rules.isPaymentAutoConfirmed(cash, cash + 24.hours - 1.minutes))
        assertTrue(rules.isPaymentAutoConfirmed(cash, cash + 24.hours))
    }
}
