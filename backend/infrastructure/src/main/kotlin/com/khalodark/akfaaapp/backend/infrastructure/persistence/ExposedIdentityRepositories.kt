package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.auth.AdminAllowlist
import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.backend.application.auth.Session
import com.khalodark.akfaaapp.backend.application.auth.SessionRepository
import com.khalodark.akfaaapp.backend.application.auth.User
import com.khalodark.akfaaapp.backend.application.auth.UserRepository
import com.khalodark.akfaaapp.backend.application.auth.UserStatus
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.insertIgnore
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.jdbc.update
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid

/** Exposed mapping of the `users` columns sign-in and the profile step need (V001, V007). */
internal object UsersTable : Table("users") {
    val id = uuid("id")
    val phone = text("phone_e164")
    val status = text("status")
    val displayName = text("display_name").nullable()
    val termsAcceptedAt = timestampWithTimeZone("terms_accepted_at").nullable()
    val updatedAt = timestampWithTimeZone("updated_at")

    override val primaryKey = PrimaryKey(id)
}

/** Exposed mapping of `provider_members` (V001). */
internal object ProviderMembersTable : Table("provider_members") {
    val userId = uuid("user_id")
    val role = text("role")
    val active = bool("active")
}

/** Exposed mapping of `admin_allowlist` (V001). */
internal object AdminAllowlistTable : Table("admin_allowlist") {
    val phone = text("phone_e164")
}

/** Exposed mapping of `sessions` (V001, V006). */
internal object SessionsTable : Table("sessions") {
    val id = uuid("id")
    val familyId = uuid("family_id")
    val userId = uuid("user_id")
    val app = text("app")
    val deviceId = text("device_id")
    val refreshTokenHash = text("refresh_token_hash")
    val createdAt = timestampWithTimeZone("created_at")
    val expiresAt = timestampWithTimeZone("expires_at")
    val revokedAt = timestampWithTimeZone("revoked_at").nullable()
    val rotatedFrom = uuid("rotated_from").nullable()

    override val primaryKey = PrimaryKey(id)
}

/** [UserRepository] on PostgreSQL; the UNIQUE phone column makes concurrent first sign-ins safe. */
class ExposedUserRepository(private val database: Database) : UserRepository {

    override suspend fun findOrCreate(phone: PhoneNumber): User = suspendTransaction(db = database) {
        UsersTable.insertIgnore { it[UsersTable.phone] = phone.e164 }
        UsersTable.selectAll().where { UsersTable.phone eq phone.e164 }.single().toUser()
    }

    override suspend fun findById(id: Uuid): User? = suspendTransaction(db = database) {
        UsersTable.selectAll().where { UsersTable.id eq id }.singleOrNull()?.toUser()
    }

    override suspend fun completeProfile(id: Uuid, displayName: String, termsAcceptedAt: Instant): User? =
        suspendTransaction(db = database) {
            val updated = UsersTable.update({ UsersTable.id eq id }) {
                it[UsersTable.displayName] = displayName
                it[UsersTable.termsAcceptedAt] = termsAcceptedAt.toOffsetDateTime()
                it[updatedAt] = termsAcceptedAt.toOffsetDateTime()
            }
            if (updated == 0) null else UsersTable.selectAll().where { UsersTable.id eq id }.single().toUser()
        }

    override suspend fun providerRole(userId: Uuid): Role? = suspendTransaction(db = database) {
        ProviderMembersTable.selectAll()
            .where { (ProviderMembersTable.userId eq userId) and (ProviderMembersTable.active eq true) }
            .singleOrNull()
            ?.let { if (it[ProviderMembersTable.role] == "OWNER") Role.PROVIDER_OWNER else Role.PROVIDER_WORKER }
    }

    private fun ResultRow.toUser() = User(
        id = this[UsersTable.id],
        phone = requireNotNull(PhoneNumber.fromE164(this[UsersTable.phone])) { "Stored phone is not E.164" },
        status = UserStatus.valueOf(this[UsersTable.status]),
        displayName = this[UsersTable.displayName],
        termsAcceptedAt = this[UsersTable.termsAcceptedAt]?.toInstant()?.toKotlinInstant(),
    )
}

/** [AdminAllowlist] on `admin_allowlist`. */
class ExposedAdminAllowlist(private val database: Database) : AdminAllowlist {
    override suspend fun contains(phone: PhoneNumber): Boolean = suspendTransaction(db = database) {
        !AdminAllowlistTable.selectAll().where { AdminAllowlistTable.phone eq phone.e164 }.empty()
    }
}

/** [SessionRepository] on PostgreSQL. Revocation is a conditional UPDATE, so one concurrent refresh wins. */
class ExposedSessionRepository(private val database: Database) : SessionRepository {

    override suspend fun create(session: Session) {
        suspendTransaction(db = database) {
            SessionsTable.insert {
                it[id] = session.id
                it[familyId] = session.familyId
                it[userId] = session.userId
                it[app] = session.app.name
                it[deviceId] = session.deviceId
                it[refreshTokenHash] = session.refreshTokenHash
                it[createdAt] = session.createdAt.toOffsetDateTime()
                it[expiresAt] = session.expiresAt.toOffsetDateTime()
                it[revokedAt] = session.revokedAt?.toOffsetDateTime()
                it[rotatedFrom] = session.rotatedFrom
            }
        }
    }

    override suspend fun findByTokenHash(hash: String): Session? = suspendTransaction(db = database) {
        SessionsTable.selectAll().where { SessionsTable.refreshTokenHash eq hash }.singleOrNull()?.toSession()
    }

    override suspend fun findById(id: Uuid): Session? = suspendTransaction(db = database) {
        SessionsTable.selectAll().where { SessionsTable.id eq id }.singleOrNull()?.toSession()
    }

    override suspend fun revokeIfActive(id: Uuid, at: Instant): Boolean = suspendTransaction(db = database) {
        SessionsTable.update({ (SessionsTable.id eq id) and SessionsTable.revokedAt.isNull() }) {
            it[revokedAt] = at.toOffsetDateTime()
        } == 1
    }

    override suspend fun hasSuccessor(id: Uuid): Boolean = suspendTransaction(db = database) {
        !SessionsTable.selectAll().where { SessionsTable.rotatedFrom eq id }.empty()
    }

    override suspend fun revokeFamily(familyId: Uuid, at: Instant) {
        suspendTransaction(db = database) {
            SessionsTable.update({ (SessionsTable.familyId eq familyId) and SessionsTable.revokedAt.isNull() }) {
                it[revokedAt] = at.toOffsetDateTime()
            }
        }
    }

    private fun ResultRow.toSession() = Session(
        id = this[SessionsTable.id],
        familyId = this[SessionsTable.familyId],
        userId = this[SessionsTable.userId],
        app = ClientApp.valueOf(this[SessionsTable.app]),
        deviceId = this[SessionsTable.deviceId],
        refreshTokenHash = this[SessionsTable.refreshTokenHash],
        createdAt = this[SessionsTable.createdAt].toInstant().toKotlinInstant(),
        expiresAt = this[SessionsTable.expiresAt].toInstant().toKotlinInstant(),
        revokedAt = this[SessionsTable.revokedAt]?.toInstant()?.toKotlinInstant(),
        rotatedFrom = this[SessionsTable.rotatedFrom],
    )
}

private fun Instant.toOffsetDateTime(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)
