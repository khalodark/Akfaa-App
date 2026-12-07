package com.khalodark.akfaaapp.backend.infrastructure.scheduling

import com.khalodark.akfaaapp.backend.infrastructure.persistence.TestDatabase
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PostgresAdvisoryLockTest {

    private val database = TestDatabase.create()

    // Two lock objects on separate pools behave like two backend instances.
    private val instanceA = PostgresAdvisoryLock(database.dataSource)
    private val otherPool = com.khalodark.akfaaapp.backend.infrastructure.persistence.DataSources.create(database.settings)
    private val instanceB = PostgresAdvisoryLock(otherPool)

    @AfterTest
    fun cleanUp() {
        otherPool.close()
        database.close()
    }

    @Test
    fun `a lock held by one instance is skipped by another, and free again afterwards`() = runBlocking {
        val holding = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val first = async(Dispatchers.IO) {
            instanceA.tryWithLock("scheduler:reminders") {
                holding.complete(Unit)
                release.await()
            }
        }
        holding.await()

        var ranOnB = false
        assertFalse(instanceB.tryWithLock("scheduler:reminders") { ranOnB = true })
        assertFalse(ranOnB)
        assertTrue(instanceB.tryWithLock("scheduler:other-job") {}, "different names do not block each other")

        release.complete(Unit)
        assertTrue(first.await())
        assertTrue(instanceB.tryWithLock("scheduler:reminders") {})
    }

    @Test
    fun `the lock is released when the block throws`() = runBlocking {
        assertFailsWith<IllegalStateException> { instanceA.tryWithLock("scheduler:broken") { error("boom") } }

        var ran = 0
        assertTrue(instanceB.tryWithLock("scheduler:broken") { ran++ })
        assertEquals(1, ran)
    }
}
