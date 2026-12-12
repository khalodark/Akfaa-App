package com.khalodark.akfaaapp.backend.api.jobs

import com.khalodark.akfaaapp.backend.api.http.ProblemCode
import com.khalodark.akfaaapp.backend.api.http.ProblemException
import com.khalodark.akfaaapp.backend.application.jobs.Dispute
import com.khalodark.akfaaapp.backend.application.jobs.Job
import com.khalodark.akfaaapp.backend.application.jobs.JobDetail
import com.khalodark.akfaaapp.backend.application.jobs.JobOutcome
import com.khalodark.akfaaapp.backend.application.jobs.JobRule
import com.khalodark.akfaaapp.backend.application.jobs.LateCheck
import com.khalodark.akfaaapp.backend.application.jobs.ProviderAccount
import com.khalodark.akfaaapp.backend.application.jobs.ProviderBalance
import com.khalodark.akfaaapp.shared.apicontract.admin.DisputeDto
import com.khalodark.akfaaapp.shared.apicontract.admin.LateCheckDto
import com.khalodark.akfaaapp.shared.apicontract.admin.LedgerEntryDto
import com.khalodark.akfaaapp.shared.apicontract.admin.ProviderAccountResponse
import com.khalodark.akfaaapp.shared.apicontract.admin.ProviderBalanceResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobDetailResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.JobResponse
import com.khalodark.akfaaapp.shared.apicontract.jobs.LocationDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.MoneyDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.ProposalDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.QuoteDto
import com.khalodark.akfaaapp.shared.apicontract.jobs.TimelineEntryDto
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The problem code for each business rule (API.md §1). */
internal fun JobRule.problem(): ProblemCode = when (this) {
    JobRule.CANCEL_WINDOW_CLOSED -> ProblemCode.JOB_CANCEL_WINDOW_CLOSED
    JobRule.PROPOSAL_TOO_SOON -> ProblemCode.JOB_PROPOSAL_TOO_SOON
    JobRule.OWN_PROPOSAL -> ProblemCode.JOB_OWN_PROPOSAL
    JobRule.PROVIDER_UNAVAILABLE -> ProblemCode.JOB_PROVIDER_UNAVAILABLE
    JobRule.CATEGORY_NOT_OFFERED -> ProblemCode.JOB_CATEGORY_NOT_OFFERED
    JobRule.BOOKING_CLOSED -> ProblemCode.JOB_BOOKING_CLOSED
    JobRule.NOT_A_COMPANY -> ProblemCode.JOB_NOT_A_COMPANY
    JobRule.WORKER_INVALID -> ProblemCode.JOB_WORKER_INVALID
    JobRule.WORKER_REQUIRED -> ProblemCode.JOB_WORKER_REQUIRED
    JobRule.LOCATION_REQUIRED -> ProblemCode.JOB_LOCATION_REQUIRED
    JobRule.NOT_AT_ADDRESS -> ProblemCode.JOB_NOT_AT_ADDRESS
    JobRule.NOT_HOME_TOO_EARLY -> ProblemCode.JOB_NOT_HOME_TOO_EARLY
    JobRule.NO_MESSAGE_SENT -> ProblemCode.JOB_NO_MESSAGE_SENT
    JobRule.QUOTE_NOT_INCREASE -> ProblemCode.JOB_QUOTE_NOT_INCREASE
    JobRule.AMOUNT_INVALID -> ProblemCode.MONEY_AMOUNT_INVALID
    JobRule.AMOUNT_MISMATCH -> ProblemCode.JOB_AMOUNT_MISMATCH
    JobRule.NOT_LATE_YET -> ProblemCode.JOB_NOT_LATE_YET
    JobRule.ALREADY_RATED -> ProblemCode.JOB_ALREADY_RATED
    JobRule.RATING_INVALID -> ProblemCode.JOB_RATING_INVALID
    JobRule.REASON_REQUIRED -> ProblemCode.REQUEST_REASON_REQUIRED
    JobRule.PROVIDER_STATUS_INVALID -> ProblemCode.PROVIDER_STATUS_INVALID
    JobRule.MESSAGE_INVALID -> ProblemCode.CHAT_MESSAGE_INVALID
    JobRule.MEDIA_INVALID -> ProblemCode.CHAT_MEDIA_INVALID
    JobRule.MESSAGE_ID_TAKEN -> ProblemCode.CHAT_MESSAGE_ID_TAKEN
}

/** The value of a successful outcome; any other outcome becomes the matching problem. */
internal fun <T> JobOutcome<T>.orThrow(): T = when (this) {
    is JobOutcome.Done -> value
    JobOutcome.NotFound -> throw ProblemException(ProblemCode.NOT_FOUND)
    JobOutcome.Forbidden -> throw ProblemException(ProblemCode.REQUEST_FORBIDDEN)
    is JobOutcome.Conflict -> throw ProblemException(ProblemCode.JOB_INVALID_TRANSITION, "status=${current.status.name}")
    is JobOutcome.Rejected -> throw ProblemException(rule.problem())
}

/** A request field that must be a UUID; anything else is a malformed request. */
internal fun String.uuidField(name: String): Uuid =
    runCatching { Uuid.parse(this) }.getOrNull() ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "$name is not a UUID")

/** A request field that must be an ISO-8601 time. */
internal fun String.instantField(name: String): Instant =
    runCatching { Instant.parse(this) }.getOrNull() ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "$name is not an ISO-8601 time")

/** A request field naming one of [E]'s constants. */
internal inline fun <reified E : Enum<E>> String.enumField(name: String): E =
    enumValues<E>().firstOrNull { it.name == this } ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "$name is not a known value")

/** A request position; out-of-range coordinates are malformed. */
internal fun LocationDto.toGeoPoint(): GeoPoint =
    runCatching { GeoPoint(lat, lng) }.getOrNull() ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "location is out of range")

/** Money on the wire. */
internal fun Money.toDto() = MoneyDto(fils)

/** A job for the caller; [showCommission] is false for customers. */
internal fun Job.toResponse(showCommission: Boolean) = JobResponse(
    id = id.toString(),
    code = publicCode,
    status = status.name,
    customerId = customerId.toString(),
    providerId = providerId?.toString(),
    categoryId = categoryId.toString(),
    assignedWorkerId = assignedWorkerId?.toString(),
    address = addressText,
    location = location?.let { LocationDto(it.latitude, it.longitude) },
    description = description,
    scheduledStart = scheduledStart?.toString(),
    visitFee = visitFee?.toDto(),
    repair = repair?.toDto(),
    discount = discount.toDto(),
    owedFee = owedFeeApplied.toDto(),
    total = total?.toDto(),
    amountDue = total?.let { it - minOf(discount, visitFee ?: Money.ZERO) + owedFeeApplied }?.toDto(),
    commission = commission?.takeIf { showCommission }?.toDto(),
    arrivedAt = arrivedAt?.toString(),
    cashReceivedAt = cashReceivedAt?.toString(),
    paymentConfirmedAt = paymentConfirmedAt?.toString(),
    version = version,
)

/** The job detail for the caller. */
internal fun JobDetail.toResponse(showCommission: Boolean) = JobDetailResponse(
    job = job.toResponse(showCommission),
    viewerRole = viewer.name,
    proposals = proposals.map { ProposalDto(it.id.toString(), it.round, it.proposedBy.name, it.proposedStart.toString(), it.status.name, it.expiresAt.toString()) },
    quotes = quotes.map { QuoteDto(it.id.toString(), it.version, it.amount.toDto(), it.description, it.status.name) },
    timeline = timeline.map { TimelineEntryDto(it.from?.name, it.to.name, it.actor.name, it.occurredAt.toString(), it.reason) },
)

/** A provider account after an admin decision. */
internal fun ProviderAccount.toResponse() = ProviderAccountResponse(id.toString(), type.name, status.name, statusReason)

/** A provider's balance. */
internal fun ProviderBalance.toResponse() = ProviderBalanceResponse(
    providerId = providerId.toString(),
    balance = balance.toDto(),
    overdue = overdue.toDto(),
    blocked = blocked,
    entries = entries.map { LedgerEntryDto(it.type.name, it.amount.toDto(), it.dueAt?.toString()) },
)

/** An open late check. */
internal fun LateCheck.toDto() = LateCheckDto(id.toString(), jobId.toString(), openedAt.toString())

/** An open dispute. */
internal fun Dispute.toDto() = DisputeDto(id.toString(), jobId.toString(), openedBy.toString(), reason, previousJobStatus.name)
