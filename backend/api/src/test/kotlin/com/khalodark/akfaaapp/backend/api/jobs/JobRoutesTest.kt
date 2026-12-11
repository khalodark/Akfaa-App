package com.khalodark.akfaaapp.backend.api.jobs

import com.khalodark.akfaaapp.backend.api.auth.JwtAccessTokens
import com.khalodark.akfaaapp.backend.api.auth.JwtKeys
import com.khalodark.akfaaapp.backend.api.auth.installAccessTokenAuthentication
import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.api.http.installRequestIds
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.idempotency.InMemoryIdempotencyStore
import com.khalodark.akfaaapp.backend.application.jobs.JobWorld
import com.khalodark.akfaaapp.backend.application.jobs.ProviderAccount
import com.khalodark.akfaaapp.backend.application.jobs.ProviderStatus
import com.khalodark.akfaaapp.backend.application.jobs.ProviderType
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.header
import io.ktor.client.request.request
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid

/** The job, provider and admin routes over in-memory use cases: shapes, problem codes and access. */
class JobRoutesTest {
    private val world = JobWorld()
    private val jwt = JwtAccessTokens(JwtKeys.generate("test"), 3650.days)
    private val endpoints = JobEndpoints.create(world.deps, InMemoryIdempotencyStore(world.clock))

    private fun routesTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            installRequestIds()
            installProblemDetails()
            installJson()
            installAccessTokenAuthentication(jwt, world.clock)
            routing { jobRoutes(endpoints) }
        }
        block()
    }

    private suspend fun ApplicationTestBuilder.call(
        method: HttpMethod,
        path: String,
        who: Principal?,
        body: String? = null,
        configure: HttpRequestBuilder.() -> Unit = {},
    ): HttpResponse = client.request(path) {
        this.method = method
        who?.let {
            bearerAuth(jwt.issue(it, world.clock.now()).value)
            header("X-App", it.app.name.lowercase())
        }
        body?.let {
            contentType(ContentType.Application.Json)
            setBody(it)
        }
        configure()
    }

    private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject
    private fun JsonObject.string(name: String) = this[name]!!.jsonPrimitive.content
    private suspend fun HttpResponse.code() = json().string("code")

    private fun createBody(provider: ProviderAccount = world.freelancer, startIn: kotlin.time.Duration = 1.days) =
        """{"providerId":"${provider.id}","categoryId":"${world.category}","address":"Shmeisani","location":{"lat":31.9539,"lng":35.9106},"proposedStart":"${world.clock.now() + startIn}","description":"Socket sparks"}"""

    private suspend fun ApplicationTestBuilder.createJob(provider: ProviderAccount = world.freelancer, startIn: kotlin.time.Duration = 1.days): JsonObject {
        val response = call(HttpMethod.Post, "/api/v1/jobs", world.customer, createBody(provider, startIn))
        assertEquals(HttpStatusCode.Created, response.status, response.bodyAsText())
        return response.json()
    }

    private suspend fun ApplicationTestBuilder.scheduledJob(provider: ProviderAccount = world.freelancer, startIn: kotlin.time.Duration = 1.days): String {
        val id = createJob(provider, startIn).string("id")
        val owner = if (provider == world.company) world.owner else world.freelancerOwner
        val detail = call(HttpMethod.Get, "/api/v1/jobs/$id", owner).json()
        val proposal = detail["proposals"]!!.jsonArray.single().jsonObject.string("id")
        assertEquals(HttpStatusCode.OK, call(HttpMethod.Post, "/api/v1/jobs/$id/proposals/$proposal/accept", owner).status)
        return id
    }

    private fun event(type: String, amount: Long? = null) =
        """{"type":"$type","occurredAt":"${world.clock.now()}","location":{"lat":31.9539,"lng":35.9106}${amount?.let { ",\"amountFils\":$it" } ?: ""}}"""

    @Test
    fun `a visit runs from request to paid over HTTP`() = routesTest {
        val created = createJob()
        assertEquals("REQUESTED", created.string("status"))
        assertEquals(31.9539, created["location"]!!.jsonObject["lat"]!!.jsonPrimitive.content.toDouble())
        assertTrue(created.string("code").startsWith("AK-"))
        val id = created.string("id")

        val owner = world.freelancerOwner
        val detail = call(HttpMethod.Get, "/api/v1/jobs/$id", owner).json()
        assertEquals("PROVIDER_OWNER", detail.string("viewerRole"))
        val proposal = detail["proposals"]!!.jsonArray.single().jsonObject.string("id")
        val scheduled = call(HttpMethod.Post, "/api/v1/jobs/$id/proposals/$proposal/accept", owner).json()
        assertEquals(5_000, scheduled["visitFee"]!!.jsonObject["fils"]!!.jsonPrimitive.long)

        world.clock.advanceBy(1.days)
        listOf("ON_THE_WAY", "ARRIVED").forEach { assertEquals(HttpStatusCode.OK, call(HttpMethod.Post, "/api/v1/jobs/$id/events", owner, event(it)).status) }
        assertEquals(HttpStatusCode.OK, call(HttpMethod.Post, "/api/v1/jobs/$id/quotes", owner, """{"amountFils":15000,"description":"New breaker"}""").status)
        val quote = call(HttpMethod.Get, "/api/v1/jobs/$id", world.customer).json()["quotes"]!!.jsonArray.single().jsonObject.string("id")
        assertEquals(HttpStatusCode.OK, call(HttpMethod.Post, "/api/v1/jobs/$id/quotes/$quote/approve", world.customer).status)
        val completed = call(HttpMethod.Post, "/api/v1/jobs/$id/events", owner, event("COMPLETED")).json()
        assertEquals(20_000, completed["amountDue"]!!.jsonObject["fils"]!!.jsonPrimitive.long)
        assertEquals(4_000, completed["commission"]!!.jsonObject["fils"]!!.jsonPrimitive.long)

        call(HttpMethod.Post, "/api/v1/jobs/$id/events", owner, event("CASH_RECEIVED", 20_000))
        val paid = call(HttpMethod.Post, "/api/v1/jobs/$id/payment-confirmation", world.customer).json()
        assertEquals("PAID", paid.string("status"))
        assertNull(paid["commission"], "customers do not see the commission")
        assertEquals(HttpStatusCode.Created, call(HttpMethod.Post, "/api/v1/jobs/$id/ratings", world.customer, """{"stars":5,"tags":["clean"]}""").status)

        val balance = call(HttpMethod.Get, "/api/v1/provider/balance", owner).json()
        assertEquals(-4_000, balance["balance"]!!.jsonObject["fils"]!!.jsonPrimitive.long)
        val timeline = call(HttpMethod.Get, "/api/v1/jobs/$id", world.customer).json()["timeline"]!!.jsonArray
        assertEquals("PAID", timeline.last().jsonObject.string("to"))
    }

    @Test
    fun `business rules and transitions answer with stable problem codes`() = routesTest {
        val id = scheduledJob(startIn = 3.hours)
        world.clock.advanceBy(2.hours)
        val late = call(HttpMethod.Post, "/api/v1/jobs/$id/cancel", world.customer, """{"reason":"Changed plans"}""")
        assertEquals(HttpStatusCode.UnprocessableEntity to "job.cancel_window_closed", late.status to late.code())

        val wrongStep = call(HttpMethod.Post, "/api/v1/jobs/$id/events", world.freelancerOwner, event("COMPLETED"))
        assertEquals(HttpStatusCode.Conflict to "job.invalid_transition", wrongStep.status to wrongStep.code())

        val badType = call(HttpMethod.Post, "/api/v1/jobs/$id/events", world.freelancerOwner, event("TELEPORTED"))
        assertEquals(HttpStatusCode.BadRequest to "request.malformed", badType.status to badType.code())
        val badId = call(HttpMethod.Get, "/api/v1/jobs/not-a-uuid", world.customer)
        assertEquals(HttpStatusCode.NotFound, badId.status)
        val tooSoon = call(HttpMethod.Post, "/api/v1/jobs", world.customer, createBody(startIn = 1.hours))
        assertEquals(HttpStatusCode.UnprocessableEntity to "job.proposal_too_soon", tooSoon.status to tooSoon.code())
    }

    @Test
    fun `a retried request with the same idempotency key creates one job`() = routesTest {
        val key = Uuid.random().toString()
        val first = call(HttpMethod.Post, "/api/v1/jobs", world.customer, createBody()) { header("Idempotency-Key", key) }
        val again = call(HttpMethod.Post, "/api/v1/jobs", world.customer, createBody()) { header("Idempotency-Key", key) }
        assertEquals(HttpStatusCode.Created to HttpStatusCode.Created, first.status to again.status)
        assertEquals(first.bodyAsText(), again.bodyAsText())
        assertEquals("true", again.headers["Idempotent-Replayed"])
        assertEquals(1, world.jobs.jobs.size)
    }

    @Test
    fun `lists page with a cursor`() = routesTest {
        repeat(3) { createJob() }
        val page = call(HttpMethod.Get, "/api/v1/jobs?limit=2", world.customer).json()
        assertEquals(2, page["items"]!!.jsonArray.size)
        val next = call(HttpMethod.Get, "/api/v1/jobs?limit=2&cursor=${page.string("nextCursor")}", world.customer).json()
        assertEquals(1, next["items"]!!.jsonArray.size)
        assertNull(next["nextCursor"])
        assertEquals(HttpStatusCode.BadRequest, call(HttpMethod.Get, "/api/v1/jobs?status=NOPE", world.customer).status)
        assertEquals(HttpStatusCode.BadRequest, call(HttpMethod.Get, "/api/v1/jobs?limit=500", world.customer).status)
    }

    @Test
    fun `admins work the late-check and dispute queues and the providers`() = routesTest {
        val id = scheduledJob()
        world.clock.advanceBy(1.days + 31.minutes)
        assertEquals(HttpStatusCode.OK, call(HttpMethod.Post, "/api/v1/jobs/$id/no-show-report", world.customer).status)
        val check = call(HttpMethod.Get, "/api/v1/admin/late-checks", world.admin).json()["items"]!!.jsonArray.single().jsonObject
        assertEquals(id, check.string("jobId"))
        val resolved = call(HttpMethod.Post, "/api/v1/admin/late-checks/${check.string("id")}/resolve", world.admin, """{"outcome":"NO_SHOW"}""")
        assertEquals("PROVIDER_NO_SHOW", resolved.json().string("status"))
        assertEquals(HttpStatusCode.NotFound, call(HttpMethod.Post, "/api/v1/admin/late-checks/${check.string("id")}/resolve", world.admin, """{"outcome":"NO_SHOW"}""").status)

        val other = scheduledJob()
        assertEquals(HttpStatusCode.Created, call(HttpMethod.Post, "/api/v1/jobs/$other/disputes", world.customer, """{"reason":"Rude on the phone"}""").status)
        val dispute = call(HttpMethod.Get, "/api/v1/admin/disputes", world.admin).json()["items"]!!.jsonArray.single().jsonObject
        val back = call(HttpMethod.Post, "/api/v1/admin/disputes/${dispute.string("id")}/resolve", world.admin, """{"to":"SCHEDULED","note":"Apologised"}""")
        assertEquals("SCHEDULED", back.json().string("status"))

        val pending = ProviderAccount(Uuid.generateV7(), ProviderType.SHOP, ProviderStatus.PENDING_APPROVAL)
        world.providers.add(pending, Uuid.generateV7())
        val noReason = call(HttpMethod.Post, "/api/v1/admin/providers/${pending.id}/reject", world.admin, "{}")
        assertEquals(HttpStatusCode.UnprocessableEntity to "request.reason_required", noReason.status to noReason.code())
        assertEquals("ACTIVE", call(HttpMethod.Post, "/api/v1/admin/providers/${pending.id}/approve", world.admin).json().string("status"))

        val paid = call(HttpMethod.Post, "/api/v1/admin/providers/${world.freelancer.id}/payments", world.admin, """{"amountFils":2500,"reference":"CLIQ-77"}""").json()
        assertEquals(0, paid["balance"]!!.jsonObject["fils"]!!.jsonPrimitive.long)
        assertEquals(HttpStatusCode.NoContent, call(HttpMethod.Post, "/api/v1/admin/customers/${world.customer.userId}/adjustments", world.admin, """{"amountFils":-1000,"reason":"Goodwill"}""").status)
        assertEquals(HttpStatusCode.NoContent, call(HttpMethod.Post, "/api/v1/admin/providers/${world.freelancer.id}/adjustments", world.admin, """{"amountFils":500,"reason":"Fuel"}""").status)
    }

    /**
     * Who may call each job endpoint (API.md §3). Callers not on the job get 404, callers on it in the
     * wrong role 403, anonymous callers 401; allowed callers get past authorization (any other status).
     */
    @Test
    fun `authorization matrix for every job endpoint`() = routesTest {
        val id = "{id}"
        val anyId = Uuid.generateV7()
        // The owner's allowed /assign call assigns this member, so "unassignedWorker" stays unassigned.
        val assignee = Uuid.generateV7()
        world.providers.members[assignee] = com.khalodark.akfaaapp.backend.application.jobs.ProviderMembership(world.company.id, assignee, owner = false)
        val customer = "customer"; val owner = "owner"; val admin = "admin"
        val callers = mapOf(
            customer to world.customer, "otherCustomer" to world.otherCustomer, owner to world.owner,
            "unassignedWorker" to world.worker, "otherProvider" to world.freelancerOwner, admin to world.admin,
        )
        val onJob = setOf(customer, owner, admin)
        data class Endpoint(val method: HttpMethod, val path: String, val body: String?, val allowed: Set<String>)
        val endpoints = listOf(
            Endpoint(HttpMethod.Get, "/api/v1/jobs/$id", null, onJob),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/proposals", """{"proposedStart":"${world.clock.now() + 3.days}"}""", setOf(customer, owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/proposals/$anyId/accept", null, setOf(customer, owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/decline", "{}", setOf(owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/cancel", "{}", setOf(customer, owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/assign", """{"workerUserId":"$assignee"}""", setOf(owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/events", event("ARRIVED"), setOf(owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/quotes", """{"amountFils":1000}""", setOf(owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/quotes/$anyId/approve", null, setOf(customer)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/quotes/$anyId/reject", null, setOf(customer)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/payment-confirmation", null, setOf(customer)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/no-show-report", null, setOf(customer)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/ratings", """{"stars":5}""", setOf(customer, owner)),
            Endpoint(HttpMethod.Post, "/api/v1/jobs/$id/disputes", """{"reason":"x"}""", setOf(customer, owner)),
        )
        for (endpoint in endpoints) {
            // A fresh scheduled company job per endpoint: an allowed caller may change its status.
            val path = endpoint.path.replace(id, scheduledJob(world.company))
            val anonymous = call(endpoint.method, path, null, endpoint.body)
            assertEquals(HttpStatusCode.Unauthorized, anonymous.status, "anonymous $path")
            for ((name, principal) in callers) {
                val status = call(endpoint.method, path, principal, endpoint.body).status
                val label = "$name ${endpoint.method.value} $path: $status"
                when {
                    name in endpoint.allowed -> assertTrue(status !in setOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden, HttpStatusCode.NotFound), label)
                    name in onJob -> assertEquals(HttpStatusCode.Forbidden, status, label)
                    else -> assertEquals(HttpStatusCode.NotFound, status, label)
                }
            }
        }
    }

    @Test
    fun `authorization matrix for admin and provider endpoints`() = routesTest {
        val anyId = Uuid.generateV7()
        val admin = world.admin
        val nonAdmins = listOf(world.customer, world.owner, world.worker, admin.copy(app = com.khalodark.akfaaapp.backend.application.auth.ClientApp.PROVIDER))
        val adminCalls = listOf(
            HttpMethod.Get to "/api/v1/admin/jobs",
            HttpMethod.Get to "/api/v1/admin/late-checks",
            HttpMethod.Get to "/api/v1/admin/disputes",
        ) + listOf("approve", "reject", "verify", "warn", "suspend", "block", "lift", "payments", "adjustments").map {
            HttpMethod.Post to "/api/v1/admin/providers/$anyId/$it"
        } + listOf(
            HttpMethod.Post to "/api/v1/admin/customers/$anyId/adjustments",
            HttpMethod.Post to "/api/v1/admin/late-checks/$anyId/resolve",
            HttpMethod.Post to "/api/v1/admin/disputes/$anyId/resolve",
        )
        val body = """{"reason":"r","amountFils":1,"outcome":"ARRIVED","to":"PAID"}"""
        for ((method, path) in adminCalls) {
            assertEquals(HttpStatusCode.Unauthorized, call(method, path, null, body).status, path)
            nonAdmins.forEach { assertEquals(HttpStatusCode.Forbidden, call(method, path, it, body).status, "${it.app} ${it.roles} $path") }
            assertTrue(call(method, path, admin, body).status !in setOf(HttpStatusCode.Unauthorized, HttpStatusCode.Forbidden), "admin $path")
        }
        assertEquals(HttpStatusCode.Unauthorized, call(HttpMethod.Get, "/api/v1/provider/balance", null).status)
        listOf(world.customer, world.worker, admin).forEach { assertEquals(HttpStatusCode.Forbidden, call(HttpMethod.Get, "/api/v1/provider/balance", it).status) }
        assertEquals(HttpStatusCode.OK, call(HttpMethod.Get, "/api/v1/provider/balance", world.owner).status)
    }
}
