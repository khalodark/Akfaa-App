package com.khalodark.akfaaapp.backend.infrastructure.health

import com.khalodark.akfaaapp.backend.infrastructure.persistence.DataSources
import com.khalodark.akfaaapp.backend.infrastructure.persistence.DatabaseSettings
import com.khalodark.akfaaapp.backend.infrastructure.persistence.Migrations
import com.khalodark.akfaaapp.backend.infrastructure.persistence.TestDatabase
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class DatabaseReadinessProbeTest {

    @Test
    fun `an empty database is reachable but not ready`() = runTest {
        TestDatabase.create().use { database ->
            val readiness = DatabaseReadinessProbe(database.dataSource, Migrations(database.dataSource)).check()

            assertTrue(readiness.databaseReachable)
            assertEquals(null, readiness.schemaVersion)
            assertFalse(readiness.ready)
        }
    }

    @Test
    fun `a migrated database is ready at the latest version`() = runTest {
        TestDatabase.create().use { database ->
            val migrations = Migrations(database.dataSource)
            migrations.migrate()

            val readiness = DatabaseReadinessProbe(database.dataSource, migrations).check()

            assertTrue(readiness.ready)
            assertEquals(migrations.status().latestVersion, readiness.schemaVersion)
        }
    }

    @Test
    fun `an unreachable database is reported as down, not thrown`() = runTest {
        val nowhere = DataSources.create(DatabaseSettings("jdbc:postgresql://127.0.0.1:1/none", "x", "y", 1))
        nowhere.use { dataSource ->
            val readiness = DatabaseReadinessProbe(dataSource, Migrations(dataSource)).check()

            assertFalse(readiness.databaseReachable)
            assertFalse(readiness.ready)
        }
    }
}
