package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.idempotency.ClaimResult
import com.khalodark.akfaaapp.backend.application.idempotency.StoredResponse
import com.khalodark.akfaaapp.backend.application.time.MutableClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import java.util.UUID
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

class ExposedIdempotencyStoreTest {

    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val clock = MutableClock(Instant.parse("2026-12-07T09:00:00Z"))
    private val store = ExposedIdempotencyStore(Databases.connect(database.dataSource), clock)
    private val alice = UUID.fromString("00000000-0000-7000-8000-00000000a11c")
    private val bob = UUID.fromString("00000000-0000-7000-8000-000000000b0b")
    private val key = UUID.fromString("00000000-0000-7000-8000-0000000000e1")
    private val created = StoredResponse(201, "application/json", """{"id":1}""".toByteArray())

    @AfterTest
    fun dropDatabase() = database.close()

    @Test
    fun `the first claim wins and a repeat while it runs is in progress`() = runTest {
        assertEquals(ClaimResult.Claimed, store.claim(alice, key, "hash-a"))
        assertEquals(ClaimResult.InProgress, store.claim(alice, key, "hash-a"))
        assertEquals(ClaimResult.InProgress, store.claim(alice, key, "hash-b"))
    }

    @Test
    fun `a completed request is replayed byte for byte, and a different request is a mismatch`() = runTest {
        store.claim(alice, key, "hash-a")
        store.complete(alice, key, created)

        assertEquals(ClaimResult.Replay(created), store.claim(alice, key, "hash-a"))
        assertEquals(ClaimResult.Mismatch, store.claim(alice, key, "hash-b"))
    }

    @Test
    fun `a released claim can be taken again`() = runTest {
        store.claim(alice, key, "hash-a")
        store.release(alice, key)

        assertEquals(ClaimResult.Claimed, store.claim(alice, key, "hash-a"))
    }

    @Test
    fun `keys are scoped per caller`() = runTest {
        store.claim(alice, key, "hash-a")
        store.complete(alice, key, created)

        assertEquals(ClaimResult.Claimed, store.claim(bob, key, "hash-a"))
    }

    @Test
    fun `keys expire after seven days`() = runTest {
        store.claim(alice, key, "hash-a")
        store.complete(alice, key, created)
        clock.advanceBy(7.days)

        assertEquals(ClaimResult.Claimed, store.claim(alice, key, "hash-b"))
    }

    @Test
    fun `a claim abandoned by a crashed request is taken over after a minute`() = runTest {
        store.claim(alice, key, "hash-a")
        clock.advanceBy(59.seconds)
        assertEquals(ClaimResult.InProgress, store.claim(alice, key, "hash-a"))

        clock.advanceBy(1.minutes)
        assertEquals(ClaimResult.Claimed, store.claim(alice, key, "hash-a"))
    }

    @Test
    fun `concurrent claims for the same key let exactly one request run`() = runBlocking {
        val results = (1..12).map { async(Dispatchers.IO) { store.claim(alice, key, "hash-a") } }.awaitAll()

        assertEquals(1, results.count { it == ClaimResult.Claimed })
        assertEquals(11, results.count { it == ClaimResult.InProgress })
    }
}
