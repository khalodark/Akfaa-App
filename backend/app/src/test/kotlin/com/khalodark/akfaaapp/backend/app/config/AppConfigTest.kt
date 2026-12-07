package com.khalodark.akfaaapp.backend.app.config

import com.typesafe.config.ConfigFactory
import com.typesafe.config.ConfigResolveOptions
import io.ktor.server.config.HoconApplicationConfig
import io.ktor.server.config.MapApplicationConfig
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AppConfigTest {

    private fun config(vararg values: Pair<String, String>) = MapApplicationConfig(
        "akfaa.environment" to "development",
        "akfaa.version" to "test",
        "akfaa.http.port" to "8080",
        "akfaa.database.url" to "jdbc:postgresql://localhost:5432/akfaa",
        "akfaa.database.user" to "akfaa",
        "akfaa.database.maxPoolSize" to "10",
        "akfaa.scheduler.enabled" to "true",
        "akfaa.scheduler.intervalSeconds" to "30",
    ).apply { values.forEach { (key, value) -> put(key, value) } }

    @Test
    fun `the bundled application conf loads with development defaults when no environment variables are set`() {
        val hocon = ConfigFactory.parseResources("application.conf").resolve(ConfigResolveOptions.noSystem())

        val appConfig = AppConfig.from(HoconApplicationConfig(hocon))

        assertEquals(Environment.DEVELOPMENT, appConfig.environment)
        assertEquals(8080, appConfig.http.port)
        assertEquals("jdbc:postgresql://localhost:5432/akfaa", appConfig.database.url)
        assertTrue(appConfig.database.migrateOnStart)
        assertNull(appConfig.sentry.dsn)
    }

    @Test
    fun `development falls back to the local docker compose password`() {
        val appConfig = AppConfig.from(config())

        assertEquals(DatabaseConfig.DEVELOPMENT_PASSWORD, appConfig.database.password)
    }

    @Test
    fun `staging and production refuse to start without a database password`() {
        listOf("staging", "production").forEach { environment ->
            assertFailsWith<InvalidConfigurationException> {
                AppConfig.from(config("akfaa.environment" to environment))
            }
        }
    }

    @Test
    fun `production uses the database password from the environment`() {
        val appConfig = AppConfig.from(
            config("akfaa.environment" to "production", "akfaa.database.password" to "from-secret-store"),
        )

        assertEquals(Environment.PRODUCTION, appConfig.environment)
        assertEquals("from-secret-store", appConfig.database.password)
    }

    @Test
    fun `migrations run on start only in development unless configured`() {
        assertTrue(AppConfig.from(config()).database.migrateOnStart)
        assertFalse(
            AppConfig.from(config("akfaa.environment" to "production", "akfaa.database.password" to "x"))
                .database.migrateOnStart,
        )
        assertFalse(AppConfig.from(config("akfaa.database.migrateOnStart" to "false")).database.migrateOnStart)
    }

    @Test
    fun `an unknown environment name is rejected`() {
        assertFailsWith<InvalidConfigurationException> { AppConfig.from(config("akfaa.environment" to "prod-ish")) }
    }

    @Test
    fun `a blank Sentry DSN disables Sentry`() {
        assertNull(AppConfig.from(config("akfaa.sentry.dsn" to "  ")).sentry.dsn)
        assertEquals(
            "https://key@example.invalid/1",
            AppConfig.from(config("akfaa.sentry.dsn" to "https://key@example.invalid/1")).sentry.dsn,
        )
    }

    @Test
    fun `the database password never appears in toString`() {
        val appConfig = AppConfig.from(
            config("akfaa.environment" to "production", "akfaa.database.password" to "s3cr3t-value"),
        )

        assertFalse("s3cr3t-value" in appConfig.toString())
    }
}
