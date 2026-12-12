package com.khalodark.akfaaapp.backend.application.discovery

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Opening hours on one weekday (ISO: 1 = Monday … 7 = Sunday), as "HH:mm" in Jordan time. */
data class WorkingHours(val weekday: Int, val opens: String, val closes: String)

/** One app rating of the provider, without the rater's identity. */
data class Review(val stars: Int, val tags: List<String>, val comment: String?, val at: Instant)

/**
 * What customers may see of a live provider (REQUIREMENTS.md §4.4). No phone number (that comes with a
 * scheduled job) and no base location (only distances are shared).
 */
data class PublicProvider(
    val id: Uuid,
    val displayName: String,
    val type: ProviderType,
    val bio: String?,
    val yearsExperience: Int?,
    val verified: Boolean,
    val travelRadiusM: Int?,
    val categoryIds: List<Uuid>,
    val hours: List<WorkingHours>,
    val ratingAvg: Double?,
    val ratingCount: Int,
    val reviews: List<Review>,
)

/** Port: public provider profiles. */
interface PublicProviders {
    /** The provider if they are live (active, not deleted), with their latest reviews; otherwise null. */
    suspend fun find(id: Uuid): PublicProvider?
}

/** A profile as the customer app shows it: the provider plus the platform visit fee they charge. */
data class ProviderProfile(val provider: PublicProvider, val visitFee: Money?)

/** The answer to a profile request. */
sealed interface ProfileResult {
    data class Found(val profile: ProviderProfile) : ProfileResult

    /** Unknown, or not live: both look the same to the caller. */
    data object NotFound : ProfileResult

    /** Only the customer app reads provider profiles here; admins have their own endpoints. */
    data object Forbidden : ProfileResult
}

/** `GET /providers/{id}`: a live provider's public profile for a customer. */
class ViewProviderProfile(private val providers: PublicProviders, private val settings: PlatformSettingsRepository) {
    suspend operator fun invoke(caller: Principal, id: Uuid): ProfileResult {
        if (caller.app != ClientApp.CUSTOMER) return ProfileResult.Forbidden
        val provider = providers.find(id) ?: return ProfileResult.NotFound
        return ProfileResult.Found(ProviderProfile(provider, settings.load().visitFeeFils?.let(::Money)))
    }
}
