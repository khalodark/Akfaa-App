package com.khalodark.akfaaapp.backend.application.jobs

import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import com.khalodark.akfaaapp.backend.application.time.Clock

/**
 * The ports every job use case draws on, bound once by Koin. Grouped so the many small use cases stay
 * small; each use case still states in its KDoc which rules it applies.
 */
class JobDeps(
    val transactor: Transactor,
    val jobs: JobRepository,
    val proposals: ProposalRepository,
    val quotes: QuoteRepository,
    val ledger: LedgerRepository,
    val lateChecks: LateCheckRepository,
    val disputes: DisputeRepository,
    val ratings: RatingRepository,
    val providers: ProviderRepository,
    val settings: PlatformSettingsRepository,
    val events: JobEventPublisher,
    val audit: AuditLog,
    val messages: JobMessages,
    val clock: Clock,
) {
    /** Resolves the caller's role on a job. */
    val access = JobAccess(providers)
}
