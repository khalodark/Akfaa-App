package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.MutableClock
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant

class SessionUseCasesTest {

    private val start = Instant.parse("2026-12-08T09:00:00Z")
    private val clock = MutableClock(start)
    private val phone = PhoneNumber.fromE164("+962791234567")!!
    private val adminPhone = PhoneNumber.fromE164("+962781111111")!!
    private val users = InMemoryUserRepository()
    private val sessions = InMemorySessionRepository()
    private val tokens = SequentialRefreshTokens()
    private val policy = SessionPolicy()
    private val issuer = FakeAccessTokenIssuer(policy.accessTokenTtl)
    private val signIn = SignIn(users, InMemoryAdminAllowlist(setOf(adminPhone)), sessions, tokens, issuer, clock, policy)
    private val refresh = RefreshSession(users, sessions, tokens, issuer, clock, policy)
    private val logout = Logout(sessions, clock)

    private suspend fun signedIn(phone: PhoneNumber = this.phone, app: ClientApp = ClientApp.CUSTOMER) =
        assertIs<SignInResult.SignedIn>(signIn(phone, app, deviceId = "device-1"))

    @Test
    fun `the policy follows SECURITY md`() {
        assertEquals(15.minutes, policy.accessTokenTtl)
        assertEquals(30.days, policy.refreshTokenTtl)
        assertEquals(8.hours, policy.adminSessionTtl)
    }

    @Test
    fun `a first sign-in creates the user and a session, storing only the refresh token's hash`() = runTest {
        val result = signedIn()

        val user = users.users.single()
        assertEquals(phone, user.phone)
        assertEquals(Principal(user.id, result.principal.sessionId, ClientApp.CUSTOMER, setOf(Role.CUSTOMER)), result.principal)
        assertEquals("refresh-1", result.tokens.refreshToken)
        assertEquals(start + 15.minutes, result.tokens.accessTokenExpiresAt)
        assertEquals(start + 30.days, result.tokens.refreshTokenExpiresAt)
        val session = sessions.sessions.single()
        assertEquals("sha(refresh-1)", session.refreshTokenHash)
        assertEquals(session.id, session.familyId)
        assertEquals("device-1", session.deviceId)
    }

    @Test
    fun `sign-in and refresh say whether the profile step is still to do`() = runTest {
        val first = signedIn()
        assertEquals(false, first.profileComplete)

        users.completeProfile(first.principal.userId, "Ahmad Saleh", start)

        assertEquals(true, signedIn().profileComplete)
        assertEquals(true, assertIs<RefreshResult.Refreshed>(refresh("refresh-2")).profileComplete)
    }

    @Test
    fun `signing in again reuses the same user`() = runTest {
        signedIn()
        signedIn()

        assertEquals(1, users.users.size)
        assertEquals(2, sessions.sessions.size)
    }

    @Test
    fun `a suspended or deleted account cannot sign in`() = runTest {
        signedIn()
        users.setStatus(phone, UserStatus.SUSPENDED)
        assertEquals(SignInResult.AccountBlocked, signIn(phone, ClientApp.CUSTOMER, "device-1"))

        users.setStatus(phone, UserStatus.DELETED)
        assertEquals(SignInResult.AccountBlocked, signIn(phone, ClientApp.CUSTOMER, "device-1"))
    }

    @Test
    fun `the provider app gets the owner or worker role, or none before registration`() = runTest {
        val unregistered = signedIn(app = ClientApp.PROVIDER)
        assertEquals(emptySet(), unregistered.principal.roles)

        users.providerRoles[unregistered.principal.userId] = Role.PROVIDER_WORKER
        assertEquals(setOf(Role.PROVIDER_WORKER), signedIn(app = ClientApp.PROVIDER).principal.roles)
    }

    @Test
    fun `only allowlisted phones get an admin session, and it lasts 8 hours`() = runTest {
        assertEquals(SignInResult.NotAllowed, signIn(phone, ClientApp.ADMIN, "device-1"))
        assertTrue(users.users.isEmpty(), "a refused admin sign-in must not create a user")

        val admin = signedIn(adminPhone, ClientApp.ADMIN)
        assertEquals(setOf(Role.ADMIN), admin.principal.roles)
        assertEquals(start + 8.hours, admin.tokens.refreshTokenExpiresAt)
    }

    @Test
    fun `a refresh rotates the token and keeps the user signed in`() = runTest {
        val first = signedIn()
        clock.advanceBy(10.days)

        val refreshed = assertIs<RefreshResult.Refreshed>(refresh("refresh-1"))
        assertEquals("refresh-2", refreshed.tokens.refreshToken)
        assertEquals(start + 10.days + 30.days, refreshed.tokens.refreshTokenExpiresAt)
        assertEquals(first.principal.userId, refreshed.principal.userId)
        val old = sessions.findByTokenHash("sha(refresh-1)")!!
        val new = sessions.findByTokenHash("sha(refresh-2)")!!
        assertNotNull(old.revokedAt)
        assertEquals(old.id, new.rotatedFrom)
        assertEquals(old.familyId, new.familyId)
    }

    @Test
    fun `reusing a rotated refresh token revokes the whole family`() = runTest {
        signedIn()
        refresh("refresh-1")

        assertEquals(RefreshResult.Invalid, refresh("refresh-1"))
        assertNotNull(sessions.findByTokenHash("sha(refresh-2)")!!.revokedAt, "the thief's and the owner's sessions both end")
        assertEquals(RefreshResult.Invalid, refresh("refresh-2"))
    }

    @Test
    fun `an unknown or expired refresh token is invalid`() = runTest {
        assertEquals(RefreshResult.Invalid, refresh("refresh-404"))

        signedIn()
        clock.advanceBy(30.days)
        assertEquals(RefreshResult.Invalid, refresh("refresh-1"))
    }

    @Test
    fun `an admin session cannot be stretched past 8 hours by refreshing`() = runTest {
        signedIn(adminPhone, ClientApp.ADMIN)
        clock.advanceBy(7.hours)
        val refreshed = assertIs<RefreshResult.Refreshed>(refresh("refresh-1"))
        assertEquals(start + 8.hours, refreshed.tokens.refreshTokenExpiresAt)

        clock.advanceBy(1.hours)
        assertEquals(RefreshResult.Invalid, refresh("refresh-2"))
    }

    @Test
    fun `a user suspended after signing in cannot refresh, and the family is revoked`() = runTest {
        signedIn()
        users.setStatus(phone, UserStatus.SUSPENDED)

        assertEquals(RefreshResult.AccountBlocked, refresh("refresh-1"))
        assertNotNull(sessions.sessions.single().revokedAt)
    }

    @Test
    fun `logout revokes the session so its refresh token stops working`() = runTest {
        val session = signedIn()
        refresh("refresh-1")
        val current = sessions.findByTokenHash("sha(refresh-2)")!!

        logout(current.id)

        assertEquals(RefreshResult.Invalid, refresh("refresh-2"))
        assertNull(sessions.sessions.firstOrNull { it.revokedAt == null })
        assertEquals(session.principal.userId, current.userId)
    }
}
