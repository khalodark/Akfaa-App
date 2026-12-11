package com.khalodark.akfaaapp.shared.domain.money

import com.khalodark.akfaaapp.shared.domain.job.JobRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/**
 * TESTING.md §3 ledger scenarios with the approved defaults: visit fee 5 JOD, commission 20%.
 * Provider amounts are signed in the provider's favour; customer amounts are positive when owed.
 */
class LedgerScenariosTest {
    private val rules = JobRules()
    private val paidAt = Instant.parse("2026-12-20T09:00:00Z")
    private val settle = Settlement(rules)

    private fun List<ProviderLedgerEntry>.balance() = ProviderLedger(this).balance

    @Test
    fun `normal job - the provider owes 20 percent of visit fee plus repair due in 3 days`() {
        val entries = settle.paid(SettlementInput(visitFee = Money(5_000), repair = Money(20_000), commissionRate = rules.commissionRate), paidAt)
        assertEquals(listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-5_000), dueAt = paidAt + 3.days)), entries.provider)
        assertEquals(Money(-5_000), entries.provider.balance())
        assertEquals(emptyList(), entries.customer)
        assertEquals(Money(25_000), entries.customerPays)
    }

    @Test
    fun `quote rejected - only the visit fee is paid so commission is on the visit fee`() {
        val entries = settle.paid(SettlementInput(visitFee = Money(5_000), repair = Money(0), commissionRate = rules.commissionRate), paidAt)
        assertEquals(Money(-1_000), entries.provider.balance())
        assertEquals(Money(5_000), entries.customerPays)
    }

    @Test
    fun `customer not home - the provider is credited the fee minus commission and the customer owes the fee`() {
        val notHome = settle.customerNotHome(visitFee = Money(5_000), commissionRate = rules.commissionRate)
        assertEquals(listOf(ProviderLedgerEntry(LedgerEntryType.NO_SHOW_CREDIT, Money(4_000))), notHome.provider)
        assertEquals(listOf(CustomerLedgerEntry(CustomerEntryType.NOT_HOME_FEE_OWED, Money(5_000))), notHome.customer)

        // Next booking with another provider: the customer pays the owed fee in cash, which that provider passes on.
        val owed = CustomerLedger(notHome.customer)
        val next = settle.paid(
            SettlementInput(Money(5_000), Money(0), rules.commissionRate, owedFee = owed.owedFee, discount = owed.discount),
            paidAt,
        )
        assertEquals(Money(10_000), next.customerPays)
        assertEquals(Money(-6_000), next.provider.balance())
        assertEquals(Money(0), CustomerLedger(notHome.customer + next.customer).owedFee)
        // The platform keeps exactly the commission on the two visits.
        assertEquals(Money(2_000), -(notHome.provider.balance() + next.provider.balance()))
    }

    @Test
    fun `first provider no-show - half the visit fee is charged to the provider and given to the customer`() {
        val noShow = settle.providerNoShow(visitFee = Money(5_000), earlierNoShows = 0, at = paidAt)
        assertEquals(listOf(ProviderLedgerEntry(LedgerEntryType.NO_SHOW_DISCOUNT_CHARGE, Money(-2_500), dueAt = paidAt + 3.days)), noShow.provider)
        assertEquals(listOf(CustomerLedgerEntry(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, Money(-2_500))), noShow.customer)

        // Next booking: the customer pays less and the serving provider is made whole.
        val credit = CustomerLedger(noShow.customer)
        val next = settle.paid(SettlementInput(Money(5_000), Money(0), rules.commissionRate, discount = credit.discount), paidAt)
        assertEquals(Money(2_500), next.customerPays)
        assertEquals(Money(1_500), next.provider.balance()) // 2.5 JOD cash + 1.5 credit = fee minus commission
        assertEquals(Money(0), CustomerLedger(noShow.customer + next.customer).discount)
        assertEquals(Money(1_000), -(noShow.provider.balance() + next.provider.balance()))
    }

    @Test
    fun `second provider no-show - the next visit is free and the provider pays the whole fee`() {
        val noShow = settle.providerNoShow(visitFee = Money(5_000), earlierNoShows = 1, at = paidAt)
        assertEquals(Money(-5_000), noShow.provider.balance())
        val next = settle.paid(SettlementInput(Money(5_000), Money(20_000), rules.commissionRate, discount = CustomerLedger(noShow.customer).discount), paidAt)
        assertEquals(Money(20_000), next.customerPays) // the visit is free, the repair is not
    }

    @Test
    fun `a discount never exceeds the next visit fee`() {
        val next = settle.paid(SettlementInput(Money(3_000), Money(10_000), rules.commissionRate, discount = Money(5_000)), paidAt)
        assertEquals(Money(10_000), next.customerPays)
        val credit = CustomerLedgerEntry(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, Money(-5_000))
        assertEquals(Money(2_000), CustomerLedger(listOf(credit) + next.customer).discount) // the rest stays for later
    }

    @Test
    fun `a CliQ payment clears what is owed`() {
        val job = settle.paid(SettlementInput(Money(5_000), Money(20_000), rules.commissionRate), paidAt).provider
        val paid = job + ProviderLedgerEntry(LedgerEntryType.CLIQ_PAYMENT, Money(5_000))
        assertEquals(Money(0), paid.balance())
        assertFalse(ProviderLedger(paid).isBlocked(now = paidAt + 10.days))
    }

    @Test
    fun `unpaid commission blocks the provider once it is more than 3 days old`() {
        val owed = ProviderLedger(settle.paid(SettlementInput(Money(5_000), Money(20_000), rules.commissionRate), paidAt).provider)
        assertFalse(owed.isBlocked(now = paidAt + 3.days))
        assertTrue(owed.isBlocked(now = paidAt + 3.days + 1.seconds))
        assertEquals(Money(5_000), owed.overdue(now = paidAt + 4.days))
    }

    @Test
    fun `a debt that is not yet due does not block even when older debts were paid late`() {
        val first = settle.paid(SettlementInput(Money(5_000), Money(0), rules.commissionRate), paidAt).provider
        val second = settle.paid(SettlementInput(Money(5_000), Money(0), rules.commissionRate), paidAt + 2.days).provider
        val ledger = ProviderLedger(first + second + ProviderLedgerEntry(LedgerEntryType.CLIQ_PAYMENT, Money(1_000)))
        assertFalse(ledger.isBlocked(now = paidAt + 4.days)) // first is paid; second is due on day 5
        assertTrue(ledger.isBlocked(now = paidAt + 6.days))
    }
}
