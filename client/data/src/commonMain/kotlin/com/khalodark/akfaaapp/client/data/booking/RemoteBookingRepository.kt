package com.khalodark.akfaaapp.client.data.booking

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiProblemException
import com.khalodark.akfaaapp.shared.apicontract.jobs.CreateJobBody
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobDetailResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.LocationDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.ProposalBody
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import io.ktor.client.call.body
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import kotlinx.coroutines.CancellationException
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** [BookingRepository] over the backend. Nothing is cached or queued: booking needs a connection (OFFLINE_SYNC.md). */
class RemoteBookingRepository(private val api: ApiClient) : BookingRepository {

    override suspend fun request(visit: NewVisit, idempotencyKey: String): BookingResult<String> = call {
        api.http.post("api/v1/jobs") {
            json(
                CreateJobBody(
                    providerId = visit.providerId,
                    categoryId = visit.categoryId,
                    address = visit.address,
                    location = LocationDto(visit.location.latitude, visit.location.longitude),
                    proposedStart = visit.start.toString(),
                    description = visit.description,
                ),
            )
            header(IDEMPOTENCY_KEY, idempotencyKey)
        }.body<JobResponse>().id
    }

    override suspend fun detail(jobId: String): BookingResult<JobDetail> = call {
        api.http.get("api/v1/jobs/$jobId").body<JobDetailResponse>().toDetail() ?: return BookingResult.Failed(BookingError.Unavailable)
    }

    override suspend fun accept(jobId: String, proposalId: String) = action("api/v1/jobs/$jobId/proposals/$proposalId/accept")

    override suspend fun counter(jobId: String, start: Instant) = action("api/v1/jobs/$jobId/proposals") { json(ProposalBody(start.toString())) }

    override suspend fun cancel(jobId: String) = action("api/v1/jobs/$jobId/cancel")

    override suspend fun decideQuote(jobId: String, quoteId: String, approve: Boolean) =
        action("api/v1/jobs/$jobId/quotes/$quoteId/${if (approve) "approve" else "reject"}")

    override suspend fun confirmPayment(jobId: String) = action("api/v1/jobs/$jobId/payment-confirmation")

    /** A one-tap action: a fresh key per tap, so a network retry inside the client replays instead of acting twice. */
    private suspend fun action(path: String, body: HttpRequestBuilder.() -> Unit = {}): BookingResult<Unit> = call {
        api.http.post(path) {
            header(IDEMPOTENCY_KEY, Uuid.random().toString())
            body()
        }
        Unit
    }

    private fun HttpRequestBuilder.json(value: Any) {
        contentType(ContentType.Application.Json)
        setBody(value)
    }

    private inline fun <T> call(block: () -> T): BookingResult<T> = try {
        BookingResult.Done(block())
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        BookingResult.Failed(failure.toError())
    }

    private fun Exception.toError(): BookingError {
        if (this !is ApiProblemException) return BookingError.NoConnection
        return when (problem.code) {
            "job.proposal_too_soon" -> BookingError.TooSoon
            "job.provider_unavailable", "job.category_not_offered" -> BookingError.ProviderUnavailable
            "job.cancel_window_closed" -> BookingError.CancelWindowClosed
            "job.invalid_transition", "job.own_proposal" -> BookingError.Changed
            "request.not_found" -> BookingError.NotFound
            else -> BookingError.Unavailable
        }
    }

    private companion object {
        const val IDEMPOTENCY_KEY = "Idempotency-Key"
    }
}

/** Maps the detail; a job status this app version does not know gives null. Unknown steps are skipped. */
private fun JobDetailResponse.toDetail(): JobDetail? {
    val status = job.status.toStatus() ?: return null
    return JobDetail(
        id = job.id,
        code = job.code,
        status = status,
        categoryId = job.categoryId,
        providerId = job.providerId,
        address = job.address,
        description = job.description,
        scheduledStart = job.scheduledStart?.let(Instant::parse),
        visitFee = job.visitFee?.let { Money(it.fils) },
        repair = job.repair?.let { Money(it.fils) },
        discount = Money(job.discount.fils),
        owedFee = Money(job.owedFee.fils),
        amountDue = job.amountDue?.let { Money(it.fils) },
        cashReceivedAt = job.cashReceivedAt?.let(Instant::parse),
        paymentConfirmedAt = job.paymentConfirmedAt?.let(Instant::parse),
        proposals = proposals.mapNotNull { proposal ->
            val by = Party.entries.firstOrNull { it.name == proposal.proposedBy } ?: return@mapNotNull null
            Proposal(proposal.id, by, Instant.parse(proposal.proposedStart), pending = proposal.status == PENDING)
        },
        quotes = quotes.map { Quote(it.id, Money(it.amount.fils), it.description, pending = it.status == PENDING) },
        timeline = timeline.mapNotNull { step -> step.to.toStatus()?.let { TimelineStep(it, Instant.parse(step.occurredAt)) } },
    )
}

private fun String.toStatus() = JobStatus.entries.firstOrNull { it.name == this }

private const val PENDING = "PENDING"
