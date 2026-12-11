package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Port: runs [block] in one database transaction. Repository calls made inside join it, so a job
 * transition, its history row and its ledger lines commit or roll back together (DATABASE.md §4).
 */
interface Transactor {
    /** Runs [block] atomically and returns its result. */
    suspend fun <T> transaction(block: suspend () -> T): T
}

/** Port: jobs and their append-only history. */
interface JobRepository {
    /** Inserts a new job (version 0). */
    suspend fun create(job: Job): Job

    /** The job with [id], or null. */
    suspend fun findById(id: Uuid): Job?

    /** Saves [job] if the stored version is still [Job.version]; returns it with the next version, or null on a conflict. */
    suspend fun update(job: Job): Job?

    /** Appends a history row; false if a row with the same job and idempotency key already exists. */
    suspend fun recordChange(change: StatusChange): Boolean

    /** The job's history, oldest first. */
    suspend fun history(jobId: Uuid): List<StatusChange>

    /** When [providerId] was declared a no-show (from history), at or after [since]; for discounts and suspension. */
    suspend fun providerNoShowTimes(providerId: Uuid, since: Instant? = null): List<Instant>
}

/** Port: date proposals. At most one PENDING proposal per job. */
interface ProposalRepository {
    /** Inserts [proposal]; null if the job already has a PENDING one or the round is taken. */
    suspend fun create(proposal: Proposal): Proposal?

    /** The job's PENDING proposal, if any. */
    suspend fun pending(jobId: Uuid): Proposal?

    /** The highest round used on the job (0 if none). */
    suspend fun lastRound(jobId: Uuid): Int

    /** Moves a PENDING proposal to [status]; false if it was no longer PENDING (someone else decided first). */
    suspend fun decide(id: Uuid, status: ProposalStatus, at: Instant): Boolean

    /** PENDING proposals whose expiry is at or before [now]. */
    suspend fun dueForExpiry(now: Instant): List<Proposal>
}

/** Port: repair quotes. At most one PENDING quote per job. */
interface QuoteRepository {
    /** Inserts [quote]; null if the job already has a PENDING one. */
    suspend fun create(quote: Quote): Quote?

    /** The job's quotes, oldest version first. */
    suspend fun forJob(jobId: Uuid): List<Quote>

    /** Moves the quote from [from] to [to]; false if it was not in [from]. */
    suspend fun decide(id: Uuid, from: QuoteStatus, to: QuoteStatus, at: Instant): Boolean
}

/** Port: both append-only ledgers. */
interface LedgerRepository {
    /** Appends provider lines, optionally linked to a job; [createdBy] is the admin for manual lines. */
    suspend fun postProvider(providerId: Uuid, jobId: Uuid?, entries: List<ProviderLedgerEntry>, at: Instant, createdBy: Uuid? = null, reference: String? = null)

    /** Appends customer lines. */
    suspend fun postCustomer(customerId: Uuid, jobId: Uuid?, entries: List<CustomerLedgerEntry>, at: Instant, createdBy: Uuid? = null)

    /** All of a provider's lines, oldest first. */
    suspend fun providerEntries(providerId: Uuid): List<ProviderLedgerEntry>

    /** All of a customer's lines, oldest first. */
    suspend fun customerEntries(customerId: Uuid): List<CustomerLedgerEntry>

    /** Providers with at least one debt due at or before [now]; the caller checks whether it is covered. */
    suspend fun providersWithDueDebt(now: Instant): List<Uuid>
}

/** Port: admin late checks. One open check per job. */
interface LateCheckRepository {
    /** Opens a check; null if one is already open for the job. */
    suspend fun open(jobId: Uuid, at: Instant): LateCheck?

    /** The job's open check, if any. */
    suspend fun openFor(jobId: Uuid): LateCheck?

    /** All open checks, oldest first (the admin queue). */
    suspend fun openChecks(): List<LateCheck>

    /** Closes the open check; false if there was none. */
    suspend fun close(jobId: Uuid, outcome: LateCheckOutcome, adminId: Uuid?, newEta: Instant?, at: Instant): Boolean
}

/** Port: disputes. One OPEN dispute per job. */
interface DisputeRepository {
    /** Opens [dispute]; null if the job already has an open one. */
    suspend fun open(dispute: Dispute, at: Instant): Dispute?

    /** The job's open dispute, if any. */
    suspend fun openFor(jobId: Uuid): Dispute?

    /** Resolves the open dispute; false if there was none. */
    suspend fun resolve(id: Uuid, by: Uuid, note: String?, at: Instant): Boolean
}

/** Port: ratings. */
fun interface RatingRepository {
    /** Adds [rating]; false if this rater already rated this job. */
    suspend fun add(rating: Rating, at: Instant): Boolean
}

/** Port: provider accounts, memberships and sanctions. */
interface ProviderRepository {
    /** The provider, or null. */
    suspend fun findById(id: Uuid): ProviderAccount?

    /** The user's active provider membership, or null. */
    suspend fun membership(userId: Uuid): ProviderMembership?

    /** Sets the status (and the reason the provider sees) if the stored version matches; null on a conflict. */
    suspend fun setStatus(provider: ProviderAccount, status: ProviderStatus, reason: String?, at: Instant): ProviderAccount?

    /** Records a sanction. */
    suspend fun addSanction(sanction: Sanction)
}
