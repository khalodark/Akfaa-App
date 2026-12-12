package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.jobs.Dispute
import com.khalodark.akfaaapp.backend.application.jobs.DisputeRepository
import com.khalodark.akfaaapp.backend.application.jobs.DisputeStatus
import com.khalodark.akfaaapp.backend.application.jobs.HistoryActor
import com.khalodark.akfaaapp.backend.application.jobs.AWAITING_CONFIRMATION
import com.khalodark.akfaaapp.backend.application.jobs.Job
import com.khalodark.akfaaapp.backend.application.jobs.JobListFilter
import com.khalodark.akfaaapp.backend.application.jobs.JobRepository
import com.khalodark.akfaaapp.backend.application.jobs.LateCheck
import com.khalodark.akfaaapp.backend.application.jobs.LateCheckOutcome
import com.khalodark.akfaaapp.backend.application.jobs.LateCheckRepository
import com.khalodark.akfaaapp.backend.application.jobs.LedgerRepository
import com.khalodark.akfaaapp.backend.application.jobs.Party
import com.khalodark.akfaaapp.backend.application.jobs.Proposal
import com.khalodark.akfaaapp.backend.application.jobs.ProposalRepository
import com.khalodark.akfaaapp.backend.application.jobs.ProposalStatus
import com.khalodark.akfaaapp.backend.application.jobs.ProviderAccount
import com.khalodark.akfaaapp.backend.application.jobs.ProviderMembership
import com.khalodark.akfaaapp.backend.application.jobs.ProviderRepository
import com.khalodark.akfaaapp.backend.application.jobs.ProviderStatus
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import com.khalodark.akfaaapp.backend.application.jobs.Quote
import com.khalodark.akfaaapp.backend.application.jobs.QuoteRepository
import com.khalodark.akfaaapp.backend.application.jobs.QuoteStatus
import com.khalodark.akfaaapp.backend.application.jobs.Rating
import com.khalodark.akfaaapp.backend.application.jobs.RatingRepository
import com.khalodark.akfaaapp.backend.application.jobs.Reserved
import com.khalodark.akfaaapp.backend.application.jobs.Sanction
import com.khalodark.akfaaapp.backend.application.jobs.StatusChange
import com.khalodark.akfaaapp.backend.application.jobs.Transactor
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.BasisPoints
import com.khalodark.akfaaapp.shared.domain.money.CustomerEntryType
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.LedgerEntryType
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.jetbrains.exposed.v1.core.JoinType
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.TextColumnType
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.greaterEq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.notInList
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.sum
import org.jetbrains.exposed.v1.core.less
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.max
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.json.jsonb
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid

/** [Transactor] on Exposed: repository calls inside [transaction] join the same database transaction. */
class ExposedTransactor(private val database: Database) : Transactor {
    override suspend fun <T> transaction(block: suspend () -> T): T = suspendTransaction(db = database) { block() }
}

/** Exposed mapping of `jobs` (V001, V008). */
internal object JobsTable : Table("jobs") {
    val id = uuid("id")
    val publicCode = text("public_code")
    val customerId = uuid("customer_id")
    val providerId = uuid("provider_id").nullable()
    val assignedWorkerId = uuid("assigned_worker_id").nullable()
    val categoryId = uuid("category_id")
    val addressText = text("address_text").nullable()
    val location = geographyPoint("location").nullable()
    val description = text("description").nullable()
    val status = text("status")
    val scheduledStart = timestampWithTimeZone("scheduled_start").nullable()
    val visitFeeFils = long("visit_fee_fils").nullable()
    val repairFils = long("repair_fils").nullable()
    val totalFils = long("total_fils").nullable()
    val commissionBp = integer("commission_bp").nullable()
    val commissionFils = long("commission_fils").nullable()
    val discountFils = long("discount_fils")
    val owedFeeAppliedFils = long("customer_owed_fils_applied")
    val arrivedAt = timestampWithTimeZone("arrived_at").nullable()
    val cashReceivedAt = timestampWithTimeZone("cash_received_at").nullable()
    val paymentConfirmedAt = timestampWithTimeZone("payment_confirmed_at").nullable()
    val version = integer("version")
    val updatedAt = timestampWithTimeZone("updated_at")

    override val primaryKey = PrimaryKey(id)
}

/** Exposed mapping of `job_status_history` (V001, V008). */
internal object JobHistoryTable : Table("job_status_history") {
    val id = uuid("id")
    val jobId = uuid("job_id")
    val fromStatus = text("from_status").nullable()
    val toStatus = text("to_status")
    val actorUserId = uuid("actor_user_id").nullable()
    val actorRole = text("actor_role")
    val occurredAt = timestampWithTimeZone("occurred_at")
    val receivedAt = timestampWithTimeZone("received_at")
    val location = geographyPoint("location").nullable()
    val reason = text("reason").nullable()
    val idempotencyKey = text("idempotency_key").nullable()
}

/** [JobRepository] on PostgreSQL; [update] is a version-checked UPDATE (DATABASE.md §4). */
class ExposedJobRepository(private val database: Database) : JobRepository {

    override suspend fun create(job: Job): Job = suspendTransaction(db = database) {
        JobsTable.insert {
            it[id] = job.id
            it[publicCode] = job.publicCode
            it[customerId] = job.customerId
            it[categoryId] = job.categoryId
            it[version] = 0
            it.writeMutable(job)
        }
        job.copy(version = 0)
    }

    override suspend fun findById(id: Uuid): Job? = suspendTransaction(db = database) {
        JobsTable.selectAll().where { JobsTable.id eq id }.singleOrNull()?.toJob()
    }

    override suspend fun nextPublicCode(): String = suspendTransaction(db = database) {
        val number = exec("SELECT nextval('job_public_code_seq')") { rows -> rows.next(); rows.getLong(1) }
        "AK-$number"
    }

    override suspend fun list(filter: JobListFilter, before: Uuid?, limit: Int): List<Job> = suspendTransaction(db = database) {
        var condition: Op<Boolean> = Op.TRUE
        filter.customerId?.let { condition = condition and (JobsTable.customerId eq it) }
        filter.providerId?.let { condition = condition and (JobsTable.providerId eq it) }
        filter.workerId?.let { condition = condition and (JobsTable.assignedWorkerId eq it) }
        filter.status?.let { condition = condition and (JobsTable.status eq it.name) }
        // UUIDv7 IDs sort by creation time, so the last ID of a page is the cursor.
        before?.let { condition = condition and (JobsTable.id less it) }
        JobsTable.selectAll().where { condition }.orderBy(JobsTable.id to SortOrder.DESC).limit(limit).map { it.toJob() }
    }

    override suspend fun reservedForCustomer(customerId: Uuid): Reserved = suspendTransaction(db = database) {
        val discount = JobsTable.discountFils.sum()
        val owed = JobsTable.owedFeeAppliedFils.sum()
        val terminal = JobStatus.entries.filter { it.isTerminal }.map { it.name }
        val row = JobsTable.select(discount, owed)
            .where { (JobsTable.customerId eq customerId) and (JobsTable.status notInList terminal) }
            .single()
        Reserved(Money(row[discount] ?: 0), Money(row[owed] ?: 0))
    }

    override suspend fun awaitingConfirmation(receivedBefore: Instant): List<Job> = suspendTransaction(db = database) {
        JobsTable.selectAll().where {
            (JobsTable.status inList AWAITING_CONFIRMATION.map { it.name }) and
                JobsTable.paymentConfirmedAt.isNull() and
                (JobsTable.cashReceivedAt lessEq receivedBefore.toOffsetDateTime())
        }.orderBy(JobsTable.id).map { it.toJob() }
    }

    override suspend fun hasChange(jobId: Uuid, idempotencyKey: String): Boolean = suspendTransaction(db = database) {
        !JobHistoryTable.selectAll()
            .where { (JobHistoryTable.jobId eq jobId) and (JobHistoryTable.idempotencyKey eq idempotencyKey) }
            .empty()
    }

    override suspend fun update(job: Job): Job? = suspendTransaction(db = database) {
        val next = job.version + 1
        val updated = JobsTable.update({ (JobsTable.id eq job.id) and (JobsTable.version eq job.version) }) {
            it.writeMutable(job)
            it[version] = next
            it[updatedAt] = OffsetDateTime.now(ZoneOffset.UTC)
        }
        if (updated == 0) null else job.copy(version = next)
    }

    override suspend fun recordChange(change: StatusChange): Boolean = suspendTransaction(db = database) {
        JobHistoryTable.insertIgnore {
            it[jobId] = change.jobId
            it[fromStatus] = change.from?.name
            it[toStatus] = change.to.name
            it[actorUserId] = change.actorUserId
            it[actorRole] = change.actor.name
            it[occurredAt] = change.occurredAt.toOffsetDateTime()
            it[receivedAt] = change.receivedAt.toOffsetDateTime()
            it[location] = change.location
            it[reason] = change.reason
            it[idempotencyKey] = change.idempotencyKey
        }.insertedCount > 0
    }

    override suspend fun startingBetween(from: Instant, to: Instant): List<Job> = suspendTransaction(db = database) {
        JobsTable.selectAll().where {
            (JobsTable.status inList BOOKED.map { it.name }) and
                (JobsTable.scheduledStart greater from.toOffsetDateTime()) and
                (JobsTable.scheduledStart lessEq to.toOffsetDateTime())
        }.orderBy(JobsTable.scheduledStart).map { it.toJob() }
    }

    override suspend fun notArrivedBy(startedBy: Instant): List<Job> = suspendTransaction(db = database) {
        JobsTable.selectAll().where {
            (JobsTable.status inList NOT_ARRIVED.map { it.name }) and (JobsTable.scheduledStart lessEq startedBy.toOffsetDateTime())
        }.orderBy(JobsTable.scheduledStart).map { it.toJob() }
    }

    override suspend fun history(jobId: Uuid): List<StatusChange> = suspendTransaction(db = database) {
        JobHistoryTable.selectAll().where { JobHistoryTable.jobId eq jobId }
            .orderBy(JobHistoryTable.receivedAt to SortOrder.ASC, JobHistoryTable.id to SortOrder.ASC)
            .map { row ->
                StatusChange(
                    jobId = row[JobHistoryTable.jobId],
                    from = row[JobHistoryTable.fromStatus]?.let(JobStatus::valueOf),
                    to = JobStatus.valueOf(row[JobHistoryTable.toStatus]),
                    actorUserId = row[JobHistoryTable.actorUserId],
                    actor = HistoryActor.valueOf(row[JobHistoryTable.actorRole]),
                    occurredAt = row[JobHistoryTable.occurredAt].toKotlin(),
                    receivedAt = row[JobHistoryTable.receivedAt].toKotlin(),
                    location = row[JobHistoryTable.location],
                    reason = row[JobHistoryTable.reason],
                    idempotencyKey = row[JobHistoryTable.idempotencyKey],
                )
            }
    }

    override suspend fun providerNoShowTimes(providerId: Uuid, since: Instant?): List<Instant> = suspendTransaction(db = database) {
        JobHistoryTable.join(JobsTable, JoinType.INNER, JobHistoryTable.jobId, JobsTable.id)
            .select(JobHistoryTable.occurredAt)
            .where {
                val base = (JobsTable.providerId eq providerId) and (JobHistoryTable.toStatus eq JobStatus.PROVIDER_NO_SHOW.name)
                if (since == null) base else base and (JobHistoryTable.occurredAt greaterEq since.toOffsetDateTime())
            }
            .orderBy(JobHistoryTable.occurredAt to SortOrder.ASC)
            .map { it[JobHistoryTable.occurredAt].toKotlin() }
    }

    /** Writes every column a transition may change. */
    private fun org.jetbrains.exposed.v1.core.statements.UpdateBuilder<*>.writeMutable(job: Job) {
        this[JobsTable.providerId] = job.providerId
        this[JobsTable.assignedWorkerId] = job.assignedWorkerId
        this[JobsTable.addressText] = job.addressText
        this[JobsTable.location] = job.location
        this[JobsTable.description] = job.description
        this[JobsTable.status] = job.status.name
        this[JobsTable.scheduledStart] = job.scheduledStart?.toOffsetDateTime()
        this[JobsTable.visitFeeFils] = job.visitFee?.fils
        this[JobsTable.repairFils] = job.repair?.fils
        this[JobsTable.totalFils] = job.total?.fils
        this[JobsTable.commissionBp] = job.commissionRate?.value
        this[JobsTable.commissionFils] = job.commission?.fils
        this[JobsTable.discountFils] = job.discount.fils
        this[JobsTable.owedFeeAppliedFils] = job.owedFeeApplied.fils
        this[JobsTable.arrivedAt] = job.arrivedAt?.toOffsetDateTime()
        this[JobsTable.cashReceivedAt] = job.cashReceivedAt?.toOffsetDateTime()
        this[JobsTable.paymentConfirmedAt] = job.paymentConfirmedAt?.toOffsetDateTime()
    }

    private fun ResultRow.toJob() = Job(
        id = this[JobsTable.id],
        publicCode = this[JobsTable.publicCode],
        customerId = this[JobsTable.customerId],
        providerId = this[JobsTable.providerId],
        categoryId = this[JobsTable.categoryId],
        status = JobStatus.valueOf(this[JobsTable.status]),
        assignedWorkerId = this[JobsTable.assignedWorkerId],
        addressText = this[JobsTable.addressText],
        location = this[JobsTable.location],
        description = this[JobsTable.description],
        scheduledStart = this[JobsTable.scheduledStart]?.toKotlin(),
        visitFee = this[JobsTable.visitFeeFils]?.let(::Money),
        repair = this[JobsTable.repairFils]?.let(::Money),
        total = this[JobsTable.totalFils]?.let(::Money),
        commissionRate = this[JobsTable.commissionBp]?.let(::BasisPoints),
        commission = this[JobsTable.commissionFils]?.let(::Money),
        discount = Money(this[JobsTable.discountFils]),
        owedFeeApplied = Money(this[JobsTable.owedFeeAppliedFils]),
        arrivedAt = this[JobsTable.arrivedAt]?.toKotlin(),
        cashReceivedAt = this[JobsTable.cashReceivedAt]?.toKotlin(),
        paymentConfirmedAt = this[JobsTable.paymentConfirmedAt]?.toKotlin(),
        version = this[JobsTable.version],
    )
}

/** Exposed mapping of `job_proposals` (V008). */
internal object ProposalsTable : Table("job_proposals") {
    val id = uuid("id")
    val jobId = uuid("job_id")
    val round = integer("round")
    val proposedBy = text("proposed_by")
    val proposedStart = timestampWithTimeZone("proposed_start")
    val status = text("status")
    val expiresAt = timestampWithTimeZone("expires_at")
    val createdBy = uuid("created_by").nullable()
    val decidedAt = timestampWithTimeZone("decided_at").nullable()
}

/** [ProposalRepository] on PostgreSQL; a partial unique index keeps one PENDING proposal per job. */
class ExposedProposalRepository(private val database: Database) : ProposalRepository {

    override suspend fun create(proposal: Proposal): Proposal? = suspendTransaction(db = database) {
        val inserted = ProposalsTable.insertIgnore {
            it[id] = proposal.id
            it[jobId] = proposal.jobId
            it[round] = proposal.round
            it[proposedBy] = proposal.proposedBy.name
            it[proposedStart] = proposal.proposedStart.toOffsetDateTime()
            it[status] = proposal.status.name
            it[expiresAt] = proposal.expiresAt.toOffsetDateTime()
            it[createdBy] = proposal.createdBy
            it[decidedAt] = proposal.decidedAt?.toOffsetDateTime()
        }.insertedCount
        if (inserted == 0) null else proposal
    }

    override suspend fun forJob(jobId: Uuid): List<Proposal> = suspendTransaction(db = database) {
        ProposalsTable.selectAll().where { ProposalsTable.jobId eq jobId }.orderBy(ProposalsTable.round).map { it.toProposal() }
    }

    override suspend fun pending(jobId: Uuid): Proposal? = suspendTransaction(db = database) {
        ProposalsTable.selectAll()
            .where { (ProposalsTable.jobId eq jobId) and (ProposalsTable.status eq ProposalStatus.PENDING.name) }
            .singleOrNull()?.toProposal()
    }

    override suspend fun lastRound(jobId: Uuid): Int = suspendTransaction(db = database) {
        val highest = ProposalsTable.round.max()
        ProposalsTable.select(highest).where { ProposalsTable.jobId eq jobId }.single()[highest] ?: 0
    }

    override suspend fun decide(id: Uuid, status: ProposalStatus, at: Instant): Boolean = suspendTransaction(db = database) {
        ProposalsTable.update({ (ProposalsTable.id eq id) and (ProposalsTable.status eq ProposalStatus.PENDING.name) }) {
            it[ProposalsTable.status] = status.name
            it[decidedAt] = at.toOffsetDateTime()
        } > 0
    }

    override suspend fun dueForExpiry(now: Instant): List<Proposal> = suspendTransaction(db = database) {
        ProposalsTable.selectAll()
            .where { (ProposalsTable.status eq ProposalStatus.PENDING.name) and (ProposalsTable.expiresAt lessEq now.toOffsetDateTime()) }
            .orderBy(ProposalsTable.expiresAt to SortOrder.ASC)
            .map { it.toProposal() }
    }

    private fun ResultRow.toProposal() = Proposal(
        id = this[ProposalsTable.id],
        jobId = this[ProposalsTable.jobId],
        round = this[ProposalsTable.round],
        proposedBy = Party.valueOf(this[ProposalsTable.proposedBy]),
        proposedStart = this[ProposalsTable.proposedStart].toKotlin(),
        status = ProposalStatus.valueOf(this[ProposalsTable.status]),
        expiresAt = this[ProposalsTable.expiresAt].toKotlin(),
        createdBy = this[ProposalsTable.createdBy],
        decidedAt = this[ProposalsTable.decidedAt]?.toKotlin(),
    )
}

/** Exposed mapping of `job_quotes` (V008). */
internal object QuotesTable : Table("job_quotes") {
    val id = uuid("id")
    val jobId = uuid("job_id")
    val version = integer("version")
    val amountFils = long("amount_fils")
    val description = text("description").nullable()
    val status = text("status")
    val createdBy = uuid("created_by").nullable()
    val decidedAt = timestampWithTimeZone("decided_at").nullable()
}

/** [QuoteRepository] on PostgreSQL; status moves are conditional on the expected status. */
class ExposedQuoteRepository(private val database: Database) : QuoteRepository {

    override suspend fun create(quote: Quote): Quote? = suspendTransaction(db = database) {
        val inserted = QuotesTable.insertIgnore {
            it[id] = quote.id
            it[jobId] = quote.jobId
            it[version] = quote.version
            it[amountFils] = quote.amount.fils
            it[description] = quote.description
            it[status] = quote.status.name
            it[createdBy] = quote.createdBy
            it[decidedAt] = quote.decidedAt?.toOffsetDateTime()
        }.insertedCount
        if (inserted == 0) null else quote
    }

    override suspend fun forJob(jobId: Uuid): List<Quote> = suspendTransaction(db = database) {
        QuotesTable.selectAll().where { QuotesTable.jobId eq jobId }.orderBy(QuotesTable.version to SortOrder.ASC).map {
            Quote(
                id = it[QuotesTable.id],
                jobId = it[QuotesTable.jobId],
                version = it[QuotesTable.version],
                amount = Money(it[QuotesTable.amountFils]),
                description = it[QuotesTable.description],
                status = QuoteStatus.valueOf(it[QuotesTable.status]),
                createdBy = it[QuotesTable.createdBy],
                decidedAt = it[QuotesTable.decidedAt]?.toKotlin(),
            )
        }
    }

    override suspend fun decide(id: Uuid, from: QuoteStatus, to: QuoteStatus, at: Instant): Boolean = suspendTransaction(db = database) {
        QuotesTable.update({ (QuotesTable.id eq id) and (QuotesTable.status eq from.name) }) {
            it[status] = to.name
            it[decidedAt] = at.toOffsetDateTime()
        } > 0
    }
}

/** Exposed mapping of `provider_ledger_entries` (V008). */
internal object ProviderLedgerTable : Table("provider_ledger_entries") {
    val id = uuid("id")
    val providerId = uuid("provider_id")
    val jobId = uuid("job_id").nullable()
    val type = text("type")
    val amountFils = long("amount_fils")
    val dueAt = timestampWithTimeZone("due_at").nullable()
    val reference = text("reference").nullable()
    val createdBy = uuid("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

/** Exposed mapping of `customer_ledger_entries` (V008). */
internal object CustomerLedgerTable : Table("customer_ledger_entries") {
    val id = uuid("id")
    val customerId = uuid("customer_id")
    val jobId = uuid("job_id").nullable()
    val type = text("type")
    val amountFils = long("amount_fils")
    val createdBy = uuid("created_by").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

/** [LedgerRepository] on PostgreSQL. The tables are append-only (V008 triggers). */
class ExposedLedgerRepository(private val database: Database) : LedgerRepository {

    override suspend fun postProvider(providerId: Uuid, jobId: Uuid?, entries: List<ProviderLedgerEntry>, at: Instant, createdBy: Uuid?, reference: String?) {
        suspendTransaction(db = database) {
            entries.forEach { entry ->
                ProviderLedgerTable.insert {
                    it[ProviderLedgerTable.providerId] = providerId
                    it[ProviderLedgerTable.jobId] = jobId
                    it[type] = entry.type.name
                    it[amountFils] = entry.amount.fils
                    it[dueAt] = entry.dueAt?.toOffsetDateTime()
                    it[ProviderLedgerTable.reference] = reference
                    it[ProviderLedgerTable.createdBy] = createdBy
                    it[createdAt] = at.toOffsetDateTime()
                }
            }
        }
    }

    override suspend fun postCustomer(customerId: Uuid, jobId: Uuid?, entries: List<CustomerLedgerEntry>, at: Instant, createdBy: Uuid?) {
        suspendTransaction(db = database) {
            entries.forEach { entry ->
                CustomerLedgerTable.insert {
                    it[CustomerLedgerTable.customerId] = customerId
                    it[CustomerLedgerTable.jobId] = jobId
                    it[type] = entry.type.name
                    it[amountFils] = entry.amount.fils
                    it[CustomerLedgerTable.createdBy] = createdBy
                    it[createdAt] = at.toOffsetDateTime()
                }
            }
        }
    }

    override suspend fun providerEntries(providerId: Uuid): List<ProviderLedgerEntry> = suspendTransaction(db = database) {
        ProviderLedgerTable.selectAll().where { ProviderLedgerTable.providerId eq providerId }
            .orderBy(ProviderLedgerTable.createdAt to SortOrder.ASC, ProviderLedgerTable.id to SortOrder.ASC)
            .map {
                ProviderLedgerEntry(
                    LedgerEntryType.valueOf(it[ProviderLedgerTable.type]),
                    Money(it[ProviderLedgerTable.amountFils]),
                    it[ProviderLedgerTable.dueAt]?.toKotlin(),
                )
            }
    }

    override suspend fun customerEntries(customerId: Uuid): List<CustomerLedgerEntry> = suspendTransaction(db = database) {
        CustomerLedgerTable.selectAll().where { CustomerLedgerTable.customerId eq customerId }
            .orderBy(CustomerLedgerTable.createdAt to SortOrder.ASC, CustomerLedgerTable.id to SortOrder.ASC)
            .map { CustomerLedgerEntry(CustomerEntryType.valueOf(it[CustomerLedgerTable.type]), Money(it[CustomerLedgerTable.amountFils])) }
    }

    override suspend fun providersWithDueDebt(now: Instant): List<Uuid> = suspendTransaction(db = database) {
        ProviderLedgerTable.select(ProviderLedgerTable.providerId)
            .where { (ProviderLedgerTable.amountFils less 0L) and (ProviderLedgerTable.dueAt lessEq now.toOffsetDateTime()) }
            .withDistinct()
            .map { it[ProviderLedgerTable.providerId] }
    }
}

/** Exposed mapping of `late_checks` (V008). */
internal object LateChecksTable : Table("late_checks") {
    val id = uuid("id")
    val jobId = uuid("job_id")
    val openedAt = timestampWithTimeZone("opened_at")
    val adminId = uuid("admin_id").nullable()
    val outcome = text("outcome").nullable()
    val newEta = timestampWithTimeZone("new_eta").nullable()
    val closedAt = timestampWithTimeZone("closed_at").nullable()
}

/** [LateCheckRepository] on PostgreSQL; a partial unique index keeps one open check per job. */
class ExposedLateCheckRepository(private val database: Database) : LateCheckRepository {

    override suspend fun open(jobId: Uuid, at: Instant): LateCheck? = suspendTransaction(db = database) {
        val id = Uuid.generateV7()
        val inserted = LateChecksTable.insertIgnore {
            it[LateChecksTable.id] = id
            it[LateChecksTable.jobId] = jobId
            it[openedAt] = at.toOffsetDateTime()
        }.insertedCount
        if (inserted == 0) null else LateCheck(id, jobId, at)
    }

    override suspend fun openFor(jobId: Uuid): LateCheck? = suspendTransaction(db = database) {
        LateChecksTable.selectAll().where { (LateChecksTable.jobId eq jobId) and LateChecksTable.closedAt.isNull() }
            .singleOrNull()?.toLateCheck()
    }

    override suspend fun latestFor(jobId: Uuid): LateCheck? = suspendTransaction(db = database) {
        LateChecksTable.selectAll().where { LateChecksTable.jobId eq jobId }
            .orderBy(LateChecksTable.openedAt to SortOrder.DESC, LateChecksTable.id to SortOrder.DESC)
            .limit(1).singleOrNull()?.toLateCheck()
    }

    override suspend fun openChecks(): List<LateCheck> = suspendTransaction(db = database) {
        LateChecksTable.selectAll().where { LateChecksTable.closedAt.isNull() }
            .orderBy(LateChecksTable.openedAt to SortOrder.ASC).map { it.toLateCheck() }
    }

    override suspend fun close(jobId: Uuid, outcome: LateCheckOutcome, adminId: Uuid?, newEta: Instant?, at: Instant): Boolean =
        suspendTransaction(db = database) {
            LateChecksTable.update({ (LateChecksTable.jobId eq jobId) and LateChecksTable.closedAt.isNull() }) {
                it[LateChecksTable.outcome] = outcome.name
                it[LateChecksTable.adminId] = adminId
                it[LateChecksTable.newEta] = newEta?.toOffsetDateTime()
                it[closedAt] = at.toOffsetDateTime()
            } > 0
        }

    private fun ResultRow.toLateCheck() = LateCheck(
        id = this[LateChecksTable.id],
        jobId = this[LateChecksTable.jobId],
        openedAt = this[LateChecksTable.openedAt].toKotlin(),
        outcome = this[LateChecksTable.outcome]?.let(LateCheckOutcome::valueOf),
        adminId = this[LateChecksTable.adminId],
        newEta = this[LateChecksTable.newEta]?.toKotlin(),
        closedAt = this[LateChecksTable.closedAt]?.toKotlin(),
    )
}

/** Exposed mapping of `disputes` (V008). */
internal object DisputesTable : Table("disputes") {
    val id = uuid("id")
    val jobId = uuid("job_id")
    val openedBy = uuid("opened_by")
    val reason = text("reason")
    val status = text("status")
    val previousJobStatus = text("previous_job_status")
    val resolution = jsonb("resolution", { it }, { it }).nullable()
    val resolvedBy = uuid("resolved_by").nullable()
    val resolvedAt = timestampWithTimeZone("resolved_at").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

/** [DisputeRepository] on PostgreSQL; a partial unique index keeps one open dispute per job. */
class ExposedDisputeRepository(private val database: Database) : DisputeRepository {

    override suspend fun open(dispute: Dispute, at: Instant): Dispute? = suspendTransaction(db = database) {
        val inserted = DisputesTable.insertIgnore {
            it[id] = dispute.id
            it[jobId] = dispute.jobId
            it[openedBy] = dispute.openedBy
            it[reason] = dispute.reason
            it[status] = DisputeStatus.OPEN.name
            it[previousJobStatus] = dispute.previousJobStatus.name
            it[createdAt] = at.toOffsetDateTime()
        }.insertedCount
        if (inserted == 0) null else dispute.copy(status = DisputeStatus.OPEN)
    }

    override suspend fun openDisputes(): List<Dispute> = suspendTransaction(db = database) {
        DisputesTable.selectAll().where { DisputesTable.status eq DisputeStatus.OPEN.name }
            .orderBy(DisputesTable.id).map { it.toDispute() }
    }

    override suspend fun openFor(jobId: Uuid): Dispute? = suspendTransaction(db = database) {
        DisputesTable.selectAll().where { (DisputesTable.jobId eq jobId) and (DisputesTable.status eq DisputeStatus.OPEN.name) }
            .singleOrNull()?.toDispute()
    }

    private fun ResultRow.toDispute() = Dispute(
        id = this[DisputesTable.id],
        jobId = this[DisputesTable.jobId],
        openedBy = this[DisputesTable.openedBy],
        reason = this[DisputesTable.reason],
        status = DisputeStatus.valueOf(this[DisputesTable.status]),
        previousJobStatus = JobStatus.valueOf(this[DisputesTable.previousJobStatus]),
        resolvedBy = this[DisputesTable.resolvedBy],
        resolvedAt = this[DisputesTable.resolvedAt]?.toKotlin(),
        resolutionNote = this[DisputesTable.resolution]?.let(::noteOf),
    )

    override suspend fun resolve(id: Uuid, by: Uuid, note: String?, at: Instant): Boolean = suspendTransaction(db = database) {
        DisputesTable.update({ (DisputesTable.id eq id) and (DisputesTable.status eq DisputeStatus.OPEN.name) }) {
            it[status] = DisputeStatus.RESOLVED.name
            it[resolvedBy] = by
            it[resolvedAt] = at.toOffsetDateTime()
            it[resolution] = buildJsonObject { put("note", note) }.toString()
        } > 0
    }

    private fun noteOf(json: String): String? =
        Json.parseToJsonElement(json).jsonObject["note"]?.jsonPrimitive?.takeIf { it.isString }?.content
}

/** Exposed mapping of `ratings` (V008). */
internal object RatingsTable : Table("ratings") {
    val jobId = uuid("job_id")
    val raterUserId = uuid("rater_user_id")
    val rateeKind = text("ratee_kind")
    val rateeId = uuid("ratee_id")
    val stars = short("stars")
    val tags = array("tags", TextColumnType())
    val comment = text("comment").nullable()
    val createdAt = timestampWithTimeZone("created_at")
}

/** [RatingRepository] on PostgreSQL; UNIQUE(job_id, rater_user_id) makes a second rating a no-op. */
class ExposedRatingRepository(private val database: Database) : RatingRepository {
    override suspend fun add(rating: Rating, at: Instant): Boolean = suspendTransaction(db = database) {
        RatingsTable.insertIgnore {
            it[jobId] = rating.jobId
            it[raterUserId] = rating.raterUserId
            it[rateeKind] = rating.rateeKind.name
            it[rateeId] = rating.rateeId
            it[stars] = rating.stars.toShort()
            it[tags] = rating.tags
            it[comment] = rating.comment
            it[createdAt] = at.toOffsetDateTime()
        }.insertedCount > 0
    }
}

/** Exposed mapping of the `providers` columns the job workflows need (V001, V004). */
internal object ProvidersTable : Table("providers") {
    val id = uuid("id")
    val type = text("type")
    val status = text("status")
    val statusReason = text("status_reason").nullable()
    val verifiedBadge = bool("verified_badge")
    val version = integer("version")
    val updatedAt = timestampWithTimeZone("updated_at")
}

/** Exposed mapping of `provider_members` for the job workflows (V001). */
internal object JobProviderMembersTable : Table("provider_members") {
    val providerId = uuid("provider_id")
    val userId = uuid("user_id")
    val role = text("role")
    val active = bool("active")
}

/** Exposed mapping of `provider_services` (V001). */
internal object ProviderServicesTable : Table("provider_services") {
    val providerId = uuid("provider_id")
    val categoryId = uuid("category_id")
}

/** Exposed mapping of `provider_sanctions` (V008). */
internal object SanctionsTable : Table("provider_sanctions") {
    val providerId = uuid("provider_id")
    val kind = text("kind")
    val reason = text("reason")
    val sanctionSource = text("source")
    val startsAt = timestampWithTimeZone("starts_at")
    val endsAt = timestampWithTimeZone("ends_at").nullable()
}

/** [ProviderRepository] on PostgreSQL; status changes are version-checked. */
class ExposedProviderRepository(private val database: Database) : ProviderRepository {

    override suspend fun findById(id: Uuid): ProviderAccount? = suspendTransaction(db = database) {
        ProvidersTable.selectAll().where { ProvidersTable.id eq id }.singleOrNull()?.let {
            ProviderAccount(
                id = it[ProvidersTable.id],
                type = ProviderType.valueOf(it[ProvidersTable.type]),
                status = ProviderStatus.valueOf(it[ProvidersTable.status]),
                statusReason = it[ProvidersTable.statusReason],
                version = it[ProvidersTable.version],
            )
        }
    }

    override suspend fun setVerified(providerId: Uuid, verified: Boolean): Boolean = suspendTransaction(db = database) {
        ProvidersTable.update({ ProvidersTable.id eq providerId }) { it[verifiedBadge] = verified } == 1
    }

    override suspend fun offers(providerId: Uuid, categoryId: Uuid): Boolean = suspendTransaction(db = database) {
        !ProviderServicesTable.selectAll()
            .where { (ProviderServicesTable.providerId eq providerId) and (ProviderServicesTable.categoryId eq categoryId) }
            .empty()
    }

    override suspend fun ownerOf(providerId: Uuid): Uuid? = suspendTransaction(db = database) {
        JobProviderMembersTable.selectAll().where {
            (JobProviderMembersTable.providerId eq providerId) and (JobProviderMembersTable.role eq "OWNER") and (JobProviderMembersTable.active eq true)
        }.limit(1).singleOrNull()?.get(JobProviderMembersTable.userId)
    }

    override suspend fun membership(userId: Uuid): ProviderMembership? = suspendTransaction(db = database) {
        JobProviderMembersTable.selectAll()
            .where { (JobProviderMembersTable.userId eq userId) and (JobProviderMembersTable.active eq true) }
            .singleOrNull()
            ?.let { ProviderMembership(it[JobProviderMembersTable.providerId], userId, owner = it[JobProviderMembersTable.role] == "OWNER") }
    }

    override suspend fun setStatus(provider: ProviderAccount, status: ProviderStatus, reason: String?, at: Instant): ProviderAccount? =
        suspendTransaction(db = database) {
            val next = provider.version + 1
            val updated = ProvidersTable.update({ (ProvidersTable.id eq provider.id) and (ProvidersTable.version eq provider.version) }) {
                it[ProvidersTable.status] = status.name
                it[statusReason] = reason
                it[version] = next
                it[updatedAt] = at.toOffsetDateTime()
            }
            if (updated == 0) null else provider.copy(status = status, statusReason = reason, version = next)
        }

    override suspend fun addSanction(sanction: Sanction) {
        suspendTransaction(db = database) {
            SanctionsTable.insert {
                it[providerId] = sanction.providerId
                it[kind] = sanction.kind.name
                it[reason] = sanction.reason
                it[sanctionSource] = sanction.source.name
                it[startsAt] = sanction.startsAt.toOffsetDateTime()
                it[endsAt] = sanction.endsAt?.toOffsetDateTime()
            }
        }
    }
}

private fun Instant.toOffsetDateTime(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)

private fun OffsetDateTime.toKotlin(): Instant = toInstant().toKotlinInstant()

/** Booked and waiting for the visit: the statuses reminders go to. */
private val BOOKED = listOf(JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED)

/** Booked or travelling: the provider has not arrived yet, so a late check may be due. */
private val NOT_ARRIVED = BOOKED + JobStatus.ON_THE_WAY
