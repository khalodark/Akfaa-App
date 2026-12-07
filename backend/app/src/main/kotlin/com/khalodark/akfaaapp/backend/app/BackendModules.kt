package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.app.config.AppConfig
import com.khalodark.akfaaapp.backend.application.health.ReadinessProbe
import com.khalodark.akfaaapp.backend.application.time.Clock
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
    },
    persistenceModule(config),
    schedulingModule(),
)

private fun schedulingModule() = module {
    single<DistributedLock> { PostgresAdvisoryLock(get()) }
    single {
        val log = LoggerFactory.getLogger(Scheduler::class.java)
        Scheduler(getAll<ScheduledJob>(), get(), get()) { job, cause -> log.error("Scheduled job {} failed", job.name, cause) }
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
