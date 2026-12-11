package com.khalodark.akfaaapp.backend.api.http

import com.khalodark.akfaaapp.backend.application.idempotency.ClaimResult
import com.khalodark.akfaaapp.backend.application.idempotency.IdempotencyStore
import com.khalodark.akfaaapp.backend.application.idempotency.StoredResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.OutgoingContent
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.createRouteScopedPlugin
import io.ktor.server.application.hooks.CallFailed
import io.ktor.server.application.hooks.ResponseBodyReadyForSend
import io.ktor.server.application.install
import io.ktor.server.auth.AuthenticationChecked
import io.ktor.server.plugins.doublereceive.DoubleReceive
import io.ktor.server.request.httpMethod
import io.ktor.server.request.receive
import io.ktor.server.request.uri
import io.ktor.server.response.header
import io.ktor.server.response.respondBytes
import io.ktor.server.routing.Route
import io.ktor.server.routing.RouteSelector
import io.ktor.server.routing.RouteSelectorEvaluation
import io.ktor.server.routing.RoutingResolveContext
import io.ktor.util.AttributeKey
import java.security.MessageDigest
import java.util.UUID

/** Request header carrying the client's idempotency key, a UUID (API.md §1). */
const val IDEMPOTENCY_KEY_HEADER = "Idempotency-Key"

/** Response header set to `true` when a stored response is replayed. */
const val IDEMPOTENT_REPLAYED_HEADER = "Idempotent-Replayed"

private val mutatingMethods = setOf(HttpMethod.Post, HttpMethod.Put, HttpMethod.Patch, HttpMethod.Delete)

/** Identifies the caller a key belongs to; null means the call is not idempotency-tracked. */
typealias IdempotencyScope = (ApplicationCall) -> UUID?

/** Settings of the [Idempotency] plugin: where claims are stored and whose key a request uses. */
class IdempotencyConfig {
    lateinit var store: IdempotencyStore
    var scope: IdempotencyScope = { null }
}

private class ActiveClaim(val scope: UUID, val key: UUID, var settled: Boolean = false)

private val activeClaimKey = AttributeKey<ActiveClaim>("IdempotencyActiveClaim")

/**
 * Makes retried mutating requests safe. For a POST, PUT, PATCH or DELETE with an `Idempotency-Key`:
 * - the first request runs, and its response is stored (unless it is a 5xx or cannot be replayed);
 * - a repeat with the same key and the same method, URI and body gets the stored response again;
 * - a repeat while the first request is still running gets 409;
 * - the same key with a different request is rejected (422).
 */
val Idempotency = createRouteScopedPlugin("Idempotency", ::IdempotencyConfig) {
    val store = pluginConfig.store
    val scopeOf = pluginConfig.scope

    // After authentication, so the scope can be the signed-in user (it is null before that).
    on(AuthenticationChecked) { call ->
        if (call.request.httpMethod !in mutatingMethods) return@on
        val header = call.request.headers[IDEMPOTENCY_KEY_HEADER] ?: return@on
        val key = runCatching { UUID.fromString(header) }.getOrNull()
            ?.takeIf { it.toString().equals(header, ignoreCase = true) }
            ?: throw ProblemException(ProblemCode.IDEMPOTENCY_KEY_INVALID, "$IDEMPOTENCY_KEY_HEADER must be a UUID.")
        val scope = scopeOf(call) ?: return@on

        when (val claim = store.claim(scope, key, requestHash(call))) {
            ClaimResult.Claimed -> call.attributes.put(activeClaimKey, ActiveClaim(scope, key))
            is ClaimResult.Replay -> {
                call.response.header(IDEMPOTENT_REPLAYED_HEADER, "true")
                val stored = claim.response
                call.respondBytes(
                    bytes = stored.body,
                    contentType = stored.contentType?.let(ContentType::parse),
                    status = HttpStatusCode.fromValue(stored.statusCode),
                )
            }
            ClaimResult.Mismatch -> throw ProblemException(ProblemCode.IDEMPOTENCY_KEY_REUSED)
            ClaimResult.InProgress -> throw ProblemException(ProblemCode.IDEMPOTENCY_IN_PROGRESS)
        }
    }

    on(ResponseBodyReadyForSend) { call, content ->
        val claim = call.attributes.getOrNull(activeClaimKey) ?: return@on
        if (claim.settled) return@on
        claim.settled = true
        val status = call.response.status() ?: content.status ?: HttpStatusCode.OK
        if (content is OutgoingContent.ByteArrayContent && status.value < HttpStatusCode.InternalServerError.value) {
            store.complete(
                claim.scope,
                claim.key,
                StoredResponse(status.value, content.contentType?.toString(), content.bytes()),
            )
        } else {
            store.release(claim.scope, claim.key)
        }
    }

    on(CallFailed) { call, _ ->
        val claim = call.attributes.getOrNull(activeClaimKey) ?: return@on
        if (!claim.settled) {
            claim.settled = true
            store.release(claim.scope, claim.key)
        }
    }
}

/** SHA-256 of method, URI (with query) and body: a repeat must be the same request. */
private suspend fun requestHash(call: ApplicationCall): String {
    val digest = MessageDigest.getInstance("SHA-256")
    digest.update("${call.request.httpMethod.value} ${call.request.uri}\n".toByteArray())
    digest.update(call.receive<ByteArray>())
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Groups routes whose mutating requests honour `Idempotency-Key`. [scope] says whose key it is,
 * normally the authenticated user's ID.
 */
fun Route.idempotent(store: IdempotencyStore, scope: IdempotencyScope, build: Route.() -> Unit): Route {
    val route = createChild(IdempotentRouteSelector)
    route.install(DoubleReceive)
    route.install(Idempotency) {
        this.store = store
        this.scope = scope
    }
    route.build()
    return route
}

/** A transparent selector: it groups routes for the plugin without changing their paths. */
private object IdempotentRouteSelector : RouteSelector() {
    override suspend fun evaluate(context: RoutingResolveContext, segmentIndex: Int): RouteSelectorEvaluation =
        RouteSelectorEvaluation.Transparent

    override fun toString(): String = "(idempotent)"
}
