package com.khalodark.akfaaapp.backend.application.auth

import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Token lifetimes (SECURITY.md §2). */
data class SessionPolicy(
    val accessTokenTtl: Duration = 15.minutes,
    /** Customer and provider sessions: each refresh extends them by this much. */
    val refreshTokenTtl: Duration = 30.days,
    /** Admin sessions end this long after sign-in, however often they refresh; then a new OTP is needed. */
    val adminSessionTtl: Duration = 8.hours,
)

/**
 * One refresh token's session (`sessions`). Each refresh replaces it with a successor in the same
 * [familyId]; the family is the chain that started at one sign-in.
 */
data class Session(
    val id: Uuid,
    val familyId: Uuid,
    val userId: Uuid,
    val app: ClientApp,
    val deviceId: String,
    val refreshTokenHash: String,
    val createdAt: Instant,
    val expiresAt: Instant,
    val revokedAt: Instant? = null,
    val rotatedFrom: Uuid? = null,
)

/** A signed access token and when it stops being accepted. */
data class AccessToken(val value: String, val expiresAt: Instant)

/** What the client stores after signing in or refreshing. */
data class TokenPair(
    val accessToken: String,
    val accessTokenExpiresAt: Instant,
    val refreshToken: String,
    val refreshTokenExpiresAt: Instant,
)

/** Port: session storage. [revokeIfActive] must be atomic so only one concurrent refresh wins. */
interface SessionRepository {
    /** Saves a new session. */
    suspend fun create(session: Session)

    /** The session whose refresh token hashes to [hash], revoked or not. */
    suspend fun findByTokenHash(hash: String): Session?

    /** The session with [id], or null. */
    suspend fun findById(id: Uuid): Session?

    /** Revokes the session if it is still active; false if it was already revoked. */
    suspend fun revokeIfActive(id: Uuid, at: Instant): Boolean

    /** Whether a later session was rotated from this one (so its token was already used). */
    suspend fun hasSuccessor(id: Uuid): Boolean

    /** Revokes every active session of the family. */
    suspend fun revokeFamily(familyId: Uuid, at: Instant)
}

/** Port: opaque refresh tokens. Production: 256 random bits; only a SHA-256 hash is stored. */
interface RefreshTokens {
    /** A new random token. */
    fun newToken(): String

    /** The stored form of [token]. */
    fun hash(token: String): String
}

/** Port: signs access tokens (JWT, ES256, in infrastructure). */
fun interface AccessTokenIssuer {
    /** A token for [principal], valid from [now] for the policy's access lifetime. */
    fun issue(principal: Principal, now: Instant): AccessToken
}
