package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.jobs.RetentionPurges
import com.khalodark.akfaaapp.backend.application.notifications.Notification
import com.khalodark.akfaaapp.backend.application.notifications.NotificationInbox
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.lessEq
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.deleteWhere
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** Exposed mapping of `notifications` (V010). */
internal object NotificationsTable : Table("notifications") {
    val userId = uuid("user_id")
    val type = text("type")
    val dedupeKey = text("dedupe_key")
    val payload = jsonb("payload", { it }, { it })
    val createdAt = timestampWithTimeZone("created_at")
}

/** The inbox: `ON CONFLICT DO NOTHING` on (user, dedupe key) makes a repeated send a no-op. */
class ExposedNotificationInbox(private val database: Database) : NotificationInbox {
    override suspend fun add(notification: Notification, at: Instant): Boolean = suspendTransaction(db = database) {
        NotificationsTable.insertIgnore {
            it[userId] = notification.userId
            it[type] = notification.type
            it[dedupeKey] = notification.dedupeKey
            it[payload] = JsonObject(notification.data.mapValues { (_, value) -> JsonPrimitive(value) }).toString()
            it[createdAt] = at.toOffsetDateTime()
        }.insertedCount > 0
    }
}

/** Retention (DATABASE.md §5): OTP challenges after 24 hours, idempotency keys after 7 days. */
class ExposedRetentionPurges(private val database: Database) : RetentionPurges {
    override suspend fun purge(now: Instant) {
        suspendTransaction(db = database) {
            OtpChallengesTable.deleteWhere { createdAt lessEq (now - OTP_RETENTION).toOffsetDateTime() }
            IdempotencyKeysTable.deleteWhere { createdAt lessEq (now - IDEMPOTENCY_RETENTION).toOffsetDateTime() }
        }
    }

    private companion object {
        val OTP_RETENTION = 24.hours
        val IDEMPOTENCY_RETENTION = 7.days
    }
}

private fun Instant.toOffsetDateTime(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)
