package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.jobs.AuditEntry
import com.khalodark.akfaaapp.backend.application.jobs.AuditLog
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.json.jsonb
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** Exposed mapping of `audit_log` (V001); the detail goes to `after` as `{"detail": …}`. */
internal object AuditLogTable : Table("audit_log") {
    val actorUserId = uuid("actor_user_id").nullable()
    val actorRole = text("actor_role")
    val action = text("action")
    val entity = text("entity")
    val entityId = text("entity_id").nullable()
    val after = jsonb("after", { it }, { it }).nullable()
    val at = timestampWithTimeZone("at")
}

/** Writes audit rows inside the caller's transaction, so an action and its audit row commit together. */
class ExposedAuditLog(private val database: Database) : AuditLog {
    override suspend fun record(entry: AuditEntry, at: Instant) {
        suspendTransaction(db = database) {
            AuditLogTable.insert {
                it[actorUserId] = entry.actorUserId
                it[actorRole] = entry.actorRole
                it[action] = entry.action
                it[entity] = entry.entity
                it[entityId] = entry.entityId
                it[after] = entry.detail?.let { detail -> buildJsonObject { put("detail", detail) }.toString() }
                it[AuditLogTable.at] = at.toJavaInstant().atOffset(ZoneOffset.UTC)
            }
        }
    }
}
