package com.khalodark.akfaaapp.backend.infrastructure.persistence

import org.flywaydb.core.Flyway
import javax.sql.DataSource

/**
 * The schema version of the database, as Flyway sees it.
 *
 * @property currentVersion the last applied migration, or null on an empty database.
 * @property latestVersion the newest migration shipped with this build.
 * @property pending migrations that this build ships but the database has not applied yet.
 */
data class MigrationStatus(val currentVersion: String?, val latestVersion: String?, val pending: Int)

/** Flyway SQL migrations from `backend/migrations` (classpath `db/migration`). Forward-only. */
class Migrations(dataSource: DataSource) {
    private val flyway: Flyway = Flyway.configure()
        .dataSource(dataSource)
        .locations("classpath:db/migration")
        .cleanDisabled(true)
        .validateMigrationNaming(true)
        .load()

    /** Applies pending migrations and returns how many were applied. */
    fun migrate(): Int = flyway.migrate().migrationsExecuted

    /** Reports the applied and newest available schema versions without changing anything. */
    fun status(): MigrationStatus {
        val info = flyway.info()
        return MigrationStatus(
            currentVersion = info.current()?.version?.version,
            latestVersion = info.all().mapNotNull { it.version }.maxOrNull()?.version,
            pending = info.pending().size,
        )
    }
}
