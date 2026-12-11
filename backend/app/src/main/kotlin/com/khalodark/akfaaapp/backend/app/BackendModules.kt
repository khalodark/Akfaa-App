package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.api.auth.AuthEndpoints
import com.khalodark.akfaaapp.backend.api.auth.JwtAccessTokens
import com.khalodark.akfaaapp.backend.app.config.AppConfig
import com.khalodark.akfaaapp.backend.app.config.Environment
import com.khalodark.akfaaapp.backend.app.config.InvalidConfigurationException
import com.khalodark.akfaaapp.backend.application.auth.AccessTokenIssuer
import com.khalodark.akfaaapp.backend.application.auth.AdminAllowlist
import com.khalodark.akfaaapp.backend.application.auth.CompleteProfile
import com.khalodark.akfaaapp.backend.application.auth.DevOtpInbox
import com.khalodark.akfaaapp.backend.application.auth.Logout
import com.khalodark.akfaaapp.backend.application.auth.OriginHasher
import com.khalodark.akfaaapp.backend.application.auth.OtpChallengeRepository
import com.khalodark.akfaaapp.backend.application.auth.OtpCodeGenerator
import com.khalodark.akfaaapp.backend.application.auth.OtpHasher
import com.khalodark.akfaaapp.backend.application.auth.OtpPolicy
import com.khalodark.akfaaapp.backend.application.auth.OtpSender
import com.khalodark.akfaaapp.backend.application.auth.RefreshSession
import com.khalodark.akfaaapp.backend.application.auth.RefreshTokens
import com.khalodark.akfaaapp.backend.application.auth.RequestOtp
import com.khalodark.akfaaapp.backend.application.auth.SessionPolicy
import com.khalodark.akfaaapp.backend.application.auth.SessionRepository
import com.khalodark.akfaaapp.backend.application.auth.SignIn
import com.khalodark.akfaaapp.backend.application.auth.UserRepository
import com.khalodark.akfaaapp.backend.application.auth.VerifyOtp
import com.khalodark.akfaaapp.backend.infrastructure.auth.DevOtpSender
import com.khalodark.akfaaapp.backend.infrastructure.auth.FixedOtpCodeGenerator
import com.khalodark.akfaaapp.backend.infrastructure.auth.HmacOriginHasher
import com.khalodark.akfaaapp.backend.infrastructure.auth.HmacOtpHasher
import com.khalodark.akfaaapp.backend.infrastructure.auth.SecureRandomOtpCodeGenerator
import com.khalodark.akfaaapp.backend.infrastructure.auth.SecureRefreshTokens
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedAdminAllowlist
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedOtpChallengeRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedSessionRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedUserRepository
import com.khalodark.akfaaapp.backend.application.errors.ErrorReporter
import com.khalodark.akfaaapp.backend.application.health.ReadinessProbe
import com.khalodark.akfaaapp.backend.application.time.Clock
import com.khalodark.akfaaapp.backend.infrastructure.errors.SentryErrorReporting
import com.khalodark.akfaaapp.backend.infrastructure.health.DatabaseReadinessProbe
import com.khalodark.akfaaapp.backend.application.idempotency.IdempotencyStore
import com.khalodark.akfaaapp.backend.application.scheduling.DistributedLock
import com.khalodark.akfaaapp.backend.application.scheduling.ScheduledJob
import com.khalodark.akfaaapp.backend.application.scheduling.Scheduler
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.DataSources
import com.khalodark.akfaaapp.backend.infrastructure.persistence.Databases
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedIdempotencyStore
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedPlatformSettingsRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.DatabaseSettings
import com.khalodark.akfaaapp.backend.infrastructure.persistence.Migrations
import com.khalodark.akfaaapp.backend.infrastructure.scheduling.PostgresAdvisoryLock
import com.zaxxer.hikari.HikariDataSource
import org.koin.core.module.Module
import org.koin.core.module.dsl.onClose
import org.koin.core.module.dsl.bind
import org.koin.core.module.dsl.withOptions
import org.koin.dsl.module
import org.slf4j.LoggerFactory
import javax.sql.DataSource

/** The backend's Koin graph: infrastructure adapters bound to application ports. */
fun backendModules(config: AppConfig): List<Module> = listOf(
    module {
        single { config }
        single<Clock> { Clock.System }
        single<ErrorReporter>(createdAtStart = true) {
            SentryErrorReporting.start(config.sentry.dsn, config.environment.name.lowercase(), config.version)
        } withOptions { onClose { SentryErrorReporting.stop() } }
    },
    persistenceModule(config),
    schedulingModule(),
    authModule(config),
)

/** Sign-in: OTP challenges, sessions and access tokens (docs/SECURITY.md §2). */
private fun authModule(config: AppConfig) = module {
    single {
        OtpPolicy(
            maxSendsPerIpPerHour = config.auth.maxOtpSendsPerIpPerHour,
            maxSendsPerDevicePerHour = config.auth.maxOtpSendsPerDevicePerHour,
        )
    }
    single { SessionPolicy() }
    single<OtpChallengeRepository> { ExposedOtpChallengeRepository(get()) }
    single<UserRepository> { ExposedUserRepository(get()) }
    single<AdminAllowlist> { ExposedAdminAllowlist(get()) }
    single<SessionRepository> { ExposedSessionRepository(get()) }
    single<OtpHasher> { HmacOtpHasher(config.auth.otpPepper) }
    single<OriginHasher> { HmacOriginHasher(config.auth.otpPepper) }
    // Demo mode (ADR-019) swaps only where codes come from; hashing, expiry and limits stay the same.
    single<OtpCodeGenerator> {
        val length = get<OtpPolicy>().codeLength
        config.auth.otpDemoCode?.let { FixedOtpCodeGenerator(it, length) } ?: SecureRandomOtpCodeGenerator(length)
    }
    single<RefreshTokens> { SecureRefreshTokens() }
    single { JwtAccessTokens(config.auth.jwtKeys, get<SessionPolicy>().accessTokenTtl) } withOptions {
        bind<AccessTokenIssuer>()
    }
    single { DevOtpInbox() }
    // No SMS provider is plugged in yet (ADR-108), so codes go to the dev stand-in, which sends no SMS:
    // in development, and in staging while demo mode is on. The provider's adapter replaces it here.
    single<OtpSender>(createdAtStart = true) {
        if (config.environment != Environment.DEVELOPMENT && config.auth.otpDemoCode == null) {
            throw InvalidConfigurationException(
                "No SMS provider is integrated yet, so ${config.environment.name.lowercase()} cannot send sign-in codes.",
            )
        }
        DevOtpSender(get())
    }
    single { RequestOtp(get(), get(), get(), get(), get(), get()) }
    single { VerifyOtp(get(), get(), get(), get()) }
    single { SignIn(get(), get(), get(), get(), get(), get(), get()) }
    single { RefreshSession(get(), get(), get(), get(), get(), get()) }
    single { Logout(get(), get()) }
    single { CompleteProfile(get(), get()) }
    single { AuthEndpoints(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
}

private fun schedulingModule() = module {
    single<DistributedLock> { PostgresAdvisoryLock(get()) }
    single {
        val log = LoggerFactory.getLogger(Scheduler::class.java)
        val errorReporter = get<ErrorReporter>()
        Scheduler(getAll<ScheduledJob>(), get(), get()) { job, cause ->
            log.error("Scheduled job {} failed", job.name, cause)
            errorReporter.report(cause, requestId = null)
        }
    }
}

private fun persistenceModule(config: AppConfig) = module {
    single {
        DatabaseSettings(config.database.url, config.database.user, config.database.password, config.database.maxPoolSize)
    }
    single<HikariDataSource> { DataSources.create(get()) } withOptions {
        bind<DataSource>()
        onClose { it?.close() }
    }
    single { Migrations(get()) }
    single { Databases.connect(get()) }
    single<PlatformSettingsRepository> { ExposedPlatformSettingsRepository(get()) }
    single<IdempotencyStore> { ExposedIdempotencyStore(get(), get()) }
    single<ReadinessProbe> { DatabaseReadinessProbe(get(), get()) }
}
