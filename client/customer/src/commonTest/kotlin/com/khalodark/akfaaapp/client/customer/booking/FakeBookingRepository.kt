package com.khalodark.akfaaapp.client.customer.booking

import com.khalodark.akfaaapp.client.data.booking.BookingRepository
import com.khalodark.akfaaapp.client.data.booking.BookingResult
import com.khalodark.akfaaapp.client.data.booking.JobDetail
import com.khalodark.akfaaapp.client.data.booking.NewVisit
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant

/** Answers booking calls from queues and records every call as a short line. */
class FakeBookingRepository(
    requests: List<BookingResult<String>> = emptyList(),
    details: List<BookingResult<JobDetail>> = emptyList(),
    actions: List<BookingResult<Unit>> = emptyList(),
) : BookingRepository {
    private val requestAnswers = ArrayDeque(requests)
    private val detailAnswers = ArrayDeque(details)
    private val actionAnswers = ArrayDeque(actions)
    val sent = mutableListOf<Pair<NewVisit, String>>()
    val calls = mutableListOf<String>()

    override suspend fun request(visit: NewVisit, idempotencyKey: String): BookingResult<String> {
        sent += visit to idempotencyKey
        return requestAnswers.removeFirst()
    }

    override suspend fun detail(jobId: String): BookingResult<JobDetail> {
        calls += "detail $jobId"
        return detailAnswers.removeFirst()
    }

    private fun act(call: String): BookingResult<Unit> {
        calls += call
        return actionAnswers.removeFirst()
    }

    override suspend fun accept(jobId: String, proposalId: String) = act("accept $proposalId")
    override suspend fun counter(jobId: String, start: Instant) = act("counter $start")
    override suspend fun cancel(jobId: String) = act("cancel")
    override suspend fun decideQuote(jobId: String, quoteId: String, approve: Boolean) = act(if (approve) "approve $quoteId" else "reject $quoteId")
    override suspend fun confirmPayment(jobId: String) = act("confirm payment")
}

/** A job detail for tests. */
fun jobDetail(status: JobStatus = JobStatus.REQUESTED, proposals: List<com.khalodark.akfaaapp.client.data.booking.Proposal> = emptyList(), quotes: List<com.khalodark.akfaaapp.client.data.booking.Quote> = emptyList()) = JobDetail(
    id = "j-1", code = "FX-2041", status = status, categoryId = "c-2", providerId = "p-1", address = "Al-Salam St. 12",
    description = "Not draining", scheduledStart = null, visitFee = null, repair = null, discount = Money(0), owedFee = Money(0),
    amountDue = null, cashReceivedAt = null, paymentConfirmedAt = null, proposals = proposals, quotes = quotes, timeline = emptyList(),
)
