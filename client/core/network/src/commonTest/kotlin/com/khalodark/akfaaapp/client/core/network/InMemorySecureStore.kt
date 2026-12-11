package com.khalodark.akfaaapp.client.core.network

import com.khalodark.akfaaapp.client.core.platform.SecureStore

/** [SecureStore] in a map, for tests. */
class InMemorySecureStore : SecureStore {
    val values = mutableMapOf<String, String>()

    override suspend fun get(key: String): String? = values[key]

    override suspend fun put(key: String, value: String) {
        values[key] = value
    }

    override suspend fun remove(key: String) {
        values.remove(key)
    }
}
