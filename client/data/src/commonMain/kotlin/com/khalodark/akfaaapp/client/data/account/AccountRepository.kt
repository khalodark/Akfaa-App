package com.khalodark.akfaaapp.client.data.account

/** The signed-in user's own account details (`GET /me`). */
interface AccountRepository {
    /** The name to greet the user with, or null when it is not set or cannot be read now. */
    suspend fun displayName(): String?
}
