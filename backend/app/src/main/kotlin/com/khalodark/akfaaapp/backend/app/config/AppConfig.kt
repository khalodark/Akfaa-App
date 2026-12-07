package com.khalodark.akfaaapp.backend.app.config

import io.ktor.server.config.ApplicationConfig

/** Thrown at startup when the configuration is incomplete or invalid, so a bad deployment fails fast. */
class InvalidConfigurationException(message: String) : IllegalStateException(message)

enum class Environment {
    DEVELOPMENT,
    STAGING,
    PRODUCTION,
    ;

    companion object {
        fun parse(name: String): Environment =
            entries.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }
                ?: throw InvalidConfigurationException(
                    "Unknown environment '$name'. Use one of ${entries.joinToString { it.name.lowercase() }}.",
                )
    }
}

data class HttpConfig(val port: Int)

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

data class SentryConfig(val dsn: String?)

data class SchedulerConfig(val enabled: Boolean, val intervalSeconds: Long)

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
) {
    companion object {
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
            )
        }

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
