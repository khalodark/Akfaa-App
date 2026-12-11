package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.money.CustomerEntryType
import com.khalodark.akfaaapp.shared.domain.money.LedgerEntryType
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

/** Admin provider decisions (§3, §10), CliQ payments and adjustments (§7.2), and the provider balance. */
class AdminTest {
    private val world = JobWorld()
    private val now get() = world.clock.now()
    private val decide = DecideProvider(world.deps)
    private val payments = RecordCliqPayment(world.deps)
    private val adjust = RecordAdjustment(world.deps)
    private val balance = ProviderBalanceQuery(world.deps)
    private val pending = ProviderAccount(Uuid.generateV7(), ProviderType.FREELANCER, ProviderStatus.PENDING_APPROVAL)
    private val pendingOwner = Uuid.generateV7()

    init {
        world.providers.add(pending, pendingOwner)
    }

    private fun status(id: Uuid) = world.providers.providers.getValue(id).status

    @Test
    fun `an admin approves a pending provider and the action is audited`() = runTest {
        assertEquals(ProviderStatus.ACTIVE, assertIs<JobOutcome.Done<ProviderAccount>>(decide(world.admin, pending.id, ProviderDecision.APPROVE)).value.status)
        val audit = world.audit.entries.single()
        assertEquals(listOf("provider.approve", "provider", pending.id.toString()), listOf(audit.action, audit.entity, audit.entityId))
    }

    @Test
    fun `a rejection needs a reason the provider can read`() = runTest {
        assertEquals(JobOutcome.Rejected(JobRule.REASON_REQUIRED), decide(world.admin, pending.id, ProviderDecision.REJECT))
        decide(world.admin, pending.id, ProviderDecision.REJECT, "The ID photo is blurred")
        assertEquals("The ID photo is blurred", world.providers.providers.getValue(pending.id).statusReason)
        assertEquals(ProviderStatus.REJECTED, status(pending.id))
    }

    @Test
    fun `suspend, block and lift follow the allowed statuses and record sanctions`() = runTest {
        val id = world.freelancer.id
        assertEquals(JobOutcome.Rejected(JobRule.PROVIDER_STATUS_INVALID), decide(world.admin, id, ProviderDecision.APPROVE))
        decide(world.admin, id, ProviderDecision.SUSPEND, "Rude to customers")
        assertEquals(ProviderStatus.SUSPENDED, status(id))
        decide(world.admin, id, ProviderDecision.BLOCK, "Fraud")
        assertEquals(ProviderStatus.BLOCKED, status(id))
        decide(world.admin, id, ProviderDecision.LIFT, "Appeal accepted")
        assertEquals(ProviderStatus.ACTIVE, status(id))
        assertEquals(listOf(SanctionKind.SUSPENSION, SanctionKind.BLOCK), world.providers.sanctions.map { it.kind })
        assertTrue(world.providers.sanctions.all { it.source == SanctionSource.ADMIN })
    }

    @Test
    fun `a warning is a sanction without a status change, and verify sets the badge`() = runTest {
        val id = world.freelancer.id
        decide(world.admin, id, ProviderDecision.WARN, "Late twice")
        assertEquals(ProviderStatus.ACTIVE, status(id))
        assertEquals(SanctionKind.WARNING, world.providers.sanctions.single().kind)
        decide(world.admin, id, ProviderDecision.VERIFY)
        assertTrue(id in world.providers.verified)
    }

    @Test
    fun `only admins in the admin app decide, and unknown providers are not found`() = runTest {
        assertEquals(JobOutcome.Forbidden, decide(world.owner, pending.id, ProviderDecision.APPROVE))
        assertEquals(JobOutcome.Forbidden, decide(world.admin.copy(app = com.khalodark.akfaaapp.backend.application.auth.ClientApp.CUSTOMER), pending.id, ProviderDecision.APPROVE))
        assertEquals(JobOutcome.NotFound, decide(world.admin, Uuid.generateV7(), ProviderDecision.APPROVE))
    }

    @Test
    fun `a CliQ payment clears overdue commission and unblocks the provider`() = runTest {
        val id = world.freelancer.id
        world.ledger.postProvider(id, null, listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-3_000), now - 1.days)), now)
        assertTrue(assertIs<JobOutcome.Done<ProviderBalance>>(balance(world.freelancerOwner)).value.blocked)

        assertEquals(JobOutcome.Rejected(JobRule.AMOUNT_INVALID), payments(world.admin, id, Money(0), "CLIQ-1"))
        val after = assertIs<JobOutcome.Done<ProviderBalance>>(payments(world.admin, id, Money(3_000), "CLIQ-1")).value
        assertEquals(Money.ZERO to false, after.balance to after.blocked)
        assertEquals("CLIQ-1", world.ledger.references.last())
        assertEquals("ledger.cliq_payment", world.audit.entries.single().action)
    }

    @Test
    fun `adjustments need a reason and a non-zero amount, for providers or customers`() = runTest {
        assertEquals(JobOutcome.Rejected(JobRule.REASON_REQUIRED), adjust(world.admin, LedgerAccount.Provider(world.freelancer.id), Money(1_000), ""))
        assertEquals(JobOutcome.Rejected(JobRule.AMOUNT_INVALID), adjust(world.admin, LedgerAccount.Provider(world.freelancer.id), Money(0), "x"))
        assertIs<JobOutcome.Done<Unit>>(adjust(world.admin, LedgerAccount.Provider(world.freelancer.id), Money(-1_000), "Dispute 7"))
        assertIs<JobOutcome.Done<Unit>>(adjust(world.admin, LedgerAccount.Customer(world.customer.userId), Money(-2_000), "Goodwill"))
        assertEquals(LedgerEntryType.ADJUSTMENT, world.ledger.providerEntries(world.freelancer.id).single().type)
        assertEquals(CustomerEntryType.ADJUSTMENT, world.ledger.customerEntries(world.customer.userId).single().type)
        assertEquals(JobOutcome.Forbidden, adjust(world.owner, LedgerAccount.Provider(world.freelancer.id), Money(1), "x"))
    }

    @Test
    fun `providers see only their own balance and ledger`() = runTest {
        assertEquals(JobOutcome.Forbidden, balance(world.customer))
        assertEquals(JobOutcome.Forbidden, balance(world.worker), "workers do not see the company's money")
        val own = assertIs<JobOutcome.Done<ProviderBalance>>(balance(world.owner)).value
        assertEquals(Money.ZERO to emptyList<ProviderLedgerEntry>(), own.balance to own.entries)
    }
}
