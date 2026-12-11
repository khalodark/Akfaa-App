package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.notifications.Notification
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The notification inbox's dedupe and the retention purges, against a scratch PostgreSQL database. */
class ExposedNotificationsAndRetentionTest {
    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val exposed = Databases.connect(database.dataSource)
    private val user = Uuid.parse("00000000-0000-7000-8000-0000000000a1")
    private val now = Instant.parse("2026-12-20T07:00:00Z")

    init {
        execute("INSERT INTO users (id, phone_e164) VALUES ('$user', '+962790000011')")
    }

    @AfterTest
    fun dropDatabase() = database.close()

    private fun execute(sql: String) = database.dataSource.connection.use { connection ->
        connection.autoCommit = true
        connection.createStatement().use { it.execute(sql) }
    }

    private fun count(sql: String): Int = database.dataSource.connection.use { connection ->
        connection.createStatement().use { statement -> statement.executeQuery(sql).use { it.next(); it.getInt(1) } }
    }

    @Test
    fun `a notification is stored once per user and dedupe key`() = runTest {
        val inbox = ExposedNotificationInbox(exposed)
        val reminder = Notification(user, "reminder_1h", "reminder_1h:job-1", mapOf("jobId" to "job-1"))
        assertTrue(inbox.add(reminder, now))
        assertFalse(inbox.add(reminder, now + 1.hours))
        assertTrue(inbox.add(reminder.copy(dedupeKey = "reminder_1h:job-2"), now))
        assertEquals(2, count("SELECT count(*) FROM notifications WHERE user_id = '$user'"))
        assertEquals(1, count("SELECT count(*) FROM notifications WHERE dedupe_key = 'reminder_1h:job-1' AND payload->>'jobId' = 'job-1'"))
    }

    @Test
    fun `purges delete OTP challenges after 24 hours and idempotency keys after 7 days`() = runTest {
        fun otp(age: kotlin.time.Duration) = execute(
            "INSERT INTO otp_challenges (phone_e164, code_hash, expires_at, created_at) " +
                "VALUES ('+962790000011', 'hash', '${now - age + 5.hours}', '${now - age}')",
        )
        fun key(name: Uuid, age: kotlin.time.Duration) = execute(
            "INSERT INTO idempotency_keys (key, user_id, request_hash, created_at) VALUES ('$name', '$user', 'h', '${now - age}')",
        )
        val recent = Uuid.generateV7()
        otp(25.hours); otp(23.hours); key(Uuid.generateV7(), 8.days); key(recent, 6.days)

        ExposedRetentionPurges(exposed).purge(now)

        assertEquals(1, count("SELECT count(*) FROM otp_challenges"))
        assertEquals(1, count("SELECT count(*) FROM idempotency_keys WHERE key = '$recent'"))
        assertEquals(1, count("SELECT count(*) FROM idempotency_keys"))
    }
}
