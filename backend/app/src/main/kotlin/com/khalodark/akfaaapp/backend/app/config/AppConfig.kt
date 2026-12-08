package com.khalodark.akfaaapp.backend.app.config

import com.khalodark.akfaaapp.backend.api.auth.JwtKeys
import io.ktor.server.config.ApplicationConfig
import java.security.Signature
import kotlin.io.encoding.Base64

/** Thrown at startup when the configuration is incomplete or invalid, so a bad deployment fails fast. */
class InvalidConfigurationException(message: String) : IllegalStateException(message)

/** Where the backend runs. Development allows local-only conveniences (default DB password, migrate on start). */
enum class Environment {
    DEVELOPMENT,
    STAGING,
    PRODUCTION,
    ;

    companion object {
        /** Parses a name case-insensitively; an unknown name fails startup. */
        fun parse(name: String): Environment =
            entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
                ?: throw InvalidConfigurationException(
                    "Unknown environment '$name'. Use one of ${entries.joinToString { it.name.lowercase() }}.",
                )
    }
}

/** HTTP server settings. */
data class HttpConfig(val port: Int)

/** PostgreSQL connection settings. Not a data class, so the password never reaches `toString`. */
class DatabaseConfig(
    val url: String,
    val user: String,
    val password: String,
    val maxPoolSize: Int,
    val migrateOnStart: Boolean,
) {
    /** Never prints the password. */
    override fun toString(): String =
        "DatabaseConfig(url=$url, user=$user, password=***, maxPoolSize=$maxPoolSize, migrateOnStart=$migrateOnStart)"

    companion object {
        /** The docker-compose default (docker/docker-compose.yml). Accepted in development only. */
        const val DEVELOPMENT_PASSWORD = "akfaa_dev_only"
    }
}

/** Error tracking settings; a null [dsn] turns Sentry off. */
data class SentryConfig(val dsn: String?)

/** Background scheduler settings: whether it runs and how often it ticks. */
data class SchedulerConfig(val enabled: Boolean, val intervalSeconds: Long)

/**
 * Sign-in settings. Not a data class, so the pepper and the private key never reach `toString`.
 * [otpPepper] keys the OTP and origin hashes; [jwtKeys] sign access tokens (ES256).
 */
class AuthConfig(
    val otpPepper: ByteArray,
    val jwtKeys: JwtKeys,
    val maxOtpSendsPerIpPerHour: Int,
    val maxOtpSendsPerDevicePerHour: Int,
) {
    /** Never prints the pepper or the private key. */
    override fun toString(): String =
        "AuthConfig(otpPepper=***, jwtKeyId=${jwtKeys.keyId}, maxOtpSendsPerIpPerHour=$maxOtpSendsPerIpPerHour, " +
            "maxOtpSendsPerDevicePerHour=$maxOtpSendsPerDevicePerHour)"

    companion object {
        /** Minimum pepper length: 256 bits, the HMAC-SHA256 block of security. */
        const val MIN_PEPPER_BYTES = 32

        /** A fixed pepper for local development only; deployments must set OTP_PEPPER. */
        val DEVELOPMENT_PEPPER: ByteArray = "akfaa-development-only-otp-pepper!".encodeToByteArray()
    }
}

/**
 * The backend's typed configuration. Defaults live in `application.conf` (HOCON); every value can be
 * overridden by an environment variable there. Secrets come from the environment only.
 */
data class AppConfig(
    val environment: Environment,
    val version: String,
    val http: HttpConfig,
    val database: DatabaseConfig,
    val sentry: SentryConfig,
    val scheduler: SchedulerConfig,
    val auth: AuthConfig,
) {
    companion object {
        /** Reads and validates the `akfaa` section; throws [InvalidConfigurationException] when something is missing. */
        fun from(config: ApplicationConfig): AppConfig {
            val akfaa = config.config("akfaa")
            val environment = Environment.parse(akfaa.string("environment"))
            return AppConfig(
                environment = environment,
                version = akfaa.optionalString("version") ?: "dev",
                http = HttpConfig(port = akfaa.int("http.port")),
                database = databaseConfig(akfaa, environment),
                sentry = SentryConfig(dsn = akfaa.optionalString("sentry.dsn")),
                scheduler = SchedulerConfig(
                    enabled = akfaa.boolean("scheduler.enabled"),
                    intervalSeconds = akfaa.int("scheduler.intervalSeconds").toLong(),
                ),
                auth = authConfig(akfaa, environment),
            )
        }

        /**
         * Only the database settings, for `run --args=migrate`: a migration step needs no sign-in
         * secrets, so deployments can run it with database credentials alone.
         */
        fun migrationDatabase(config: ApplicationConfig): DatabaseConfig {
            val akfaa = config.config("akfaa")
            return databaseConfig(akfaa, Environment.parse(akfaa.string("environment")))
        }

        private fun authConfig(akfaa: ApplicationConfig, environment: Environment): AuthConfig {
            val development = environment == Environment.DEVELOPMENT
            val pepper = akfaa.optionalString("auth.otpPepper")?.let(::decodePepper)
                ?: if (development) AuthConfig.DEVELOPMENT_PEPPER else throw missingSecret("OTP_PEPPER", environment)
            val keyId = akfaa.string("auth.jwt.keyId")
            val privateKey = akfaa.optionalString("auth.jwt.privateKey")
            val publicKey = akfaa.optionalString("auth.jwt.publicKey")
            val jwtKeys = when {
                privateKey != null && publicKey != null -> signingKeys(privateKey, publicKey, keyId)
                // Fresh keys per start: tokens from an earlier run stop working, which is fine locally.
                development && privateKey == null && publicKey == null -> JwtKeys.generate(keyId)
                else -> throw missingSecret("JWT_PRIVATE_KEY and JWT_PUBLIC_KEY", environment)
            }
            return AuthConfig(
                otpPepper = pepper,
                jwtKeys = jwtKeys,
                maxOtpSendsPerIpPerHour = akfaa.int("auth.otp.maxSendsPerIpPerHour"),
                maxOtpSendsPerDevicePerHour = akfaa.int("auth.otp.maxSendsPerDevicePerHour"),
            )
        }

        private fun decodePepper(value: String): ByteArray {
            val bytes = runCatching { Base64.decode(value) }.getOrNull()
                ?: throw InvalidConfigurationException("OTP_PEPPER must be base64.")
            if (bytes.size < AuthConfig.MIN_PEPPER_BYTES) {
                throw InvalidConfigurationException("OTP_PEPPER must decode to at least ${AuthConfig.MIN_PEPPER_BYTES} bytes.")
            }
            return bytes
        }

        /** Loads the PEM pair and proves the private key signs what the public key verifies. */
        private fun signingKeys(privateKeyPem: String, publicKeyPem: String, keyId: String): JwtKeys {
            val keys = runCatching { JwtKeys.fromPem(privateKeyPem, publicKeyPem, keyId) }.getOrNull()
                ?: throw InvalidConfigurationException("JWT_PRIVATE_KEY and JWT_PUBLIC_KEY must be EC P-256 keys in PEM.")
            val probe = "akfaa-key-check".encodeToByteArray()
            val signature = Signature.getInstance(KEY_CHECK_ALGORITHM).run {
                initSign(keys.privateKey)
                update(probe)
                sign()
            }
            val matches = Signature.getInstance(KEY_CHECK_ALGORITHM).run {
                initVerify(keys.publicKey)
                update(probe)
                verify(signature)
            }
            if (!matches) throw InvalidConfigurationException("JWT_PRIVATE_KEY and JWT_PUBLIC_KEY are not a key pair.")
            return keys
        }

        private fun missingSecret(name: String, environment: Environment) =
            InvalidConfigurationException("$name must be set in ${environment.name.lowercase()}.")

        private const val KEY_CHECK_ALGORITHM = "SHA256withECDSA"

        private fun databaseConfig(akfaa: ApplicationConfig, environment: Environment): DatabaseConfig {
            val password = akfaa.optionalString("database.password")
                ?: if (environment == Environment.DEVELOPMENT) {
                    DatabaseConfig.DEVELOPMENT_PASSWORD
                } else {
                    throw InvalidConfigurationException("DATABASE_PASSWORD must be set in ${environment.name.lowercase()}.")
                }
            return DatabaseConfig(
                url = akfaa.string("database.url"),
                user = akfaa.string("database.user"),
                password = password,
                maxPoolSize = akfaa.int("database.maxPoolSize"),
                migrateOnStart = akfaa.optionalString("database.migrateOnStart")?.toBooleanStrict()
                    ?: (environment == Environment.DEVELOPMENT),
            )
        }

        private fun ApplicationConfig.optionalString(path: String): String? =
            propertyOrNull(path)?.getString()?.takeIf { it.isNotBlank() }

        private fun ApplicationConfig.string(path: String): String =
            optionalString(path) ?: throw InvalidConfigurationException("Missing configuration value akfaa.$path.")

        private fun ApplicationConfig.int(path: String): Int =
            string(path).toIntOrNull() ?: throw InvalidConfigurationException("akfaa.$path must be a number.")

        private fun ApplicationConfig.boolean(path: String): Boolean =
            string(path).toBooleanStrictOrNull()
                ?: throw InvalidConfigurationException("akfaa.$path must be true or false.")
    }
}
