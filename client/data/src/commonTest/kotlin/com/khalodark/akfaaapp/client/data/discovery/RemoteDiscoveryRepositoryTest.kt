package com.khalodark.akfaaapp.client.data.discovery

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.network.SessionStore
import com.khalodark.akfaaapp.client.data.auth.InMemorySecureStore
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.money.Money
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

class RemoteDiscoveryRepositoryTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): RemoteDiscoveryRepository {
        val api = ApiClient(ApiConfig("http://backend.test/", "customer"), SessionStore(InMemorySecureStore()), MockEngine { requests += it; handler(it) })
        return RemoteDiscoveryRepository(api)
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private val khaled = """{"id":"p-1","displayName":"Khaled Nasser","verified":true,"yearsExperience":9,"distanceM":1200,"ratingAvg":4.8,"ratingCount":126,"openNow":true}"""

    @Test
    fun `nearby providers are searched around the point for the service and order`() = runTest {
        val repository = repository { json("""{"registered":[$khaled]}""") }

        val result = repository.nearby(GeoPoint(31.95, 35.91), categoryId = "c-2", sort = NearbySort.RATING)

        assertEquals(NearbyResult.Loaded(listOf(Technician("p-1", "Khaled Nasser", true, 9, 1_200, 4.8, 126, true))), result)
        val url = requests.single().url
        assertEquals("/api/v1/discovery", url.encodedPath)
        assertEquals("31.95", url.parameters["lat"])
        assertEquals("35.91", url.parameters["lng"])
        assertEquals("c-2", url.parameters["categoryId"])
        assertEquals("RATING", url.parameters["sort"])
    }

    @Test
    fun `a failed search says whether it was the connection`() = runTest {
        assertEquals(NearbyResult.Failed(DiscoveryError.NoConnection), repository { throw IOException("offline") }.nearby(GeoPoint(31.95, 35.91), "c-2", NearbySort.DISTANCE))
        assertEquals(
            NearbyResult.Failed(DiscoveryError.Unavailable),
            repository { json("""{"type":"about:blank","title":"x","status":500,"code":"internal.unexpected"}""", HttpStatusCode.InternalServerError) }
                .nearby(GeoPoint(31.95, 35.91), "c-2", NearbySort.DISTANCE),
        )
    }

    @Test
    fun `a profile is read with its hours and reviews and the visit fee`() = runTest {
        val repository = repository {
            json(
                """{"id":"p-1","displayName":"Khaled Nasser","type":"FREELANCER","bio":"Washers.","yearsExperience":9,"verified":true,
                "travelRadiusM":10000,"categoryIds":["c-2"],"hours":[{"weekday":6,"opens":"09:00","closes":"18:00"}],
                "ratingAvg":4.8,"ratingCount":126,"reviews":[{"stars":5,"tags":[],"comment":"Great","at":"2026-12-01T10:00:00Z"}],
                "visitFee":{"fils":5000}}""",
            )
        }

        val result = repository.profile("p-1")

        assertEquals("/api/v1/providers/p-1", requests.single().url.encodedPath)
        assertEquals(
            ProfileResult.Loaded(
                TechnicianProfile(
                    id = "p-1", displayName = "Khaled Nasser", bio = "Washers.", yearsExperience = 9, verified = true,
                    travelRadiusM = 10_000, categoryIds = listOf("c-2"), hours = listOf(OpeningHours(6, "09:00", "18:00")),
                    ratingAvg = 4.8, ratingCount = 126, reviews = listOf(TechnicianReview(5, "Great", Instant.parse("2026-12-01T10:00:00Z"))),
                    visitFee = Money(5_000),
                ),
            ),
            result,
        )
    }

    @Test
    fun `a provider who is gone is reported as not found`() = runTest {
        val repository = repository { json("""{"type":"about:blank","title":"x","status":404,"code":"request.not_found"}""", HttpStatusCode.NotFound) }

        assertEquals(ProfileResult.NotFound, repository.profile("p-9"))
    }
}
