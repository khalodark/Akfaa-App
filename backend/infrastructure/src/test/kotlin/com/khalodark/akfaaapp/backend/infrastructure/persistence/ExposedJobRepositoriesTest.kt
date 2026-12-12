package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.jobs.Dispute
import com.khalodark.akfaaapp.backend.application.jobs.DisputeStatus
import com.khalodark.akfaaapp.backend.application.jobs.HistoryActor
import com.khalodark.akfaaapp.backend.application.jobs.AuditEntry
import com.khalodark.akfaaapp.backend.application.jobs.Job
import com.khalodark.akfaaapp.backend.application.jobs.JobListFilter
import com.khalodark.akfaaapp.backend.application.jobs.LateCheckOutcome
import com.khalodark.akfaaapp.backend.application.jobs.Party
import com.khalodark.akfaaapp.backend.application.jobs.Proposal
import com.khalodark.akfaaapp.backend.application.jobs.ProposalStatus
import com.khalodark.akfaaapp.backend.application.jobs.ProviderStatus
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import com.khalodark.akfaaapp.backend.application.jobs.Quote
import com.khalodark.akfaaapp.backend.application.jobs.QuoteStatus
import com.khalodark.akfaaapp.backend.application.jobs.RateeKind
import com.khalodark.akfaaapp.backend.application.jobs.Rating
import com.khalodark.akfaaapp.backend.application.jobs.Sanction
import com.khalodark.akfaaapp.backend.application.jobs.SanctionKind
import com.khalodark.akfaaapp.backend.application.jobs.SanctionSource
import com.khalodark.akfaaapp.backend.application.jobs.StatusChange
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.BasisPoints
import com.khalodark.akfaaapp.shared.domain.money.CustomerEntryType
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.LedgerEntryType
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The job workflow repositories against real PostgreSQL + PostGIS (V008). */
class ExposedJobRepositoriesTest {

    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val exposed = Databases.connect(database.dataSource)
    private val transactor = ExposedTransactor(exposed)
    private val jobs = ExposedJobRepository(exposed)
    private val proposals = ExposedProposalRepository(exposed)
    private val quotes = ExposedQuoteRepository(exposed)
    private val ledger = ExposedLedgerRepository(exposed)
    private val lateChecks = ExposedLateCheckRepository(exposed)
    private val disputes = ExposedDisputeRepository(exposed)
    private val ratings = ExposedRatingRepository(exposed)
    private val providers = ExposedProviderRepository(exposed)

    private val customer = Uuid.parse("00000000-0000-7000-8000-0000000000a1")
    private val owner = Uuid.parse("00000000-0000-7000-8000-0000000000a2")
    private val provider = Uuid.parse("00000000-0000-7000-8000-0000000000b1")
    private val category = Uuid.parse("00000000-0000-7000-8000-0000000000c1")
    private val now = Instant.parse("2026-12-20T07:00:00Z")
    private val home = GeoPoint(31.9539, 35.9106)

    init {
        execute("INSERT INTO users (id, phone_e164) VALUES ('$customer', '+962790000011'), ('$owner', '+962790000012')")
        execute("INSERT INTO service_categories (id, name_ar, name_en, icon_key) VALUES ('$category', 'سباكة', 'Plumbing', 'plumbing')")
        execute("INSERT INTO providers (id, type, display_name, status) VALUES ('$provider', 'COMPANY', 'Fix Co', 'ACTIVE')")
        execute("INSERT INTO provider_members (provider_id, user_id, role) VALUES ('$provider', '$owner', 'OWNER')")
    }

    @AfterTest
    fun dropDatabase() = database.close()

    private fun execute(sql: String) = database.dataSource.connection.use { connection ->
        connection.autoCommit = true
        connection.createStatement().use { it.execute(sql) }
    }

    private fun newJob(code: String = "AK-1", status: JobStatus = JobStatus.REQUESTED) = Job(
        id = Uuid.generateV7(), publicCode = code, customerId = customer, providerId = provider, categoryId = category,
        status = status, addressText = "Jabal Amman, 3rd circle", location = home, description = "Leaking pipe",
    )

    private fun proposal(jobId: Uuid, round: Int, expiresAt: Instant = now + 1.days) = Proposal(
        id = Uuid.generateV7(), jobId = jobId, round = round, proposedBy = Party.CUSTOMER,
        proposedStart = now + 2.days, status = ProposalStatus.PENDING, expiresAt = expiresAt, createdBy = customer,
    )

    @Test
    fun `a job round-trips with its address point and money`() = runTest {
        val created = jobs.create(
            newJob().copy(
                scheduledStart = now, visitFee = Money(5_000), repair = Money(20_000), total = Money(25_000),
                commissionRate = BasisPoints(2_000), commission = Money(5_000), discount = Money(2_500),
            ),
        )

        val found = assertNotNull(jobs.findById(created.id))
        assertEquals(created, found)
        assertTrue(found.location!!.distanceMetresTo(home) < 0.01)
        assertNull(jobs.findById(Uuid.generateV7()))
    }

    @Test
    fun `an update with a stale version is refused`() = runTest {
        val job = jobs.create(newJob())
        val first = assertNotNull(jobs.update(job.copy(status = JobStatus.NEGOTIATING)))

        assertEquals(1, first.version)
        assertNull(jobs.update(job.copy(status = JobStatus.DECLINED)), "version 0 is stale")
        assertEquals(JobStatus.NEGOTIATING, jobs.findById(job.id)!!.status)
    }

    @Test
    fun `two concurrent accepts of the same proposal give exactly one success`() {
        val (job, pending) = runBlocking {
            val job = jobs.create(newJob())
            job to proposals.create(proposal(job.id, round = 1))!!
        }

        // Both callers read the same job and proposal, then race to accept.
        val outcomes = runBlocking(Dispatchers.IO) {
            (1..2).map {
                async {
                    transactor.transaction {
                        val accepted = proposals.decide(pending.id, ProposalStatus.ACCEPTED, now)
                        accepted && jobs.update(job.copy(status = JobStatus.SCHEDULED, scheduledStart = pending.proposedStart)) != null
                    }
                }
            }.awaitAll()
        }

        assertEquals(listOf(false, true), outcomes.sorted())
        val stored = runBlocking { jobs.findById(job.id)!! }
        assertEquals(JobStatus.SCHEDULED, stored.status)
        assertEquals(1, stored.version)
    }

    @Test
    fun `a failed transaction leaves no job change, history or ledger line behind`() = runTest {
        val job = jobs.create(newJob())
        assertFailsWith<IllegalStateException> {
            transactor.transaction {
                jobs.update(job.copy(status = JobStatus.SCHEDULED))
                jobs.recordChange(StatusChange(job.id, JobStatus.REQUESTED, JobStatus.SCHEDULED, customer, HistoryActor.CUSTOMER, now, now))
                ledger.postProvider(provider, job.id, listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-1_000))), now)
                error("boom")
            }
        }
        assertEquals(JobStatus.REQUESTED, jobs.findById(job.id)!!.status)
        assertEquals(emptyList(), jobs.history(job.id))
        assertEquals(emptyList(), ledger.providerEntries(provider))
    }

    @Test
    fun `history is ordered, keeps client and server times and records an idempotency key once`() = runTest {
        val job = jobs.create(newJob(status = JobStatus.SCHEDULED))
        val travel = StatusChange(
            job.id, JobStatus.SCHEDULED, JobStatus.ON_THE_WAY, owner, HistoryActor.PROVIDER,
            occurredAt = now - 1.hours, receivedAt = now, location = home, idempotencyKey = "evt-1",
        )
        assertTrue(jobs.recordChange(travel))
        assertFalse(jobs.recordChange(travel.copy(receivedAt = now + 1.hours)), "a retry is a no-op")
        assertTrue(jobs.recordChange(travel.copy(from = JobStatus.ON_THE_WAY, to = JobStatus.ARRIVED, receivedAt = now + 1.hours, idempotencyKey = "evt-2")))

        val history = jobs.history(job.id)
        assertEquals(listOf(JobStatus.ON_THE_WAY, JobStatus.ARRIVED), history.map { it.to })
        assertEquals(now - 1.hours, history.first().occurredAt)
        assertTrue(history.first().location!!.distanceMetresTo(home) < 0.01)
    }

    @Test
    fun `provider no-show times come from the history of the provider's jobs`() = runTest {
        listOf(now - 40.days, now - 2.days).forEachIndexed { index, at ->
            val job = jobs.create(newJob(code = "AK-$index", status = JobStatus.SCHEDULED))
            jobs.recordChange(StatusChange(job.id, JobStatus.SCHEDULED, JobStatus.PROVIDER_NO_SHOW, owner, HistoryActor.ADMIN, at, at))
        }
        assertEquals(listOf(now - 40.days, now - 2.days), jobs.providerNoShowTimes(provider))
        assertEquals(listOf(now - 2.days), jobs.providerNoShowTimes(provider, since = now - 30.days))
    }

    @Test
    fun `a job has one pending proposal and expired ones are found by time`() = runTest {
        val job = jobs.create(newJob())
        val first = assertNotNull(proposals.create(proposal(job.id, round = 1, expiresAt = now)))
        assertNull(proposals.create(proposal(job.id, round = 2)), "already one pending")
        assertEquals(first, proposals.pending(job.id))
        assertEquals(listOf(first), proposals.dueForExpiry(now))
        assertEquals(emptyList(), proposals.dueForExpiry(now - 1.hours))

        assertTrue(proposals.decide(first.id, ProposalStatus.COUNTERED, now))
        assertFalse(proposals.decide(first.id, ProposalStatus.ACCEPTED, now), "no longer pending")
        assertNotNull(proposals.create(proposal(job.id, round = 2)))
        assertEquals(2, proposals.lastRound(job.id))
    }

    @Test
    fun `quotes move only from the expected status`() = runTest {
        val job = jobs.create(newJob(status = JobStatus.ARRIVED))
        val quote = Quote(Uuid.generateV7(), job.id, 1, Money(20_000), "New valve", QuoteStatus.PENDING, owner)
        assertNotNull(quotes.create(quote))
        assertNull(quotes.create(quote.copy(id = Uuid.generateV7(), version = 2)))

        assertTrue(quotes.decide(quote.id, QuoteStatus.PENDING, QuoteStatus.APPROVED, now))
        assertFalse(quotes.decide(quote.id, QuoteStatus.PENDING, QuoteStatus.REJECTED, now))
        assertEquals(listOf(QuoteStatus.APPROVED), quotes.forJob(job.id).map { it.status })
    }

    @Test
    fun `ledger lines are stored with their due dates and due debts are found`() = runTest {
        val job = jobs.create(newJob(status = JobStatus.PAID))
        ledger.postProvider(provider, job.id, listOf(ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-5_000), now + 3.days)), now)
        ledger.postProvider(provider, null, listOf(ProviderLedgerEntry(LedgerEntryType.CLIQ_PAYMENT, Money(1_000))), now, createdBy = owner, reference = "CliQ 123")
        ledger.postCustomer(customer, job.id, listOf(CustomerLedgerEntry(CustomerEntryType.NOT_HOME_FEE_OWED, Money(5_000))), now)

        assertEquals(
            listOf(
                ProviderLedgerEntry(LedgerEntryType.COMMISSION_DUE, Money(-5_000), now + 3.days),
                ProviderLedgerEntry(LedgerEntryType.CLIQ_PAYMENT, Money(1_000)),
            ),
            ledger.providerEntries(provider),
        )
        assertEquals(listOf(CustomerLedgerEntry(CustomerEntryType.NOT_HOME_FEE_OWED, Money(5_000))), ledger.customerEntries(customer))
        assertEquals(emptyList(), ledger.providersWithDueDebt(now + 2.days))
        assertEquals(listOf(provider), ledger.providersWithDueDebt(now + 3.days))
    }

    @Test
    fun `late checks open once and close with an outcome`() = runTest {
        val job = jobs.create(newJob(status = JobStatus.SCHEDULED))
        val check = assertNotNull(lateChecks.open(job.id, now))
        assertNull(lateChecks.open(job.id, now))
        assertEquals(listOf(check), lateChecks.openChecks())

        assertTrue(lateChecks.close(job.id, LateCheckOutcome.MORE_TIME, owner, now + 1.hours, now))
        assertNull(lateChecks.openFor(job.id))
        assertFalse(lateChecks.close(job.id, LateCheckOutcome.NO_SHOW, owner, null, now))
    }

    @Test
    fun `a job has one open dispute and a rater rates a job once`() = runTest {
        val job = jobs.create(newJob(status = JobStatus.DISPUTED))
        val dispute = Dispute(Uuid.generateV7(), job.id, customer, "Did not fix the leak", DisputeStatus.OPEN, JobStatus.COMPLETED)
        assertEquals(dispute, disputes.open(dispute, now))
        assertNull(disputes.open(dispute.copy(id = Uuid.generateV7()), now))
        assertTrue(disputes.resolve(dispute.id, owner, "Refund agreed", now))
        assertNull(disputes.openFor(job.id))

        val rating = Rating(job.id, customer, RateeKind.PROVIDER, provider, stars = 4, tags = listOf("on_time"), comment = "Good")
        assertTrue(ratings.add(rating, now))
        assertFalse(ratings.add(rating.copy(stars = 1), now))
    }

    @Test
    fun `provider status changes use optimistic locking and sanctions are recorded`() = runTest {
        val account = assertNotNull(providers.findById(provider))
        assertEquals(ProviderType.COMPANY, account.type)
        assertEquals(ProviderStatus.ACTIVE, account.status)
        assertEquals(provider, providers.membership(owner)!!.providerId)
        assertTrue(providers.membership(owner)!!.owner)
        assertNull(providers.membership(customer))

        val suspended = assertNotNull(providers.setStatus(account, ProviderStatus.SUSPENDED, "3 no-shows in 30 days", now))
        assertEquals(ProviderStatus.SUSPENDED, suspended.status)
        assertNull(providers.setStatus(account, ProviderStatus.BLOCKED, null, now), "stale version")
        providers.addSanction(Sanction(provider, SanctionKind.SUSPENSION, "3 no-shows in 30 days", SanctionSource.AUTO, now))
    }

    @Test
    fun `public codes are unique and readable`() = runTest {
        val codes = (1..3).map { jobs.nextPublicCode() }
        assertEquals(3, codes.toSet().size)
        assertTrue(codes.all { Regex("AK-\\d{4,}").matches(it) }, codes.toString())
    }

    @Test
    fun `lists show a caller's jobs newest first with a cursor`() = runTest {
        val created = (1..3).map { jobs.create(newJob(code = "AK-L$it")) }
        val worker = Uuid.generateV7()

        val firstPage = jobs.list(JobListFilter(customerId = customer), before = null, limit = 2)
        assertEquals(created.reversed().take(2).map { it.id }, firstPage.map { it.id })
        val secondPage = jobs.list(JobListFilter(customerId = customer), before = firstPage.last().id, limit = 2)
        assertEquals(listOf(created[0].id), secondPage.map { it.id })
        assertEquals(3, jobs.list(JobListFilter(providerId = provider), null, 10).size)
        assertEquals(emptyList(), jobs.list(JobListFilter(workerId = worker), null, 10))
        assertEquals(emptyList(), jobs.list(JobListFilter(providerId = provider, status = JobStatus.PAID), null, 10))
    }

    @Test
    fun `reservations count only the customer's open jobs`() = runTest {
        jobs.create(newJob(code = "AK-R1").copy(discount = Money(2_500), owedFeeApplied = Money(5_000)))
        jobs.create(newJob(code = "AK-R2", status = JobStatus.CANCELLED_BY_CUSTOMER).copy(discount = Money(1_000)))
        val reserved = jobs.reservedForCustomer(customer)
        assertEquals(Money(2_500), reserved.discount)
        assertEquals(Money(5_000), reserved.owedFee)
    }

    @Test
    fun `a recorded idempotency key is found and services offered are read`() = runTest {
        val job = jobs.create(newJob())
        jobs.recordChange(StatusChange(job.id, JobStatus.REQUESTED, JobStatus.REQUESTED, owner, HistoryActor.PROVIDER, now, now, idempotencyKey = "evt-9"))
        assertTrue(jobs.hasChange(job.id, "evt-9"))
        assertFalse(jobs.hasChange(job.id, "evt-10"))

        assertFalse(providers.offers(provider, category))
        execute("INSERT INTO provider_services (provider_id, category_id) VALUES ('$provider', '$category')")
        assertTrue(providers.offers(provider, category))
    }

    @Test
    fun `the verified badge is set and cleared`() = runTest {
        fun badge() = database.dataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT verified_badge FROM providers WHERE id = '$provider'").use { it.next(); it.getBoolean(1) }
            }
        }
        assertTrue(providers.setVerified(provider, true))
        assertTrue(badge())
        assertTrue(providers.setVerified(provider, false))
        assertFalse(badge())
        assertFalse(providers.setVerified(Uuid.generateV7(), true))
    }

    @Test
    fun `a job's proposals come by round and open disputes are listed`() = runTest {
        val job = jobs.create(newJob())
        proposals.create(proposal(job.id, 1))
        proposals.decide(proposals.pending(job.id)!!.id, ProposalStatus.COUNTERED, now)
        proposals.create(proposal(job.id, 2))
        assertEquals(listOf(1, 2), proposals.forJob(job.id).map { it.round })

        assertEquals(emptyList(), disputes.openDisputes())
        val dispute = assertNotNull(disputes.open(Dispute(Uuid.generateV7(), job.id, customer, "Overcharged", DisputeStatus.OPEN, JobStatus.REQUESTED), now))
        assertEquals(listOf(dispute.id), disputes.openDisputes().map { it.id })
        disputes.resolve(dispute.id, owner, "ok", now)
        assertEquals(emptyList(), disputes.openDisputes())
    }

    @Test
    fun `completed jobs with an unconfirmed cash receipt are found by receipt time`() = runTest {
        val due = jobs.create(newJob(code = "AK-C1", status = JobStatus.COMPLETED).copy(cashReceivedAt = now - 25.hours))
        jobs.create(newJob(code = "AK-C2", status = JobStatus.COMPLETED).copy(cashReceivedAt = now - 1.hours))
        jobs.create(newJob(code = "AK-C3", status = JobStatus.COMPLETED).copy(cashReceivedAt = now - 30.hours, paymentConfirmedAt = now))
        jobs.create(newJob(code = "AK-C4", status = JobStatus.DISPUTED).copy(cashReceivedAt = now - 30.hours))
        assertEquals(listOf(due.id), jobs.awaitingConfirmation(now - 24.hours).map { it.id })
    }

    @Test
    fun `booked jobs are found by start time and unarrived jobs by status`() = runTest {
        val soon = jobs.create(newJob(code = "AK-S1", status = JobStatus.SCHEDULED).copy(scheduledStart = now + 1.hours))
        val assigned = jobs.create(newJob(code = "AK-S2", status = JobStatus.WORKER_ASSIGNED).copy(scheduledStart = now + 20.hours))
        jobs.create(newJob(code = "AK-S3", status = JobStatus.SCHEDULED).copy(scheduledStart = now + 2.days))
        jobs.create(newJob(code = "AK-S4", status = JobStatus.CANCELLED_BY_CUSTOMER).copy(scheduledStart = now + 1.hours))
        val travelling = jobs.create(newJob(code = "AK-S5", status = JobStatus.ON_THE_WAY).copy(scheduledStart = now - 1.hours))
        jobs.create(newJob(code = "AK-S6", status = JobStatus.ARRIVED).copy(scheduledStart = now - 1.hours))

        assertEquals(setOf(soon.id, assigned.id), jobs.startingBetween(now, now + 1.days).map { it.id }.toSet())
        assertEquals(listOf(soon.id), jobs.startingBetween(now, now + 1.hours).map { it.id })
        assertEquals(listOf(travelling.id), jobs.notArrivedBy(now).map { it.id })
        assertEquals(setOf(soon.id, travelling.id), jobs.notArrivedBy(now + 1.hours).map { it.id }.toSet())
    }

    @Test
    fun `a job's latest late check is found open or closed and a provider's owner is known`() = runTest {
        val job = jobs.create(newJob(status = JobStatus.SCHEDULED))
        assertNull(lateChecks.latestFor(job.id))
        lateChecks.open(job.id, now)
        lateChecks.close(job.id, LateCheckOutcome.MORE_TIME, owner, now + 20.minutes, now)
        val reopened = assertNotNull(lateChecks.open(job.id, now + 21.minutes))
        assertEquals(reopened.id, lateChecks.latestFor(job.id)?.id)
        lateChecks.close(job.id, LateCheckOutcome.ARRIVED, owner, null, now + 22.minutes)
        assertEquals(LateCheckOutcome.ARRIVED, lateChecks.latestFor(job.id)?.outcome)

        assertEquals(owner, providers.ownerOf(provider))
        assertNull(providers.ownerOf(Uuid.generateV7()))
    }

    @Test
    fun `audit rows are written with the action and its detail`() = runTest {
        val audit = ExposedAuditLog(exposed)
        audit.record(AuditEntry(owner, "ADMIN", "provider.suspend", "provider", provider.toString(), "Rude to customers"), now)
        audit.record(AuditEntry(null, "SYSTEM", "provider.auto_suspend", "provider", provider.toString()), now)
        val rows = database.dataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery("SELECT actor_user_id, actor_role, action, after->>'detail' FROM audit_log ORDER BY action DESC").use { result ->
                    buildList { while (result.next()) add(listOf(result.getString(1), result.getString(2), result.getString(3), result.getString(4))) }
                }
            }
        }
        assertEquals(
            listOf(listOf(owner.toString(), "ADMIN", "provider.suspend", "Rude to customers"), listOf(null, "SYSTEM", "provider.auto_suspend", null)),
            rows,
        )
    }
}
