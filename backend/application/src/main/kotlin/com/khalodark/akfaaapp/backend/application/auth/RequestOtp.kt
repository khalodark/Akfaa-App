package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.Clock
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Outcome of [RequestOtp]. */
sealed interface OtpRequestResult {
    /** A code was sent. The app may offer a resend at [resendAt]. */
    data class Sent(val expiresAt: Instant, val resendAt: Instant) : OtpRequestResult

    /** The previous code was sent less than the resend delay ago. */
    data class TooSoon(val retryAt: Instant) : OtpRequestResult

    /** A send limit (phone, IP or device) is reached. */
    data class RateLimited(val retryAt: Instant) : OtpRequestResult

    /** Too many wrong codes: the phone is locked. */
    data class Locked(val until: Instant) : OtpRequestResult
}

/**
 * Use case: send a sign-in code to a phone. Checks, in order, the lockout, the resend delay, the
 * per-phone hourly and daily limits and the per-IP and per-device limits; then stores the hashed code
 * and sends it. If sending throws, the challenge still counts towards the limits (no free retries for
 * SMS pumping).
 */
class RequestOtp(
    private val challenges: OtpChallengeRepository,
    private val sender: OtpSender,
    private val codes: OtpCodeGenerator,
    private val hasher: OtpHasher,
    private val clock: Clock,
    private val policy: OtpPolicy,
) {
    /** Sends a code to [phone], unless a rule refuses; [origin] feeds the per-IP and per-device limits. */
    suspend operator fun invoke(phone: PhoneNumber, origin: OtpOrigin): OtpRequestResult {
        val now = clock.now()
        val latest = challenges.latestFor(phone)
        latest?.lockedUntil(policy)?.takeIf { it > now }?.let { return OtpRequestResult.Locked(it) }
        latest?.let { it.createdAt + policy.resendAfter }?.takeIf { it > now }?.let { return OtpRequestResult.TooSoon(it) }

        val limitedUntil = limitReached(now, OtpPolicy.HOUR, policy.maxSendsPerPhonePerHour, phone = phone)
            ?: limitReached(now, OtpPolicy.DAY, policy.maxSendsPerPhonePerDay, phone = phone)
            ?: origin.ipHash?.let { limitReached(now, OtpPolicy.HOUR, policy.maxSendsPerIpPerHour, ipHash = it) }
            ?: origin.deviceHash?.let { limitReached(now, OtpPolicy.HOUR, policy.maxSendsPerDevicePerHour, deviceHash = it) }
        if (limitedUntil != null) return OtpRequestResult.RateLimited(limitedUntil)

        val code = codes.next()
        val challenge = OtpChallenge(
            id = Uuid.generateV7(),
            phone = phone,
            codeHash = hasher.hash(phone, code),
            createdAt = now,
            expiresAt = now + policy.codeTtl,
            ipHash = origin.ipHash,
            deviceHash = origin.deviceHash,
        )
        challenges.create(challenge)
        sender.send(phone, code)
        return OtpRequestResult.Sent(expiresAt = challenge.expiresAt, resendAt = now + policy.resendAfter)
    }

    /** When the limit of [max] sends per [window] frees up, or null if it is not reached. */
    private suspend fun limitReached(
        now: Instant,
        window: Duration,
        max: Int,
        phone: PhoneNumber? = null,
        ipHash: String? = null,
        deviceHash: String? = null,
    ): Instant? {
        val sent = challenges.sentSince(now - window, phone, ipHash, deviceHash)
        return if (sent.size >= max) sent.sorted()[sent.size - max] + window else null
    }
}

/** When the phone is locked until, if this challenge used up its attempts. */
internal fun OtpChallenge.lockedUntil(policy: OtpPolicy): Instant? =
    lastAttemptAt?.takeIf { attempts >= policy.maxAttempts }?.plus(policy.lockout)
