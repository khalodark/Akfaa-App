package com.khalodark.akfaaapp.backend.application.idempotency

import com.khalodark.akfaaapp.backend.application.time.Clock
import java.util.UUID
import kotlin.time.Instant

/** An [IdempotencyStore] for tests, with the same rules as the database store. */
class InMemoryIdempotencyStore(private val clock: Clock = Clock.System) : IdempotencyStore {
    private data class Entry(val requestHash: String, val createdAt: Instant, val response: StoredResponse?)

    private val entries = mutableMapOf<Pair<UUID, UUID>, Entry>()

    override suspend fun claim(scope: UUID, key: UUID, requestHash: String): ClaimResult = synchronized(entries) {
        val now = clock.now()
        val existing = entries[scope to key]?.takeUnless { entry ->
            now - entry.createdAt >= IdempotencyStore.RETENTION ||
                (entry.response == null && now - entry.createdAt >= IdempotencyStore.ABANDONED_AFTER)
        }
        when {
            existing == null -> {
                entries[scope to key] = Entry(requestHash, now, null)
                ClaimResult.Claimed
            }
            existing.response == null -> ClaimResult.InProgress
            existing.requestHash != requestHash -> ClaimResult.Mismatch
            else -> ClaimResult.Replay(existing.response)
        }
    }

    override suspend fun complete(scope: UUID, key: UUID, response: StoredResponse) {
        synchronized(entries) { entries.computeIfPresent(scope to key) { _, entry -> entry.copy(response = response) } }
    }

    override suspend fun release(scope: UUID, key: UUID) {
        synchronized(entries) { entries.remove(scope to key) }
    }
}
