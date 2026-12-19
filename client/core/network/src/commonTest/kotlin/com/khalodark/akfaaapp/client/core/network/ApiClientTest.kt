package com.khalodark.akfaaapp.client.core.network

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.time.Instant

class ApiClientTest {
    private val config = ApiConfig(baseUrl = "http://backend.test/", app = "customer")
    private val signedIn = StoredSession("access-1", "2026-12-08T09:15:00Z", "refresh-1", "2027-01-07T09:00:00Z", "u-1", "CUSTOMER", listOf("CUSTOMER"))
    private val seen = mutableListOf<HttpRequestData>()

    private fun client(sessions: SessionStore, handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData) =
        ApiClient(config, sessions, MockEngine { request -> seen += request; handler(request) })

    private fun MockRequestHandleScope.json(body: String, status: HttpStatusCode = HttpStatusCode.OK) =
        respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))

    private fun MockRequestHandleScope.problem(code: String, status: HttpStatusCode, extra: String = "") = respond(
        """{"type":"/problems/$code","title":"t","status":${status.value},"code":"$code"$extra}""",
        status,
        headersOf(HttpHeaders.ContentType, "application/problem+json"),
    )

    private fun refreshed(n: Int) =
        """{"accessToken":"access-$n","accessTokenExpiresAt":"2026-12-08T09:30:00Z","refreshToken":"refresh-$n","refreshTokenExpiresAt":"2027-01-07T09:15:00Z","user":{"id":"u-1","app":"CUSTOMER","roles":["CUSTOMER"],"profileComplete":true}}"""

    @Test
    fun `requests go to the base URL with the app header and the stored access token`() = runTest {
        val sessions = SessionStore(InMemorySecureStore()).apply { save(signedIn) }
        val api = client(sessions) { json("""{"ok":true}""") }

        api.http.get("api/v1/me")

        val request = seen.single()
        assertEquals("http://backend.test/api/v1/me", request.url.toString())
        assertEquals("customer", request.headers["X-App"])
        assertEquals("Bearer access-1", request.headers[HttpHeaders.Authorization])
    }

    @Test
    fun `an expired access token is refreshed once and the request retried with the new one`() = runTest {
        val sessions = SessionStore(InMemorySecureStore()).apply { save(signedIn) }
        val api = client(sessions) { request ->
            when {
                request.url.encodedPath.endsWith("/auth/token/refresh") -> {
                    assertEquals("""{"refreshToken":"refresh-1"}""", (request.body as OutgoingContent.ByteArrayContent).bytes().decodeToString())
                    json(refreshed(2))
                }
                request.headers[HttpHeaders.Authorization] == "Bearer access-2" -> json("""{"ok":true}""")
                else -> problem("auth.unauthenticated", HttpStatusCode.Unauthorized)
            }
        }

        val response = api.http.get("api/v1/me")

        assertEquals("""{"ok":true}""", response.bodyAsText())
        assertEquals("refresh-2", sessions.current()?.refreshToken)
        // The server's answer wins: the profile step done on another device shows up here after a refresh.
        assertEquals(true, sessions.current()?.profileComplete)
        assertEquals(1, seen.count { it.url.encodedPath.endsWith("/auth/token/refresh") })
    }

    @Test
    fun `parallel requests that all meet an expired token share one refresh`() = runTest {
        val sessions = SessionStore(InMemorySecureStore()).apply { save(signedIn) }
        val api = client(sessions) { request ->
            when {
                request.url.encodedPath.endsWith("/auth/token/refresh") -> json(refreshed(2))
                request.headers[HttpHeaders.Authorization] == "Bearer access-2" -> json("{}")
                else -> problem("auth.unauthenticated", HttpStatusCode.Unauthorized)
            }
        }

        (1..3).map { async { api.http.get("api/v1/me") } }.awaitAll()

        assertEquals(1, seen.count { it.url.encodedPath.endsWith("/auth/token/refresh") })
    }

    @Test
    fun `a refresh token the server rejects ends the session and wipes the tokens`() = runTest {
        val secure = InMemorySecureStore()
        val sessions = SessionStore(secure).apply { save(signedIn) }
        val api = client(sessions) { request ->
            if (request.url.encodedPath.endsWith("/auth/token/refresh")) {
                problem("auth.refresh_invalid", HttpStatusCode.Unauthorized)
            } else {
                problem("auth.unauthenticated", HttpStatusCode.Unauthorized)
            }
        }

        val failure = assertFailsWith<ApiProblemException> { api.http.get("api/v1/me") }

        assertEquals(401, failure.problem.status)
        assertNull(sessions.current())
        assertEquals(emptyMap(), secure.values)
    }

    @Test
    fun `problem details become an ApiProblem with the stable code and extras`() = runTest {
        val api = client(SessionStore(InMemorySecureStore())) {
            problem("auth.otp_too_soon", HttpStatusCode.TooManyRequests, ""","retryAt":"2026-12-08T09:01:00Z"""")
        }

        val failure = assertFailsWith<ApiProblemException> { api.http.get("api/v1/auth/otp/request") }

        assertEquals(ApiProblem(429, "auth.otp_too_soon", retryAt = Instant.parse("2026-12-08T09:01:00Z"), attemptsLeft = null), failure.problem)
    }

    @Test
    fun `an error without problem details still gets a status and a generic code`() = runTest {
        val api = client(SessionStore(InMemorySecureStore())) { respond("Bad gateway", HttpStatusCode.BadGateway) }

        val failure = assertFailsWith<ApiProblemException> { api.http.get("api/v1/me") }

        assertEquals(ApiProblem(502, ApiProblem.UNKNOWN_CODE), failure.problem)
    }

    @Test
    fun `sign-in requests carry no stale token`() = runTest {
        val sessions = SessionStore(InMemorySecureStore()).apply { save(signedIn) }
        val api = client(sessions) { json("{}") }

        api.http.get("api/v1/auth/otp/request")

        assertNull(seen.single().headers[HttpHeaders.Authorization])
    }

    @Test
    fun `the realtime channel is on the same backend over ws or wss`() {
        val store = SessionStore(InMemorySecureStore())
        assertEquals("ws://backend.test/api/v1/realtime", ApiClient(config, store, MockEngine { respond("") }).realtimeUrl)
        assertEquals(
            "wss://api.akfaa.test/api/v1/realtime",
            ApiClient(ApiConfig("https://api.akfaa.test/", "customer"), store, MockEngine { respond("") }).realtimeUrl,
        )
    }
}
