package com.khalodark.akfaaapp.client.core.network

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SessionStoreTest {
    private val session = StoredSession(
        accessToken = "access-1",
        accessTokenExpiresAt = "2026-12-08T09:15:00Z",
        refreshToken = "refresh-1",
        refreshTokenExpiresAt = "2027-01-07T09:00:00Z",
        userId = "u-1",
        app = "CUSTOMER",
        roles = listOf("CUSTOMER"),
    )

    @Test
    fun `there is no session at first`() = runTest {
        assertNull(SessionStore(InMemorySecureStore()).current())
    }

    @Test
    fun `a saved session is read back by a new store over the same secure storage`() = runTest {
        val secure = InMemorySecureStore()
        SessionStore(secure).save(session)

        assertEquals(session, SessionStore(secure).current())
    }

    @Test
    fun `clear wipes the tokens from secure storage and announces the sign-out`() = runTest {
        val secure = InMemorySecureStore()
        val store = SessionStore(secure)
        store.save(session)

        store.clear()

        assertTrue(secure.values.isEmpty())
        assertNull(store.changes.first())
    }

    @Test
    fun `changes start with the stored session`() = runTest {
        val secure = InMemorySecureStore()
        SessionStore(secure).save(session)

        assertEquals(session, SessionStore(secure).changes.first())
    }
}
