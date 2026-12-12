package com.khalodark.akfaaapp.backend.application.discovery

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import com.khalodark.akfaaapp.backend.application.time.Clock
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * A registered provider in search results. Only the distance is shared, never the provider's base
 * location. [ratingAvg] is null until someone rates them; [openNow] follows their working hours in Jordan.
 */
data class NearbyProvider(
    val id: Uuid,
    val displayName: String,
    val verified: Boolean,
    val yearsExperience: Int?,
    val distanceM: Int,
    val ratingAvg: Double?,
    val ratingCount: Int,
    val openNow: Boolean,
)

/** Where and when to search: active providers offering [categoryId] within [radiusM] who also travel that far. */
data class SearchArea(val point: GeoPoint, val categoryId: Uuid, val radiusM: Int, val now: Instant)

/** Port: the spatial search over registered providers. */
interface ProviderSearch {
    /** The matching providers, in any order. */
    suspend fun nearby(area: SearchArea): List<NearbyProvider>
}

/** The result orders the customer can choose (REQUIREMENTS.md §4.3). */
enum class DiscoverySort { DISTANCE, RATING, OPEN_NOW }

/** A customer's search; a null [radiusM] uses the platform search radius (10 km by default). */
data class DiscoveryQuery(val point: GeoPoint, val categoryId: Uuid, val radiusM: Int?, val sort: DiscoverySort)

/** The answer to a search. */
sealed interface DiscoveryResult {
    data class Found(val providers: List<NearbyProvider>) : DiscoveryResult
    data object InvalidRadius : DiscoveryResult

    /** Only the customer app searches for providers. */
    data object Forbidden : DiscoveryResult
}

/** Finds registered providers near the job address and orders them as asked (`GET /discovery`). */
class DiscoverProviders(
    private val search: ProviderSearch,
    private val settings: PlatformSettingsRepository,
    private val clock: Clock,
) {
    suspend operator fun invoke(caller: Principal, query: DiscoveryQuery): DiscoveryResult {
        if (caller.app != ClientApp.CUSTOMER) return DiscoveryResult.Forbidden
        val radius = query.radiusM ?: settings.load().searchRadiusMeters
        if (radius !in 1..MAX_RADIUS_M) return DiscoveryResult.InvalidRadius
        val found = search.nearby(SearchArea(query.point, query.categoryId, radius, clock.now()))
        return DiscoveryResult.Found(found.sortedWith(order(query.sort)))
    }

    /** Distance always breaks ties, so equal providers keep a stable, sensible order. */
    private fun order(sort: DiscoverySort): Comparator<NearbyProvider> {
        val nearest = compareBy<NearbyProvider> { it.distanceM }
        return when (sort) {
            DiscoverySort.DISTANCE -> nearest
            DiscoverySort.RATING -> compareByDescending<NearbyProvider> { it.ratingAvg ?: UNRATED }.then(nearest)
            DiscoverySort.OPEN_NOW -> compareByDescending<NearbyProvider> { it.openNow }.then(nearest)
        }
    }

    companion object {
        /** The widest search a customer may ask for (proposed default, to confirm). */
        const val MAX_RADIUS_M = 50_000
        private const val UNRATED = -1.0
    }
}
