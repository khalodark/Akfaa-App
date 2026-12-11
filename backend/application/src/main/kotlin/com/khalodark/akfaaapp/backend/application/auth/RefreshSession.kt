package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.Clock
import kotlin.uuid.Uuid

/** Outcome of [RefreshSession]. */
sealed interface RefreshResult {
    /** The old refresh token is spent; the client stores the new [tokens]. [profileComplete] as in sign-in. */
    data class Refreshed(val principal: Principal, val tokens: TokenPair, val profileComplete: Boolean) : RefreshResult

    /** Unknown, expired, revoked or reused token: the client must sign in again. */
    data object Invalid : RefreshResult

    /** The account was suspended or deleted; its sessions are ended. */
    data object AccountBlocked : RefreshResult
}

/**
 * Use case: swap a refresh token for a new pair (rotation). A token that was already rotated is being
 * reused, which means it leaked: the whole family is revoked, ending the session for everyone holding
 * it. Customer and provider sessions slide by 30 days; admin sessions keep their 8-hour end.
 */
class RefreshSession(
    private val users: UserRepository,
    private val sessions: SessionRepository,
    private val refreshTokens: RefreshTokens,
    private val accessTokens: AccessTokenIssuer,
    private val clock: Clock,
    private val policy: SessionPolicy,
) {
    /** Refreshes the session of [refreshToken]. */
    suspend operator fun invoke(refreshToken: String): RefreshResult {
        val now = clock.now()
        val session = sessions.findByTokenHash(refreshTokens.hash(refreshToken)) ?: return RefreshResult.Invalid
        if (session.revokedAt != null) {
            if (sessions.hasSuccessor(session.id)) sessions.revokeFamily(session.familyId, now)
            return RefreshResult.Invalid
        }
        if (now >= session.expiresAt) return RefreshResult.Invalid

        val user = users.findById(session.userId)
        if (user == null || user.status != UserStatus.ACTIVE) {
            sessions.revokeFamily(session.familyId, now)
            return RefreshResult.AccountBlocked
        }
        // Lost a race with a concurrent refresh of the same token: treat it as reuse.
        if (!sessions.revokeIfActive(session.id, now)) {
            sessions.revokeFamily(session.familyId, now)
            return RefreshResult.Invalid
        }

        val principal = Principal(user.id, Uuid.generateV7(), session.app, rolesFor(users, user.id, session.app))
        val expiresAt = if (session.app == ClientApp.ADMIN) session.expiresAt else now + policy.refreshTokenTtl
        val tokens = startSession(
            sessions, refreshTokens, accessTokens, principal, session.deviceId, now, expiresAt,
            familyId = session.familyId, rotatedFrom = session.id,
        )
        return RefreshResult.Refreshed(principal, tokens, user.profileComplete)
    }
}

/** Use case: sign out. Revokes the caller's session family, so no refresh token of it works again. */
class Logout(private val sessions: SessionRepository, private val clock: Clock) {
    /** Ends the session [sessionId] (from the access token). Unknown sessions are ignored. */
    suspend operator fun invoke(sessionId: Uuid) {
        val session = sessions.findById(sessionId) ?: return
        sessions.revokeFamily(session.familyId, clock.now())
    }
}
