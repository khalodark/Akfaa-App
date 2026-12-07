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
}
