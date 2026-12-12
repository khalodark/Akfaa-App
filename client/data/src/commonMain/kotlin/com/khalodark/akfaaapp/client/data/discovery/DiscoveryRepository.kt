package com.khalodark.akfaaapp.client.data.discovery

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant

/** A registered technician near the customer. Only the distance is known, never their location. */
data class Technician(
    val id: String,
    val name: String,
    val verified: Boolean,
    val yearsExperience: Int?,
    val distanceM: Int,
    val ratingAvg: Double?,
    val ratingCount: Int,
    val openNow: Boolean,
)

/** The orders the backend can sort by (REQUIREMENTS.md §4.3). */
enum class NearbySort { DISTANCE, RATING, OPEN_NOW }

/** Why a discovery call failed, for the message the customer sees. */
enum class DiscoveryError { NoConnection, Unavailable }

/** The answer to a nearby search. */
sealed interface NearbyResult {
    data class Loaded(val technicians: List<Technician>) : NearbyResult
    data class Failed(val error: DiscoveryError) : NearbyResult
}

/** Weekly opening hours on one ISO weekday (1 = Monday), "HH:mm" in Jordan time. */
data class OpeningHours(val weekday: Int, val opens: String, val closes: String)

/** One app rating as customers see it. */
data class TechnicianReview(val stars: Int, val comment: String?, val at: Instant)

/** A technician's public profile with the platform visit fee. */
data class TechnicianProfile(
    val id: String,
    val displayName: String,
    val bio: String?,
    val yearsExperience: Int?,
    val verified: Boolean,
    val travelRadiusM: Int?,
    val categoryIds: List<String>,
    val hours: List<OpeningHours>,
    val ratingAvg: Double?,
    val ratingCount: Int,
    val reviews: List<TechnicianReview>,
    val visitFee: Money?,
)

/** The answer to a profile request. */
sealed interface ProfileResult {
    data class Loaded(val profile: TechnicianProfile) : ProfileResult
    data object NotFound : ProfileResult
    data class Failed(val error: DiscoveryError) : ProfileResult
}

/** Finds technicians near the customer and reads their profiles. */
interface DiscoveryRepository {
    /** Technicians offering [categoryId] around [point], within the platform search radius. */
    suspend fun nearby(point: GeoPoint, categoryId: String, sort: NearbySort): NearbyResult

    /** A technician's public profile. */
    suspend fun profile(id: String): ProfileResult
}
