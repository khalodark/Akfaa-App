package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.application.realtime.RealtimeHub
import com.khalodark.akfaaapp.backend.application.jobs.SendMessage
import com.khalodark.akfaaapp.backend.application.jobs.ListMessages
import com.khalodark.akfaaapp.backend.application.jobs.RequestUploadSlot
import com.khalodark.akfaaapp.backend.api.catalog.DiscoveryEndpoints
import com.khalodark.akfaaapp.backend.application.catalog.ListServiceCategories
import com.khalodark.akfaaapp.backend.application.discovery.DiscoverProviders
import com.khalodark.akfaaapp.backend.application.discovery.ProviderSearch
import com.khalodark.akfaaapp.backend.application.discovery.PublicProviders
import com.khalodark.akfaaapp.backend.application.discovery.ViewProviderProfile
import com.khalodark.akfaaapp.backend.infrastructure.persistence.JdbcProviderDirectory
import com.khalodark.akfaaapp.backend.application.catalog.ServiceCategoryRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedServiceCategoryRepository
import com.khalodark.akfaaapp.backend.application.jobs.ChatEventPublisher
import com.khalodark.akfaaapp.backend.api.jobs.ChatEndpoints
import com.khalodark.akfaaapp.backend.application.jobs.BlobStorage
import com.khalodark.akfaaapp.backend.application.jobs.ChatDeps
import com.khalodark.akfaaapp.backend.application.jobs.ChatRepository
import com.khalodark.akfaaapp.backend.application.jobs.MediaRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedChatRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedMediaRepository
import com.khalodark.akfaaapp.backend.application.jobs.JobSchedules
import com.khalodark.akfaaapp.backend.application.jobs.RetentionPurges
import com.khalodark.akfaaapp.backend.application.notifications.NotificationInbox
import com.khalodark.akfaaapp.backend.application.notifications.Notifier
import com.khalodark.akfaaapp.backend.application.notifications.PushSender
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedNotificationInbox
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedRetentionPurges
import org.koin.core.qualifier.named
import com.khalodark.akfaaapp.backend.application.jobs.RequestVisit
import com.khalodark.akfaaapp.backend.application.jobs.CounterPropose
import com.khalodark.akfaaapp.backend.application.jobs.AcceptProposal
import com.khalodark.akfaaapp.backend.application.jobs.DeclineRequest
import com.khalodark.akfaaapp.backend.application.jobs.CancelJob
import com.khalodark.akfaaapp.backend.application.jobs.AssignWorker
import com.khalodark.akfaaapp.backend.application.jobs.RecordJobEvent
import com.khalodark.akfaaapp.backend.application.jobs.SendQuote
import com.khalodark.akfaaapp.backend.application.jobs.DecideQuote
import com.khalodark.akfaaapp.backend.application.jobs.ConfirmPayment
import com.khalodark.akfaaapp.backend.application.jobs.ReportProviderNoShow
import com.khalodark.akfaaapp.backend.application.jobs.RateJob
import com.khalodark.akfaaapp.backend.application.jobs.OpenDispute
import com.khalodark.akfaaapp.backend.application.jobs.ResolveLateCheck
import com.khalodark.akfaaapp.backend.application.jobs.ResolveDispute
import com.khalodark.akfaaapp.backend.application.jobs.DecideProvider
import com.khalodark.akfaaapp.backend.application.jobs.RecordCliqPayment
import com.khalodark.akfaaapp.backend.application.jobs.RecordAdjustment
import com.khalodark.akfaaapp.backend.application.jobs.ProviderBalanceQuery
import com.khalodark.akfaaapp.backend.application.jobs.JobQueries
import com.khalodark.akfaaapp.backend.application.jobs.AdminQueries
import com.khalodark.akfaaapp.backend.application.jobs.AutoConfirmPayments
import org.koin.core.module.dsl.singleOf
import com.khalodark.akfaaapp.backend.api.jobs.JobEndpoints
import com.khalodark.akfaaapp.backend.application.jobs.AuditLog
import com.khalodark.akfaaapp.backend.application.jobs.DisputeRepository
import com.khalodark.akfaaapp.backend.application.jobs.JobDeps
import com.khalodark.akfaaapp.backend.application.jobs.JobEventPublisher
import com.khalodark.akfaaapp.backend.application.jobs.JobMessages
import com.khalodark.akfaaapp.backend.application.jobs.JobRepository
import com.khalodark.akfaaapp.backend.application.jobs.LateCheckRepository
import com.khalodark.akfaaapp.backend.application.jobs.LedgerRepository
import com.khalodark.akfaaapp.backend.application.jobs.ProposalRepository
import com.khalodark.akfaaapp.backend.application.jobs.ProviderRepository
import com.khalodark.akfaaapp.backend.application.jobs.QuoteRepository
import com.khalodark.akfaaapp.backend.application.jobs.RatingRepository
import com.khalodark.akfaaapp.backend.application.jobs.Transactor
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedAuditLog
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedDisputeRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedJobRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedLateCheckRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedLedgerRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedProposalRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedProviderRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedQuoteRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedRatingRepository
import com.khalodark.akfaaapp.backend.infrastructure.persistence.ExposedTransactor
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
    jobsModule(),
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

/** Job workflows (Phase 7): Exposed repositories behind the job ports, the use cases and their routes. */
private fun jobsModule() = module {
    single<Transactor> { ExposedTransactor(get()) }
    single<JobRepository> { ExposedJobRepository(get()) }
    single<ProposalRepository> { ExposedProposalRepository(get()) }
    single<QuoteRepository> { ExposedQuoteRepository(get()) }
    single<LedgerRepository> { ExposedLedgerRepository(get()) }
    single<LateCheckRepository> { ExposedLateCheckRepository(get()) }
    single<DisputeRepository> { ExposedDisputeRepository(get()) }
    single<RatingRepository> { ExposedRatingRepository(get()) }
    single<ProviderRepository> { ExposedProviderRepository(get()) }
    single<AuditLog> { ExposedAuditLog(get()) }
    // Catalog: the bookable service categories (V012 seed, admin-editable later).
    single<ServiceCategoryRepository> { ExposedServiceCategoryRepository(get()) }
    singleOf(::ListServiceCategories)
    // Discovery: nearby registered providers and public profiles, read with PostGIS in plain SQL.
    single { JdbcProviderDirectory(get()) }
    single<ProviderSearch> { get<JdbcProviderDirectory>() }
    single<PublicProviders> { get<JdbcProviderDirectory>() }
    singleOf(::DiscoverProviders)
    singleOf(::ViewProviderProfile)
    singleOf(::DiscoveryEndpoints)
    // Realtime (ADR-013): job changes and chat messages go to connected clients through the hub.
    single { RealtimeHub(get(), get(), get()) }
    single<JobEventPublisher> { get<RealtimeHub>() }
    single<ChatEventPublisher> { get<RealtimeHub>() }
    // Chat: the provider side's messages are the contact proof for "customer not home".
    single { ExposedChatRepository(get()) }
    single<ChatRepository> { get<ExposedChatRepository>() }
    single<JobMessages> { get<ExposedChatRepository>() }
    single<MediaRepository> { ExposedMediaRepository(get()) }
    // Pending: object storage is not chosen yet; this fake hands out slot URLs that accept no upload.
    single<BlobStorage> { UnconfiguredBlobStorage }
    single { ChatDeps(get(), get(), get(), get(), get(), get()) }
    singleOf(::SendMessage)
    singleOf(::ListMessages)
    singleOf(::RequestUploadSlot)
    singleOf(::ChatEndpoints)
    single { JobDeps(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), get()) }
    // Each use case is its own definition, so the graph check sees every constructor.
    singleOf(::RequestVisit)
    singleOf(::CounterPropose)
    singleOf(::AcceptProposal)
    singleOf(::DeclineRequest)
    singleOf(::CancelJob)
    singleOf(::AssignWorker)
    singleOf(::RecordJobEvent)
    singleOf(::SendQuote)
    singleOf(::DecideQuote)
    singleOf(::ConfirmPayment)
    singleOf(::ReportProviderNoShow)
    singleOf(::RateJob)
    singleOf(::OpenDispute)
    singleOf(::ResolveLateCheck)
    singleOf(::ResolveDispute)
    singleOf(::DecideProvider)
    singleOf(::RecordCliqPayment)
    singleOf(::RecordAdjustment)
    singleOf(::ProviderBalanceQuery)
    singleOf(::JobQueries)
    singleOf(::AdminQueries)
    singleOf(::AutoConfirmPayments)
    singleOf(::JobEndpoints)

    // M4: notifications and the scheduler's job-workflow work.
    single<NotificationInbox> { ExposedNotificationInbox(get()) }
    // Pending: no FCM/APNs integration yet, so pushes are dropped; the inbox row is still stored.
    single<PushSender> { PushSender { } }
    single {
        val log = LoggerFactory.getLogger(Notifier::class.java)
        Notifier(get(), get()) { cause -> log.warn("Push delivery failed: {}", cause.javaClass.simpleName) }
    }
    single<RetentionPurges> { ExposedRetentionPurges(get()) }
    single { JobSchedules(get(), get(), get()) }
    single<ScheduledJob>(named("jobs.expire_proposals")) { get<JobSchedules>().expireProposals }
    single<ScheduledJob>(named("jobs.reminders")) { get<JobSchedules>().reminders }
    single<ScheduledJob>(named("jobs.late_checks")) { get<JobSchedules>().lateChecks }
    single<ScheduledJob>(named("jobs.commission_notices")) { get<JobSchedules>().commissionNotices }
    single<ScheduledJob>(named("jobs.auto_confirm_payments")) { get<JobSchedules>().autoConfirmPayments }
    single<ScheduledJob>(named("retention.purge")) { get<JobSchedules>().retention }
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
