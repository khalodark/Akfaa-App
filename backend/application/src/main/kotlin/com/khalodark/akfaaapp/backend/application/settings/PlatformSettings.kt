package com.khalodark.akfaaapp.backend.application.settings

/**
 * Admin-controlled platform rules (DATABASE.md `platform_settings`, REQUIREMENTS.md §6–7).
 * Money is in fils, rates in basis points.
 *
 * @property visitFeeFils the platform-wide visit fee (default 5 JOD = 5000 fils, V003). Null only if
 *   the setting was removed; booking must refuse to start without one.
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
    /** Reads all settings in one go. */
    suspend fun load(): PlatformSettings
}
