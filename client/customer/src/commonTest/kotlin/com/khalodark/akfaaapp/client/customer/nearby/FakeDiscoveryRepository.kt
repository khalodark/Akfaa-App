package com.khalodark.akfaaapp.client.customer.nearby

import com.khalodark.akfaaapp.client.data.discovery.DiscoveryRepository
import com.khalodark.akfaaapp.client.data.discovery.NearbyResult
import com.khalodark.akfaaapp.client.data.discovery.NearbySort
import com.khalodark.akfaaapp.client.data.discovery.ProfileResult
import com.khalodark.akfaaapp.client.data.discovery.Technician
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint

/** Answers searches and profile reads from queues and records what was asked. */
class FakeDiscoveryRepository(
    nearby: List<NearbyResult> = emptyList(),
    profiles: List<ProfileResult> = emptyList(),
) : DiscoveryRepository {
    private val nearbyAnswers = ArrayDeque(nearby)
    private val profileAnswers = ArrayDeque(profiles)
    val searches = mutableListOf<Triple<GeoPoint, String, NearbySort>>()
    val profileReads = mutableListOf<String>()

    override suspend fun nearby(point: GeoPoint, categoryId: String, sort: NearbySort): NearbyResult {
        searches += Triple(point, categoryId, sort)
        return nearbyAnswers.removeFirst()
    }

    override suspend fun profile(id: String): ProfileResult {
        profileReads += id
        return profileAnswers.removeFirst()
    }
}

/** A technician for tests; only what a test cares about needs to be given. */
fun technician(
    id: String = "p-1",
    name: String = "Khaled Nasser",
    distanceM: Int = 1_200,
    rating: Double? = 4.8,
    count: Int = 126,
    open: Boolean = true,
    verified: Boolean = true,
) = Technician(id, name, verified, yearsExperience = 9, distanceM = distanceM, ratingAvg = rating, ratingCount = count, openNow = open)
