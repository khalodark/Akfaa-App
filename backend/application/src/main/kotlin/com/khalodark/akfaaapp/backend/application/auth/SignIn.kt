package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.Clock
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Outcome of [SignIn]. */
sealed interface SignInResult {
    /** A new session; the client stores [tokens]. [profileComplete] is false until the profile step is done. */
    data class SignedIn(val principal: Principal, val tokens: TokenPair, val profileComplete: Boolean) : SignInResult

    /** The account is suspended or deleted (`account.blocked`). */
    data object AccountBlocked : SignInResult

    /** The phone may not use this app (a non-allowlisted phone on the admin app). */
    data object NotAllowed : SignInResult
}

/**
 * Use case: start a session for a phone that has just passed OTP verification. Creates the user on
 * first sign-in and works out the roles for [ClientApp]: customers get CUSTOMER, providers their
 * membership role (none before registration), and admins ADMIN, only if their phone is allowlisted.
 */
class SignIn(
    private val users: UserRepository,
    private val adminAllowlist: AdminAllowlist,
    private val sessions: SessionRepository,
    private val refreshTokens: RefreshTokens,
    private val accessTokens: AccessTokenIssuer,
    private val clock: Clock,
    private val policy: SessionPolicy,
) {
    /** Signs in the verified [phone] to [app] on the device [deviceId]. */
    suspend operator fun invoke(phone: PhoneNumber, app: ClientApp, deviceId: String): SignInResult {
        // Checked first, so a refused admin sign-in leaves no account behind.
        if (app == ClientApp.ADMIN && !adminAllowlist.contains(phone)) return SignInResult.NotAllowed
        val user = users.findOrCreate(phone)
        if (user.status != UserStatus.ACTIVE) return SignInResult.AccountBlocked

        val now = clock.now()
        val sessionId = Uuid.generateV7()
        val expiresAt = now + if (app == ClientApp.ADMIN) policy.adminSessionTtl else policy.refreshTokenTtl
        val principal = Principal(user.id, sessionId, app, rolesFor(users, user.id, app))
        val tokens = startSession(sessions, refreshTokens, accessTokens, principal, deviceId, now, expiresAt, familyId = sessionId)
        return SignInResult.SignedIn(principal, tokens, user.profileComplete)
    }
}

/** The roles a user has in [app]: the one place that rule lives (SECURITY.md §3). */
internal suspend fun rolesFor(users: UserRepository, userId: Uuid, app: ClientApp): Set<Role> = when (app) {
    ClientApp.CUSTOMER -> setOf(Role.CUSTOMER)
    ClientApp.PROVIDER -> setOfNotNull(users.providerRole(userId))
    ClientApp.ADMIN -> setOf(Role.ADMIN)
}

/** Stores a session for [principal] with a new refresh token and issues the token pair. */
internal suspend fun startSession(
    sessions: SessionRepository,
    refreshTokens: RefreshTokens,
    accessTokens: AccessTokenIssuer,
    principal: Principal,
    deviceId: String,
    now: Instant,
    expiresAt: Instant,
    familyId: Uuid,
    rotatedFrom: Uuid? = null,
): TokenPair {
    val refreshToken = refreshTokens.newToken()
    sessions.create(
        Session(
            id = principal.sessionId,
            familyId = familyId,
            userId = principal.userId,
            app = principal.app,
            deviceId = deviceId,
            refreshTokenHash = refreshTokens.hash(refreshToken),
            createdAt = now,
            expiresAt = expiresAt,
            rotatedFrom = rotatedFrom,
        ),
    )
    val access = accessTokens.issue(principal, now)
    return TokenPair(access.value, access.expiresAt, refreshToken, expiresAt)
}
