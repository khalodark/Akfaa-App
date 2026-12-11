package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Port: stores OTP challenges. Implementations must make [recordFailedAttempt] and [consume] atomic. */
interface OtpChallengeRepository {
    /** Saves a new challenge. */
    suspend fun create(challenge: OtpChallenge)

    /** The newest challenge for [phone], consumed or not; older ones no longer count. */
    suspend fun latestFor(phone: PhoneNumber): OtpChallenge?

    /** Creation times of challenges after [since] matching every non-null filter (rate limits). */
    suspend fun sentSince(since: Instant, phone: PhoneNumber? = null, ipHash: String? = null, deviceHash: String? = null): List<Instant>

    /** Adds one failed attempt at [at] and returns the new attempt count. */
    suspend fun recordFailedAttempt(id: Uuid, at: Instant): Int

    /** Marks the challenge used; false if it was already used (a concurrent verify won). */
    suspend fun consume(id: Uuid, at: Instant): Boolean
}

/** Port: delivers a code to a phone (SMS now, WhatsApp later, ADR-009). Never logs the code. */
fun interface OtpSender {
    /** Sends [code] to [phone]; throws when the provider fails. */
    suspend fun send(phone: PhoneNumber, code: String)
}

/** Port: makes new codes. Production uses a CSPRNG (SECURITY.md §2). */
fun interface OtpCodeGenerator {
    /** A new code of the policy's length, digits only. */
    fun next(): String
}

/** Port: keyed hashing of codes (HMAC-SHA256 with a server pepper), so stored codes are useless if leaked. */
interface OtpHasher {
    /** The hash stored for [code] sent to [phone]; binding the phone stops one hash matching every phone. */
    fun hash(phone: PhoneNumber, code: String): String

    /** Whether [code] matches [hash], compared in constant time. */
    fun matches(phone: PhoneNumber, code: String, hash: String): Boolean
}

/** Port: keyed hash of a client IP or device ID, so rate limits work without storing either. */
fun interface OriginHasher {
    /** A stable, non-reversible stand-in for [value]. */
    fun hash(value: String): String
}
