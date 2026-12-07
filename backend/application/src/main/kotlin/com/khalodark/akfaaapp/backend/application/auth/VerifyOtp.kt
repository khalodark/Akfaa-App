package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.Clock
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.time.Instant

/** Outcome of [VerifyOtp]. */
sealed interface OtpVerifyResult {
    /** The code is right: [phone] is proven. The caller signs the user in. */
    data class Verified(val phone: PhoneNumber) : OtpVerifyResult

    /** Wrong code; [attemptsLeft] more tries on this code. */
    data class WrongCode(val attemptsLeft: Int) : OtpVerifyResult

    /** The code is older than its lifetime; request a new one. */
    data object Expired : OtpVerifyResult

    /** No unused code exists for this phone. */
    data object NoActiveCode : OtpVerifyResult

    /** Too many wrong codes: the phone is locked. */
    data class Locked(val until: Instant) : OtpVerifyResult
}

/**
 * Use case: check a code typed by the user against the newest challenge for the phone. A right code
 * is consumed (single use); a wrong one counts an attempt, and the last allowed attempt locks the
 * phone for [OtpPolicy.lockout].
 */
class VerifyOtp(
    private val challenges: OtpChallengeRepository,
    private val hasher: OtpHasher,
    private val clock: Clock,
    private val policy: OtpPolicy,
) {
    /** Verifies [code] for [phone]. */
    suspend operator fun invoke(phone: PhoneNumber, code: String): OtpVerifyResult {
        val now = clock.now()
        val challenge = challenges.latestFor(phone) ?: return OtpVerifyResult.NoActiveCode
        challenge.lockedUntil(policy)?.takeIf { it > now }?.let { return OtpVerifyResult.Locked(it) }
        if (challenge.consumedAt != null) return OtpVerifyResult.NoActiveCode
        if (now >= challenge.expiresAt) return OtpVerifyResult.Expired

        if (hasher.matches(phone, code, challenge.codeHash)) {
            return if (challenges.consume(challenge.id, now)) OtpVerifyResult.Verified(phone) else OtpVerifyResult.NoActiveCode
        }
        val attempts = challenges.recordFailedAttempt(challenge.id, now)
        return if (attempts >= policy.maxAttempts) {
            OtpVerifyResult.Locked(now + policy.lockout)
        } else {
            OtpVerifyResult.WrongCode(attemptsLeft = policy.maxAttempts - attempts)
        }
    }
}
