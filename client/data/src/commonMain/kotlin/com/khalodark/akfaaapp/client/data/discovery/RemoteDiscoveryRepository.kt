package com.khalodark.akfaaapp.client.data.discovery

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiProblemException
import com.khalodark.akfaaapp.shared.apicontract.catalog.DiscoveryResponse
import com.khalodark.akfaaapp.shared.apicontract.catalog.ProviderProfileResponse
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.money.Money
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import kotlinx.coroutines.CancellationException
import kotlin.time.Instant

/** [DiscoveryRepository] over the backend. Results are not cached: they depend on time and place. */
class RemoteDiscoveryRepository(private val api: ApiClient) : DiscoveryRepository {

    override suspend fun nearby(point: GeoPoint, categoryId: String, sort: NearbySort): NearbyResult = try {
        val response = api.http.get("api/v1/discovery") {
            parameter("lat", point.latitude)
            parameter("lng", point.longitude)
            parameter("categoryId", categoryId)
            parameter("sort", sort.name)
        }.body<DiscoveryResponse>()
        NearbyResult.Loaded(
            response.registered.map {
                Technician(it.id, it.displayName, it.verified, it.yearsExperience, it.distanceM, it.ratingAvg, it.ratingCount, it.openNow)
            },
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        NearbyResult.Failed(failure.toError())
    }

    override suspend fun profile(id: String): ProfileResult = try {
        ProfileResult.Loaded(api.http.get("api/v1/providers/$id").body<ProviderProfileResponse>().toProfile())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        if (failure is ApiProblemException && failure.problem.status == NOT_FOUND) ProfileResult.NotFound else ProfileResult.Failed(failure.toError())
    }

    private fun Exception.toError() = if (this is ApiProblemException) DiscoveryError.Unavailable else DiscoveryError.NoConnection

    private fun ProviderProfileResponse.toProfile() = TechnicianProfile(
        id = id,
        displayName = displayName,
        bio = bio,
        yearsExperience = yearsExperience,
        verified = verified,
        travelRadiusM = travelRadiusM,
        categoryIds = categoryIds,
        hours = hours.map { OpeningHours(it.weekday, it.opens, it.closes) },
        ratingAvg = ratingAvg,
        ratingCount = ratingCount,
        reviews = reviews.map { TechnicianReview(it.stars, it.comment, Instant.parse(it.at)) },
        visitFee = visitFee?.let { Money(it.fils) },
    )

    private companion object {
        const val NOT_FOUND = 404
    }
}
