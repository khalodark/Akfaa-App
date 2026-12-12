package com.khalodark.akfaaapp.backend.infrastructure.persistence

import java.sql.SQLException
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Runs the real Flyway migrations against an empty PostgreSQL + PostGIS database. */
class MigrationsTest {

    private val database = TestDatabase.create()
    private val migrations = Migrations(database.dataSource)

    @AfterTest
    fun dropDatabase() = database.close()

    private fun <T> query(sql: String, read: (java.sql.ResultSet) -> T): List<T> =
        database.dataSource.connection.use { connection ->
            connection.createStatement().use { statement ->
                statement.executeQuery(sql).use { rows -> buildList { while (rows.next()) add(read(rows)) } }
            }
        }

    private fun execute(sql: String) {
        database.dataSource.connection.use { connection ->
            connection.autoCommit = true
            connection.createStatement().use { it.execute(sql) }
        }
    }

    @Test
    fun `an empty database reports no version and pending migrations`() {
        val status = migrations.status()

        assertNull(status.currentVersion)
        assertTrue(status.pending > 0)
    }

    @Test
    fun `migrating an empty database applies everything and leaves nothing pending`() {
        val applied = migrations.migrate()
        val status = migrations.status()

        assertTrue(applied > 0)
        assertEquals(0, status.pending)
        assertEquals(status.latestVersion, status.currentVersion)
        assertEquals(0, migrations.migrate(), "a second run must be a no-op")
    }

    @Test
    fun `V001 enables PostGIS and creates the core tables`() {
        migrations.migrate()

        assertEquals(1, query("SELECT count(*) FROM pg_extension WHERE extname = 'postgis'") { it.getInt(1) }.single())
        val tables = query(
            "SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'",
        ) { it.getString(1) }.toSet()
        val core = setOf(
            "users", "customer_profiles", "admin_allowlist", "otp_challenges", "sessions", "devices",
            "service_categories", "providers", "provider_members", "provider_services",
            "provider_working_hours", "provider_time_off", "jobs", "job_status_history",
            "platform_settings", "audit_log", "idempotency_keys", "scheduled_tasks",
        )
        assertTrue(tables.containsAll(core), "missing: ${core - tables}")
    }

    @Test
    fun `V012 seeds the five home service categories in display order`() {
        migrations.migrate()

        val categories = query(
            "SELECT icon_key, name_en, name_ar FROM service_categories WHERE active AND deleted_at IS NULL ORDER BY sort_order",
        ) { Triple(it.getString(1), it.getString(2), it.getString(3)) }

        assertEquals(
            listOf(
                Triple("fridge", "Fridge", "ثلاجات"),
                Triple("washer", "Washer", "غسالات"),
                Triple("ac", "AC", "مكيفات"),
                Triple("plumbing", "Plumbing", "سباكة"),
                Triple("electrical", "Electrical", "كهرباء"),
            ),
            categories,
        )
    }

    @Test
    fun `a phone number belongs to one user only`() {
        migrations.migrate()
        execute("INSERT INTO users (phone_e164) VALUES ('+962790000001')")

        assertFailsWith<SQLException> { execute("INSERT INTO users (phone_e164) VALUES ('+962790000001')") }
    }

    @Test
    fun `job status and money columns are constrained`() {
        migrations.migrate()
        execute("INSERT INTO users (id, phone_e164) VALUES ('00000000-0000-7000-8000-000000000001', '+962790000002')")
        execute("INSERT INTO service_categories (id, name_ar, name_en, icon_key) VALUES ('00000000-0000-7000-8000-0000000000c1', 'سباكة', 'Plumbing', 'plumbing')")
        val job = "INSERT INTO jobs (public_code, customer_id, category_id, status, visit_fee_fils) " +
            "VALUES ('%s', '00000000-0000-7000-8000-000000000001', '00000000-0000-7000-8000-0000000000c1', '%s', %d)"

        execute(job.format("AK-1", "REQUESTED", 5000))
        assertFailsWith<SQLException> { execute(job.format("AK-2", "SHIPPED", 5000)) }
        assertFailsWith<SQLException> { execute(job.format("AK-3", "REQUESTED", -1)) }
        assertFailsWith<SQLException> { execute(job.format("AK-1", "REQUESTED", 5000)) }
    }

    @Test
    fun `provider locations support radius search`() {
        migrations.migrate()
        execute(
            """
            INSERT INTO providers (type, status, display_name, base_location, travel_radius_m)
            VALUES ('FREELANCER', 'ACTIVE', 'Near', ST_SetSRID(ST_MakePoint(35.9106, 31.9539), 4326)::geography, 10000),
                   ('FREELANCER', 'ACTIVE', 'Far', ST_SetSRID(ST_MakePoint(35.0, 29.5), 4326)::geography, 10000)
            """.trimIndent(),
        )

        val within5km = query(
            "SELECT display_name FROM providers " +
                "WHERE ST_DWithin(base_location, ST_SetSRID(ST_MakePoint(35.93, 31.96), 4326)::geography, 5000)",
        ) { it.getString(1) }

        assertEquals(listOf("Near"), within5km)
    }

    @Test
    fun `a new provider waits for admin approval`() {
        migrations.migrate()
        execute("INSERT INTO providers (type, display_name) VALUES ('FREELANCER', 'New')")

        assertEquals(listOf("PENDING_APPROVAL"), query("SELECT status FROM providers") { it.getString(1) })
    }

    @Test
    fun `provider status allows the approval outcomes and nothing else`() {
        migrations.migrate()
        val provider = "INSERT INTO providers (type, display_name, status, status_reason) VALUES ('SHOP', '%s', '%s', %s)"

        listOf("PENDING_APPROVAL", "ACTIVE", "SUSPENDED", "BLOCKED", "DISABLED").forEach {
            execute(provider.format(it, it, "NULL"))
        }
        execute(provider.format("Rejected", "REJECTED", "'ID photo unreadable'"))
        assertFailsWith<SQLException> { execute(provider.format("Bad", "LIVE", "NULL")) }
    }

    /** A customer, a provider, a category and one REQUESTED job, for the V008 tests. */
    private fun seedJob() {
        migrations.migrate()
        execute("INSERT INTO users (id, phone_e164) VALUES ('$CUSTOMER', '+962790000003')")
        execute("INSERT INTO service_categories (id, name_ar, name_en, icon_key) VALUES ('$CATEGORY', 'كهرباء', 'Electrical', 'electrical')")
        execute("INSERT INTO providers (id, type, display_name) VALUES ('$PROVIDER', 'FREELANCER', 'Sami')")
        execute(
            "INSERT INTO jobs (id, public_code, customer_id, provider_id, category_id, status) " +
                "VALUES ('$JOB', 'AK-9', '$CUSTOMER', '$PROVIDER', '$CATEGORY', 'REQUESTED')",
        )
    }

    @Test
    fun `V008 creates the job workflow tables`() {
        migrations.migrate()
        val tables = query("SELECT table_name FROM information_schema.tables WHERE table_schema = 'public'") { it.getString(1) }.toSet()
        val workflow = setOf(
            "job_proposals", "job_quotes", "late_checks", "provider_ledger_entries", "customer_ledger_entries",
            "disputes", "ratings", "provider_sanctions",
        )
        assertTrue(tables.containsAll(workflow), "missing: ${workflow - tables}")
    }

    @Test
    fun `a job has at most one pending proposal and one pending quote`() {
        seedJob()
        val proposal = "INSERT INTO job_proposals (job_id, round, proposed_by, proposed_start, status, expires_at) " +
            "VALUES ('$JOB', %d, 'CUSTOMER', now() + interval '2 days', '%s', now() + interval '1 day')"
        execute(proposal.format(1, "COUNTERED"))
        execute(proposal.format(2, "PENDING"))
        assertFailsWith<SQLException> { execute(proposal.format(3, "PENDING")) }

        val quote = "INSERT INTO job_quotes (job_id, version, amount_fils, status) VALUES ('$JOB', %d, 20000, '%s')"
        execute(quote.format(1, "SUPERSEDED"))
        execute(quote.format(2, "PENDING"))
        assertFailsWith<SQLException> { execute(quote.format(3, "PENDING")) }
        assertFailsWith<SQLException> { execute(quote.format(2, "REJECTED")) }
    }

    @Test
    fun `ledger lines and status history are append-only`() {
        seedJob()
        execute("INSERT INTO provider_ledger_entries (provider_id, job_id, type, amount_fils) VALUES ('$PROVIDER', '$JOB', 'COMMISSION_DUE', -5000)")
        execute("INSERT INTO customer_ledger_entries (customer_id, type, amount_fils) VALUES ('$CUSTOMER', 'NOT_HOME_FEE_OWED', 5000)")
        execute("INSERT INTO job_status_history (job_id, to_status, actor_role, occurred_at) VALUES ('$JOB', 'REQUESTED', 'CUSTOMER', now())")

        assertFailsWith<SQLException> { execute("UPDATE provider_ledger_entries SET amount_fils = 0") }
        assertFailsWith<SQLException> { execute("DELETE FROM provider_ledger_entries") }
        assertFailsWith<SQLException> { execute("UPDATE customer_ledger_entries SET amount_fils = 0") }
        assertFailsWith<SQLException> { execute("DELETE FROM job_status_history") }
    }

    @Test
    fun `a job posts each kind of settlement line once and ledger types are constrained`() {
        seedJob()
        val line = "INSERT INTO provider_ledger_entries (provider_id, job_id, type, amount_fils) VALUES ('$PROVIDER', %s, '%s', -5000)"
        execute(line.format("'$JOB'", "COMMISSION_DUE"))
        assertFailsWith<SQLException> { execute(line.format("'$JOB'", "COMMISSION_DUE")) }
        execute(line.format("NULL", "ADJUSTMENT"))
        execute(line.format("NULL", "ADJUSTMENT"))
        assertFailsWith<SQLException> { execute(line.format("NULL", "TIP")) }
    }

    @Test
    fun `a status event is recorded once per idempotency key`() {
        seedJob()
        val event = "INSERT INTO job_status_history (job_id, to_status, actor_role, occurred_at, idempotency_key) " +
            "VALUES ('$JOB', 'ON_THE_WAY', 'PROVIDER', now(), %s)"
        execute(event.format("'k-1'"))
        assertFailsWith<SQLException> { execute(event.format("'k-1'")) }
        execute(event.format("NULL"))
        execute(event.format("NULL"))
    }

    @Test
    fun `ratings are 1 to 5 stars, once per rater and job, and a job has one open dispute`() {
        seedJob()
        val rating = "INSERT INTO ratings (job_id, rater_user_id, ratee_kind, ratee_id, stars) VALUES ('$JOB', '$CUSTOMER', 'PROVIDER', '$PROVIDER', %d)"
        assertFailsWith<SQLException> { execute(rating.format(6)) }
        execute(rating.format(5))
        assertFailsWith<SQLException> { execute(rating.format(4)) }

        val dispute = "INSERT INTO disputes (job_id, opened_by, reason, status, previous_job_status) VALUES ('$JOB', '$CUSTOMER', 'x', '%s', 'SCHEDULED')"
        execute(dispute.format("RESOLVED"))
        execute(dispute.format("OPEN"))
        assertFailsWith<SQLException> { execute(dispute.format("OPEN")) }
    }

    @Test
    fun `jobs record both payment confirmations`() {
        seedJob()
        execute("UPDATE jobs SET cash_received_at = now(), payment_confirmed_at = now() WHERE id = '$JOB'")
        assertEquals(1, query("SELECT count(*) FROM jobs WHERE cash_received_at IS NOT NULL AND payment_confirmed_at IS NOT NULL") { it.getInt(1) }.single())
    }

    private companion object {
        const val CUSTOMER = "00000000-0000-7000-8000-0000000000a1"
        const val PROVIDER = "00000000-0000-7000-8000-0000000000b1"
        const val CATEGORY = "00000000-0000-7000-8000-0000000000c2"
        const val JOB = "00000000-0000-7000-8000-0000000000d1"
    }
}
