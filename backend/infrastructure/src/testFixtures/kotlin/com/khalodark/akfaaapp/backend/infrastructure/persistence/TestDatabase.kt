package com.khalodark.akfaaapp.backend.infrastructure.persistence

import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.UUID

/**
 * Scratch databases for integration tests, created on a real PostgreSQL + PostGIS server: the
 * docker-compose database locally, the PostGIS service container in GitLab CI. Each test class gets
 * an empty database and drops it afterwards, so tests never touch development data.
 *
 * Connection: AKFAA_TEST_DB_URL, AKFAA_TEST_DB_USER and AKFAA_TEST_DB_PASSWORD, defaulting to the
 * docker-compose database. The user must be allowed to create databases.
 */
object TestDatabase {
    private val serverUrl = System.getenv("AKFAA_TEST_DB_URL") ?: "jdbc:postgresql://localhost:5432/akfaa"
    private val user = System.getenv("AKFAA_TEST_DB_USER") ?: "akfaa"
    private val password = System.getenv("AKFAA_TEST_DB_PASSWORD") ?: "akfaa_dev_only"

    /** Creates an empty database with a random name; close the result to drop it. */
    fun create(): ScratchDatabase {
        val name = "akfaa_test_" + UUID.randomUUID().toString().replace("-", "").take(16)
        admin { it.createStatement().use { statement -> statement.execute("CREATE DATABASE $name") } }
        return ScratchDatabase(name, DatabaseSettings(urlFor(name), user, password, maxPoolSize = 4))
    }

    /** Drops [name], disconnecting anyone still using it. */
    internal fun drop(name: String) {
        admin { it.createStatement().use { statement -> statement.execute("DROP DATABASE IF EXISTS $name WITH (FORCE)") } }
    }

    private fun urlFor(database: String): String {
        val queryStart = serverUrl.indexOf('?').takeIf { it >= 0 } ?: serverUrl.length
        val pathStart = serverUrl.lastIndexOf('/', queryStart - 1)
        return serverUrl.substring(0, pathStart + 1) + database + serverUrl.substring(queryStart)
    }

    private fun admin(block: (Connection) -> Unit) {
        val connection = try {
            DriverManager.getConnection(serverUrl, user, password)
        } catch (e: SQLException) {
            throw IllegalStateException(
                "Cannot reach the test database at $serverUrl. Start it with " +
                    "`docker compose -f docker/docker-compose.yml up -d`, or set AKFAA_TEST_DB_URL.",
                e,
            )
        }
        connection.use(block)
    }
}

/** An empty database that is dropped on [close]. */
class ScratchDatabase(val name: String, val settings: DatabaseSettings) : AutoCloseable {
    val dataSource by lazy { DataSources.create(settings) }

    override fun close() {
        dataSource.close()
        TestDatabase.drop(name)
    }
}
