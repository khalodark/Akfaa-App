package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.shared.domain.job.JobActor
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.backend.application.notifications.Notification
import com.khalodark.akfaaapp.backend.application.notifications.NotificationInbox
import com.khalodark.akfaaapp.backend.application.notifications.PushSender
import com.khalodark.akfaaapp.shared.domain.money.CustomerLedgerEntry
import com.khalodark.akfaaapp.shared.domain.money.Money
import com.khalodark.akfaaapp.shared.domain.money.ProviderLedgerEntry
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Runs the block directly: the fakes below have no rollback, so use-case tests never rely on one. */
object DirectTransactor : Transactor {
    override suspend fun <T> transaction(block: suspend () -> T): T = block()
}

/** In-memory [JobRepository] with the same version check and idempotency rules as the database. */
class InMemoryJobRepository : JobRepository {
    val jobs = linkedMapOf<Uuid, Job>()
    val changes = mutableListOf<StatusChange>()
    private var code = 2040

    override suspend fun create(job: Job): Job = job.copy(version = 0).also { jobs[it.id] = it }
    override suspend fun findById(id: Uuid): Job? = jobs[id]
    override suspend fun nextPublicCode(): String = "AK-${++code}"

    override suspend fun list(filter: JobListFilter, before: Uuid?, limit: Int): List<Job> = jobs.values
        .filter { filter.customerId == null || it.customerId == filter.customerId }
        .filter { filter.providerId == null || it.providerId == filter.providerId }
        .filter { filter.workerId == null || it.assignedWorkerId == filter.workerId }
        .filter { filter.status == null || it.status == filter.status }
        .sortedByDescending { it.id }
        .filter { before == null || it.id < before }
        .take(limit)

    override suspend fun reservedForCustomer(customerId: Uuid): Reserved {
        val open = jobs.values.filter { it.customerId == customerId && !it.status.isTerminal }
        return Reserved(open.fold(Money.ZERO) { sum, job -> sum + job.discount }, open.fold(Money.ZERO) { sum, job -> sum + job.owedFeeApplied })
    }

    override suspend fun update(job: Job): Job? {
        val stored = jobs[job.id] ?: return null
        if (stored.version != job.version) return null
        return job.copy(version = job.version + 1).also { jobs[job.id] = it }
    }

    override suspend fun recordChange(change: StatusChange): Boolean {
        if (change.idempotencyKey != null && hasChange(change.jobId, change.idempotencyKey)) return false
        changes += change
        return true
    }

    override suspend fun awaitingConfirmation(receivedBefore: Instant) = jobs.values.filter { job ->
        job.status in AWAITING_CONFIRMATION && job.paymentConfirmedAt == null && job.cashReceivedAt?.let { it <= receivedBefore } == true
    }

    override suspend fun hasChange(jobId: Uuid, idempotencyKey: String) = changes.any { it.jobId == jobId && it.idempotencyKey == idempotencyKey }
    override suspend fun history(jobId: Uuid) = changes.filter { it.jobId == jobId }
    override suspend fun startingBetween(from: Instant, to: Instant) = jobs.values.filter { job ->
        job.status in setOf(JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED) && job.scheduledStart?.let { it > from && it <= to } == true
    }
    override suspend fun notArrivedBy(startedBy: Instant) = jobs.values.filter { job ->
        job.status in setOf(JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED, JobStatus.ON_THE_WAY) && job.scheduledStart?.let { it <= startedBy } == true
    }

    override suspend fun providerNoShowTimes(providerId: Uuid, since: Instant?): List<Instant> = changes
        .filter { it.to == com.khalodark.akfaaapp.shared.domain.job.JobStatus.PROVIDER_NO_SHOW && jobs[it.jobId]?.providerId == providerId }
        .map { it.occurredAt }
        .filter { since == null || it >= since }
        .sorted()
}

/** In-memory [ProposalRepository]: one PENDING proposal per job, conditional decisions. */
class InMemoryProposalRepository : ProposalRepository {
    val proposals = mutableListOf<Proposal>()

    override suspend fun create(proposal: Proposal): Proposal? {
        if (proposal.status == ProposalStatus.PENDING && pending(proposal.jobId) != null) return null
        if (proposals.any { it.jobId == proposal.jobId && it.round == proposal.round }) return null
        proposals += proposal
        return proposal
    }

    override suspend fun forJob(jobId: Uuid) = proposals.filter { it.jobId == jobId }.sortedBy { it.round }
    override suspend fun pending(jobId: Uuid) = proposals.singleOrNull { it.jobId == jobId && it.status == ProposalStatus.PENDING }
    override suspend fun lastRound(jobId: Uuid) = proposals.filter { it.jobId == jobId }.maxOfOrNull { it.round } ?: 0

    override suspend fun decide(id: Uuid, status: ProposalStatus, at: Instant): Boolean {
        val index = proposals.indexOfFirst { it.id == id && it.status == ProposalStatus.PENDING }
        if (index < 0) return false
        proposals[index] = proposals[index].copy(status = status, decidedAt = at)
        return true
    }

    override suspend fun dueForExpiry(now: Instant) = proposals.filter { it.status == ProposalStatus.PENDING && it.expiresAt <= now }
}

/** In-memory [QuoteRepository]. */
class InMemoryQuoteRepository : QuoteRepository {
    val quotes = mutableListOf<Quote>()

    override suspend fun create(quote: Quote): Quote? {
        if (quotes.any { it.jobId == quote.jobId && (it.status == QuoteStatus.PENDING || it.version == quote.version) }) return null
        quotes += quote
        return quote
    }

    override suspend fun forJob(jobId: Uuid) = quotes.filter { it.jobId == jobId }.sortedBy { it.version }

    override suspend fun decide(id: Uuid, from: QuoteStatus, to: QuoteStatus, at: Instant): Boolean {
        val index = quotes.indexOfFirst { it.id == id && it.status == from }
        if (index < 0) return false
        quotes[index] = quotes[index].copy(status = to, decidedAt = at)
        return true
    }
}

/** In-memory [LedgerRepository]. */
class InMemoryLedgerRepository : LedgerRepository {
    val provider = mutableMapOf<Uuid, MutableList<ProviderLedgerEntry>>()
    val customer = mutableMapOf<Uuid, MutableList<CustomerLedgerEntry>>()
    val references = mutableListOf<String?>()

    override suspend fun postProvider(providerId: Uuid, jobId: Uuid?, entries: List<ProviderLedgerEntry>, at: Instant, createdBy: Uuid?, reference: String?) {
        provider.getOrPut(providerId) { mutableListOf() } += entries
        references += reference
    }

    override suspend fun postCustomer(customerId: Uuid, jobId: Uuid?, entries: List<CustomerLedgerEntry>, at: Instant, createdBy: Uuid?) {
        customer.getOrPut(customerId) { mutableListOf() } += entries
    }

    override suspend fun providerEntries(providerId: Uuid) = provider[providerId].orEmpty().toList()
    override suspend fun customerEntries(customerId: Uuid) = customer[customerId].orEmpty().toList()

    override suspend fun providersWithDueDebt(now: Instant) = provider.filterValues { entries ->
        entries.any { entry -> entry.amount < Money.ZERO && entry.dueAt?.let { it <= now } == true }
    }.keys.toList()
}

/** In-memory [LateCheckRepository]. */
class InMemoryLateCheckRepository : LateCheckRepository {
    val checks = mutableListOf<LateCheck>()

    override suspend fun open(jobId: Uuid, at: Instant): LateCheck? {
        if (openFor(jobId) != null) return null
        return LateCheck(Uuid.generateV7(), jobId, at).also { checks += it }
    }

    override suspend fun openFor(jobId: Uuid) = checks.singleOrNull { it.jobId == jobId && it.closedAt == null }
    override suspend fun openChecks() = checks.filter { it.closedAt == null }
    override suspend fun latestFor(jobId: Uuid) = checks.lastOrNull { it.jobId == jobId }

    override suspend fun close(jobId: Uuid, outcome: LateCheckOutcome, adminId: Uuid?, newEta: Instant?, at: Instant): Boolean {
        val index = checks.indexOfFirst { it.jobId == jobId && it.closedAt == null }
        if (index < 0) return false
        checks[index] = checks[index].copy(outcome = outcome, adminId = adminId, newEta = newEta, closedAt = at)
        return true
    }
}

/** In-memory [DisputeRepository]. */
class InMemoryDisputeRepository : DisputeRepository {
    val disputes = mutableListOf<Dispute>()

    override suspend fun open(dispute: Dispute, at: Instant): Dispute? {
        if (openFor(dispute.jobId) != null) return null
        return dispute.copy(status = DisputeStatus.OPEN).also { disputes += it }
    }

    override suspend fun openDisputes() = disputes.filter { it.status == DisputeStatus.OPEN }
    override suspend fun openFor(jobId: Uuid) = disputes.singleOrNull { it.jobId == jobId && it.status == DisputeStatus.OPEN }

    override suspend fun resolve(id: Uuid, by: Uuid, note: String?, at: Instant): Boolean {
        val index = disputes.indexOfFirst { it.id == id && it.status == DisputeStatus.OPEN }
        if (index < 0) return false
        disputes[index] = disputes[index].copy(status = DisputeStatus.RESOLVED, resolvedBy = by, resolvedAt = at, resolutionNote = note)
        return true
    }
}

/** In-memory [RatingRepository]. */
class InMemoryRatingRepository : RatingRepository {
    val ratings = mutableListOf<Rating>()

    override suspend fun add(rating: Rating, at: Instant): Boolean {
        if (ratings.any { it.jobId == rating.jobId && it.raterUserId == rating.raterUserId }) return false
        ratings += rating
        return true
    }
}

/** In-memory [ProviderRepository]. */
class InMemoryProviderRepository : ProviderRepository {
    val providers = mutableMapOf<Uuid, ProviderAccount>()
    val members = mutableMapOf<Uuid, ProviderMembership>()
    val sanctions = mutableListOf<Sanction>()

    /** Adds a provider with its owner and optional workers. */
    fun add(account: ProviderAccount, owner: Uuid, vararg workers: Uuid) {
        providers[account.id] = account
        members[owner] = ProviderMembership(account.id, owner, owner = true)
        workers.forEach { members[it] = ProviderMembership(account.id, it, owner = false) }
    }

    val services = mutableSetOf<Pair<Uuid, Uuid>>()
    val verified = mutableSetOf<Uuid>()

    override suspend fun setVerified(providerId: Uuid, verified: Boolean): Boolean {
        if (providerId !in providers) return false
        if (verified) this.verified += providerId else this.verified -= providerId
        return true
    }

    override suspend fun findById(id: Uuid) = providers[id]
    override suspend fun offers(providerId: Uuid, categoryId: Uuid) = (providerId to categoryId) in services
    override suspend fun membership(userId: Uuid) = members[userId]
    override suspend fun ownerOf(providerId: Uuid) = members.values.firstOrNull { it.providerId == providerId && it.owner }?.userId

    override suspend fun setStatus(provider: ProviderAccount, status: ProviderStatus, reason: String?, at: Instant): ProviderAccount? {
        val stored = providers[provider.id] ?: return null
        if (stored.version != provider.version) return null
        return provider.copy(status = status, statusReason = reason, version = provider.version + 1).also { providers[it.id] = it }
    }

    override suspend fun addSanction(sanction: Sanction) {
        sanctions += sanction
    }
}

/** Records published updates. */
class RecordingJobEvents : JobEventPublisher {
    val updates = mutableListOf<JobUpdate>()
    override suspend fun publish(update: JobUpdate) {
        updates += update
    }
}

/** Records audit rows. */
class RecordingAuditLog : AuditLog {
    val entries = mutableListOf<AuditEntry>()
    override suspend fun record(entry: AuditEntry, at: Instant) {
        entries += entry
    }
}

/** Chat as the not-home rule sees it: times at which the provider side messaged, per job. */
class FakeJobMessages : JobMessages {
    val providerMessages = mutableMapOf<Uuid, MutableList<Instant>>()
    override suspend fun providerMessagedSince(jobId: Uuid, since: Instant) = providerMessages[jobId].orEmpty().any { it >= since }
}

/** Inbox fake: keeps what was stored and refuses a repeated dedupe key per user. */
class InMemoryNotificationInbox : NotificationInbox {
    val sent = mutableListOf<Notification>()
    override suspend fun add(notification: Notification, at: Instant): Boolean {
        if (sent.any { it.userId == notification.userId && it.dedupeKey == notification.dedupeKey }) return false
        sent += notification
        return true
    }
}

/** Push fake: records what would have been pushed. */
class RecordingPushSender : PushSender {
    val pushes = mutableListOf<Notification>()
    override suspend fun send(notification: Notification) {
        pushes += notification
    }
}

/** Retention fake: records each purge time. */
class RecordingPurges : RetentionPurges {
    val calls = mutableListOf<Instant>()
    override suspend fun purge(now: Instant) {
        calls += now
    }
}

/** Chat fake: messages in arrival order; provider-side contact is any non-customer, non-system message. */
class InMemoryChatRepository : ChatRepository {
    val messages = mutableListOf<ChatMessage>()
    override suspend fun add(message: ChatMessage): Boolean {
        if (messages.any { it.id == message.id }) return false
        messages += message
        return true
    }
    override suspend fun find(id: Uuid) = messages.firstOrNull { it.id == id }
    override suspend fun list(jobId: Uuid, after: Uuid?, limit: Int): List<ChatMessage> {
        val onJob = messages.filter { it.jobId == jobId }
        val start = after?.let { cursor -> onJob.indexOfFirst { it.id == cursor } + 1 } ?: 0
        return onJob.drop(start).take(limit)
    }
    override suspend fun providerMessagedSince(jobId: Uuid, since: Instant) = messages.any {
        it.jobId == jobId && it.receivedAt >= since && it.kind != MessageKind.SYSTEM &&
            it.senderRole in setOf(JobActor.PROVIDER_OWNER, JobActor.PROVIDER_WORKER)
    }
}

/** Media fake. */
class InMemoryMediaRepository : MediaRepository {
    val objects = mutableMapOf<String, MediaObject>()
    override suspend fun add(media: MediaObject) {
        objects[media.blobKey] = media
    }
    override suspend fun find(blobKey: String) = objects[blobKey]
}

/** Blob storage fake: records the keys it signed and returns an unusable URL. */
class FakeBlobStorage : BlobStorage {
    val slots = mutableListOf<String>()
    override suspend fun uploadSlot(blobKey: String, mime: String, bytes: Long, expiresAt: Instant): UploadSlot {
        slots += blobKey
        return UploadSlot(blobKey, "https://blobs.invalid/$blobKey", mapOf("Content-Type" to mime), expiresAt)
    }
}

/** Records chat messages published for realtime delivery. */
class RecordingChatEvents : ChatEventPublisher {
    val messages = mutableListOf<ChatMessage>()
    override suspend fun publish(message: ChatMessage) {
        messages += message
    }
}
