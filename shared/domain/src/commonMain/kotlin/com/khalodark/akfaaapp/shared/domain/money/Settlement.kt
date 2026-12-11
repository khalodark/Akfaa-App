package com.khalodark.akfaaapp.shared.domain.money

import com.khalodark.akfaaapp.shared.domain.job.JobRules
import kotlin.time.Instant

/** The money facts of a paid job. [owedFee] and [discount] come from the customer's ledger. */
data class SettlementInput(
    val visitFee: Money,
    val repair: Money,
    val commissionRate: BasisPoints,
    val owedFee: Money = Money.ZERO,
    val discount: Money = Money.ZERO,
)

/** Ledger lines to post in the same transaction as a job transition, and the cash the customer pays. */
data class SettlementEntries(
    val provider: List<ProviderLedgerEntry>,
    val customer: List<CustomerLedgerEntry>,
    val customerPays: Money = Money.ZERO,
)

/** Turns job outcomes into ledger lines (REQUIREMENTS.md §7). Pure: no storage, no clock. */
class Settlement(private val rules: JobRules) {

    /**
     * A job reached PAID. Commission is on visit fee + repair (the rate is the one recorded on the job).
     * A discount (capped at this visit fee) is reimbursed to this provider; an owed not-home fee is
     * collected in cash and passed on. Both debts are due with the commission.
     */
    fun paid(input: SettlementInput, paidAt: Instant): SettlementEntries {
        val dueAt = paidAt + rules.commissionDue
        val applied = minOf(input.discount, input.visitFee)
        val provider = listOfNotNull(
            ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, -(input.visitFee + input.repair).share(input.commissionRate), dueAt),
            applied.takeIf { it > Money.ZERO }?.let { ProviderLedgerEntry(LedgerEntryType.DISCOUNT_REIMBURSEMENT, it) },
            input.owedFee.takeIf { it > Money.ZERO }?.let { ProviderLedgerEntry(LedgerEntryType.OWED_FEE_COLLECTED, -it, dueAt) },
        )
        val customer = listOfNotNull(
            applied.takeIf { it > Money.ZERO }?.let { CustomerLedgerEntry(CustomerEntryType.DISCOUNT_APPLIED, it) },
            input.owedFee.takeIf { it > Money.ZERO }?.let { CustomerLedgerEntry(CustomerEntryType.NOT_HOME_FEE_SETTLED, -it) },
        )
        return SettlementEntries(provider, customer, customerPays = input.visitFee + input.repair - applied + input.owedFee)
    }

    /** Customer not home: the provider gets the visit fee minus commission (O-3); the customer owes the fee. */
    fun customerNotHome(visitFee: Money, commissionRate: BasisPoints) = SettlementEntries(
        provider = listOf(ProviderLedgerEntry(LedgerEntryType.NO_SHOW_CREDIT, visitFee - visitFee.share(commissionRate))),
        customer = listOf(CustomerLedgerEntry(CustomerEntryType.NOT_HOME_FEE_OWED, visitFee)),
    )

    /** Provider no-show: the customer's discount is charged to the provider, due like commission. */
    fun providerNoShow(visitFee: Money, earlierNoShows: Int, at: Instant): SettlementEntries {
        val discount = rules.noShowDiscount(visitFee, earlierNoShows)
        return SettlementEntries(
            provider = listOf(ProviderLedgerEntry(LedgerEntryType.NO_SHOW_DISCOUNT_CHARGE, -discount, at + rules.commissionDue)),
            customer = listOf(CustomerLedgerEntry(CustomerEntryType.PROVIDER_NO_SHOW_DISCOUNT, -discount)),
        )
    }
}
