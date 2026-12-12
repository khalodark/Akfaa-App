package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.shared.domain.money.CustomerEntryType
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.LedgerEntryType
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedger
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlin.uuid.Uuid

/** What an admin does to a provider account (§3, §10). */
enum class ProviderDecision(
    internal val from: Set<ProviderStatus>,
    internal val to: ProviderStatus?,
    internal val sanction: SanctionKind?,
    internal val needsReason: Boolean,
) {
    APPROVE(setOf(ProviderStatus.PENDING_APPROVAL), ProviderStatus.ACTIVE, null, needsReason = false),
    REJECT(setOf(ProviderStatus.PENDING_APPROVAL), ProviderStatus.REJECTED, null, needsReason = true),
    VERIFY(setOf(ProviderStatus.ACTIVE), null, null, needsReason = false),
    WARN(setOf(ProviderStatus.ACTIVE, ProviderStatus.SUSPENDED), null, SanctionKind.WARNING, needsReason = true),
    SUSPEND(setOf(ProviderStatus.ACTIVE), ProviderStatus.SUSPENDED, SanctionKind.SUSPENSION, needsReason = true),
    BLOCK(setOf(ProviderStatus.ACTIVE, ProviderStatus.SUSPENDED), ProviderStatus.BLOCKED, SanctionKind.BLOCK, needsReason = true),
    LIFT(setOf(ProviderStatus.SUSPENDED, ProviderStatus.BLOCKED), ProviderStatus.ACTIVE, null, needsReason = false),
}

/**
 * Applies an admin [ProviderDecision]: checks the provider's current status, sets the new one with its
 * reason (shown to the provider), records a sanction where there is one, and audits the action.
 */
class DecideProvider(private val deps: JobDeps) {

    suspend operator fun invoke(principal: Principal, providerId: Uuid, decision: ProviderDecision, reason: String? = null): JobOutcome<ProviderAccount> {
        if (!principal.isAdmin()) return JobOutcome.Forbidden
        val note = reason?.trim()?.takeIf { it.isNotEmpty() }
        if (decision.needsReason && note == null) return JobOutcome.Rejected(JobRule.REASON_REQUIRED)
        val now = deps.clock.now()
        return deps.transactor.transaction {
            val provider = deps.providers.findById(providerId) ?: return@transaction JobOutcome.NotFound
            if (provider.status !in decision.from) return@transaction JobOutcome.Rejected(JobRule.PROVIDER_STATUS_INVALID)
            val updated = decision.to?.let {
                deps.providers.setStatus(provider, it, note, now) ?: return@transaction JobOutcome.Rejected(JobRule.PROVIDER_STATUS_INVALID)
            } ?: provider
            if (decision == ProviderDecision.VERIFY) deps.providers.setVerified(provider.id, true)
            decision.sanction?.let { deps.providers.addSanction(Sanction(provider.id, it, checkNotNull(note), SanctionSource.ADMIN, now)) }
            deps.audit(principal, "provider.${decision.name.lowercase()}", "provider", provider.id, note)
            JobOutcome.Done(updated)
        }
    }
}

/** A provider's money position: balance (negative = owes), overdue debt, blocked, and the entries. */
data class ProviderBalance(
    val providerId: Uuid,
    val balance: Money,
    val overdue: Money,
    val blocked: Boolean,
    val entries: List<ProviderLedgerEntry>,
)

/** The provider owner reads their balance and ledger (§5.7). Workers do not see the company's money. */
class ProviderBalanceQuery(private val deps: JobDeps) {

    suspend operator fun invoke(principal: Principal): JobOutcome<ProviderBalance> {
        if (principal.app != ClientApp.PROVIDER || Role.PROVIDER_OWNER !in principal.roles) return JobOutcome.Forbidden
        val membership = deps.providers.membership(principal.userId)?.takeIf { it.owner } ?: return JobOutcome.Forbidden
        return JobOutcome.Done(of(membership.providerId))
    }

    /** The balance of [providerId] now. */
    internal suspend fun of(providerId: Uuid): ProviderBalance {
        val entries = deps.ledger.providerEntries(providerId)
        val ledger = ProviderLedger(entries)
        val now = deps.clock.now()
        return ProviderBalance(providerId, ledger.balance, ledger.overdue(now), ledger.isBlocked(now), entries)
    }
}

/** An admin records a CliQ transfer from a provider (§7.2, O-2: manual reconciliation in v1). */
class RecordCliqPayment(private val deps: JobDeps) {
    private val balances = ProviderBalanceQuery(deps)

    suspend operator fun invoke(principal: Principal, providerId: Uuid, amount: Money, reference: String?): JobOutcome<ProviderBalance> {
        if (!principal.isAdmin()) return JobOutcome.Forbidden
        if (amount <= Money.ZERO) return JobOutcome.Rejected(JobRule.AMOUNT_INVALID)
        val now = deps.clock.now()
        return deps.transactor.transaction {
            deps.providers.findById(providerId) ?: return@transaction JobOutcome.NotFound
            deps.ledger.postProvider(providerId, null, listOf(ProviderLedgerEntry(LedgerEntryType.CLIQ_PAYMENT, amount)), now, principal.userId, reference)
            deps.audit(principal, "ledger.cliq_payment", "provider", providerId, "fils=${amount.fils}")
            JobOutcome.Done(balances.of(providerId))
        }
    }
}

/** Whose ledger an adjustment goes to. */
sealed interface LedgerAccount {
    /** A provider's ledger. */
    data class Provider(val providerId: Uuid) : LedgerAccount

    /** A customer's ledger. */
    data class Customer(val customerId: Uuid) : LedgerAccount
}

/**
 * An admin adjusts a balance, for example after a dispute (§10). Positive credits the account, negative
 * debits it; the reason goes to the audit log (and the provider ledger's reference).
 */
class RecordAdjustment(private val deps: JobDeps) {

    suspend operator fun invoke(principal: Principal, account: LedgerAccount, amount: Money, reason: String): JobOutcome<Unit> {
        if (!principal.isAdmin()) return JobOutcome.Forbidden
        val note = reason.trim().takeIf { it.isNotEmpty() } ?: return JobOutcome.Rejected(JobRule.REASON_REQUIRED)
        if (amount == Money.ZERO) return JobOutcome.Rejected(JobRule.AMOUNT_INVALID)
        val now = deps.clock.now()
        return deps.transactor.transaction {
            when (account) {
                is LedgerAccount.Provider -> {
                    deps.providers.findById(account.providerId) ?: return@transaction JobOutcome.NotFound
                    deps.ledger.postProvider(account.providerId, null, listOf(ProviderLedgerEntry(LedgerEntryType.ADJUSTMENT, amount)), now, principal.userId, note)
                    deps.audit(principal, "ledger.adjustment", "provider", account.providerId, "fils=${amount.fils}; $note")
                }
                is LedgerAccount.Customer -> {
                    deps.ledger.postCustomer(account.customerId, null, listOf(CustomerLedgerEntry(CustomerEntryType.ADJUSTMENT, amount)), now, principal.userId)
                    deps.audit(principal, "ledger.adjustment", "customer", account.customerId, "fils=${amount.fils}; $note")
                }
            }
            JobOutcome.Done(Unit)
        }
    }
}
