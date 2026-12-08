package com.khalodark.akfaaapp.backend.app.config

import com.khalodark.akfaaapp.backend.api.auth.JwtKeys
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
import kotlin.io.encoding.Base64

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
        "akfaa.auth.jwt.keyId" to "dev",
        "akfaa.auth.otp.maxSendsPerIpPerHour" to "30",
        "akfaa.auth.otp.maxSendsPerDevicePerHour" to "10",
    ).apply { values.forEach { (key, value) -> put(key, value) } }

    private val deployedKeys = JwtKeys.generate("2026-12")
    private val deployedPepper = ByteArray(32) { (it * 7).toByte() }

    /** The secrets staging and production must get from the environment. */
    private val deployedSecrets = arrayOf(
        "akfaa.database.password" to "x",
        "akfaa.auth.otpPepper" to Base64.encode(deployedPepper),
        "akfaa.auth.jwt.privateKey" to deployedKeys.privateKeyPem(),
        "akfaa.auth.jwt.publicKey" to deployedKeys.publicKeyPem(),
        "akfaa.auth.jwt.keyId" to "2026-12",
    )

    private fun deployed(environment: String, vararg values: Pair<String, String>) =
        config("akfaa.environment" to environment, *deployedSecrets, *values)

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
            deployed("production", "akfaa.database.password" to "from-secret-store"),
        )

        assertEquals(Environment.PRODUCTION, appConfig.environment)
        assertEquals("from-secret-store", appConfig.database.password)
    }

    @Test
    fun `migrations run on start only in development unless configured`() {
        assertTrue(AppConfig.from(config()).database.migrateOnStart)
        assertFalse(
            AppConfig.from(deployed("production"))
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
            deployed("production", "akfaa.database.password" to "s3cr3t-value"),
        )

        assertFalse("s3cr3t-value" in appConfig.toString())
    }

    @Test
    fun `development signs in without secrets using a local pepper and fresh signing keys`() {
        val auth = AppConfig.from(config()).auth

        assertTrue(auth.otpPepper.size >= 32)
        assertEquals("dev", auth.jwtKeys.keyId)
        assertEquals(30, auth.maxOtpSendsPerIpPerHour)
        assertEquals(10, auth.maxOtpSendsPerDevicePerHour)
    }

    @Test
    fun `staging and production refuse to start without the OTP pepper or the signing keys`() {
        listOf("staging", "production").forEach { environment ->
            listOf("akfaa.auth.otpPepper", "akfaa.auth.jwt.privateKey", "akfaa.auth.jwt.publicKey").forEach { missing ->
                val values = deployedSecrets.filterNot { it.first == missing }.toTypedArray()
                assertFailsWith<InvalidConfigurationException>("$environment without $missing") {
                    AppConfig.from(config("akfaa.environment" to environment, *values))
                }
            }
        }
    }

    @Test
    fun `deployments use the pepper and signing keys from the environment`() {
        val auth = AppConfig.from(deployed("staging")).auth

        assertTrue(deployedPepper.contentEquals(auth.otpPepper))
        assertEquals("2026-12", auth.jwtKeys.keyId)
        assertEquals(deployedKeys.publicKey, auth.jwtKeys.publicKey)
    }

    @Test
    fun `a pepper that is not base64 of at least 32 bytes is rejected`() {
        listOf("not base64!", Base64.encode(ByteArray(31))).forEach { pepper ->
            assertFailsWith<InvalidConfigurationException>(pepper) {
                AppConfig.from(deployed("staging", "akfaa.auth.otpPepper" to pepper))
            }
        }
    }

    @Test
    fun `signing keys that do not form a pair are rejected`() {
        assertFailsWith<InvalidConfigurationException> {
            AppConfig.from(deployed("staging", "akfaa.auth.jwt.publicKey" to JwtKeys.generate("other").publicKeyPem()))
        }
        assertFailsWith<InvalidConfigurationException> {
            AppConfig.from(deployed("staging", "akfaa.auth.jwt.privateKey" to "-----BEGIN PRIVATE KEY-----\nAAAA\n-----END PRIVATE KEY-----"))
        }
    }

    @Test
    fun `the OTP pepper and the private key never appear in toString`() {
        val text = AppConfig.from(deployed("production")).toString()

        assertFalse(Base64.encode(deployedPepper) in text)
        assertFalse(deployedKeys.privateKeyPem().lines()[1] in text)
    }

    @Test
    fun `development signs in with the demo code 123456 unless it is turned off`() {
        assertEquals("123456", AppConfig.from(config()).auth.otpDemoCode)
        assertNull(AppConfig.from(config("akfaa.auth.otp.demoCode" to "off")).auth.otpDemoCode)
    }

    @Test
    fun `staging uses demo mode only when OTP_DEMO_CODE is set`() {
        assertNull(AppConfig.from(deployed("staging")).auth.otpDemoCode)
        assertEquals("123456", AppConfig.from(deployed("staging", "akfaa.auth.otp.demoCode" to "123456")).auth.otpDemoCode)
    }

    @Test
    fun `production refuses to start in demo mode`() {
        assertFailsWith<InvalidConfigurationException> {
            AppConfig.from(deployed("production", "akfaa.auth.otp.demoCode" to "123456"))
        }
        assertNull(AppConfig.from(deployed("production")).auth.otpDemoCode)
    }

    @Test
    fun `a demo code that is not six digits is rejected`() {
        listOf("1234", "12345a", "1234567").forEach { code ->
            assertFailsWith<InvalidConfigurationException>(code) { AppConfig.from(config("akfaa.auth.otp.demoCode" to code)) }
        }
    }

    @Test
    fun `the migrate command needs only the database settings`() {
        val database = AppConfig.migrationDatabase(
            config("akfaa.environment" to "staging", "akfaa.database.password" to "from-ci"),
        )

        assertEquals("from-ci", database.password)
    }
}
