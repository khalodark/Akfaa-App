package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.auth.OtpChallenge
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class ExposedOtpChallengeRepositoryTest {

    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val repository = ExposedOtpChallengeRepository(Databases.connect(database.dataSource))
    private val start = Instant.parse("2026-12-07T09:00:00Z")
    private val phone = PhoneNumber.fromE164("+962791234567")!!
    private val otherPhone = PhoneNumber.fromE164("+962781234567")!!

    @AfterTest
    fun dropDatabase() = database.close()

    private fun challenge(at: Instant, phone: PhoneNumber = this.phone, ip: String? = "ip-1", device: String? = "device-1") =
        OtpChallenge(
            id = Uuid.generateV7(),
            phone = phone,
            codeHash = "hash-${at.epochSeconds}",
            createdAt = at,
            expiresAt = at + 5.minutes,
            ipHash = ip,
            deviceHash = device,
        )

    @Test
    fun `a stored challenge is read back as the newest for its phone`() = runTest {
        val first = challenge(start)
        val second = challenge(start + 60.seconds)
        repository.create(first)
        repository.create(second)
        repository.create(challenge(start + 90.seconds, phone = otherPhone))

        assertEquals(second, repository.latestFor(phone))
        assertNull(repository.latestFor(PhoneNumber.fromE164("+962771234567")!!))
    }

    @Test
    fun `send times are filtered by window, phone, IP and device`() = runTest {
        repository.create(challenge(start, ip = "ip-1", device = "device-1"))
        repository.create(challenge(start + 1.minutes, ip = "ip-2", device = "device-1"))
        repository.create(challenge(start + 2.minutes, phone = otherPhone, ip = "ip-1", device = null))

        assertEquals(2, repository.sentSince(start - 1.seconds, phone = phone).size)
        assertEquals(1, repository.sentSince(start, phone = phone).size, "the window excludes its start")
        assertEquals(2, repository.sentSince(start - 1.seconds, ipHash = "ip-1").size)
        assertEquals(2, repository.sentSince(start - 1.seconds, deviceHash = "device-1").size)
        assertEquals(listOf(start), repository.sentSince(start - 1.seconds, phone = phone, ipHash = "ip-1"))
    }

    @Test
    fun `failed attempts are counted with their time`() = runTest {
        val stored = challenge(start).also { repository.create(it) }

        assertEquals(1, repository.recordFailedAttempt(stored.id, start + 10.seconds))
        assertEquals(2, repository.recordFailedAttempt(stored.id, start + 20.seconds))
        val read = repository.latestFor(phone)!!
        assertEquals(2, read.attempts)
        assertEquals(start + 20.seconds, read.lastAttemptAt)
    }

    @Test
    fun `concurrent failed attempts are all counted`() {
        val stored = challenge(start).also { runBlocking { repository.create(it) } }

        val counts = runBlocking(Dispatchers.IO) {
            (1..10).map { async { repository.recordFailedAttempt(stored.id, start) } }.awaitAll()
        }

        assertEquals((1..10).toSet(), counts.toSet())
    }

    @Test
    fun `a challenge is consumed exactly once, even by concurrent verifies`() {
        val stored = challenge(start).also { runBlocking { repository.create(it) } }

        val wins = runBlocking(Dispatchers.IO) {
            (1..8).map { async { repository.consume(stored.id, start + 30.seconds) } }.awaitAll()
        }

        assertEquals(1, wins.count { it })
        assertEquals(start + 30.seconds, runBlocking { repository.latestFor(phone)!!.consumedAt })
    }
}
