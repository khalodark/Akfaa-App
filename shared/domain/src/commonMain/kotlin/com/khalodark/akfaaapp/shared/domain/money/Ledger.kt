package com.khalodark.akfaaapp.shared.domain.money

import kotlin.time.Instant

/**
 * Provider ledger entry types (REQUIREMENTS.md §7.2). DISCOUNT_REIMBURSEMENT and OWED_FEE_COLLECTED are
 * needed for the books to balance when a later booking applies a discount or collects an owed fee.
 */
enum class LedgerEntryType {
    COMMISSION_DUE,
    NO_SHOW_CREDIT,
    NO_SHOW_DISCOUNT_CHARGE,
    CLIQ_PAYMENT,
    ADJUSTMENT,
    DISCOUNT_REIMBURSEMENT,
    OWED_FEE_COLLECTED,
}

/** Customer ledger entry types (DATABASE.md customer_ledger_entries). */
enum class CustomerEntryType { NOT_HOME_FEE_OWED, NOT_HOME_FEE_SETTLED, PROVIDER_NO_SHOW_DISCOUNT, DISCOUNT_APPLIED, ADJUSTMENT }

/** One provider ledger line. [amount] is signed in the provider's favour; debts may carry a [dueAt]. */
data class ProviderLedgerEntry(val type: LedgerEntryType, val amount: Money, val dueAt: Instant? = null)

/** One customer ledger line. [amount] is positive when the customer owes, negative for a credit. */
data class CustomerLedgerEntry(val type: CustomerEntryType, val amount: Money)

/** A provider's append-only ledger. */
class ProviderLedger(private val entries: List<ProviderLedgerEntry>) {
    /** Positive: the platform owes the provider. Negative: the provider owes the platform. */
    val balance: Money get() = entries.fold(Money.ZERO) { sum, entry -> sum + entry.amount }

    /**
     * Debt past its due date and not covered by credits. Credits pay the debts that are due first,
     * so a debt still inside its 3 days never makes the provider overdue.
     */
    fun overdue(now: Instant): Money {
        val counted = entries.filter { it.amount > Money.ZERO || it.dueAt == null || it.dueAt < now }
        return Money.atLeastZero(-counted.fold(Money.ZERO) { sum, entry -> sum + entry.amount })
    }

    /** Blocked: hidden from search and unable to accept jobs until the overdue debt is paid. */
    fun isBlocked(now: Instant): Boolean = overdue(now) > Money.ZERO
}

/** A customer's ledger, consumed on their next booking. */
class CustomerLedger(private val entries: List<CustomerLedgerEntry>) {
    /** Not-home fees still owed. */
    val owedFee: Money get() = Money.atLeastZero(sumOf(CustomerEntryType.NOT_HOME_FEE_OWED, CustomerEntryType.NOT_HOME_FEE_SETTLED))

    /** No-show discount still available. */
    val discount: Money get() = Money.atLeastZero(-sumOf(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, CustomerEntryType.DISCOUNT_APPLIED))

    private fun sumOf(vararg types: CustomerEntryType) =
        entries.filter { it.type in types }.fold(Money.ZERO) { sum, entry -> sum + entry.amount }
}
