package com.khalodark.akfaaapp.backend.api.auth

import com.auth0.jwt.JWT
import com.auth0.jwt.JWTVerifier
import com.auth0.jwt.algorithms.Algorithm
import com.auth0.jwt.interfaces.DecodedJWT
import com.khalodark.akfaaapp.backend.application.auth.AccessToken
import com.khalodark.akfaaapp.backend.application.auth.AccessTokenIssuer
import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import java.time.Clock
import java.time.ZoneOffset
import kotlin.time.Duration
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.uuid.Uuid

/**
 * Access tokens as ES256 JWTs (SECURITY.md §2). They carry only IDs, the app and the roles, never the
 * phone. They are not stored: a token is valid until it expires, so logout ends refreshing, and an
 * access token already handed out lives at most [ttl].
 */
class JwtAccessTokens(private val keys: JwtKeys, private val ttl: Duration) : AccessTokenIssuer {
    private val algorithm = Algorithm.ECDSA256(keys.publicKey, keys.privateKey)

    override fun issue(principal: Principal, now: Instant): AccessToken {
        val expiresAt = now + ttl
        val token = JWT.create()
            .withKeyId(keys.keyId)
            .withIssuer(ISSUER)
            .withSubject(principal.userId.toString())
            .withClaim(SESSION_CLAIM, principal.sessionId.toString())
            .withClaim(APP_CLAIM, principal.app.name)
            .withArrayClaim(ROLES_CLAIM, principal.roles.map { it.name }.sorted().toTypedArray())
            .withIssuedAt(now.toJavaInstant())
            .withExpiresAt(expiresAt.toJavaInstant())
            .sign(algorithm)
        return AccessToken(token, expiresAt)
    }

    /** The principal of a valid, unexpired token signed by our key; null for anything else. */
    fun verify(token: String, now: Instant): Principal? =
        runCatching { verifierAt(now).verify(token) }.getOrNull()?.let(::principalOf)

    /** The verifier for Ktor's JWT plugin, on the real clock. */
    val verifier: JWTVerifier = JWT.require(algorithm).withIssuer(ISSUER).acceptLeeway(0).build()

    /** Maps verified claims back to a [Principal]; null when a claim is missing or unknown. */
    fun principalOf(jwt: DecodedJWT): Principal? = runCatching {
        Principal(
            userId = Uuid.parse(jwt.subject),
            sessionId = Uuid.parse(jwt.getClaim(SESSION_CLAIM).asString()),
            app = ClientApp.valueOf(jwt.getClaim(APP_CLAIM).asString()),
            roles = jwt.getClaim(ROLES_CLAIM).asList(String::class.java).map(Role::valueOf).toSet(),
        )
    }.getOrNull()

    private fun verifierAt(now: Instant): JWTVerifier =
        (JWT.require(algorithm).withIssuer(ISSUER).acceptLeeway(0) as com.auth0.jwt.JWTVerifier.BaseVerification)
            .build(Clock.fixed(now.toJavaInstant(), ZoneOffset.UTC))

    private companion object {
        const val ISSUER = "akfaa"
        const val SESSION_CLAIM = "sid"
        const val APP_CLAIM = "app"
        const val ROLES_CLAIM = "roles"
    }
}
