package com.khalodark.akfaaapp.backend.api.auth

import com.khalodark.akfaaapp.backend.api.http.installJson
import com.khalodark.akfaaapp.backend.api.http.installProblemDetails
import com.khalodark.akfaaapp.backend.api.http.installRequestIds
import com.khalodark.akfaaapp.backend.application.auth.DevOtpInbox
import com.khalodark.akfaaapp.backend.application.auth.InMemoryAdminAllowlist
import com.khalodark.akfaaapp.backend.application.auth.InMemoryOtpChallengeRepository
import com.khalodark.akfaaapp.backend.application.auth.InMemorySessionRepository
import com.khalodark.akfaaapp.backend.application.auth.InMemoryUserRepository
import com.khalodark.akfaaapp.backend.application.auth.FakeOtpHasher
import com.khalodark.akfaaapp.backend.application.auth.FixedOtpCodeGenerator
import com.khalodark.akfaaapp.backend.application.auth.Logout
import com.khalodark.akfaaapp.backend.application.auth.OtpPolicy
import com.khalodark.akfaaapp.backend.application.auth.OtpSender
import com.khalodark.akfaaapp.backend.application.auth.RefreshSession
import com.khalodark.akfaaapp.backend.application.auth.RequestOtp
import com.khalodark.akfaaapp.backend.application.auth.SequentialRefreshTokens
import com.khalodark.akfaaapp.backend.application.auth.SessionPolicy
import com.khalodark.akfaaapp.backend.application.auth.SignIn
import com.khalodark.akfaaapp.backend.application.auth.UserStatus
import com.khalodark.akfaaapp.backend.application.auth.VerifyOtp
import com.khalodark.akfaaapp.backend.application.time.MutableClock
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import io.ktor.client.request.HttpRequestBuilder
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import com.khalodark.akfaaapp.backend.application.auth.CompleteProfile
import kotlinx.serialization.json.boolean
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class AuthRoutesTest {

    private val start = Instant.parse("2026-12-08T09:00:00Z")
    private val clock = MutableClock(start)
    private val phone = "0791234567"
    private val e164 = PhoneNumber.fromE164("+962791234567")!!
    private val adminPhone = PhoneNumber.fromE164("+962781111111")!!
    private val inbox = DevOtpInbox()
    private val sender = OtpSender { to, code -> inbox.put(to, code) }
    private val challenges = InMemoryOtpChallengeRepository()
    private val users = InMemoryUserRepository()
    private val sessions = InMemorySessionRepository()
    private val otpPolicy = OtpPolicy(maxSendsPerIpPerHour = 50, maxSendsPerDevicePerHour = 50)
    private val sessionPolicy = SessionPolicy()
    private val jwt = JwtAccessTokens(JwtKeys.generate("test"), sessionPolicy.accessTokenTtl)
    private val refreshTokens = SequentialRefreshTokens()
    private val endpoints = AuthEndpoints(
        requestOtp = RequestOtp(challenges, sender, FixedOtpCodeGenerator(*Array(20) { "48291$it".take(6) }), FakeOtpHasher, clock, otpPolicy),
        verifyOtp = VerifyOtp(challenges, FakeOtpHasher, clock, otpPolicy),
        signIn = SignIn(users, InMemoryAdminAllowlist(setOf(adminPhone)), sessions, refreshTokens, jwt, clock, sessionPolicy),
        refresh = RefreshSession(users, sessions, refreshTokens, jwt, clock, sessionPolicy),
        logout = Logout(sessions, clock),
        completeProfile = CompleteProfile(users, clock),
        users = users,
        originHasher = { "h($it)" },
        clock = clock,
    )

    private fun authTest(block: suspend ApplicationTestBuilder.() -> Unit) = testApplication {
        application {
            installRequestIds()
            installProblemDetails()
            installJson()
            installAccessTokenAuthentication(jwt, clock)
            routing {
                authRoutes(endpoints)
                devOtpRoutes(inbox)
            }
        }
        block()
    }

    private fun HttpRequestBuilder.json(body: String, app: String? = "customer") {
        contentType(ContentType.Application.Json)
        app?.let { header("X-App", it) }
        setBody(body)
    }

    private suspend fun HttpResponse.json(): JsonObject = Json.parseToJsonElement(bodyAsText()).jsonObject

    private suspend fun ApplicationTestBuilder.requestCode(phone: String = this@AuthRoutesTest.phone, app: String = "customer") =
        client.post("/api/v1/auth/otp/request") { json("""{"phone":"$phone","deviceId":"device-1"}""", app) }

    private suspend fun ApplicationTestBuilder.verify(code: String, phone: String = this@AuthRoutesTest.phone, app: String = "customer") =
        client.post("/api/v1/auth/otp/verify") { json("""{"phone":"$phone","code":"$code","deviceId":"device-1"}""", app) }

    private suspend fun ApplicationTestBuilder.signIn(phone: String = this@AuthRoutesTest.phone, app: String = "customer"): JsonObject {
        requestCode(phone, app)
        val code = inbox.latest(PhoneNumber.fromE164(normalize(phone))!!)!!
        return verify(code, phone, app).also { assertEquals(HttpStatusCode.OK, it.status) }.json()
    }

    private fun normalize(phone: String) = (PhoneNumber.parse(phone) as com.khalodark.akfaaapp.shared.domain.identity.PhoneNumberParse.Valid).phone.e164

    @Test
    fun `requesting a code answers when it expires and when a resend is allowed`() = authTest {
        val response = requestCode()

        assertEquals(HttpStatusCode.OK, response.status)
        val body = response.json()
        assertEquals("2026-12-08T09:05:00Z", body["expiresAt"]!!.jsonPrimitive.content)
        assertEquals("2026-12-08T09:01:00Z", body["resendAt"]!!.jsonPrimitive.content)
        assertEquals("h(device-1)", challenges.challenges.single().deviceHash)
    }

    @Test
    fun `an invalid phone is a 400 with a stable code`() = authTest {
        val response = requestCode(phone = "065001234")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals("auth.phone_invalid", response.json()["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a missing or unknown X-App header is a malformed request`() = authTest {
        val missing = client.post("/api/v1/auth/otp/request") { json("""{"phone":"$phone","deviceId":"d"}""", app = null) }
        val unknown = client.post("/api/v1/auth/otp/request") { json("""{"phone":"$phone","deviceId":"d"}""", app = "web") }

        assertEquals(HttpStatusCode.BadRequest, missing.status)
        assertEquals(HttpStatusCode.BadRequest, unknown.status)
    }

    @Test
    fun `a resend too soon is a 429 with Retry-After and retryAt`() = authTest {
        requestCode()
        val response = requestCode()

        assertEquals(HttpStatusCode.TooManyRequests, response.status)
        assertEquals("60", response.headers[HttpHeaders.RetryAfter])
        val body = response.json()
        assertEquals("auth.otp_too_soon", body["code"]!!.jsonPrimitive.content)
        assertEquals("2026-12-08T09:01:00Z", body["retryAt"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the right code signs in and returns tokens and the user`() = authTest {
        val body = signIn()

        assertEquals("refresh-1", body["refreshToken"]!!.jsonPrimitive.content)
        assertEquals("2026-12-08T09:15:00Z", body["accessTokenExpiresAt"]!!.jsonPrimitive.content)
        val user = body["user"]!!.jsonObject
        assertEquals("CUSTOMER", user["app"]!!.jsonPrimitive.content)
        assertEquals(listOf("CUSTOMER"), user["roles"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun `a wrong code says how many attempts are left`() = authTest {
        requestCode()
        val response = verify("000000")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        val body = response.json()
        assertEquals("auth.otp_wrong", body["code"]!!.jsonPrimitive.content)
        assertEquals(4, body["attemptsLeft"]!!.jsonPrimitive.int)
    }

    @Test
    fun `an expired code and a missing code have their own codes`() = authTest {
        assertEquals("auth.otp_not_found", verify("482910").json()["code"]!!.jsonPrimitive.content)

        requestCode()
        clock.advanceBy(5.minutes)
        assertEquals("auth.otp_expired", verify("482910").json()["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun `a non-allowlisted phone cannot sign in to the admin app`() = authTest {
        requestCode(app = "admin")
        val response = verify(inbox.latest(e164)!!, app = "admin")

        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertEquals("auth.app_not_allowed", response.json()["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun `an allowlisted phone gets an admin session`() = authTest {
        val body = signIn(phone = "+962781111111", app = "admin")

        assertEquals(listOf("ADMIN"), body["user"]!!.jsonObject["roles"]!!.jsonArray.map { it.jsonPrimitive.content })
    }

    @Test
    fun `a suspended account gets account blocked`() = authTest {
        signIn()
        users.setStatus(e164, UserStatus.SUSPENDED)
        clock.advanceBy(2.minutes)
        requestCode()
        val response = verify(inbox.latest(e164)!!)

        assertEquals(HttpStatusCode.Forbidden, response.status)
        assertEquals("account.blocked", response.json()["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun `refresh rotates the token and a reused one is refused`() = authTest {
        signIn()
        val refreshed = client.post("/api/v1/auth/token/refresh") { json("""{"refreshToken":"refresh-1"}""") }
        assertEquals(HttpStatusCode.OK, refreshed.status)
        assertEquals("refresh-2", refreshed.json()["refreshToken"]!!.jsonPrimitive.content)

        val reused = client.post("/api/v1/auth/token/refresh") { json("""{"refreshToken":"refresh-1"}""") }
        assertEquals(HttpStatusCode.Unauthorized, reused.status)
        assertEquals("auth.refresh_invalid", reused.json()["code"]!!.jsonPrimitive.content)
    }

    @Test
    fun `me needs a valid access token`() = authTest {
        assertEquals(HttpStatusCode.Unauthorized, client.get("/api/v1/me").status)
        assertEquals(
            "auth.unauthenticated",
            client.get("/api/v1/me") { bearerAuth("not-a-token") }.json()["code"]!!.jsonPrimitive.content,
        )

        val token = signIn()["accessToken"]!!.jsonPrimitive.content
        val me = client.get("/api/v1/me") { bearerAuth(token) }
        assertEquals(HttpStatusCode.OK, me.status)
        assertEquals("+962791234567", me.json()["phone"]!!.jsonPrimitive.content)
    }

    @Test
    fun `the profile step saves the name and terms, and sign-in, refresh and me report it`() = authTest {
        val signedIn = signIn()
        assertEquals(false, signedIn["user"]!!.jsonObject["profileComplete"]!!.jsonPrimitive.boolean)
        val token = signedIn["accessToken"]!!.jsonPrimitive.content

        val saved = client.put("/api/v1/me/profile") {
            bearerAuth(token)
            json("""{"displayName":"  Ahmad  Saleh ","acceptTerms":true}""", app = null)
        }

        assertEquals(HttpStatusCode.OK, saved.status, saved.bodyAsText())
        assertEquals("Ahmad Saleh", saved.json()["displayName"]!!.jsonPrimitive.content)
        assertEquals(true, saved.json()["profileComplete"]!!.jsonPrimitive.boolean)
        assertEquals(true, client.get("/api/v1/me") { bearerAuth(token) }.json()["profileComplete"]!!.jsonPrimitive.boolean)
        val refreshed = client.post("/api/v1/auth/token/refresh") { json("""{"refreshToken":"refresh-1"}""", app = null) }
        assertEquals(true, refreshed.json()["user"]!!.jsonObject["profileComplete"]!!.jsonPrimitive.boolean)
    }

    @Test
    fun `the profile step refuses a bad name or unaccepted terms, and needs a token`() = authTest {
        val token = signIn()["accessToken"]!!.jsonPrimitive.content
        suspend fun put(body: String) = client.put("/api/v1/me/profile") { bearerAuth(token); json(body, app = null) }

        val badName = put("""{"displayName":"1","acceptTerms":true}""")
        assertEquals(HttpStatusCode.UnprocessableEntity, badName.status)
        assertEquals("profile.name_invalid", badName.json()["code"]!!.jsonPrimitive.content)
        val noTerms = put("""{"displayName":"Ahmad","acceptTerms":false}""")
        assertEquals(HttpStatusCode.UnprocessableEntity, noTerms.status)
        assertEquals("profile.terms_required", noTerms.json()["code"]!!.jsonPrimitive.content)
        assertEquals(HttpStatusCode.Unauthorized, client.put("/api/v1/me/profile") { json("{}", app = null) }.status)
    }

    @Test
    fun `logout ends the session so the refresh token stops working`() = authTest {
        val token = signIn()["accessToken"]!!.jsonPrimitive.content
        assertEquals(HttpStatusCode.Unauthorized, client.post("/api/v1/auth/logout").status)

        assertEquals(HttpStatusCode.NoContent, client.post("/api/v1/auth/logout") { bearerAuth(token) }.status)
        val refresh = client.post("/api/v1/auth/token/refresh") { json("""{"refreshToken":"refresh-1"}""") }
        assertEquals(HttpStatusCode.Unauthorized, refresh.status)
    }

    @Test
    fun `the development inbox returns the last code, and 404 when there is none`() = authTest {
        assertEquals(HttpStatusCode.NotFound, client.post("/dev/otp-inbox") { json("""{"phone":"$phone"}""") }.status)

        requestCode()
        val response = client.post("/dev/otp-inbox") { json("""{"phone":"$phone"}""") }
        assertEquals(HttpStatusCode.OK, response.status)
        assertTrue(response.json()["code"]!!.jsonPrimitive.content.length == 6)
    }
}
