package com.khalodark.akfaaapp.backend.infrastructure.persistence

import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The offered catalog against a scratch PostgreSQL database with the V012 seed. */
class ExposedServiceCategoryRepositoryTest {
    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val repository = ExposedServiceCategoryRepository(Databases.connect(database.dataSource))

    @AfterTest
    fun dropDatabase() = database.close()

    private fun execute(sql: String) = database.dataSource.connection.use { connection ->
        connection.autoCommit = true
        connection.createStatement().use { it.execute(sql) }
    }

    @Test
    fun `the seeded categories are offered in display order`() = runTest {
        assertEquals(listOf("fridge", "washer", "ac", "plumbing", "electrical"), repository.offered().map { it.iconKey })
        assertEquals("ثلاجات", repository.offered().first().nameAr)
    }

    @Test
    fun `inactive and deleted categories are not offered`() = runTest {
        execute("UPDATE service_categories SET active = false WHERE icon_key = 'ac'")
        execute("UPDATE service_categories SET deleted_at = now() WHERE icon_key = 'washer'")

        assertEquals(listOf("fridge", "plumbing", "electrical"), repository.offered().map { it.iconKey })
    }
}
