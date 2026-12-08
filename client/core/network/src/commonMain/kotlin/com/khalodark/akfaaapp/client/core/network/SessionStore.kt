package com.khalodark.akfaaapp.client.core.network

import com.khalodark.akfaaapp.client.core.platform.SecureStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The signed-in session as the app keeps it: both tokens and who they belong to. [profileComplete]
 * mirrors the server's flag (false until the profile step); sessions stored before it existed read false.
 */
@Serializable
data class StoredSession(
    val accessToken: String,
    val accessTokenExpiresAt: String,
    val refreshToken: String,
    val refreshTokenExpiresAt: String,
    val userId: String,
    val app: String,
    val roles: List<String>,
    val profileComplete: Boolean = false,
)

/**
 * The current session, kept in the [SecureStore] under one key and mirrored in memory. [changes] lets
 * the app react when a session starts or ends, including when a failed token refresh ends it.
 */
class SessionStore(private val secureStore: SecureStore) {
    private val state = MutableStateFlow<StoredSession?>(null)
    private val loading = Mutex()
    private var loaded = false

    /** The current session and every later change; starts with the stored one. */
    val changes: Flow<StoredSession?> = flow {
        ensureLoaded()
        emitAll(state)
    }

    /** The stored session, or null when signed out. */
    suspend fun current(): StoredSession? {
        ensureLoaded()
        return state.value
    }

    /** Stores [session] as the current one. */
    suspend fun save(session: StoredSession) {
        ensureLoaded()
        secureStore.put(KEY, json.encodeToString(StoredSession.serializer(), session))
        state.value = session
    }

    /** Wipes the tokens from the device: sign-out or a session the server ended. */
    suspend fun clear() {
        ensureLoaded()
        secureStore.remove(KEY)
        state.value = null
    }

    private suspend fun ensureLoaded() = loading.withLock {
        if (!loaded) {
            // An unreadable entry (for example after a restore to a new device) counts as signed out.
            state.value = secureStore.get(KEY)?.let { runCatching { json.decodeFromString(StoredSession.serializer(), it) }.getOrNull() }
            loaded = true
        }
    }

    private companion object {
        const val KEY = "session"
        val json = Json { ignoreUnknownKeys = true }
    }
}
