package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** [OtpChallengeRepository] in memory, for use case tests. */
class InMemoryOtpChallengeRepository : OtpChallengeRepository {
    val challenges = mutableListOf<OtpChallenge>()

    override suspend fun create(challenge: OtpChallenge) {
        challenges += challenge
    }

    override suspend fun latestFor(phone: PhoneNumber): OtpChallenge? =
        challenges.filter { it.phone == phone }.maxByOrNull { it.createdAt }

    override suspend fun sentSince(since: Instant, phone: PhoneNumber?, ipHash: String?, deviceHash: String?): List<Instant> =
        challenges.filter { challenge ->
            challenge.createdAt > since &&
                (phone == null || challenge.phone == phone) &&
                (ipHash == null || challenge.ipHash == ipHash) &&
                (deviceHash == null || challenge.deviceHash == deviceHash)
        }.map { it.createdAt }

    override suspend fun recordFailedAttempt(id: Uuid, at: Instant): Int {
        val index = challenges.indexOfFirst { it.id == id }
        val updated = challenges[index].let { it.copy(attempts = it.attempts + 1, lastAttemptAt = at) }
        challenges[index] = updated
        return updated.attempts
    }

    override suspend fun consume(id: Uuid, at: Instant): Boolean {
        val index = challenges.indexOfFirst { it.id == id && it.consumedAt == null }
        if (index < 0) return false
        challenges[index] = challenges[index].copy(consumedAt = at)
        return true
    }
}

/** [OtpSender] that remembers what it was asked to send, so tests can read the code. */
class RecordingOtpSender : OtpSender {
    val sent = mutableListOf<Pair<PhoneNumber, String>>()

    override suspend fun send(phone: PhoneNumber, code: String) {
        sent += phone to code
    }
}

/** Hands out the given codes in order; real code uses a CSPRNG. */
class FixedOtpCodeGenerator(vararg codes: String) : OtpCodeGenerator {
    private val queue = ArrayDeque(codes.toList())

    override fun next(): String = queue.removeFirst()
}

/** A readable stand-in for the HMAC hasher; the real one never stores the code itself. */
object FakeOtpHasher : OtpHasher {
    override fun hash(phone: PhoneNumber, code: String): String = "hash(${phone.e164}:$code)"

    override fun matches(phone: PhoneNumber, code: String, hash: String): Boolean = hash(phone, code) == hash
}
