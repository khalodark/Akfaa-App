package com.khalodark.akfaaapp.client.data.booking

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.network.SessionStore
import com.khalodark.akfaaapp.client.data.auth.InMemorySecureStore
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.test.runTest
import kotlinx.io.IOException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant
import kotlin.uuid.Uuid

class RemoteBookingRepositoryTest {
    private val requests = mutableListOf<HttpRequestData>()

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): RemoteBookingRepository {
        val api = ApiClient(ApiConfig("http://backend.test/", "customer"), SessionStore(InMemorySecureStore()), MockEngine { requests += it; handler(it) })
        return RemoteBookingRepository(api)
    }

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.problem(code: String, status: HttpStatusCode) =
        json("""{"type":"about:blank","title":"x","status":${status.value},"code":"$code"}""", status)

    private val job = """{"id":"j-1","code":"FX-2041","status":"REQUESTED","customerId":"u-1","providerId":"p-1","categoryId":"c-2",
        "address":"Al-Salam St. 12","description":"Not draining","discount":{"fils":0},"owedFee":{"fils":0},"version":1}"""

    private val visit = NewVisit("p-1", "c-2", "Al-Salam St. 12", GeoPoint(31.95, 35.91), Instant.parse("2026-12-14T09:00:00Z"), "Not draining")

    @Test
    fun `a visit request is sent once with the key the caller keeps for retries`() = runTest {
        val repository = repository { json(job, HttpStatusCode.Created) }
        val key = Uuid.random().toString()

        assertEquals(BookingResult.Done("j-1"), repository.request(visit, key))

        val sent = requests.single()
        assertEquals(HttpMethod.Post, sent.method)
        assertEquals("/api/v1/jobs", sent.url.encodedPath)
        assertEquals(key, sent.headers["Idempotency-Key"])
        val body = Json.parseToJsonElement((sent.body as TextContent).text).jsonObject
        assertEquals("p-1", body["providerId"]!!.jsonPrimitive.content)
        assertEquals("2026-12-14T09:00:00Z", body["proposedStart"]!!.jsonPrimitive.content)
        assertEquals("31.95", body["location"]!!.jsonObject["lat"]!!.jsonPrimitive.content)
    }

    @Test
    fun `booking rules come back as errors the screen can explain`() = runTest {
        suspend fun answer(code: String) = repository { problem(code, HttpStatusCode.UnprocessableEntity) }.request(visit, Uuid.random().toString())

        assertEquals(BookingResult.Failed(BookingError.TooSoon), answer("job.proposal_too_soon"))
        assertEquals(BookingResult.Failed(BookingError.ProviderUnavailable), answer("job.provider_unavailable"))
        assertEquals(BookingResult.Failed(BookingError.ProviderUnavailable), answer("job.category_not_offered"))
        assertEquals(BookingResult.Failed(BookingError.CancelWindowClosed), answer("job.cancel_window_closed"))
        assertEquals(BookingResult.Failed(BookingError.Changed), answer("job.invalid_transition"))
        assertEquals(BookingResult.Failed(BookingError.Unavailable), answer("job.booking_closed"))
        assertEquals(BookingResult.Failed(BookingError.NoConnection), repository { throw IOException("offline") }.request(visit, "k"))
    }

    @Test
    fun `the job detail is read with proposals and quotes and the timeline`() = runTest {
        val repository = repository {
            json(
                """{"job":${job.replace("\"version\":1", "\"visitFee\":{\"fils\":5000},\"amountDue\":{\"fils\":12000},\"scheduledStart\":\"2026-12-14T09:00:00Z\",\"version\":1")},
                "viewerRole":"CUSTOMER",
                "proposals":[{"id":"pr-1","round":2,"proposedBy":"PROVIDER","proposedStart":"2026-12-15T10:00:00Z","status":"PENDING","expiresAt":"2026-12-13T10:00:00Z"}],
                "quotes":[{"id":"q-1","version":1,"amount":{"fils":7000},"description":"Drain pump","status":"PENDING"}],
                "timeline":[{"to":"REQUESTED","actor":"CUSTOMER","occurredAt":"2026-12-12T08:00:00Z"},{"from":"REQUESTED","to":"SOMETHING_NEW","actor":"SYSTEM","occurredAt":"2026-12-12T09:00:00Z"}]}""",
            )
        }

        val detail = (repository.detail("j-1") as BookingResult.Done).value

        assertEquals("/api/v1/jobs/j-1", requests.single().url.encodedPath)
        assertEquals(JobStatus.REQUESTED, detail.status)
        assertEquals("FX-2041", detail.code)
        assertEquals("p-1", detail.providerId)
        assertEquals("Al-Salam St. 12", detail.address)
        assertEquals(Money(5_000), detail.visitFee)
        assertEquals(Money(12_000), detail.amountDue)
        assertEquals(listOf(Proposal("pr-1", Party.PROVIDER, Instant.parse("2026-12-15T10:00:00Z"), pending = true)), detail.proposals)
        assertEquals(listOf(Quote("q-1", Money(7_000), "Drain pump", pending = true)), detail.quotes)
        assertEquals(listOf(TimelineStep(JobStatus.REQUESTED, Instant.parse("2026-12-12T08:00:00Z"))), detail.timeline)
    }

    @Test
    fun `customer actions post to their endpoints each with a new key`() = runTest {
        val repository = repository { json(job) }

        assertEquals(BookingResult.Done(Unit), repository.accept("j-1", "pr-1"))
        assertEquals(BookingResult.Done(Unit), repository.counter("j-1", Instant.parse("2026-12-16T10:00:00Z")))
        assertEquals(BookingResult.Done(Unit), repository.cancel("j-1"))
        assertEquals(BookingResult.Done(Unit), repository.decideQuote("j-1", "q-1", approve = true))
        assertEquals(BookingResult.Done(Unit), repository.decideQuote("j-1", "q-1", approve = false))
        assertEquals(BookingResult.Done(Unit), repository.confirmPayment("j-1"))

        assertEquals(
            listOf(
                "/api/v1/jobs/j-1/proposals/pr-1/accept", "/api/v1/jobs/j-1/proposals", "/api/v1/jobs/j-1/cancel",
                "/api/v1/jobs/j-1/quotes/q-1/approve", "/api/v1/jobs/j-1/quotes/q-1/reject", "/api/v1/jobs/j-1/payment-confirmation",
            ),
            requests.map { it.url.encodedPath },
        )
        val keys = requests.map { assertNotNull(it.headers["Idempotency-Key"]) }
        assertEquals(keys.size, keys.toSet().size)
        assertNotEquals("", keys.first())
    }
}
