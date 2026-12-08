package com.khalodark.akfaaapp.client.core.platform

import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Behaviour every [SecureStore] must have. Only the desktop store runs it here: test runners have no
 * Keychain (iOS) or Keystore (Android), so those stores are checked in the apps (TESTING.md).
 */
abstract class SecureStoreContract {

    /** A store over empty storage; the same storage when called again, until [cleanUp]. */
    abstract fun store(): SecureStore

    /** Removes everything the test stored. */
    abstract fun cleanUp()

    @AfterTest
    fun tearDown() = cleanUp()

    @Test
    fun `a missing key reads as null`() = runTest {
        assertNull(store().get("absent"))
    }

    @Test
    fun `a stored value reads back and survives a new store instance`() = runTest {
        store().put("refresh", "token-value-ä-١٢٣")

        assertEquals("token-value-ä-١٢٣", store().get("refresh"))
    }

    @Test
    fun `put replaces the previous value`() = runTest {
        val store = store()
        store.put("refresh", "first")
        store.put("refresh", "second")

        assertEquals("second", store.get("refresh"))
    }

    @Test
    fun `remove deletes only that key`() = runTest {
        val store = store()
        store.put("refresh", "a")
        store.put("device", "b")

        store.remove("refresh")
        store.remove("never-stored")

        assertNull(store.get("refresh"))
        assertEquals("b", store.get("device"))
    }
}
