package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.settings.PlatformSettings
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ExposedPlatformSettingsRepositoryTest {

    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val repository = ExposedPlatformSettingsRepository(Databases.connect(database.dataSource))

    @AfterTest
    fun dropDatabase() = database.close()

    private fun execute(sql: String) = database.dataSource.connection.use { connection ->
        connection.autoCommit = true
        connection.createStatement().use { it.execute(sql) }
    }

    @Test
    fun `migrations seed the approved defaults, including the 5 JOD visit fee`() = runTest {
        assertEquals(
            PlatformSettings(
                visitFeeFils = 5_000,
                commissionBp = 2000,
                cancelCutoffMinutes = 120,
                lateThresholdMinutes = 30,
                notHomeWaitMinutes = 15,
                commissionDueDays = 3,
                noShowSuspendCount = 3,
                noShowSuspendWindowDays = 30,
                searchRadiusMeters = 10_000,
                arrivalRadiusMeters = 150,
                proposalTtlMinutes = 1_440,
            ),
            repository.load(),
        )
    }

    @Test
    fun `an admin-changed visit fee is read`() = runTest {
        execute("UPDATE platform_settings SET value = '15000' WHERE key = 'visit_fee_fils'")

        assertEquals(15_000L, repository.load().visitFeeFils)
    }

    @Test
    fun `an unset visit fee reads as null`() = runTest {
        execute("DELETE FROM platform_settings WHERE key = 'visit_fee_fils'")

        assertEquals(null, repository.load().visitFeeFils)
    }

    @Test
    fun `a missing required setting fails loudly`() = runTest {
        execute("DELETE FROM platform_settings WHERE key = 'commission_bp'")

        val error = assertFailsWith<IllegalStateException> { repository.load() }
        assertTrue("commission_bp" in error.message.orEmpty())
    }
}
