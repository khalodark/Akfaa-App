package com.khalodark.akfaaapp.client.data.auth

import com.khalodark.akfaaapp.client.core.network.ApiClient
import com.khalodark.akfaaapp.client.core.network.ApiConfig
import com.khalodark.akfaaapp.client.core.network.SessionStore
import com.khalodark.akfaaapp.client.core.network.StoredSession
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumberParse
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.io.IOException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant

class RemoteAuthRepositoryTest {
    private val phone = (PhoneNumber.parse("0791234567") as PhoneNumberParse.Valid).phone
    private val secure = InMemorySecureStore()
    private val sessions = SessionStore(secure)
    private val seen = mutableListOf<HttpRequestData>()

    private fun repository(handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData): RemoteAuthRepository {
        val api = ApiClient(ApiConfig("http://backend.test/", "customer"), sessions, MockEngine { seen += it; handler(it) })
        return RemoteAuthRepository(api, sessions, secure)
    }

    private fun MockRequestHandleScope.json(body: String) =
        respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.problem(code: String, status: HttpStatusCode, extra: String = "") = respond(
        """{"type":"/problems/$code","title":"t","status":${status.value},"code":"$code"$extra}""",
        status,
        headersOf(HttpHeaders.ContentType, "application/problem+json"),
    )

    private val tokens =
        """{"accessToken":"access-1","accessTokenExpiresAt":"2026-12-08T09:15:00Z","refreshToken":"refresh-1","refreshTokenExpiresAt":"2027-01-07T09:00:00Z","user":{"id":"u-1","app":"CUSTOMER","roles":["CUSTOMER"],"profileComplete":false}}"""

    private fun HttpRequestData.bodyText() = (body as OutgoingContent.ByteArrayContent).bytes().decodeToString()

    @Test
    fun `requesting a code sends the phone in E164 with a device ID that stays the same`() = runTest {
        val repository = repository { json("""{"expiresAt":"2026-12-08T09:05:00Z","resendAt":"2026-12-08T09:01:00Z"}""") }

        val first = repository.requestCode(phone)
        repository.requestCode(phone)

        assertEquals(CodeRequest.Sent(resendAt = Instant.parse("2026-12-08T09:01:00Z"), expiresAt = Instant.parse("2026-12-08T09:05:00Z")), first)
        val deviceIds = seen.map { Regex("\"deviceId\":\"([^\"]+)\"").find(it.bodyText())!!.groupValues[1] }
        assertEquals(1, deviceIds.toSet().size)
        assertTrue(seen.all { "\"phone\":\"+962791234567\"" in it.bodyText() })
    }

    @Test
    fun `rate limits and lockouts carry the time to try again`() = runTest {
        val retryAt = ""","retryAt":"2026-12-08T09:01:00Z""""
        val cases = mapOf(
            "auth.otp_too_soon" to AuthError.TooSoon(Instant.parse("2026-12-08T09:01:00Z")),
            "auth.otp_rate_limited" to AuthError.RateLimited(Instant.parse("2026-12-08T09:01:00Z")),
            "auth.otp_locked" to AuthError.Locked(Instant.parse("2026-12-08T09:01:00Z")),
        )
        cases.forEach { (code, expected) ->
            val result = repository { problem(code, HttpStatusCode.TooManyRequests, retryAt) }.requestCode(phone)
            assertEquals(CodeRequest.Failed(expected), result, code)
        }
    }

    @Test
    fun `a verified code stores the session and the state becomes signed in`() = runTest {
        val repository = repository { json(tokens) }

        val result = repository.verifyCode(phone, "123456")

        assertEquals(CodeVerification.SignedIn, result)
        assertEquals("refresh-1", sessions.current()?.refreshToken)
        assertEquals(SessionState.SignedIn(userId = "u-1", app = "CUSTOMER", roles = listOf("CUSTOMER"), profileComplete = false), repository.session.first())
    }

    @Test
    fun `verify failures map to errors the screen can explain`() = runTest {
        val cases = listOf(
            Triple("auth.otp_wrong", HttpStatusCode.BadRequest, ""","attemptsLeft":2""") to AuthError.WrongCode(attemptsLeft = 2),
            Triple("auth.otp_expired", HttpStatusCode.BadRequest, "") to AuthError.CodeExpired,
            Triple("auth.otp_not_found", HttpStatusCode.BadRequest, "") to AuthError.NoActiveCode,
            Triple("auth.app_not_allowed", HttpStatusCode.Forbidden, "") to AuthError.NotAllowed,
            Triple("account.blocked", HttpStatusCode.Forbidden, "") to AuthError.AccountBlocked,
            Triple("internal.unexpected", HttpStatusCode.InternalServerError, "") to AuthError.Unexpected,
        )
        cases.forEach { (answer, expected) ->
            val (code, status, extra) = answer
            val result = repository { problem(code, status, extra) }.verifyCode(phone, "000000")
            assertEquals(CodeVerification.Failed(expected), result, code)
        }
        assertNull(sessions.current())
    }

    @Test
    fun `no connection is reported as such`() = runTest {
        val result = repository { throw IOException("offline") }.requestCode(phone)

        assertEquals(CodeRequest.Failed(AuthError.NoConnection), result)
    }

    @Test
    fun `sign-out tells the backend and wipes the tokens even when the backend cannot be reached`() = runTest {
        sessions.save(StoredSession("access-1", "x", "refresh-1", "y", "u-1", "CUSTOMER", listOf("CUSTOMER")))
        val repository = repository { throw IOException("offline") }

        repository.signOut()

        assertNull(sessions.current())
        assertEquals(SessionState.SignedOut, repository.session.first())
        assertEquals("Bearer access-1", seen.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `completing the profile sends the name and terms and marks the session complete`() = runTest {
        val repository = repository { request ->
            if (request.url.toString().endsWith("/me/profile")) {
                json("""{"id":"u-1","phone":"+962791234567","app":"CUSTOMER","roles":["CUSTOMER"],"displayName":"Ahmad Saleh","profileComplete":true}""")
            } else {
                json(tokens)
            }
        }
        repository.verifyCode(phone, "123456")

        val result = repository.completeProfile("Ahmad Saleh", acceptTerms = true)

        assertEquals(ProfileUpdate.Saved, result)
        val request = seen.last()
        assertEquals(HttpMethod.Put, request.method)
        assertEquals("Bearer access-1", request.headers[HttpHeaders.Authorization])
        assertEquals("""{"displayName":"Ahmad Saleh","acceptTerms":true}""", request.bodyText())
        assertEquals(true, (repository.session.first() as SessionState.SignedIn).profileComplete)
    }

    @Test
    fun `profile problems become profile errors`() = runTest {
        val cases = mapOf(
            "profile.name_invalid" to ProfileError.NameInvalid,
            "profile.terms_required" to ProfileError.TermsRequired,
            "internal.unexpected" to ProfileError.Unexpected,
        )
        cases.forEach { (code, expected) ->
            val repository = repository { request ->
                if (request.url.toString().endsWith("/me/profile")) problem(code, HttpStatusCode.UnprocessableEntity) else json(tokens)
            }
            repository.verifyCode(phone, "123456")
            assertEquals(ProfileUpdate.Failed(expected), repository.completeProfile("x", acceptTerms = true), code)
        }
        val offline = repository { request ->
            if (request.url.toString().endsWith("/me/profile")) throw kotlinx.io.IOException("offline") else json(tokens)
        }
        offline.verifyCode(phone, "123456")
        assertEquals(ProfileUpdate.Failed(ProfileError.NoConnection), offline.completeProfile("Ahmad", acceptTerms = true))
    }
}
