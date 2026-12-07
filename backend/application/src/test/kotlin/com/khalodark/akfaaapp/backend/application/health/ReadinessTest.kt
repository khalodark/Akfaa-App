package com.khalodark.akfaaapp.backend.application.health

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReadinessTest {

    @Test
    fun `ready when the database is reachable and the schema is at the version this build ships`() {
        assertTrue(Readiness(databaseReachable = true, schemaVersion = "002", expectedSchemaVersion = "002").ready)
    }

    @Test
    fun `not ready when the database is unreachable`() {
        assertFalse(Readiness(databaseReachable = false, schemaVersion = null, expectedSchemaVersion = null).ready)
    }

    @Test
    fun `not ready while migrations are pending or the schema is missing`() {
        assertFalse(Readiness(databaseReachable = true, schemaVersion = "001", expectedSchemaVersion = "002").ready)
        assertFalse(Readiness(databaseReachable = true, schemaVersion = null, expectedSchemaVersion = "001").ready)
    }

    @Test
    fun `a database ahead of this build is still ready, because migrations are backward-compatible`() {
        // During a rollout, migrations for the new version run before old instances stop (CI_CD.md).
        assertTrue(Readiness(databaseReachable = true, schemaVersion = "003", expectedSchemaVersion = "002").ready)
    }
}
