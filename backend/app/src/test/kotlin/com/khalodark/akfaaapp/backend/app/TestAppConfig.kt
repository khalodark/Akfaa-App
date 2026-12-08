package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.api.auth.JwtKeys
import com.khalodark.akfaaapp.backend.app.config.AppConfig
import com.khalodark.akfaaapp.backend.app.config.AuthConfig
import com.khalodark.akfaaapp.backend.app.config.DatabaseConfig
import com.khalodark.akfaaapp.backend.app.config.Environment
import com.khalodark.akfaaapp.backend.app.config.HttpConfig
import com.khalodark.akfaaapp.backend.app.config.SchedulerConfig
import com.khalodark.akfaaapp.backend.app.config.SentryConfig
import com.khalodark.akfaaapp.backend.infrastructure.persistence.DatabaseSettings

/** Configuration for tests. The default database does not exist, so tests that need one pass [database]. */
fun testAppConfig(
    database: DatabaseSettings = DatabaseSettings("jdbc:postgresql://127.0.0.1:1/none", "none", "none", 1),
    migrateOnStart: Boolean = false,
    schedulerEnabled: Boolean = false,
    schedulerIntervalSeconds: Long = 30,
) = AppConfig(
    environment = Environment.DEVELOPMENT,
    version = "test",
    http = HttpConfig(port = 0),
    database = DatabaseConfig(database.url, database.user, database.password, database.maxPoolSize, migrateOnStart),
    sentry = SentryConfig(dsn = null),
    scheduler = SchedulerConfig(enabled = schedulerEnabled, intervalSeconds = schedulerIntervalSeconds),
    auth = AuthConfig(AuthConfig.DEVELOPMENT_PEPPER, JwtKeys.generate("test"), maxOtpSendsPerIpPerHour = 30, maxOtpSendsPerDevicePerHour = 10),
)
