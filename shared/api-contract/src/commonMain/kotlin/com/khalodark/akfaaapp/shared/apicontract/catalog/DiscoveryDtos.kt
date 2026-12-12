package com.khalodark.akfaaapp.shared.apicontract.catalog

import com.khalodark.akfaaapp.shared.apicontract.jobs.MoneyDto
import kotlinx.serialization.Serializable

/** A registered provider in search results. Only the distance is shared, never their location. */
@Serializable
data class NearbyProviderDto(
    val id: String,
    val displayName: String,
    val verified: Boolean,
    val yearsExperience: Int?,
    val distanceM: Int,
    val ratingAvg: Double?,
    val ratingCount: Int,
    val openNow: Boolean,
)

/** `GET /discovery`: registered providers, ordered as asked. Google listings are added later as a separate field. */
@Serializable
data class DiscoveryResponse(val registered: List<NearbyProviderDto>)

/** Opening hours on one ISO weekday (1 = Monday), "HH:mm" in Jordan time. */
@Serializable
data class WorkingHoursDto(val weekday: Int, val opens: String, val closes: String)

/** One app rating, without the rater's identity. */
@Serializable
data class ReviewDto(val stars: Int, val tags: List<String>, val comment: String?, val at: String)

/** `GET /providers/{id}`: what customers see of a live provider, plus the platform visit fee. */
@Serializable
data class ProviderProfileResponse(
    val id: String,
    val displayName: String,
    val type: String,
    val bio: String?,
    val yearsExperience: Int?,
    val verified: Boolean,
    val travelRadiusM: Int?,
    val categoryIds: List<String>,
    val hours: List<WorkingHoursDto>,
    val ratingAvg: Double?,
    val ratingCount: Int,
    val reviews: List<ReviewDto>,
    val visitFee: MoneyDto?,
)
