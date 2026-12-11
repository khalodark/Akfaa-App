package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** [UserRepository] in memory; tests set [providerRoles] and statuses directly. */
class InMemoryUserRepository : UserRepository {
    val users = mutableListOf<User>()
    val providerRoles = mutableMapOf<Uuid, Role>()

    override suspend fun findOrCreate(phone: PhoneNumber): User =
        users.firstOrNull { it.phone == phone } ?: User(Uuid.generateV7(), phone, UserStatus.ACTIVE).also { users += it }

    override suspend fun findById(id: Uuid): User? = users.firstOrNull { it.id == id }

    override suspend fun completeProfile(id: Uuid, displayName: String, termsAcceptedAt: Instant): User? {
        val index = users.indexOfFirst { it.id == id }.takeIf { it >= 0 } ?: return null
        users[index] = users[index].copy(displayName = displayName, termsAcceptedAt = termsAcceptedAt)
        return users[index]
    }

    override suspend fun providerRole(userId: Uuid): Role? = providerRoles[userId]

    /** Test helper: changes a user's status. */
    fun setStatus(phone: PhoneNumber, status: UserStatus) {
        val index = users.indexOfFirst { it.phone == phone }
        users[index] = users[index].copy(status = status)
    }
}

/** [AdminAllowlist] backed by a set. */
class InMemoryAdminAllowlist(phones: Set<PhoneNumber>) : AdminAllowlist {
    private val allowed = phones

    override suspend fun contains(phone: PhoneNumber): Boolean = phone in allowed
}

/** [SessionRepository] in memory. */
class InMemorySessionRepository : SessionRepository {
    val sessions = mutableListOf<Session>()

    override suspend fun create(session: Session) {
        sessions += session
    }

    override suspend fun findByTokenHash(hash: String): Session? = sessions.firstOrNull { it.refreshTokenHash == hash }

    override suspend fun findById(id: Uuid): Session? = sessions.firstOrNull { it.id == id }

    override suspend fun revokeIfActive(id: Uuid, at: Instant): Boolean {
        val index = sessions.indexOfFirst { it.id == id && it.revokedAt == null }
        if (index < 0) return false
        sessions[index] = sessions[index].copy(revokedAt = at)
        return true
    }

    override suspend fun hasSuccessor(id: Uuid): Boolean = sessions.any { it.rotatedFrom == id }

    override suspend fun revokeFamily(familyId: Uuid, at: Instant) {
        sessions.replaceAll { if (it.familyId == familyId && it.revokedAt == null) it.copy(revokedAt = at) else it }
    }
}

/** Numbered refresh tokens with a readable "hash"; the real ones are 256-bit random and SHA-256 hashed. */
class SequentialRefreshTokens : RefreshTokens {
    private var next = 0

    override fun newToken(): String = "refresh-${++next}"

    override fun hash(token: String): String = "sha($token)"
}

/** Access tokens that spell out their principal, so tests can read them. */
class FakeAccessTokenIssuer(private val ttl: kotlin.time.Duration) : AccessTokenIssuer {
    override fun issue(principal: Principal, now: Instant): AccessToken =
        AccessToken("access(${principal.userId},${principal.sessionId},${principal.app},${principal.roles.sorted()})", now + ttl)
}
