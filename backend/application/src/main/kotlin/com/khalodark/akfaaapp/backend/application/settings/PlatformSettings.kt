package com.khalodark.akfaaapp.backend.application.settings

import com.khalodark.akfaaapp.shared.domain.job.JobRules
import com.khalodark.akfaaapp.shared.domain.money.BasisPoints
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes

/**
 * Admin-controlled platform rules (DATABASE.md `platform_settings`, REQUIREMENTS.md §6–7).
 * Money is in fils, rates in basis points.
 *
 * @property visitFeeFils the platform-wide visit fee (default 5 JOD = 5000 fils, V003). Null only if
 *   the setting was removed; booking must refuse to start without one.
 * @property proposalTtlMinutes how long a date proposal stays open (open item O-1 default: 24 hours, V008).
 */
data class PlatformSettings(
    val visitFeeFils: Long?,
    val commissionBp: Int,
    val cancelCutoffMinutes: Int,
    val lateThresholdMinutes: Int,
    val notHomeWaitMinutes: Int,
    val commissionDueDays: Int,
    val noShowSuspendCount: Int,
    val noShowSuspendWindowDays: Int,
    val searchRadiusMeters: Int,
    val arrivalRadiusMeters: Int,
    val proposalTtlMinutes: Int,
) {
    /** The rules the job use cases apply, or null when no visit fee is set (booking must not start). */
    fun jobRules(): JobRules? = visitFeeFils?.let { fee ->
        JobRules(
            visitFee = Money(fee),
            commissionRate = BasisPoints(commissionBp),
            cancelCutoff = cancelCutoffMinutes.minutes,
            lateThreshold = lateThresholdMinutes.minutes,
            notHomeWait = notHomeWaitMinutes.minutes,
            commissionDue = commissionDueDays.days,
            noShowSuspendCount = noShowSuspendCount,
            noShowSuspendWindow = noShowSuspendWindowDays.days,
            arrivalRadiusMetres = arrivalRadiusMeters.toDouble(),
            proposalLifetime = proposalTtlMinutes.minutes,
        )
    }
}

/** Port: reads the current platform settings. */
interface PlatformSettingsRepository {
    /** Reads all settings in one go. */
    suspend fun load(): PlatformSettings
}
