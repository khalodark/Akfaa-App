package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.settings.PlatformSettings
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.long
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone
import org.jetbrains.exposed.v1.jdbc.Database
import org.jetbrains.exposed.v1.jdbc.selectAll
import org.jetbrains.exposed.v1.jdbc.transactions.suspendTransaction
import org.jetbrains.exposed.v1.json.jsonb
import kotlinx.serialization.json.Json

/** Exposed mapping of `platform_settings` (V001): one JSON value per key. */
internal object PlatformSettingsTable : Table("platform_settings") {
    val key = text("key")
    val value = jsonb<JsonElement>("value", Json)
    val updatedBy = uuid("updated_by").nullable()
    val updatedAt = timestampWithTimeZone("updated_at")

    override val primaryKey = PrimaryKey(key)
}

class ExposedPlatformSettingsRepository(private val database: Database) : PlatformSettingsRepository {

    override suspend fun load(): PlatformSettings = suspendTransaction(db = database) {
        val values = PlatformSettingsTable.selectAll()
            .associate { it[PlatformSettingsTable.key] to it[PlatformSettingsTable.value] }
        fun number(key: String): Long = (values[key] as? JsonPrimitive)?.long
            ?: error("Platform setting '$key' is missing. Migrations V002 and V008 seed it.")

        PlatformSettings(
            visitFeeFils = (values[VISIT_FEE_FILS] as? JsonPrimitive)?.long,
            commissionBp = number("commission_bp").toInt(),
            cancelCutoffMinutes = number("cancel_cutoff_min").toInt(),
            lateThresholdMinutes = number("late_threshold_min").toInt(),
            notHomeWaitMinutes = number("not_home_wait_min").toInt(),
            commissionDueDays = number("commission_due_days").toInt(),
            noShowSuspendCount = number("no_show_suspend_count").toInt(),
            noShowSuspendWindowDays = number("no_show_suspend_window_days").toInt(),
            searchRadiusMeters = number("search_radius_m").toInt(),
            arrivalRadiusMeters = number("arrival_radius_m").toInt(),
            proposalTtlMinutes = number("proposal_ttl_min").toInt(),
        )
    }

    private companion object {
        const val VISIT_FEE_FILS = "visit_fee_fils"
    }
}
