package com.khalodark.akfaaapp.backend.api.catalog

import com.khalodark.akfaaapp.backend.api.auth.JwtAccessTokens
import com.khalodark.akfaaapp.backend.api.auth.JwtKeys
import com.khalodark.akfaaapp.backend.api.auth.installAccessTokenAuthentication
import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.api.http.installRequestIds
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.discovery.DiscoverProviders
import com.khalodark.akfaaapp.backend.application.discovery.NearbyProvider
import com.khalodark.akfaaapp.backend.application.discovery.ProviderSearch
import com.khalodark.akfaaapp.backend.application.discovery.PublicProvider
import com.khalodark.akfaaapp.backend.application.discovery.PublicProviders
import com.khalodark.akfaaapp.backend.application.discovery.Review
import com.khalodark.akfaaapp.backend.application.discovery.SearchArea
import com.khalodark.akfaaapp.backend.application.discovery.ViewProviderProfile
import com.khalodark.akfaaapp.backend.application.discovery.WorkingHours
import com.khalodark.akfaaapp.backend.application.jobs.JobWorld
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import com.khalodark.akfaaapp.backend.application.settings.PlatformSettingsRepository
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** `GET /api/v1/discovery` and `GET /api/v1/providers/{id}` over in-memory ports. */
class DiscoveryRoutesTest {
    private val world = JobWorld()
    private val jwt = JwtAccessTokens(JwtKeys.generate("test"), 3650.days)
    private val washer = "01938a00-0000-7000-8000-000000000002"
    private val khaledId = Uuid.generateV7()
    private val asked = mutableListOf<SearchArea>()

    private val search = object : ProviderSearch {
        override suspend fun nearby(area: SearchArea): List<NearbyProvider> {
            asked += area
            return listOf(NearbyProvider(khaledId, "Khaled Nasser", verified = true, yearsExperience = 9, distanceM = 1_200, ratingAvg = 4.8, ratingCount = 126, openNow = true))
        }
    }
    private val profiles = object : PublicProviders {
        override suspend fun find(id: Uuid) = if (id != khaledId) null else PublicProvider(
            id = khaledId, displayName = "Khaled Nasser", type = ProviderType.FREELANCER, bio = "Washers.", yearsExperience = 9,
            verified = true, travelRadiusM = 10_000, categoryIds = listOf(Uuid.parse(washer)),
            hours = listOf(WorkingHours(6, "09:00", "18:00")), ratingAvg = 4.8, ratingCount = 126,
            reviews = listOf(Review(5, listOf("on_time"), "Great", Instant.parse("2026-12-01T10:00:00Z"))),
        )
    }
    private val settings = object : PlatformSettingsRepository {
        override suspend fun load() = JobWorld.DEFAULT_SETTINGS
    }
    private val endpoints = DiscoveryEndpoints(DiscoverProviders(search, settings, world.clock), ViewProviderProfile(profiles, settings))

    private fun routesTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            installRequestIds()
            installProblemDetails()
            installJson()
            installAccessTokenAuthentication(jwt, world.clock)
            routing { discoveryRoutes(endpoints) }
        }
        block()
    }

    private suspend fun ApplicationTestBuilder.get(path: String, who: Principal = world.customer): HttpResponse = client.get(path) {
        bearerAuth(jwt.issue(who, world.clock.now()).value)
        header("X-App", who.app.name.lowercase())
    }

    private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject

    @Test
    fun `a customer finds providers near a point with distance and rating`() = routesTest {
        val response = get("/api/v1/discovery?lat=31.95&lng=35.91&categoryId=$washer&sort=RATING&radiusM=20000")

        assertEquals(HttpStatusCode.OK, response.status, response.bodyAsText())
        val first = response.json()["registered"]!!.jsonArray.single().jsonObject
        assertEquals("Khaled Nasser", first["displayName"]!!.jsonPrimitive.content)
        assertEquals(1_200, first["distanceM"]!!.jsonPrimitive.int)
        assertEquals("4.8", first["ratingAvg"]!!.jsonPrimitive.content)
        assertEquals(true, first["openNow"]!!.jsonPrimitive.content.toBoolean())
        assertEquals(20_000, asked.single().radiusM)
    }

    @Test
    fun `sort and radius are optional`() = routesTest {
        assertEquals(HttpStatusCode.OK, get("/api/v1/discovery?lat=31.95&lng=35.91&categoryId=$washer").status)
        assertEquals(10_000, asked.single().radiusM)
    }

    @Test
    fun `a missing or bad query is malformed and a radius over 50 km is refused`() = routesTest {
        assertEquals(HttpStatusCode.BadRequest, get("/api/v1/discovery?lat=31.95&categoryId=$washer").status)
        assertEquals(HttpStatusCode.BadRequest, get("/api/v1/discovery?lat=95&lng=35.91&categoryId=$washer").status)
        assertEquals(HttpStatusCode.BadRequest, get("/api/v1/discovery?lat=31.95&lng=35.91&categoryId=nope").status)
        assertEquals(HttpStatusCode.BadRequest, get("/api/v1/discovery?lat=31.95&lng=35.91&categoryId=$washer&sort=PRICE").status)
        val tooWide = get("/api/v1/discovery?lat=31.95&lng=35.91&categoryId=$washer&radiusM=60000")
        assertEquals(HttpStatusCode.UnprocessableEntity, tooWide.status)
        assertEquals("discovery.radius_invalid", tooWide.json()["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the provider app cannot search or read profiles here`() = routesTest {
        assertEquals(HttpStatusCode.Forbidden, get("/api/v1/discovery?lat=31.95&lng=35.91&categoryId=$washer", world.freelancerOwner).status)
        assertEquals(HttpStatusCode.Forbidden, get("/api/v1/providers/$khaledId", world.freelancerOwner).status)
    }

    @Test
    fun `a customer reads a provider's public profile with the visit fee`() = routesTest {
        val profile = get("/api/v1/providers/$khaledId").json()

        assertEquals("Khaled Nasser", profile["displayName"]!!.jsonPrimitive.content)
        assertEquals("FREELANCER", profile["type"]!!.jsonPrimitive.content)
        assertEquals(5_000, profile["visitFee"]!!.jsonObject["fils"]!!.jsonPrimitive.long)
        assertEquals(washer, profile["categoryIds"]!!.jsonArray.single().jsonPrimitive.content)
        assertEquals("09:00", profile["hours"]!!.jsonArray.single().jsonObject["opens"]!!.jsonPrimitive.content)
        assertEquals("Great", profile["reviews"]!!.jsonArray.single().jsonObject["comment"]!!.jsonPrimitive.content)
    }

    @Test
    fun `an unknown provider is not found`() = routesTest {
        assertEquals(HttpStatusCode.NotFound, get("/api/v1/providers/${Uuid.generateV7()}").status)
    }
}
