package com.khalodark.akfaaapp.backend.app

import com.khalodark.akfaaapp.backend.infrastructure.persistence.ScratchDatabase
import com.khalodark.akfaaapp.backend.infrastructure.persistence.TestDatabase
import io.ktor.client.HttpClient
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.testApplication
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import kotlinx.coroutines.withTimeout
import kotlin.test.Test
import kotlin.time.Duration.Companion.seconds
import kotlin.test.assertEquals
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days

/**
 * Phase 7 acceptance through the real application module and PostgreSQL: a customer books a freelancer,
 * the visit runs to PAID with the commission in the provider's ledger, and of two simultaneous accepts
 * exactly one wins.
 */
class JobsIntegrationTest {
    private val providerPhone = "+962781234500"
    private val providerId = "00000000-0000-7000-8000-00000000b001"
    /** The Electrical category seeded by V012. */
    private val categoryId = "01938a00-0000-7000-8000-000000000005"
    private val ownerId = "00000000-0000-7000-8000-00000000a001"

    /** A freelancer who offers the seeded Electrical category, set up the way approval will leave it. */
    private fun ScratchDatabase.seedProvider() = dataSource.connection.use { connection ->
        connection.autoCommit = true // pool connections do not commit on their own
        connection.createStatement().use { statement ->
            statement.execute("INSERT INTO users (id, phone_e164) VALUES ('$ownerId', '$providerPhone')")
            statement.execute(
                "INSERT INTO providers (id, type, display_name, status, base_location, travel_radius_m) VALUES " +
                    "('$providerId', 'FREELANCER', 'Sami', 'ACTIVE', ST_SetSRID(ST_MakePoint(35.92, 31.95), 4326)::geography, 10000)",
            )
            statement.execute("INSERT INTO provider_members (provider_id, user_id, role) VALUES ('$providerId', '$ownerId', 'OWNER')")
            statement.execute("INSERT INTO provider_services (provider_id, category_id) VALUES ('$providerId', '$categoryId')")
        }
    }

    private fun jobsTest(block: suspend io.ktor.server.testing.ApplicationTestBuilder.(HttpClient) -> Unit) = TestDatabase.create().use { database ->
        testApplication {
            application { module(testAppConfig(database.settings, migrateOnStart = true)) }
            startApplication()
            database.seedProvider()
            block(this, client)
        }
    }

    @Test
    fun `a booked visit runs to paid and books the commission`() = jobsTest { client ->
        val customer = client.signIn("0791234567", "customer")
        val provider = client.signIn(providerPhone, "provider")

        val job = client.send(customer, "/api/v1/jobs", createBody()).also { assertEquals(HttpStatusCode.Created, it.status, it.bodyAsText()) }.json()
        val id = job.string("id")
        val proposal = client.get("/api/v1/jobs/$id") { auth(provider) }.json()["proposals"]!!.jsonArray.single().jsonObject.string("id")
        assertEquals(HttpStatusCode.OK, client.send(provider, "/api/v1/jobs/$id/proposals/$proposal/accept").status)

        for (type in listOf("ON_THE_WAY", "ARRIVED", "COMPLETED")) {
            val response = client.send(provider, "/api/v1/jobs/$id/events", event(type))
            assertEquals(HttpStatusCode.OK, response.status, "$type: ${response.bodyAsText()}")
        }
        assertEquals(HttpStatusCode.OK, client.send(provider, "/api/v1/jobs/$id/events", event("CASH_RECEIVED", 5_000)).status)
        val paid = client.send(customer, "/api/v1/jobs/$id/payment-confirmation").json()
        assertEquals("PAID", paid.string("status"))

        val balance = client.get("/api/v1/provider/balance") { auth(provider) }.json()
        assertEquals(-1_000, balance["balance"]!!.jsonObject["fils"]!!.jsonPrimitive.long)
        assertEquals("COMMISSION_DUE", balance["entries"]!!.jsonArray.single().jsonObject.string("type"))
    }

    @Test
    fun `a signed-in customer reads the seeded home service categories`() = jobsTest { client ->
        val customer = client.signIn("0791234567", "customer")

        val items = client.get("/api/v1/categories") { auth(customer) }.json()["items"]!!.jsonArray
        assertEquals(listOf("Fridge", "Washer", "AC", "Plumbing", "Electrical"), items.map { it.jsonObject.string("nameEn") })
    }

    @Test
    fun `a customer finds the provider nearby and opens the profile`() = jobsTest { client ->
        val customer = client.signIn("0791234567", "customer")

        val found = client.get("/api/v1/discovery?lat=31.95&lng=35.91&categoryId=$categoryId") { auth(customer) }
        assertEquals(HttpStatusCode.OK, found.status, found.bodyAsText())
        val sami = found.json()["registered"]!!.jsonArray.single().jsonObject
        assertEquals(providerId, sami.string("id"))

        val profile = client.get("/api/v1/providers/$providerId") { auth(customer) }.json()
        assertEquals("Sami", profile.string("displayName"))
        assertEquals(5_000, profile["visitFee"]!!.jsonObject["fils"]!!.jsonPrimitive.long)
    }

    @Test
    fun `two simultaneous accepts of one proposal give one success and one conflict`() = jobsTest { client ->
        val customer = client.signIn("0791234567", "customer")
        val provider = client.signIn(providerPhone, "provider")
        val id = client.send(customer, "/api/v1/jobs", createBody()).json().string("id")
        val proposal = client.get("/api/v1/jobs/$id") { auth(provider) }.json()["proposals"]!!.jsonArray.single().jsonObject.string("id")

        val statuses = coroutineScope {
            List(2) { async { client.send(provider, "/api/v1/jobs/$id/proposals/$proposal/accept").status } }.awaitAll()
        }
        assertEquals(listOf(HttpStatusCode.OK, HttpStatusCode.Conflict), statuses.sortedBy { it.value })
        val timeline = client.get("/api/v1/jobs/$id") { auth(customer) }.json()["timeline"]!!.jsonArray
        assertEquals(1, timeline.count { it.jsonObject.string("to") == "SCHEDULED" })
    }

    @Test
    fun `a connected customer hears about the accepted booking over the realtime channel`() = jobsTest { client ->
        val customer = client.signIn("0791234567", "customer")
        val provider = client.signIn(providerPhone, "provider")
        val id = client.send(customer, "/api/v1/jobs", createBody()).json().string("id")
        val proposal = client.get("/api/v1/jobs/$id") { auth(provider) }.json()["proposals"]!!.jsonArray.single().jsonObject.string("id")

        val sockets = createClient { install(io.ktor.client.plugins.websocket.WebSockets) }
        sockets.webSocket("/api/v1/realtime", request = { auth(customer) }) {
            suspend fun next() = withTimeout(5.seconds) { Json.parseToJsonElement((incoming.receive() as Frame.Text).readText()).jsonObject }
            assertEquals("ready", next().string("type"))
            assertEquals(HttpStatusCode.OK, client.send(provider, "/api/v1/jobs/$id/proposals/$proposal/accept").status)
            val update = next()
            assertEquals("job.updated", update.string("type"))
            assertEquals("SCHEDULED", update["job"]!!.jsonObject.string("status"))
        }
    }

    private fun createBody() =
        """{"providerId":"$providerId","categoryId":"$categoryId","address":"Tla' Al Ali","location":{"lat":31.99,"lng":35.86},"proposedStart":"${Clock.System.now() + 2.days}"}"""

    private fun event(type: String, amount: Long? = null) =
        """{"type":"$type","occurredAt":"${Clock.System.now()}","location":{"lat":31.99,"lng":35.86}${amount?.let { ",\"amountFils\":$it" } ?: ""}}"""

    /** Signs in through OTP with the development inbox; returns the access token and its app. */
    private suspend fun HttpClient.signIn(phone: String, app: String): Pair<String, String> {
        post("/api/v1/auth/otp/request") { header("X-App", app); json("""{"phone":"$phone","deviceId":"device-1"}""") }
        val code = post("/dev/otp-inbox") { json("""{"phone":"$phone"}""") }.json().string("code")
        val verified = post("/api/v1/auth/otp/verify") { header("X-App", app); json("""{"phone":"$phone","code":"$code","deviceId":"device-1"}""") }
        assertEquals(HttpStatusCode.OK, verified.status, verified.bodyAsText())
        return verified.json().string("accessToken") to app
    }

    private fun io.ktor.client.request.HttpRequestBuilder.auth(who: Pair<String, String>) {
        bearerAuth(who.first)
        header("X-App", who.second)
    }

    private suspend fun HttpClient.send(who: Pair<String, String>, path: String, body: String? = null): HttpResponse = post(path) {
        auth(who)
        body?.let { json(it) }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.json(body: String) {
        contentType(ContentType.Application.Json)
        setBody(body)
    }

    private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject
    private fun JsonObject.string(name: String) = this[name]!!.jsonPrimitive.content
}
