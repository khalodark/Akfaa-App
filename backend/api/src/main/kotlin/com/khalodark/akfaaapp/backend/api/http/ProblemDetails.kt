package com.khalodark.akfaaapp.backend.api.http

import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.application.log
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.CannotTransformContentToTypeException
import io.ktor.server.plugins.ContentTransformationException
import io.ktor.server.plugins.UnsupportedMediaTypeException
import io.ktor.server.plugins.callid.callId
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant

/** `application/problem+json` (RFC 9457). */
val ProblemJson: ContentType = ContentType("application", "problem+json")

/**
 * Stable error codes (API.md §1). Clients show localized text based on [code], never on `detail`,
 * so a code is never renamed or reused for a different meaning.
 */
enum class ProblemCode(val code: String, val status: HttpStatusCode, val title: String) {
    MALFORMED_REQUEST("request.malformed", HttpStatusCode.BadRequest, "Malformed request"),
    NOT_FOUND("request.not_found", HttpStatusCode.NotFound, "Not found"),
    METHOD_NOT_ALLOWED("request.method_not_allowed", HttpStatusCode.MethodNotAllowed, "Method not allowed"),
    UNSUPPORTED_MEDIA_TYPE(
        "request.unsupported_media_type",
        HttpStatusCode.UnsupportedMediaType,
        "Unsupported media type",
    ),
    IDEMPOTENCY_KEY_INVALID(
        "request.idempotency_key_invalid",
        HttpStatusCode.BadRequest,
        "Invalid Idempotency-Key header",
    ),
    IDEMPOTENCY_KEY_REUSED(
        "request.idempotency_key_reused",
        HttpStatusCode.UnprocessableEntity,
        "Idempotency key reused with a different request",
    ),
    IDEMPOTENCY_IN_PROGRESS(
        "request.idempotency_in_progress",
        HttpStatusCode.Conflict,
        "A request with this idempotency key is still in progress",
    ),
    AUTH_PHONE_INVALID("auth.phone_invalid", HttpStatusCode.BadRequest, "Not a supported mobile number"),
    AUTH_OTP_TOO_SOON("auth.otp_too_soon", HttpStatusCode.TooManyRequests, "A code was sent moments ago"),
    AUTH_OTP_RATE_LIMITED("auth.otp_rate_limited", HttpStatusCode.TooManyRequests, "Too many codes requested"),
    AUTH_OTP_LOCKED("auth.otp_locked", HttpStatusCode.TooManyRequests, "Too many wrong codes"),
    AUTH_OTP_WRONG("auth.otp_wrong", HttpStatusCode.BadRequest, "Wrong code"),
    AUTH_OTP_EXPIRED("auth.otp_expired", HttpStatusCode.BadRequest, "The code has expired"),
    AUTH_OTP_NOT_FOUND("auth.otp_not_found", HttpStatusCode.BadRequest, "No code is waiting for this phone"),
    AUTH_APP_NOT_ALLOWED("auth.app_not_allowed", HttpStatusCode.Forbidden, "This phone may not use this app"),
    AUTH_REFRESH_INVALID("auth.refresh_invalid", HttpStatusCode.Unauthorized, "Sign in again"),
    AUTH_UNAUTHENTICATED("auth.unauthenticated", HttpStatusCode.Unauthorized, "Authentication required"),
    ACCOUNT_BLOCKED("account.blocked", HttpStatusCode.Forbidden, "The account is blocked"),
    PROFILE_NAME_INVALID("profile.name_invalid", HttpStatusCode.UnprocessableEntity, "The name needs 2 to 60 characters with letters"),
    PROFILE_TERMS_REQUIRED("profile.terms_required", HttpStatusCode.UnprocessableEntity, "The terms must be accepted"),
    REQUEST_FORBIDDEN("request.forbidden", HttpStatusCode.Forbidden, "Not allowed for this account"),
    REQUEST_REASON_REQUIRED("request.reason_required", HttpStatusCode.UnprocessableEntity, "A reason is required"),
    JOB_INVALID_TRANSITION("job.invalid_transition", HttpStatusCode.Conflict, "Not possible in the job's current status"),
    JOB_CANCEL_WINDOW_CLOSED("job.cancel_window_closed", HttpStatusCode.UnprocessableEntity, "Too close to the visit to cancel"),
    JOB_PROPOSAL_TOO_SOON("job.proposal_too_soon", HttpStatusCode.UnprocessableEntity, "The proposed time is too soon"),
    JOB_OWN_PROPOSAL("job.own_proposal", HttpStatusCode.UnprocessableEntity, "The other side must answer this proposal"),
    JOB_PROVIDER_UNAVAILABLE("job.provider_unavailable", HttpStatusCode.UnprocessableEntity, "The provider cannot take jobs now"),
    JOB_CATEGORY_NOT_OFFERED("job.category_not_offered", HttpStatusCode.UnprocessableEntity, "The provider does not offer this service"),
    JOB_BOOKING_CLOSED("job.booking_closed", HttpStatusCode.UnprocessableEntity, "Booking is closed: no visit fee is set"),
    JOB_NOT_A_COMPANY("job.not_a_company", HttpStatusCode.UnprocessableEntity, "Only companies assign workers"),
    JOB_WORKER_INVALID("job.worker_invalid", HttpStatusCode.UnprocessableEntity, "Not a worker of this provider"),
    JOB_WORKER_REQUIRED("job.worker_required", HttpStatusCode.UnprocessableEntity, "Assign a worker first"),
    JOB_LOCATION_REQUIRED("job.location_required", HttpStatusCode.UnprocessableEntity, "A location is required"),
    JOB_NOT_AT_ADDRESS("job.not_at_address", HttpStatusCode.UnprocessableEntity, "Not at the job address"),
    JOB_NOT_HOME_TOO_EARLY("job.not_home_too_early", HttpStatusCode.UnprocessableEntity, "Wait longer before reporting"),
    JOB_NO_MESSAGE_SENT("job.no_message_sent", HttpStatusCode.UnprocessableEntity, "Message the customer first"),
    JOB_QUOTE_NOT_INCREASE("job.quote_not_increase", HttpStatusCode.UnprocessableEntity, "A new quote must raise the price"),
    JOB_AMOUNT_MISMATCH("job.amount_mismatch", HttpStatusCode.UnprocessableEntity, "The amount differs from the amount due"),
    JOB_NOT_LATE_YET("job.not_late_yet", HttpStatusCode.UnprocessableEntity, "The provider is not late yet"),
    JOB_ALREADY_RATED("job.already_rated", HttpStatusCode.UnprocessableEntity, "Already rated"),
    JOB_RATING_INVALID("job.rating_invalid", HttpStatusCode.UnprocessableEntity, "Stars must be 1 to 5"),
    MONEY_AMOUNT_INVALID("money.amount_invalid", HttpStatusCode.UnprocessableEntity, "Invalid amount"),
    PROVIDER_STATUS_INVALID("provider.status_invalid", HttpStatusCode.UnprocessableEntity, "Not possible in the provider's current status"),
    CHAT_MESSAGE_INVALID("chat.message_invalid", HttpStatusCode.UnprocessableEntity, "Invalid message"),
    CHAT_MEDIA_INVALID("chat.media_invalid", HttpStatusCode.UnprocessableEntity, "Media not allowed"),
    CHAT_MESSAGE_ID_TAKEN("chat.message_id_taken", HttpStatusCode.Conflict, "Message ID already used"),
    DISCOVERY_RADIUS_INVALID("discovery.radius_invalid", HttpStatusCode.UnprocessableEntity, "Search radius must be 1 m to 50 km"),
    SERVICE_UNAVAILABLE("service.unavailable", HttpStatusCode.ServiceUnavailable, "Service unavailable"),
    INTERNAL("internal.unexpected", HttpStatusCode.InternalServerError, "Unexpected error"),
}

/**
 * The problem body. `type` is a relative URI until the API domain is chosen (open item O-8).
 * [retryAt] (ISO-8601) and [attemptsLeft] are RFC 9457 extension members, set only where they apply.
 */
@Serializable
data class Problem(
    val type: String,
    val title: String,
    val status: Int,
    val code: String,
    val detail: String? = null,
    val requestId: String? = null,
    val retryAt: String? = null,
    val attemptsLeft: Int? = null,
)

/** What a problem may add for the client: when to retry (also sent as `Retry-After`) and tries left. */
data class ProblemExtras(val retryAt: Instant? = null, val retryAfterSeconds: Long? = null, val attemptsLeft: Int? = null)

/** Thrown by routes and plugins to answer with a problem. [detail] must not contain personal data. */
class ProblemException(
    val problemCode: ProblemCode,
    val detail: String? = null,
    val extras: ProblemExtras = ProblemExtras(),
) : RuntimeException(problemCode.code)

private val problemJson = Json { explicitNulls = false }

/** Responds with an RFC 9457 problem+json body for [code], carrying the request ID. */
suspend fun ApplicationCall.respondProblem(code: ProblemCode, detail: String? = null, extras: ProblemExtras = ProblemExtras()) {
    val problem = Problem(
        type = "/problems/${code.code}",
        title = code.title,
        status = code.status.value,
        code = code.code,
        detail = detail,
        requestId = callId,
        retryAt = extras.retryAt?.toString(),
        attemptsLeft = extras.attemptsLeft,
    )
    extras.retryAfterSeconds?.let { response.header(HttpHeaders.RetryAfter, it.toString()) }
    respondText(problemJson.encodeToString(Problem.serializer(), problem), ProblemJson, code.status)
}

/**
 * Turns every error into a problem. Unexpected exceptions are logged, passed to [onUnexpectedError]
 * (error tracking) and answered with a generic 500 that reveals nothing about the cause.
 */
fun Application.installProblemDetails(
    onUnexpectedError: (cause: Throwable, requestId: String?) -> Unit = { _, _ -> },
) {
    install(StatusPages) {
        exception<ProblemException> { call, cause -> call.respondProblem(cause.problemCode, cause.detail, cause.extras) }
        exception<UnsupportedMediaTypeException> { call, _ -> call.respondProblem(ProblemCode.UNSUPPORTED_MEDIA_TYPE) }
        // No converter for the request's Content-Type (Ktor's own default answer is 415 too).
        exception<CannotTransformContentToTypeException> { call, _ ->
            call.respondProblem(ProblemCode.UNSUPPORTED_MEDIA_TYPE)
        }
        exception<ContentTransformationException> { call, _ -> call.respondProblem(ProblemCode.MALFORMED_REQUEST) }
        exception<BadRequestException> { call, _ -> call.respondProblem(ProblemCode.MALFORMED_REQUEST) }
        exception<Throwable> { call, cause ->
            call.application.log.error("Unhandled error", cause)
            onUnexpectedError(cause, call.callId)
            call.respondProblem(ProblemCode.INTERNAL)
        }
        status(HttpStatusCode.NotFound) { call, _ -> call.respondProblem(ProblemCode.NOT_FOUND) }
        status(HttpStatusCode.MethodNotAllowed) { call, _ -> call.respondProblem(ProblemCode.METHOD_NOT_ALLOWED) }
    }
}
