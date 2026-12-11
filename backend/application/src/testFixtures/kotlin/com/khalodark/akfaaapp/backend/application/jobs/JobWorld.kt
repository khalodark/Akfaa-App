package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.notifications.Notifier
import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettings
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import com.khalodark.akfaaapp.backend.application.time.MutableClock
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A small world for job use-case tests: one company provider (owner + worker) offering one category,
 * a freelancer, two customers and an admin, over in-memory fakes, with the approved default settings.
 */
class JobWorld(start: Instant = Instant.parse("2026-12-20T07:00:00Z")) {
    val clock = MutableClock(start)
    val jobs = InMemoryJobRepository()
    val proposals = InMemoryProposalRepository()
    val quotes = InMemoryQuoteRepository()
    val ledger = InMemoryLedgerRepository()
    val lateChecks = InMemoryLateCheckRepository()
    val disputes = InMemoryDisputeRepository()
    val ratings = InMemoryRatingRepository()
    val providers = InMemoryProviderRepository()
    val events = RecordingJobEvents()
    val audit = RecordingAuditLog()
    val messages = FakeJobMessages()
    val notifications = InMemoryNotificationInbox()
    val push = RecordingPushSender()
    val notifier = Notifier(notifications, push)
    val purges = RecordingPurges()
    var settings = DEFAULT_SETTINGS

    private val settingsRepository = object : PlatformSettingsRepository {
        override suspend fun load() = settings
    }

    val deps = JobDeps(
        DirectTransactor, jobs, proposals, quotes, ledger, lateChecks, disputes, ratings, providers,
        settingsRepository, events, audit, messages, clock,
    )

    val chat = InMemoryChatRepository()
    val media = InMemoryMediaRepository()
    val blobs = FakeBlobStorage()
    val chatEvents = RecordingChatEvents()
    val chatDeps = ChatDeps(deps, chat, media, blobs, chatEvents, notifier)

    val category: Uuid = Uuid.generateV7()
    val company = ProviderAccount(Uuid.generateV7(), ProviderType.COMPANY, ProviderStatus.ACTIVE)
    val freelancer = ProviderAccount(Uuid.generateV7(), ProviderType.FREELANCER, ProviderStatus.ACTIVE)
    val home = GeoPoint(31.9539, 35.9106)

    val customer = principal(ClientApp.CUSTOMER, Role.CUSTOMER)
    val otherCustomer = principal(ClientApp.CUSTOMER, Role.CUSTOMER)
    val owner = principal(ClientApp.PROVIDER, Role.PROVIDER_OWNER)
    val worker = principal(ClientApp.PROVIDER, Role.PROVIDER_WORKER)
    val freelancerOwner = principal(ClientApp.PROVIDER, Role.PROVIDER_OWNER)
    val admin = principal(ClientApp.ADMIN, Role.ADMIN)

    init {
        providers.add(company, owner.userId, worker.userId)
        providers.add(freelancer, freelancerOwner.userId)
        providers.services += company.id to category
        providers.services += freelancer.id to category
    }

    private fun principal(app: ClientApp, role: Role) = Principal(Uuid.generateV7(), Uuid.generateV7(), app, setOf(role))

    companion object {
        /** The seeded platform settings (V002, V003, V008). */
        val DEFAULT_SETTINGS = PlatformSettings(
            visitFeeFils = 5_000, commissionBp = 2_000, cancelCutoffMinutes = 120, lateThresholdMinutes = 30,
            notHomeWaitMinutes = 15, commissionDueDays = 3, noShowSuspendCount = 3, noShowSuspendWindowDays = 30,
            searchRadiusMeters = 10_000, arrivalRadiusMeters = 150, proposalTtlMinutes = 1_440,
        )
    }
}
