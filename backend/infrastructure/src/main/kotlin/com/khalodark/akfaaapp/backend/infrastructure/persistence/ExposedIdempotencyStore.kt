package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.idempotency.ClaimResult
import com.khalodark.akfaaapp.backend.application.idempotency.IdempotencyStore
import com.khalodark.akfaaapp.backend.application.idempotency.StoredResponse
import com.khalodark.akfaaapp.backend.application.time.Clock
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.uuid.toKotlinUuid

/** Exposed mapping of `idempotency_keys` (V001). */
internal object IdempotencyKeysTable : Table("idempotency_keys") {
    val userId = uuid("user_id")
    val key = uuid("key")
    val requestHash = text("request_hash")
    val statusCode = integer("status_code").nullable()
    val contentType = text("content_type").nullable()
    val responseBody = binary("response_body").nullable()
    val createdAt = timestampWithTimeZone("created_at")

    override val primaryKey = PrimaryKey(userId, key)
}

/**
 * [IdempotencyStore] on the `idempotency_keys` table. A claim is one short transaction: expired or
 * abandoned rows for the key are removed, then `INSERT … ON CONFLICT DO NOTHING` lets exactly one
 * concurrent request win.
 */
class ExposedIdempotencyStore(
    private val database: Database,
    private val clock: Clock,
) : IdempotencyStore {

    override suspend fun claim(scope: UUID, key: UUID, requestHash: String): ClaimResult {
        val scopeId = scope.toKotlinUuid()
        val keyId = key.toKotlinUuid()
        return suspendTransaction(db = database) {
            val now = clock.now()
            val expiredBefore = (now - IdempotencyStore.RETENTION).toOffsetDateTime()
            val abandonedBefore = (now - IdempotencyStore.ABANDONED_AFTER).toOffsetDateTime()
            IdempotencyKeysTable.deleteWhere {
                (userId eq scopeId) and (IdempotencyKeysTable.key eq keyId) and
                    ((createdAt lessEq expiredBefore) or (statusCode.isNull() and (createdAt lessEq abandonedBefore)))
            }

            val inserted = IdempotencyKeysTable.insertIgnore {
                it[userId] = scopeId
                it[IdempotencyKeysTable.key] = keyId
                it[IdempotencyKeysTable.requestHash] = requestHash
                it[createdAt] = now.toOffsetDateTime()
            }.insertedCount
            if (inserted == 1) return@suspendTransaction ClaimResult.Claimed

            val row = IdempotencyKeysTable.selectAll()
                .where { (IdempotencyKeysTable.userId eq scopeId) and (IdempotencyKeysTable.key eq keyId) }
                .single()
            val status = row[IdempotencyKeysTable.statusCode]
            when {
                status == null -> ClaimResult.InProgress
                row[IdempotencyKeysTable.requestHash] != requestHash -> ClaimResult.Mismatch
                else -> ClaimResult.Replay(
                    StoredResponse(
                        statusCode = status,
                        contentType = row[IdempotencyKeysTable.contentType],
                        body = row[IdempotencyKeysTable.responseBody] ?: ByteArray(0),
                    ),
                )
            }
        }
    }

    override suspend fun complete(scope: UUID, key: UUID, response: StoredResponse) {
        suspendTransaction(db = database) {
            IdempotencyKeysTable.update({
                (IdempotencyKeysTable.userId eq scope.toKotlinUuid()) and (IdempotencyKeysTable.key eq key.toKotlinUuid())
            }) {
                it[statusCode] = response.statusCode
                it[contentType] = response.contentType
                it[responseBody] = response.body
            }
        }
    }

    override suspend fun release(scope: UUID, key: UUID) {
        suspendTransaction(db = database) {
            IdempotencyKeysTable.deleteWhere {
                (userId eq scope.toKotlinUuid()) and (IdempotencyKeysTable.key eq key.toKotlinUuid()) and statusCode.isNull()
            }
        }
    }

    private fun Instant.toOffsetDateTime(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)
}
