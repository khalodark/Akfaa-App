package com.khalodark.akfaaapp.shared.apicontract.jobs

import kotlinx.serialization.Serializable

/** Money on the wire (API.md §1): integer fils and the currency code. */
@Serializable
data class MoneyDto(val fils: Long, val currency: String = "JOD")

/** A position on the wire (API.md §1). */
@Serializable
data class LocationDto(val lat: Double, val lng: Double)

/** `POST /jobs`: a customer books a visit with one provider. Times are ISO-8601 UTC. */
@Serializable
data class CreateJobBody(
    val providerId: String,
    val categoryId: String,
    val address: String,
    val location: LocationDto,
    val proposedStart: String,
    val description: String? = null,
)

/** `POST /jobs/{id}/proposals`: a counter-proposal. */
@Serializable
data class ProposalBody(val proposedStart: String)

/** `POST /jobs/{id}/decline` and `/cancel`: an optional reason kept in the history. */
@Serializable
data class ReasonBody(val reason: String? = null)

/** `POST /jobs/{id}/assign`: the company member who will do the visit. */
@Serializable
data class AssignBody(val workerUserId: String)

/**
 * `POST /jobs/{id}/events`: a provider-side visit event, possibly sent late from the offline queue.
 * [type] is ON_THE_WAY, ARRIVED, CUSTOMER_NOT_HOME, COMPLETED or CASH_RECEIVED.
 */
@Serializable
data class JobEventBody(
    val type: String,
    val occurredAt: String,
    val location: LocationDto? = null,
    val amountFils: Long? = null,
)

/** `POST /jobs/{id}/quotes`: the repair price. */
@Serializable
data class QuoteBody(val amountFils: Long, val description: String? = null)

/** `POST /jobs/{id}/ratings`. */
@Serializable
data class RatingBody(val stars: Int, val tags: List<String> = emptyList(), val comment: String? = null)

/** `POST /jobs/{id}/disputes`. */
@Serializable
data class DisputeBody(val reason: String)

/**
 * A job as the caller sees it. [amountDue] is the cash the customer pays once priced (after their
 * discount, plus any owed fee). [commission] is shown to the provider side and admins only.
 */
@Serializable
data class JobResponse(
    val id: String,
    val code: String,
    val status: String,
    val customerId: String,
    val providerId: String? = null,
    val categoryId: String,
    val assignedWorkerId: String? = null,
    val address: String? = null,
    val location: LocationDto? = null,
    val description: String? = null,
    val scheduledStart: String? = null,
    val visitFee: MoneyDto? = null,
    val repair: MoneyDto? = null,
    val discount: MoneyDto,
    val owedFee: MoneyDto,
    val total: MoneyDto? = null,
    val amountDue: MoneyDto? = null,
    val commission: MoneyDto? = null,
    val arrivedAt: String? = null,
    val cashReceivedAt: String? = null,
    val paymentConfirmedAt: String? = null,
    val version: Int,
)

/** A date proposal in the job detail. */
@Serializable
data class ProposalDto(
    val id: String,
    val round: Int,
    val proposedBy: String,
    val proposedStart: String,
    val status: String,
    val expiresAt: String,
)

/** A quote in the job detail. */
@Serializable
data class QuoteDto(val id: String, val version: Int, val amount: MoneyDto, val description: String? = null, val status: String)

/** One status change in the job's timeline. Positions are not included. */
@Serializable
data class TimelineEntryDto(val from: String? = null, val to: String, val actor: String, val occurredAt: String, val reason: String? = null)

/** `GET /jobs/{id}`. [viewerRole] is the caller's role on this job. */
@Serializable
data class JobDetailResponse(
    val job: JobResponse,
    val viewerRole: String,
    val proposals: List<ProposalDto>,
    val quotes: List<QuoteDto>,
    val timeline: List<TimelineEntryDto>,
)

/** `GET /jobs`: one page, newest first. */
@Serializable
data class JobPageResponse(val items: List<JobResponse>, val nextCursor: String? = null)
