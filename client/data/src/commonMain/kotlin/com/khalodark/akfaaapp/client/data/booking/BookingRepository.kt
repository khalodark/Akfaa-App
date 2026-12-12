package com.khalodark.akfaaapp.client.data.booking

import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant

/** A visit the customer asks one technician for. [location] is sensitive: never logged. */
data class NewVisit(
    val providerId: String,
    val categoryId: String,
    val address: String,
    val location: GeoPoint,
    val start: Instant,
    val description: String?,
)

/** Who made a proposal. */
enum class Party { CUSTOMER, PROVIDER }

/** A proposed visit time; only a [pending] one can be accepted or countered. */
data class Proposal(val id: String, val by: Party, val start: Instant, val pending: Boolean)

/** A repair price from the technician; only a [pending] one can be approved or rejected. */
data class Quote(val id: String, val amount: Money, val description: String?, val pending: Boolean)

/** One status the job reached, and when. */
data class TimelineStep(val status: JobStatus, val at: Instant)

/** A job as the customer's detail screen shows it. Amounts are null until the backend sets them. */
data class JobDetail(
    val id: String,
    val code: String,
    val status: JobStatus,
    val categoryId: String,
    val providerId: String?,
    val address: String?,
    val description: String?,
    val scheduledStart: Instant?,
    val visitFee: Money?,
    val repair: Money?,
    val discount: Money,
    val owedFee: Money,
    val amountDue: Money?,
    val cashReceivedAt: Instant?,
    val paymentConfirmedAt: Instant?,
    val proposals: List<Proposal>,
    val quotes: List<Quote>,
    val timeline: List<TimelineStep>,
)

/** Why a booking call failed, in the words the screens need. */
enum class BookingError {
    NoConnection,

    /** The time is less than 2 hours away (the cancel cutoff). */
    TooSoon,

    /** The technician is not taking this service or is not available. */
    ProviderUnavailable,

    /** Cancelling is closed within 2 hours of the visit. */
    CancelWindowClosed,

    /** The job changed meanwhile; reload and look again. */
    Changed,
    NotFound,
    Unavailable,
}

/** The answer to a booking call. */
sealed interface BookingResult<out T> {
    data class Done<T>(val value: T) : BookingResult<T>
    data class Failed(val error: BookingError) : BookingResult<Nothing>
}

/** Booking and the customer's actions on one job (API.md, Jobs). Every change is idempotent. */
interface BookingRepository {
    /** Sends [visit]; reuse [idempotencyKey] when retrying the same request so only one job is made. Gives the job id. */
    suspend fun request(visit: NewVisit, idempotencyKey: String): BookingResult<String>

    suspend fun detail(jobId: String): BookingResult<JobDetail>

    suspend fun accept(jobId: String, proposalId: String): BookingResult<Unit>

    /** Proposes another time. */
    suspend fun counter(jobId: String, start: Instant): BookingResult<Unit>

    suspend fun cancel(jobId: String): BookingResult<Unit>

    suspend fun decideQuote(jobId: String, quoteId: String, approve: Boolean): BookingResult<Unit>

    /** Confirms the cash was paid. */
    suspend fun confirmPayment(jobId: String): BookingResult<Unit>
}
