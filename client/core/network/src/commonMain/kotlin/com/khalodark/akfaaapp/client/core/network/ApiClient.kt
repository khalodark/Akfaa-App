package com.khalodark.akfaaapp.client.core.network

import com.khalodark.akfaaapp.shared.apicontract.auth.RefreshBody
import com.khalodark.akfaaapp.shared.apicontract.auth.SessionTokensResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpResponseValidator
import io.ktor.client.plugins.ResponseException
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.authProvider
import io.ktor.client.plugins.auth.providers.BearerAuthProvider
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.RefreshTokensParams
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.time.Instant

/** Where the backend is and which app is calling: `customer`, `provider` or `admin` (the `X-App` header). */
data class ApiConfig(val baseUrl: String, val app: String)

/**
 * The app's HTTP client for the backend. Sends the access token from [sessions], refreshes it once
 * when the backend answers 401 (parallel requests share that refresh), and ends the session when the
 * refresh token is rejected. Error answers are thrown as [ApiProblemException].
 */
class ApiClient(config: ApiConfig, private val sessions: SessionStore, engine: HttpClientEngine) {

    val http: HttpClient = HttpClient(engine) {
        expectSuccess = true
        install(ContentNegotiation) { json(ApiJson) }
        // The live channel (ADR-013); its upgrade request carries the bearer token like any other call.
        install(WebSockets)
        defaultRequest {
            url(config.baseUrl)
            header(APP_HEADER, config.app)
        }
        install(Auth) {
            bearer {
                loadTokens { sessions.current()?.let { BearerTokens(it.accessToken, it.refreshToken) } }
                // Sign-in calls must not carry an old token; everything else sends it up front.
                sendWithoutRequest { request -> SIGN_IN_PATHS.none { it in request.url.buildString() } }
                refreshTokens { refresh() }
            }
        }
        HttpResponseValidator {
            handleResponseExceptionWithRequest { cause, _ ->
                val response = (cause as? ResponseException)?.response ?: return@handleResponseExceptionWithRequest
                throw ApiProblemException(response.toProblem())
            }
        }
    }

    /** `WS /api/v1/realtime` on the same backend: `ws://` for an `http://` base URL, `wss://` for `https://`. */
    val realtimeUrl: String = config.baseUrl.replaceFirst("http", "ws").trimEnd('/') + REALTIME_PATH

    /** Drops the token the client cached, so the next request reads [sessions] again (after sign-in or sign-out). */
    fun forgetCachedTokens() {
        http.authProvider<BearerAuthProvider>()?.clearToken()
    }

    /**
     * Swaps the refresh token for a new pair. A rejected refresh token (4xx) ends the session; a network
     * failure keeps it, so the user stays signed in while offline.
     */
    private suspend fun RefreshTokensParams.refresh(): BearerTokens? {
        val stored = sessions.current() ?: return null
        return try {
            val tokens = client.post(REFRESH_PATH) {
                markAsRefreshTokenRequest()
                contentType(ContentType.Application.Json)
                setBody(RefreshBody(stored.refreshToken))
            }.body<SessionTokensResponse>()
            val session = tokens.toStoredSession()
            sessions.save(session)
            BearerTokens(session.accessToken, session.refreshToken)
        } catch (rejected: ApiProblemException) {
            if (rejected.problem.status in CLIENT_ERRORS) sessions.clear()
            null
        }
    }

    companion object {
        /** Header naming the calling app (API.md §1). */
        const val APP_HEADER = "X-App"
        private const val REFRESH_PATH = "api/v1/auth/token/refresh"
        private val SIGN_IN_PATHS = listOf("/auth/otp/request", "/auth/otp/verify", "/auth/token/refresh")
        private const val REALTIME_PATH = "/api/v1/realtime"
        private val CLIENT_ERRORS = 400..499

        /** JSON settings shared by requests and responses: tolerant of fields added later (API.md §1). */
        val ApiJson = Json {
            ignoreUnknownKeys = true
            explicitNulls = false
        }
    }
}

/** Maps the verify and refresh answer to what the app stores. */
fun SessionTokensResponse.toStoredSession() = StoredSession(
    accessToken = accessToken,
    accessTokenExpiresAt = accessTokenExpiresAt,
    refreshToken = refreshToken,
    refreshTokenExpiresAt = refreshTokenExpiresAt,
    userId = user.id,
    app = user.app,
    roles = user.roles,
    profileComplete = user.profileComplete,
)

/** Reads RFC 9457 problem details; anything else becomes [ApiProblem.UNKNOWN_CODE] with the status. */
private suspend fun HttpResponse.toProblem(): ApiProblem {
    val fields = runCatching { Json.parseToJsonElement(bodyAsText()).jsonObject }.getOrNull()
    val code = fields?.get("code")?.jsonPrimitive?.content ?: return ApiProblem(status.value, ApiProblem.UNKNOWN_CODE)
    return ApiProblem(
        status = status.value,
        code = code,
        retryAt = fields["retryAt"]?.jsonPrimitive?.content?.let { runCatching { Instant.parse(it) }.getOrNull() },
        attemptsLeft = fields["attemptsLeft"]?.jsonPrimitive?.intOrNull,
    )
}
