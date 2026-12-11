package com.khalodark.akfaaapp.backend.api.jobs

import com.khalodark.akfaaapp.backend.api.auth.ACCESS_TOKEN_AUTH
import com.khalodark.akfaaapp.backend.api.auth.requirePrincipal
import com.khalodark.akfaaapp.backend.api.http.IDEMPOTENCY_KEY_HEADER
import com.khalodark.akfaaapp.backend.api.http.ProblemCode
import com.khalodark.akfaaapp.backend.api.http.ProblemException
import com.khalodark.akfaaapp.backend.api.http.idempotent
import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.jobs.FieldEvent
import com.khalodark.akfaaapp.backend.application.jobs.FieldEventType
import com.khalodark.akfaaapp.backend.application.jobs.LateCheckOutcome
import com.khalodark.akfaaapp.backend.application.jobs.LedgerAccount
import com.khalodark.akfaaapp.backend.application.jobs.ProviderDecision
import com.khalodark.akfaaapp.backend.application.jobs.VisitRequest
import com.khalodark.akfaaapp.backend.application.jobs.isAdmin
import com.khalodark.akfaaapp.shared.apicontract.admin.AdjustmentBody
import com.khalodark.akfaaapp.shared.apicontract.admin.CliqPaymentBody
import com.khalodark.akfaaapp.shared.apicontract.admin.DisputeListResponse
import com.khalodark.akfaaapp.shared.apicontract.admin.DisputeResolveBody
import com.khalodark.akfaaapp.shared.apicontract.admin.LateCheckListResponse
import com.khalodark.akfaaapp.shared.apicontract.admin.LateCheckResolveBody
import com.khalodark.akfaaapp.shared.apicontract.admin.ProviderDecisionBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.AssignBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.CreateJobBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.DisputeBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobEventBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobPageResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.ProposalBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.QuoteBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.RatingBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.ReasonBody
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.ApplicationCall
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.principal
import io.ktor.server.request.contentLength
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingContext
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.route
import java.util.UUID
import kotlin.uuid.Uuid

private const val DEFAULT_PAGE = 20
private const val MAX_PAGE = 50

/** `/api/v1/jobs/…`, `/api/v1/provider/balance` and `/api/v1/admin/…` for job workflows (API.md §2). */
fun Route.jobRoutes(endpoints: JobEndpoints) {
    route("/api/v1") {
        authenticate(ACCESS_TOKEN_AUTH) {
            get("/jobs") { call.respond(listJobs(endpoints)) }
            get("/jobs/{id}") {
                val principal = call.requirePrincipal()
                call.respond(endpoints.queries.detail(principal, jobId()).orThrow().toResponse(principal.seesCommission()))
            }
            get("/provider/balance") { call.respond(endpoints.balance(call.requirePrincipal()).orThrow().toResponse()) }

            // Mutations honour Idempotency-Key, scoped to the signed-in user.
            idempotent(endpoints.idempotency, { call -> call.principal<Principal>()?.userId?.let { UUID.fromString(it.toString()) } }) {
                jobMutations(endpoints)
                route("/admin") { adminRoutes(endpoints) }
            }
        }
    }
}

/** The customer and provider actions on a job. */
private fun Route.jobMutations(endpoints: JobEndpoints) {
    post("/jobs") {
        val body = call.receive<CreateJobBody>()
        val request = VisitRequest(
            providerId = body.providerId.uuidField("providerId"),
            categoryId = body.categoryId.uuidField("categoryId"),
            addressText = body.address,
            location = body.location.toGeoPoint(),
            description = body.description,
            proposedStart = body.proposedStart.instantField("proposedStart"),
        )
        respondJob(endpoints.request(call.requirePrincipal(), request), HttpStatusCode.Created)
    }
    route("/jobs/{id}") {
        post("/proposals") {
            val start = call.receive<ProposalBody>().proposedStart.instantField("proposedStart")
            respondJob(endpoints.counter(call.requirePrincipal(), jobId(), start))
        }
        post("/proposals/{pid}/accept") { respondJob(endpoints.accept(call.requirePrincipal(), jobId(), pathId("pid"))) }
        post("/decline") { respondJob(endpoints.decline(call.requirePrincipal(), jobId(), call.optionalBody(ReasonBody()).reason)) }
        post("/cancel") { respondJob(endpoints.cancel(call.requirePrincipal(), jobId(), call.optionalBody(ReasonBody()).reason)) }
        post("/assign") {
            val worker = call.receive<AssignBody>().workerUserId.uuidField("workerUserId")
            respondJob(endpoints.assign(call.requirePrincipal(), jobId(), worker))
        }
        post("/events") {
            val body = call.receive<JobEventBody>()
            val event = FieldEvent(
                type = body.type.enumField<FieldEventType>("type"),
                occurredAt = body.occurredAt.instantField("occurredAt"),
                location = body.location?.toGeoPoint(),
                amount = body.amountFils?.let(::Money),
            )
            // The Idempotency-Key also marks the history row, so a replay after a lost response is a no-op.
            respondJob(endpoints.event(call.requirePrincipal(), jobId(), event, call.request.headers[IDEMPOTENCY_KEY_HEADER]))
        }
        post("/quotes") {
            val body = call.receive<QuoteBody>()
            respondJob(endpoints.sendQuote(call.requirePrincipal(), jobId(), Money(body.amountFils), body.description))
        }
        post("/quotes/{qid}/approve") { respondJob(endpoints.decideQuote(call.requirePrincipal(), jobId(), pathId("qid"), approve = true)) }
        post("/quotes/{qid}/reject") { respondJob(endpoints.decideQuote(call.requirePrincipal(), jobId(), pathId("qid"), approve = false)) }
        post("/payment-confirmation") { respondJob(endpoints.confirmPayment(call.requirePrincipal(), jobId())) }
        post("/no-show-report") { respondJob(endpoints.reportNoShow(call.requirePrincipal(), jobId())) }
        post("/ratings") {
            val body = call.receive<RatingBody>()
            respondJob(endpoints.rate(call.requirePrincipal(), jobId(), body.stars, body.tags, body.comment), HttpStatusCode.Created)
        }
        post("/disputes") {
            respondJob(endpoints.openDispute(call.requirePrincipal(), jobId(), call.receive<DisputeBody>().reason), HttpStatusCode.Created)
        }
    }
}

/** Admin queues and actions. Every call needs the ADMIN role in the admin app; the use cases check again. */
private fun Route.adminRoutes(endpoints: JobEndpoints) {
    get("/jobs") { requireAdmin(); call.respond(listJobs(endpoints)) }
    get("/jobs/{id}") {
        val principal = requireAdmin()
        call.respond(endpoints.queries.detail(principal, jobId()).orThrow().toResponse(showCommission = true))
    }
    get("/late-checks") { call.respond(LateCheckListResponse(endpoints.adminQueries.lateChecks(requireAdmin()).orThrow().map { it.toDto() })) }
    post("/late-checks/{id}/resolve") {
        val principal = requireAdmin()
        val job = endpoints.adminQueries.lateCheckJob(principal, pathId("id")) ?: throw ProblemException(ProblemCode.NOT_FOUND)
        val body = call.receive<LateCheckResolveBody>()
        val outcome = body.outcome.enumField<LateCheckOutcome>("outcome")
        respondJob(endpoints.resolveLateCheck(principal, job, outcome, body.newEta?.instantField("newEta")))
    }
    get("/disputes") { call.respond(DisputeListResponse(endpoints.adminQueries.disputes(requireAdmin()).orThrow().map { it.toDto() })) }
    post("/disputes/{id}/resolve") {
        val principal = requireAdmin()
        val job = endpoints.adminQueries.disputeJob(principal, pathId("id")) ?: throw ProblemException(ProblemCode.NOT_FOUND)
        val body = call.receive<DisputeResolveBody>()
        respondJob(endpoints.resolveDispute(principal, job, body.to.enumField<JobStatus>("to"), body.note))
    }
    route("/providers/{id}") {
        ProviderDecision.entries.forEach { decision ->
            post("/${decision.name.lowercase()}") {
                val principal = requireAdmin()
                val reason = call.optionalBody(ProviderDecisionBody()).reason
                call.respond(endpoints.decideProvider(principal, pathId("id"), decision, reason).orThrow().toResponse())
            }
        }
        post("/payments") {
            val principal = requireAdmin()
            val body = call.receive<CliqPaymentBody>()
            call.respond(endpoints.cliqPayment(principal, pathId("id"), Money(body.amountFils), body.reference).orThrow().toResponse())
        }
        post("/adjustments") { adjust(endpoints) { LedgerAccount.Provider(it) } }
    }
    post("/customers/{id}/adjustments") { adjust(endpoints) { LedgerAccount.Customer(it) } }
}

/** Records a ledger adjustment for the account named by the path; 204 on success. */
private suspend fun RoutingContext.adjust(endpoints: JobEndpoints, account: (Uuid) -> LedgerAccount) {
    val principal = requireAdmin()
    val body = call.receive<AdjustmentBody>()
    endpoints.adjustment(principal, account(pathId("id")), Money(body.amountFils), body.reason).orThrow()
    call.respond(HttpStatusCode.NoContent)
}

/** The caller's page of jobs from `?status=&cursor=&limit=`. */
private suspend fun RoutingContext.listJobs(endpoints: JobEndpoints): JobPageResponse {
    val principal = call.requirePrincipal()
    val params = call.request.queryParameters
    val status = params["status"]?.enumField<JobStatus>("status")
    val cursor = params["cursor"]?.uuidField("cursor")
    val limit = params["limit"]?.let { it.toIntOrNull()?.takeIf { n -> n in 1..MAX_PAGE } ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "limit must be 1 to $MAX_PAGE") }
        ?: DEFAULT_PAGE
    val page = endpoints.queries.list(principal, status, cursor, limit).orThrow()
    return JobPageResponse(page.items.map { it.toResponse(principal.seesCommission()) }, page.nextCursor?.toString())
}

/** Responds with the job, or with the outcome's problem. */
private suspend fun RoutingContext.respondJob(
    outcome: com.khalodark.akfaaapp.backend.application.jobs.JobOutcome<com.khalodark.akfaaapp.backend.application.jobs.Job>,
    status: HttpStatusCode = HttpStatusCode.OK,
) {
    val job = outcome.orThrow()
    call.respond(status, job.toResponse(call.requirePrincipal().seesCommission()))
}

/** The `{id}` path segment; a value that is not a UUID cannot name a job, so it is 404. */
private fun RoutingContext.jobId(): Uuid = pathId("id")

/** A UUID path segment, or 404. */
internal fun RoutingContext.pathId(name: String): Uuid =
    call.parameters[name]?.let { runCatching { Uuid.parse(it) }.getOrNull() } ?: throw ProblemException(ProblemCode.NOT_FOUND)

/** The admin principal, or 403 for anyone else. */
private fun RoutingContext.requireAdmin(): Principal =
    call.requirePrincipal().takeIf { it.isAdmin() } ?: throw ProblemException(ProblemCode.REQUEST_FORBIDDEN)

/** Customers do not see the platform's commission. */
private fun Principal.seesCommission(): Boolean = app != ClientApp.CUSTOMER

/** The body, or [default] when the request has none. */
private suspend inline fun <reified T : Any> ApplicationCall.optionalBody(default: T): T =
    if ((request.contentLength() ?: 0L) == 0L) default else receive<T>()
