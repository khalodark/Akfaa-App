package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.shared.domain.job.JobActor
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** A business rule that refused an action (HTTP 422). The API maps each to a stable problem code. */
enum class JobRule {
    CANCEL_WINDOW_CLOSED,
    PROPOSAL_TOO_SOON,
    OWN_PROPOSAL,
    PROVIDER_UNAVAILABLE,
    CATEGORY_NOT_OFFERED,
    BOOKING_CLOSED,
    NOT_A_COMPANY,
    WORKER_INVALID,
    WORKER_REQUIRED,
    LOCATION_REQUIRED,
    NOT_AT_ADDRESS,
    NOT_HOME_TOO_EARLY,
    NO_MESSAGE_SENT,
    QUOTE_NOT_INCREASE,
    AMOUNT_INVALID,
    AMOUNT_MISMATCH,
    NOT_LATE_YET,
    ALREADY_RATED,
    RATING_INVALID,
    REASON_REQUIRED,
    PROVIDER_STATUS_INVALID,

    /** Chat: empty or over-long text, a SYSTEM message from a client, or text with media attached. */
    MESSAGE_INVALID,

    /** Chat: the media is missing, someone else's, or of the wrong kind; or the upload type or size is not allowed. */
    MEDIA_INVALID,

    /** Chat: the client's message ID is already used by another sender or job. */
    MESSAGE_ID_TAKEN,
}

/** The result of a job use case. */
sealed interface JobOutcome<out T> {
    /** Done; [value] is the new state. */
    data class Done<T>(val value: T) : JobOutcome<T>

    /** No such job, or the caller may not see it (HTTP 404, so existence is not revealed). */
    data object NotFound : JobOutcome<Nothing>

    /** The caller sees the job but their role may not do this (HTTP 403). */
    data object Forbidden : JobOutcome<Nothing>

    /** The job is not in a status that allows this, or changed meanwhile (HTTP 409); [current] is the latest. */
    data class Conflict(val current: Job) : JobOutcome<Nothing>

    /** A business rule refused it (HTTP 422). */
    data class Rejected(val rule: JobRule) : JobOutcome<Nothing>
}

/**
 * Who the caller is on a job. Admins act from the admin app; the customer from the customer app; the
 * provider's owner, or the assigned worker, from the provider app. Anyone else gets null (not visible).
 */
class JobAccess(private val providers: ProviderRepository) {

    /** The caller's role on [job], or null if the job is not theirs to see. */
    suspend fun actorFor(principal: Principal, job: Job): JobActor? = when (principal.app) {
        ClientApp.ADMIN -> JobActor.ADMIN.takeIf { Role.ADMIN in principal.roles }
        ClientApp.CUSTOMER -> JobActor.CUSTOMER.takeIf { Role.CUSTOMER in principal.roles && job.customerId == principal.userId }
        ClientApp.PROVIDER -> providerActor(principal, job)
    }

    private suspend fun providerActor(principal: Principal, job: Job): JobActor? {
        val membership = providers.membership(principal.userId) ?: return null
        if (membership.providerId != job.providerId) return null
        return when {
            membership.owner && Role.PROVIDER_OWNER in principal.roles -> JobActor.PROVIDER_OWNER
            job.assignedWorkerId == principal.userId -> JobActor.PROVIDER_WORKER
            else -> null
        }
    }
}

/** What changed on a job, for realtime updates and push notifications (wired in M5). */
data class JobUpdate(val job: Job, val change: StatusChange?)

/** Port: tells interested parties a job changed. Called after the transaction commits. */
fun interface JobEventPublisher {
    /** Publishes [update]; must not throw for delivery problems. */
    suspend fun publish(update: JobUpdate)
}

/** One audit row: every admin action and every money change (DATABASE.md `audit_log`). */
data class AuditEntry(
    val actorUserId: Uuid?,
    val actorRole: String,
    val action: String,
    val entity: String,
    val entityId: String,
    val detail: String? = null,
)

/** Port: the append-only audit log. */
fun interface AuditLog {
    /** Records [entry]; runs inside the caller's transaction. */
    suspend fun record(entry: AuditEntry, at: Instant)
}
