package com.khalodark.akfaaapp.backend.infrastructure.scheduling

import com.khalodark.akfaaapp.backend.application.scheduling.DistributedLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import java.sql.Connection
import javax.sql.DataSource

/**
 * [DistributedLock] with PostgreSQL session-level advisory locks: the lock is held by one pooled
 * connection while the block runs, and PostgreSQL frees it if that connection dies with the instance.
 * Names are hashed to the 64-bit lock key with `hashtextextended`.
 */
class PostgresAdvisoryLock(private val dataSource: DataSource) : DistributedLock {

    override suspend fun tryWithLock(name: String, block: suspend () -> Unit): Boolean {
        val connection = withContext(Dispatchers.IO) { dataSource.connection.apply { autoCommit = true } }
        try {
            val acquired = withContext(Dispatchers.IO) { connection.advisory("pg_try_advisory_lock", name) }
            if (!acquired) return false
            try {
                block()
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { connection.advisory("pg_advisory_unlock", name) }
            }
            return true
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { connection.close() }
        }
    }

    private fun Connection.advisory(function: String, name: String): Boolean =
        prepareStatement("SELECT $function(hashtextextended(?, 0))").use { statement ->
            statement.setString(1, name)
            statement.executeQuery().use { rows -> rows.next() && rows.getBoolean(1) }
        }
}
