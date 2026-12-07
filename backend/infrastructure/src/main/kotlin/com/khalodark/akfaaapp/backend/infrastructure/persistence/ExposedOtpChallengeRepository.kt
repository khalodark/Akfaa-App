package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.auth.OtpChallenge
import com.khalodark.akfaaapp.backend.application.auth.OtpChallengeRepository
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import org.jetbrains.exposed.v1.core.Op
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.greater
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.plus
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.insert
import org.jetbrains.exposed.v1.jdbc.select
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.jdbc.update
import org.jetbrains.exposed.v1.jdbc.updateReturning
import java.time.OffsetDateTime
import java.time.ZoneOffset
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.time.toKotlinInstant
import kotlin.uuid.Uuid

/** Exposed mapping of `otp_challenges` (V001, V005). */
internal object OtpChallengesTable : Table("otp_challenges") {
    val id = uuid("id")
    val phone = text("phone_e164")
    val codeHash = text("code_hash")
    val expiresAt = timestampWithTimeZone("expires_at")
    val attempts = integer("attempts")
    val lastAttemptAt = timestampWithTimeZone("last_attempt_at").nullable()
    val consumedAt = timestampWithTimeZone("consumed_at").nullable()
    val ipHash = text("ip_hash").nullable()
    val deviceHash = text("device_hash").nullable()
    val createdAt = timestampWithTimeZone("created_at")

    override val primaryKey = PrimaryKey(id)
}

/**
 * [OtpChallengeRepository] on PostgreSQL. Attempts and consumption are single UPDATE statements, so
 * concurrent verifies cannot lose a count or consume a code twice.
 */
class ExposedOtpChallengeRepository(private val database: Database) : OtpChallengeRepository {

    override suspend fun create(challenge: OtpChallenge) {
        suspendTransaction(db = database) {
            OtpChallengesTable.insert {
                it[id] = challenge.id
                it[phone] = challenge.phone.e164
                it[codeHash] = challenge.codeHash
                it[expiresAt] = challenge.expiresAt.toOffsetDateTime()
                it[attempts] = challenge.attempts
                it[lastAttemptAt] = challenge.lastAttemptAt?.toOffsetDateTime()
                it[consumedAt] = challenge.consumedAt?.toOffsetDateTime()
                it[ipHash] = challenge.ipHash
                it[deviceHash] = challenge.deviceHash
                it[createdAt] = challenge.createdAt.toOffsetDateTime()
            }
        }
    }

    override suspend fun latestFor(phone: PhoneNumber): OtpChallenge? = suspendTransaction(db = database) {
        OtpChallengesTable.selectAll()
            .where { OtpChallengesTable.phone eq phone.e164 }
            .orderBy(OtpChallengesTable.createdAt to SortOrder.DESC, OtpChallengesTable.id to SortOrder.DESC)
            .limit(1)
            .singleOrNull()
            ?.toChallenge()
    }

    override suspend fun sentSince(since: Instant, phone: PhoneNumber?, ipHash: String?, deviceHash: String?): List<Instant> =
        suspendTransaction(db = database) {
            var condition: Op<Boolean> = OtpChallengesTable.createdAt greater since.toOffsetDateTime()
            phone?.let { condition = condition and (OtpChallengesTable.phone eq it.e164) }
            ipHash?.let { condition = condition and (OtpChallengesTable.ipHash eq it) }
            deviceHash?.let { condition = condition and (OtpChallengesTable.deviceHash eq it) }
            OtpChallengesTable.select(OtpChallengesTable.createdAt).where { condition }
                .map { it[OtpChallengesTable.createdAt].toInstant().toKotlinInstant() }
        }

    override suspend fun recordFailedAttempt(id: Uuid, at: Instant): Int = suspendTransaction(db = database) {
        // One UPDATE … RETURNING: the database serializes concurrent increments.
        OtpChallengesTable.updateReturning(
            returning = listOf(OtpChallengesTable.attempts),
            where = { OtpChallengesTable.id eq id },
        ) {
            it[attempts] = attempts + 1
            it[lastAttemptAt] = at.toOffsetDateTime()
        }.single()[OtpChallengesTable.attempts]
    }

    override suspend fun consume(id: Uuid, at: Instant): Boolean = suspendTransaction(db = database) {
        OtpChallengesTable.update({ (OtpChallengesTable.id eq id) and OtpChallengesTable.consumedAt.isNull() }) {
            it[consumedAt] = at.toOffsetDateTime()
        } == 1
    }

    private fun ResultRow.toChallenge() = OtpChallenge(
        id = this[OtpChallengesTable.id],
        phone = requireNotNull(PhoneNumber.fromE164(this[OtpChallengesTable.phone])) { "Stored phone is not E.164" },
        codeHash = this[OtpChallengesTable.codeHash],
        createdAt = this[OtpChallengesTable.createdAt].toInstant().toKotlinInstant(),
        expiresAt = this[OtpChallengesTable.expiresAt].toInstant().toKotlinInstant(),
        attempts = this[OtpChallengesTable.attempts],
        lastAttemptAt = this[OtpChallengesTable.lastAttemptAt]?.toInstant()?.toKotlinInstant(),
        consumedAt = this[OtpChallengesTable.consumedAt]?.toInstant()?.toKotlinInstant(),
        ipHash = this[OtpChallengesTable.ipHash],
        deviceHash = this[OtpChallengesTable.deviceHash],
    )

    private fun Instant.toOffsetDateTime(): OffsetDateTime = OffsetDateTime.ofInstant(toJavaInstant(), ZoneOffset.UTC)
}
