package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.zaxxer.hikari.HikariConfig
import com.zaxxer.hikari.HikariDataSource

/** Creates the HikariCP connection pool (ADR-005). */
object DataSources {
    private const val CONNECTION_TIMEOUT_MS = 5_000L

    /** Creates the HikariCP pool. Auto-commit is off because Exposed manages transactions. */
    fun create(settings: DatabaseSettings): HikariDataSource = HikariDataSource(
        HikariConfig().apply {
            jdbcUrl = settings.url
            username = settings.user
            password = settings.password
            maximumPoolSize = settings.maxPoolSize
            connectionTimeout = CONNECTION_TIMEOUT_MS
            // Pool start does not wait for the database, so the process can come up (and report
            // "not ready") while the database is unreachable.
            initializationFailTimeout = -1
            isAutoCommit = false
            transactionIsolation = "TRANSACTION_READ_COMMITTED"
            poolName = "akfaa"
        },
    )
}
