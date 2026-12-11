package com.khalodark.akfaaapp.client.core.platform

/**
 * Small secrets (session tokens, the device ID) in the platform's secure store: the Android Keystore,
 * the iOS Keychain, an encrypted owner-only file on desktop (SECURITY.md §4). Calls do their I/O off
 * the caller's thread. A value that can no longer be decrypted reads as null.
 */
interface SecureStore {
    /** The value stored under [key], or null. */
    suspend fun get(key: String): String?

    /** Stores [value] under [key], replacing any earlier value. */
    suspend fun put(key: String, value: String)

    /** Deletes [key]; deleting a missing key does nothing. */
    suspend fun remove(key: String)
}
