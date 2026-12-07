package com.khalodark.akfaaapp.backend.infrastructure.persistence

import org.jetbrains.exposed.v1.jdbc.Database
import javax.sql.DataSource

/** Exposed (ADR-005, DSL API only) on top of the HikariCP pool. */
object Databases {
    fun connect(dataSource: DataSource): Database = Database.connect(dataSource)
}
