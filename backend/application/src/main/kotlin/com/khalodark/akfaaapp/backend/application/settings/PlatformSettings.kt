package com.khalodark.akfaaapp.backend.application.settings

/**
 * Admin-controlled platform rules (DATABASE.md `platform_settings`, REQUIREMENTS.md §6–7).
 * Money is in fils, rates in basis points.
 *
 * @property visitFeeFils the platform-wide visit fee. Null until an admin sets it: there is no
 *   approved default amount, and booking must refuse to start without one.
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
)

/** Port: reads the current platform settings. */
interface PlatformSettingsRepository {
    suspend fun load(): PlatformSettings
}
