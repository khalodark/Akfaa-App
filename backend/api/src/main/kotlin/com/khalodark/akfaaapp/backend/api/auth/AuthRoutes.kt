package com.khalodark.akfaaapp.backend.api.auth

import com.khalodark.akfaaapp.backend.api.http.ProblemCode
import com.khalodark.akfaaapp.backend.api.http.ProblemException
import com.khalodark.akfaaapp.backend.api.http.ProblemExtras
import com.khalodark.akfaaapp.backend.api.http.respondProblem
import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.CompleteProfile
import com.khalodark.akfaaapp.backend.application.auth.DevOtpInbox
import com.khalodark.akfaaapp.backend.application.auth.Logout
import com.khalodark.akfaaapp.backend.application.auth.OriginHasher
import com.khalodark.akfaaapp.backend.application.auth.OtpOrigin
import com.khalodark.akfaaapp.backend.application.auth.OtpRequestResult
import com.khalodark.akfaaapp.backend.application.auth.OtpVerifyResult
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.ProfileResult
import com.khalodark.akfaaapp.backend.application.auth.RefreshResult
import com.khalodark.akfaaapp.backend.application.auth.RefreshSession
import com.khalodark.akfaaapp.backend.application.auth.RequestOtp
import com.khalodark.akfaaapp.backend.application.auth.SignIn
import com.khalodark.akfaaapp.backend.application.auth.SignInResult
import com.khalodark.akfaaapp.backend.application.auth.TokenPair
import com.khalodark.akfaaapp.backend.application.auth.User
import com.khalodark.akfaaapp.backend.application.auth.UserRepository
import com.khalodark.akfaaapp.backend.application.auth.VerifyOtp
import com.khalodark.akfaaapp.backend.application.time.Clock
import com.khalodark.akfaaapp.shared.apicontract.auth.DevOtpInboxBody
import com.khalodark.akfaaapp.shared.apicontract.auth.DevOtpInboxResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.MeResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpRequestBody
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpRequestedResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.OtpVerifyBody
import com.khalodark.akfaaapp.shared.apicontract.auth.ProfileBody
import com.khalodark.akfaaapp.shared.apicontract.auth.RefreshBody
import com.khalodark.akfaaapp.shared.apicontract.auth.SessionTokensResponse
import com.khalodark.akfaaapp.shared.apicontract.auth.SessionUser
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumberParse
import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.Authentication
import io.ktor.server.auth.authenticate
import io.ktor.server.auth.jwt.jwt
import io.ktor.server.auth.principal
import io.ktor.server.plugins.origin
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlin.math.max
import kotlin.time.Instant

/** Name of the Ktor authentication provider that checks `Authorization: Bearer <access JWT>`. */
const val ACCESS_TOKEN_AUTH = "access-token"

/** Request header naming the calling app: `customer`, `provider` or `admin` (API.md §1). */
const val APP_HEADER = "X-App"

private val deviceIdPattern = Regex("[A-Za-z0-9._-]{1,64}")
private const val MAX_CODE_LENGTH = 12

/** The use cases and helpers the auth routes call. Routes stay thin: parse, call, map. */
data class AuthEndpoints(
    val requestOtp: RequestOtp,
    val verifyOtp: VerifyOtp,
    val signIn: SignIn,
    val refresh: RefreshSession,
    val logout: Logout,
    val completeProfile: CompleteProfile,
    val users: UserRepository,
    val originHasher: OriginHasher,
    val clock: Clock,
)

/** Checks access tokens on routes inside `authenticate(ACCESS_TOKEN_AUTH)`; failures are 401 problems. */
fun Application.installAccessTokenAuthentication(tokens: JwtAccessTokens, clock: Clock) {
    install(Authentication) {
        jwt(ACCESS_TOKEN_AUTH) {
            verifier { _ -> tokens.verifierAt(clock.now()) }
            validate { credential -> tokens.principalOf(credential.payload) }
            challenge { _, _ -> call.respondProblem(ProblemCode.AUTH_UNAUTHENTICATED) }
        }
    }
}

/** `/api/v1/auth/…`, `/api/v1/me` and the profile step `/api/v1/me/profile` (API.md §2, Auth). */
fun Route.authRoutes(endpoints: AuthEndpoints) {
    route("/api/v1") {
        route("/auth") {
            post("/otp/request") {
                call.clientApp()
                val body = call.receive<OtpRequestBody>()
                val phone = parsePhone(body.phone)
                val origin = OtpOrigin(
                    ipHash = endpoints.originHasher.hash(call.request.origin.remoteHost),
                    deviceHash = endpoints.originHasher.hash(deviceId(body.deviceId)),
                )
                when (val result = endpoints.requestOtp(phone, origin)) {
                    is OtpRequestResult.Sent ->
                        call.respond(OtpRequestedResponse(result.expiresAt.toString(), result.resendAt.toString()))
                    is OtpRequestResult.TooSoon -> throw retryLater(ProblemCode.AUTH_OTP_TOO_SOON, result.retryAt, endpoints.clock)
                    is OtpRequestResult.RateLimited -> throw retryLater(ProblemCode.AUTH_OTP_RATE_LIMITED, result.retryAt, endpoints.clock)
                    is OtpRequestResult.Locked -> throw retryLater(ProblemCode.AUTH_OTP_LOCKED, result.until, endpoints.clock)
                }
            }

            post("/otp/verify") {
                val app = call.clientApp()
                val body = call.receive<OtpVerifyBody>()
                val phone = parsePhone(body.phone)
                val deviceId = deviceId(body.deviceId)
                if (body.code.length > MAX_CODE_LENGTH) throw ProblemException(ProblemCode.MALFORMED_REQUEST, "code is too long")
                when (val verified = endpoints.verifyOtp(phone, body.code)) {
                    is OtpVerifyResult.Verified -> Unit
                    is OtpVerifyResult.WrongCode ->
                        throw ProblemException(ProblemCode.AUTH_OTP_WRONG, extras = ProblemExtras(attemptsLeft = verified.attemptsLeft))
                    OtpVerifyResult.Expired -> throw ProblemException(ProblemCode.AUTH_OTP_EXPIRED)
                    OtpVerifyResult.NoActiveCode -> throw ProblemException(ProblemCode.AUTH_OTP_NOT_FOUND)
                    is OtpVerifyResult.Locked -> throw retryLater(ProblemCode.AUTH_OTP_LOCKED, verified.until, endpoints.clock)
                }
                when (val signedIn = endpoints.signIn(phone, app, deviceId)) {
                    is SignInResult.SignedIn -> call.respond(signedIn.tokens.toResponse(signedIn.principal, signedIn.profileComplete))
                    SignInResult.AccountBlocked -> throw ProblemException(ProblemCode.ACCOUNT_BLOCKED)
                    SignInResult.NotAllowed -> throw ProblemException(ProblemCode.AUTH_APP_NOT_ALLOWED)
                }
            }

            post("/token/refresh") {
                val body = call.receive<RefreshBody>()
                when (val result = endpoints.refresh(body.refreshToken)) {
                    is RefreshResult.Refreshed -> call.respond(result.tokens.toResponse(result.principal, result.profileComplete))
                    RefreshResult.Invalid -> throw ProblemException(ProblemCode.AUTH_REFRESH_INVALID)
                    RefreshResult.AccountBlocked -> throw ProblemException(ProblemCode.ACCOUNT_BLOCKED)
                }
            }

            authenticate(ACCESS_TOKEN_AUTH) {
                post("/logout") {
                    endpoints.logout(call.requirePrincipal().sessionId)
                    call.respond(HttpStatusCode.NoContent)
                }
            }
        }

        authenticate(ACCESS_TOKEN_AUTH) {
            get("/me") {
                val principal = call.requirePrincipal()
                val user = endpoints.users.findById(principal.userId) ?: throw ProblemException(ProblemCode.AUTH_UNAUTHENTICATED)
                call.respond(user.toMe(principal))
            }

            put("/me/profile") {
                val principal = call.requirePrincipal()
                val body = call.receive<ProfileBody>()
                when (val result = endpoints.completeProfile(principal.userId, body.displayName, body.acceptTerms)) {
                    is ProfileResult.Completed -> call.respond(result.user.toMe(principal))
                    ProfileResult.NameInvalid -> throw ProblemException(ProblemCode.PROFILE_NAME_INVALID)
                    ProfileResult.TermsNotAccepted -> throw ProblemException(ProblemCode.PROFILE_TERMS_REQUIRED)
                    ProfileResult.UserNotFound -> throw ProblemException(ProblemCode.AUTH_UNAUTHENTICATED)
                }
            }
        }
    }
}

/**
 * Development only: `POST /dev/otp-inbox` reads the last code "sent" to a phone, so developers can
 * sign in without SMS. The app installs this route only in the development environment.
 */
fun Route.devOtpRoutes(inbox: DevOtpInbox) {
    post("/dev/otp-inbox") {
        val phone = parsePhone(call.receive<DevOtpInboxBody>().phone)
        val code = inbox.latest(phone) ?: throw ProblemException(ProblemCode.NOT_FOUND, "No code was sent to this phone")
        call.respond(DevOtpInboxResponse(code))
    }
}

/** The calling app from `X-App`; a missing or unknown value is a malformed request. */
private fun ApplicationCall.clientApp(): ClientApp =
    request.headers[APP_HEADER]?.uppercase()?.let { header -> ClientApp.entries.firstOrNull { it.name == header } }
        ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "$APP_HEADER must be customer, provider or admin")

/** The authenticated principal; only called inside `authenticate`, so it is always there. */
internal fun ApplicationCall.requirePrincipal(): Principal =
    principal<Principal>() ?: throw ProblemException(ProblemCode.AUTH_UNAUTHENTICATED)

/** Normalizes a typed phone number or answers 400 `auth.phone_invalid` (the reason stays out of logs). */
private fun parsePhone(input: String): PhoneNumber = when (val parsed = PhoneNumber.parse(input)) {
    is PhoneNumberParse.Valid -> parsed.phone
    is PhoneNumberParse.Invalid -> throw ProblemException(ProblemCode.AUTH_PHONE_INVALID, parsed.error.name)
}

/** A device ID made by the app: 1-64 characters of `[A-Za-z0-9._-]`. */
private fun deviceId(value: String): String =
    value.takeIf(deviceIdPattern::matches) ?: throw ProblemException(ProblemCode.MALFORMED_REQUEST, "deviceId is invalid")

/** A 429 problem with `retryAt` and a `Retry-After` header in whole seconds. */
private fun retryLater(code: ProblemCode, retryAt: Instant, clock: Clock): ProblemException {
    val seconds = max(0, (retryAt - clock.now()).inWholeSeconds)
    return ProblemException(code, extras = ProblemExtras(retryAt = retryAt, retryAfterSeconds = seconds))
}

/** The response of verify and refresh. */
private fun TokenPair.toResponse(principal: Principal, profileComplete: Boolean) = SessionTokensResponse(
    accessToken = accessToken,
    accessTokenExpiresAt = accessTokenExpiresAt.toString(),
    refreshToken = refreshToken,
    refreshTokenExpiresAt = refreshTokenExpiresAt.toString(),
    user = SessionUser(principal.userId.toString(), principal.app.name, principal.roles.map { it.name }.sorted(), profileComplete),
)

/** The `/me` body for [principal]'s session. */
private fun User.toMe(principal: Principal) = MeResponse(
    id = id.toString(),
    phone = phone.e164,
    app = principal.app.name,
    roles = principal.roles.map { it.name }.sorted(),
    displayName = displayName,
    profileComplete = profileComplete,
)
