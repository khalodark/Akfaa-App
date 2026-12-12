package com.khalodark.akfaaapp.backend.api.catalog

import com.khalodark.akfaaapp.backend.api.auth.JwtAccessTokens
import com.khalodark.akfaaapp.backend.api.auth.JwtKeys
import com.khalodark.akfaaapp.backend.api.auth.installAccessTokenAuthentication
import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.api.http.installRequestIds
import com.khalodark.akfaaapp.backend.application.catalog.ListServiceCategories
import com.khalodark.akfaaapp.backend.application.catalog.ServiceCategory
import com.khalodark.akfaaapp.backend.application.catalog.ServiceCategoryRepository
import com.khalodark.akfaaapp.backend.application.jobs.JobWorld
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.days
import kotlin.uuid.Uuid

/** `GET /api/v1/categories`: any signed-in app user reads the catalog with both names. */
class CatalogRoutesTest {
    private val world = JobWorld()
    private val jwt = JwtAccessTokens(JwtKeys.generate("test"), 3650.days)
    private val fridge = ServiceCategory(Uuid.parse("01938a00-0000-7000-8000-000000000001"), "ثلاجات", "Fridge", "fridge")
    private val catalog = ListServiceCategories(object : ServiceCategoryRepository {
        override suspend fun offered() = listOf(fridge)
    })

    private fun routesTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            installRequestIds()
            installProblemDetails()
            installJson()
            installAccessTokenAuthentication(jwt, world.clock)
            routing { catalogRoutes(catalog) }
        }
        block()
    }

    @Test
    fun `a signed-in customer reads the categories with Arabic and English names`() = routesTest {
        val response = client.get("/api/v1/categories") {
            bearerAuth(jwt.issue(world.customer, world.clock.now()).value)
            header("X-App", "customer")
        }

        assertEquals(HttpStatusCode.OK, response.status)
        val item = Json.parseToJsonElement(response.bodyAsText()).jsonObject["items"]!!.jsonArray.single().jsonObject
        assertEquals(
            mapOf("id" to fridge.id.toString(), "nameAr" to "ثلاجات", "nameEn" to "Fridge", "iconKey" to "fridge"),
            item.mapValues { it.value.jsonPrimitive.content },
        )
    }

    @Test
    fun `without a token the catalog is refused`() = routesTest {
        val response = client.get("/api/v1/categories") { header("X-App", "customer") }

        assertEquals(HttpStatusCode.Unauthorized, response.status)
    }
}
