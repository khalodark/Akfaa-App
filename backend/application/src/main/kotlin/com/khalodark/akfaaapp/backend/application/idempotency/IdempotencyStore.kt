package com.khalodark.akfaaapp.backend.application.idempotency

import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/** A response kept for replaying a repeated request (API.md §1, `Idempotency-Key`). */
class StoredResponse(val statusCode: Int, val contentType: String?, val body: ByteArray) {
    override fun equals(other: Any?): Boolean = other is StoredResponse &&
        statusCode == other.statusCode && contentType == other.contentType && body.contentEquals(other.body)

    override fun hashCode(): Int = 31 * (31 * statusCode + contentType.hashCode()) + body.contentHashCode()

    override fun toString(): String = "StoredResponse(status=$statusCode, contentType=$contentType, ${body.size} bytes)"
}

/** What to do with a request that carries an idempotency key. */
sealed interface ClaimResult {
    /** First time: run the request, then [IdempotencyStore.complete] or [IdempotencyStore.release]. */
    data object Claimed : ClaimResult

    /** Already done: send the stored response again. */
    data class Replay(val response: StoredResponse) : ClaimResult

    /** The key was used for a different, completed request. */
    data object Mismatch : ClaimResult

    /** The first request with this key is still running. Checked before [Mismatch]. */
    data object InProgress : ClaimResult
}

/**
 * Port: remembers requests by (caller, key). Keys are scoped per caller, so one caller cannot replay
 * another caller's response.
 */
interface IdempotencyStore {
    /** Claims [key] for this request, or says why it cannot run (replay, in progress, or a different request). */
    suspend fun claim(scope: UUID, key: UUID, requestHash: String): ClaimResult

    /** Stores the response of a claimed request so repeats get it again. */
    suspend fun complete(scope: UUID, key: UUID, response: StoredResponse)

    /** Forgets an unfinished claim (the request failed), so a retry runs it again. */
    suspend fun release(scope: UUID, key: UUID)

    companion object {
        /** Keys are kept for 7 days (DATABASE.md §5); older ones are treated as new. */
        val RETENTION: Duration = 7.days

        /** A claim with no response after this long belongs to a crashed request and may be taken over. */
        val ABANDONED_AFTER: Duration = 1.minutes
    }
}
