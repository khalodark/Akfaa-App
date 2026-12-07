package com.khalodark.akfaaapp.backend.infrastructure.health

import com.khalodark.akfaaapp.backend.application.health.Readiness
import com.khalodark.akfaaapp.backend.application.health.ReadinessProbe
import com.khalodark.akfaaapp.backend.infrastructure.persistence.Migrations
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.slf4j.LoggerFactory
import javax.sql.DataSource

/** Readiness from the database: can we get a valid connection, and which schema version is applied. */
class DatabaseReadinessProbe(
    private val dataSource: DataSource,
    private val migrations: Migrations,
) : ReadinessProbe {

    override suspend fun check(): Readiness = withContext(Dispatchers.IO) {
        val reachable = try {
            dataSource.connection.use { it.isValid(VALIDATION_TIMEOUT_SECONDS) }
        } catch (e: Exception) {
            log.warn("Readiness: database unreachable ({})", e.javaClass.simpleName)
            false
        }
        if (!reachable) return@withContext Readiness(false, null, null)

        val status = migrations.status()
        Readiness(true, status.currentVersion, status.latestVersion)
    }

    private companion object {
        const val VALIDATION_TIMEOUT_SECONDS = 2
        val log = LoggerFactory.getLogger(DatabaseReadinessProbe::class.java)
    }
}
