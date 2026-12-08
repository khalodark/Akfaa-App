package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.uuid.Uuid

/** The three client apps; a session belongs to one of them (`sessions.app`). */
enum class ClientApp { CUSTOMER, PROVIDER, ADMIN }

/** What a signed-in caller may do (SECURITY.md §3). Use cases check roles and ownership. */
enum class Role { CUSTOMER, PROVIDER_OWNER, PROVIDER_WORKER, ADMIN }

/** The authenticated caller of a request, read from the access token. */
data class Principal(val userId: Uuid, val sessionId: Uuid, val app: ClientApp, val roles: Set<Role>)

/** Account state (`users.status`). Only ACTIVE accounts can sign in or refresh. */
enum class UserStatus { ACTIVE, SUSPENDED, DELETED }

/** A person, identified by their verified phone number. */
data class User(val id: Uuid, val phone: PhoneNumber, val status: UserStatus)

/** Port: user accounts. */
interface UserRepository {
    /** The user with [phone], created (ACTIVE) on their first sign-in. */
    suspend fun findOrCreate(phone: PhoneNumber): User

    /** The user with [id], or null. */
    suspend fun findById(id: Uuid): User?

    /** PROVIDER_OWNER or PROVIDER_WORKER from an active provider membership; null before registration. */
    suspend fun providerRole(userId: Uuid): Role?
}

/** Port: phones allowed to use the admin app (`admin_allowlist`). */
fun interface AdminAllowlist {
    /** Whether [phone] may sign in to the admin app. */
    suspend fun contains(phone: PhoneNumber): Boolean
}
