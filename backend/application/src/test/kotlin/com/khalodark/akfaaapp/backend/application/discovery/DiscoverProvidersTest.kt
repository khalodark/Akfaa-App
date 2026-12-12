package com.khalodark.akfaaapp.backend.application.discovery

import com.khalodark.akfaaapp.backend.application.jobs.JobWorld
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import com.khalodark.akfaaapp.backend.application.time.MutableClock
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlin.uuid.Uuid

class DiscoverProvidersTest {
    private val clock = MutableClock(Instant.parse("2026-12-14T09:00:00Z"))
    private val home = GeoPoint(31.95, 35.91)
    private val washer = Uuid.parse("01938a00-0000-7000-8000-000000000002")

    private fun provider(name: String, distance: Int, rating: Double? = null, count: Int = 0, open: Boolean = false) =
        NearbyProvider(Uuid.generateV7(), name, verified = false, yearsExperience = null, distanceM = distance, ratingAvg = rating, ratingCount = count, openNow = open)

    private val near = provider("Near", 800, rating = 4.2, count = 10)
    private val mid = provider("Mid", 2_000, rating = 4.8, count = 126, open = true)
    private val far = provider("Far", 5_000, open = true)
    private val unratedNear = provider("Unrated", 1_000)

    /** Records what was asked and answers with a fixed set, in no particular order. */
    private inner class FakeSearch : ProviderSearch {
        val asked = mutableListOf<SearchArea>()
        override suspend fun nearby(area: SearchArea): List<NearbyProvider> {
            asked += area
            return listOf(far, unratedNear, mid, near)
        }
    }

    private val search = FakeSearch()
    private val settings = object : PlatformSettingsRepository {
        override suspend fun load() = JobWorld.DEFAULT_SETTINGS
    }
    private val discover = DiscoverProviders(search, settings, clock)
    private val world = JobWorld()
    private val customer = world.customer

    @Test
    fun `the default search uses the platform radius and lists the nearest first`() = runTest {
        val result = discover(customer, DiscoveryQuery(home, washer, radiusM = null, sort = DiscoverySort.DISTANCE))

        assertEquals(DiscoveryResult.Found(listOf(near, unratedNear, mid, far)), result)
        assertEquals(listOf(SearchArea(home, washer, 10_000, clock.now())), search.asked)
    }

    @Test
    fun `sorting by rating puts the best rated first and unrated providers last`() = runTest {
        val result = discover(customer, DiscoveryQuery(home, washer, radiusM = null, sort = DiscoverySort.RATING))

        assertEquals(DiscoveryResult.Found(listOf(mid, near, unratedNear, far)), result)
    }

    @Test
    fun `sorting by open now puts open providers first, nearest first within each group`() = runTest {
        val result = discover(customer, DiscoveryQuery(home, washer, radiusM = null, sort = DiscoverySort.OPEN_NOW))

        assertEquals(DiscoveryResult.Found(listOf(mid, far, near, unratedNear)), result)
    }

    @Test
    fun `the customer can widen the radius up to 50 km`() = runTest {
        discover(customer, DiscoveryQuery(home, washer, radiusM = 50_000, sort = DiscoverySort.DISTANCE))

        assertEquals(50_000, search.asked.single().radiusM)
    }

    @Test
    fun `a radius outside 1 m to 50 km is refused without searching`() = runTest {
        assertEquals(DiscoveryResult.InvalidRadius, discover(customer, DiscoveryQuery(home, washer, radiusM = 50_001, sort = DiscoverySort.DISTANCE)))
        assertEquals(DiscoveryResult.InvalidRadius, discover(customer, DiscoveryQuery(home, washer, radiusM = 0, sort = DiscoverySort.DISTANCE)))
        assertEquals(emptyList(), search.asked)
    }

    @Test
    fun `only the customer app searches for providers`() = runTest {
        val query = DiscoveryQuery(home, washer, radiusM = null, sort = DiscoverySort.DISTANCE)

        assertEquals(DiscoveryResult.Forbidden, discover(world.freelancerOwner, query))
        assertEquals(DiscoveryResult.Forbidden, discover(world.admin, query))
        assertEquals(emptyList(), search.asked)
    }
}
