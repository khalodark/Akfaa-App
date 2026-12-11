package com.khalodark.akfaaapp.backend.infrastructure.persistence

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Role
import com.khalodark.akfaaapp.backend.application.auth.Session
import com.khalodark.akfaaapp.backend.application.auth.UserStatus
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** Users, sessions and the admin allowlist against real PostgreSQL. */
class ExposedIdentityRepositoriesTest {

    private val database = TestDatabase.create().also { Migrations(it.dataSource).migrate() }
    private val exposed = Databases.connect(database.dataSource)
    private val users = ExposedUserRepository(exposed)
    private val sessions = ExposedSessionRepository(exposed)
    private val allowlist = ExposedAdminAllowlist(exposed)
    private val phone = PhoneNumber.fromE164("+962791234567")!!
    private val start = Instant.parse("2026-12-08T09:00:00Z")

    @AfterTest
    fun dropDatabase() = database.close()

    private fun execute(sql: String) = database.dataSource.connection.use { connection ->
        connection.autoCommit = true
        connection.createStatement().use { it.execute(sql) }
    }

    private fun session(userId: Uuid, family: Uuid? = null, rotatedFrom: Uuid? = null, hash: String = "hash-${Uuid.random()}"): Session {
        val id = Uuid.generateV7()
        return Session(id, family ?: id, userId, ClientApp.CUSTOMER, "device-1", hash, start, start + 30.days, rotatedFrom = rotatedFrom)
    }

    @Test
    fun `findOrCreate creates an active user once, even under concurrent sign-ins`() {
        val created = runBlocking(Dispatchers.IO) { (1..6).map { async { users.findOrCreate(phone) } }.awaitAll() }

        assertEquals(1, created.map { it.id }.toSet().size)
        assertEquals(UserStatus.ACTIVE, created.first().status)
        assertEquals(phone, created.first().phone)
        assertEquals(created.first(), runBlocking { users.findById(created.first().id) })
    }

    @Test
    fun `a user's status is read from the database`() = runTest {
        val user = users.findOrCreate(phone)
        execute("UPDATE users SET status = 'SUSPENDED' WHERE id = '${user.id}'")

        assertEquals(UserStatus.SUSPENDED, users.findById(user.id)!!.status)
        assertNull(users.findById(Uuid.generateV7()))
    }

    @Test
    fun `the profile step's name and terms acceptance are stored`() = runTest {
        val user = users.findOrCreate(phone)
        assertEquals(false, user.profileComplete)

        val saved = users.completeProfile(user.id, "أحمد صالح", start)

        assertEquals(saved, users.findById(user.id))
        assertEquals("أحمد صالح", saved!!.displayName)
        assertEquals(start, saved.termsAcceptedAt)
        assertEquals(true, users.findOrCreate(phone).profileComplete)
        assertNull(users.completeProfile(Uuid.generateV7(), "Nobody", start))
    }

    @Test
    fun `the provider role comes from an active membership`() = runTest {
        val user = users.findOrCreate(phone)
        assertNull(users.providerRole(user.id))

        execute("INSERT INTO providers (id, type, display_name) VALUES ('00000000-0000-7000-8000-0000000000a1', 'COMPANY', 'Co')")
        execute("INSERT INTO provider_members (provider_id, user_id, role) VALUES ('00000000-0000-7000-8000-0000000000a1', '${user.id}', 'OWNER')")
        assertEquals(Role.PROVIDER_OWNER, users.providerRole(user.id))

        execute("UPDATE provider_members SET role = 'WORKER' WHERE user_id = '${user.id}'")
        assertEquals(Role.PROVIDER_WORKER, users.providerRole(user.id))

        execute("UPDATE provider_members SET active = false WHERE user_id = '${user.id}'")
        assertNull(users.providerRole(user.id))
    }

    @Test
    fun `sessions are stored and found by token hash or id`() = runTest {
        val user = users.findOrCreate(phone)
        val stored = session(user.id, hash = "hash-a").also { sessions.create(it) }

        assertEquals(stored, sessions.findByTokenHash("hash-a"))
        assertEquals(stored, sessions.findById(stored.id))
        assertNull(sessions.findByTokenHash("hash-x"))
    }

    @Test
    fun `a session is revoked once, even by concurrent refreshes`() {
        val user = runBlocking { users.findOrCreate(phone) }
        val stored = session(user.id).also { runBlocking { sessions.create(it) } }

        val wins = runBlocking(Dispatchers.IO) { (1..6).map { async { sessions.revokeIfActive(stored.id, start) } }.awaitAll() }

        assertEquals(1, wins.count { it })
        assertEquals(start, runBlocking { sessions.findById(stored.id)!!.revokedAt })
    }

    @Test
    fun `successors and family revocation`() = runTest {
        val user = users.findOrCreate(phone)
        val first = session(user.id).also { sessions.create(it) }
        val second = session(user.id, family = first.familyId, rotatedFrom = first.id).also { sessions.create(it) }
        val unrelated = session(user.id).also { sessions.create(it) }

        assertTrue(sessions.hasSuccessor(first.id))
        assertFalse(sessions.hasSuccessor(second.id))

        sessions.revokeFamily(first.familyId, start)
        assertNotNull(sessions.findById(first.id)!!.revokedAt)
        assertNotNull(sessions.findById(second.id)!!.revokedAt)
        assertNull(sessions.findById(unrelated.id)!!.revokedAt)
    }

    @Test
    fun `the admin allowlist holds exact E164 numbers`() = runTest {
        assertFalse(allowlist.contains(phone))
        execute("INSERT INTO admin_allowlist (phone_e164) VALUES ('+962791234567')")
        assertTrue(allowlist.contains(phone))
        assertFalse(allowlist.contains(PhoneNumber.fromE164("+962781234567")!!))
    }
}
