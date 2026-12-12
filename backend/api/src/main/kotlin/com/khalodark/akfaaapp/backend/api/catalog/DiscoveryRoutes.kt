package com.khalodark.akfaaapp.backend.api.catalog

import com.khalodark.akfaaapp.backend.api.auth.ACCESS_TOKEN_AUTH
import com.khalodark.akfaaapp.backend.api.auth.requirePrincipal
import com.khalodark.akfaaapp.backend.api.http.ProblemCode
import com.khalodark.akfaaapp.backend.api.http.ProblemException
import com.khalodark.akfaaapp.backend.api.jobs.enumField
import com.khalodark.akfaaapp.backend.api.jobs.pathId
import com.khalodark.akfaaapp.backend.api.jobs.toDto
import com.khalodark.akfaaapp.backend.api.jobs.uuidField
import com.khalodark.akfaaapp.backend.application.discovery.DiscoverProviders
import com.khalodark.akfaaapp.backend.application.discovery.DiscoveryQuery
import com.khalodark.akfaaapp.backend.application.discovery.DiscoveryResult
import com.khalodark.akfaaapp.backend.application.discovery.DiscoverySort
import com.khalodark.akfaaapp.backend.application.discovery.NearbyProvider
import com.khalodark.akfaaapp.backend.application.discovery.ProfileResult
import com.khalodark.akfaaapp.backend.application.discovery.ProviderProfile
import com.khalodark.akfaaapp.backend.application.discovery.ViewProviderProfile
import com.khalodark.akfaaapp.shared.apicontract.catalog.DiscoveryResponse
import com.khalodark.akfaaapp.shared.apicontract.catalog.NearbyProviderDto
import com.khalodark.akfaaapp.shared.apicontract.catalog.ProviderProfileResponse
import com.khalodark.akfaaapp.shared.apicontract.catalog.ReviewDto
import com.khalodark.akfaaapp.shared.apicontract.catalog.WorkingHoursDto
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import io.ktor.http.Parameters
import io.ktor.server.auth.authenticate
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.route

/** The use cases behind the discovery routes. */
data class DiscoveryEndpoints(val discover: DiscoverProviders, val profile: ViewProviderProfile)

/**
 * `GET /api/v1/discovery` and `GET /api/v1/providers/{id}` (API.md §2, Catalog and discovery). The
 * search point is the job address; it is used for the query only and never stored or logged.
 */
fun Route.discoveryRoutes(endpoints: DiscoveryEndpoints) {
    route("/api/v1") {
        authenticate(ACCESS_TOKEN_AUTH) {
            get("/discovery") {
                val params = call.request.queryParameters
                val query = DiscoveryQuery(
                    point = params.point(),
                    categoryId = params.required("categoryId").uuidField("categoryId"),
                    radiusM = params["radiusM"]?.let { it.toIntOrNull() ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "radiusM is not a number") },
                    sort = params["sort"]?.enumField<DiscoverySort>("sort") ?: DiscoverySort.DISTANCE,
                )
                when (val result = endpoints.discover(call.requirePrincipal(), query)) {
                    is DiscoveryResult.Found -> call.respond(DiscoveryResponse(result.providers.map { it.toDto() }))
                    DiscoveryResult.InvalidRadius -> throw ProblemException(ProblemCode.DISCOVERY_RADIUS_INVALID)
                    DiscoveryResult.Forbidden -> throw ProblemException(ProblemCode.REQUEST_FORBIDDEN)
                }
            }
            get("/providers/{id}") {
                when (val result = endpoints.profile(call.requirePrincipal(), pathId("id"))) {
                    is ProfileResult.Found -> call.respond(result.profile.toDto())
                    ProfileResult.NotFound -> throw ProblemException(ProblemCode.NOT_FOUND)
                    ProfileResult.Forbidden -> throw ProblemException(ProblemCode.REQUEST_FORBIDDEN)
                }
            }
        }
    }
}

private fun Parameters.required(name: String): String =
    get(name) ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "$name is required")

/** The search point from `lat` and `lng`; missing or out-of-range values are malformed. */
private fun Parameters.point(): GeoPoint {
    val lat = required("lat").toDoubleOrNull()
    val lng = required("lng").toDoubleOrNull()
    return runCatching { GeoPoint(lat!!, lng!!) }.getOrNull()
        ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "lat and lng must be a valid position")
}

private fun NearbyProvider.toDto() =
    NearbyProviderDto(id.toString(), displayName, verified, yearsExperience, distanceM, ratingAvg, ratingCount, openNow)

private fun ProviderProfile.toDto() = with(provider) {
    ProviderProfileResponse(
        id = id.toString(),
        displayName = displayName,
        type = type.name,
        bio = bio,
        yearsExperience = yearsExperience,
        verified = verified,
        travelRadiusM = travelRadiusM,
        categoryIds = categoryIds.map { it.toString() },
        hours = hours.map { WorkingHoursDto(it.weekday, it.opens, it.closes) },
        ratingAvg = ratingAvg,
        ratingCount = ratingCount,
        reviews = reviews.map { ReviewDto(it.stars, it.tags, it.comment, it.at.toString()) },
        visitFee = visitFee?.toDto(),
    )
}
