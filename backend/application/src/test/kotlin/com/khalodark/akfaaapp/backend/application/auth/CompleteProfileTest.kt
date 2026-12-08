package com.khalodark.akfaaapp.backend.application.auth

import com.khalodark.akfaaapp.backend.application.time.MutableClock
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlin.uuid.Uuid

class CompleteProfileTest {
    private val now = Instant.parse("2026-12-08T11:00:00Z")
    private val users = InMemoryUserRepository()
    private val completeProfile = CompleteProfile(users, MutableClock(now))
    private val phone = PhoneNumber.fromE164("+962791234567")!!

    @Test
    fun `a new user has no complete profile`() = runTest {
        assertFalse(users.findOrCreate(phone).profileComplete)
    }

    @Test
    fun `a name and accepted terms complete the profile, with the name tidied`() = runTest {
        val user = users.findOrCreate(phone)

        val result = completeProfile(user.id, "  أحمد   صالح ", acceptTerms = true)

        val completed = assertIs<ProfileResult.Completed>(result).user
        assertEquals("أحمد صالح", completed.displayName)
        assertEquals(now, completed.termsAcceptedAt)
        assertTrue(completed.profileComplete)
        assertTrue(users.findById(user.id)!!.profileComplete)
    }

    @Test
    fun `the terms must be accepted`() = runTest {
        val user = users.findOrCreate(phone)

        assertEquals(ProfileResult.TermsNotAccepted, completeProfile(user.id, "Ahmad Saleh", acceptTerms = false))
        assertFalse(users.findById(user.id)!!.profileComplete)
    }

    @Test
    fun `a name needs at least two letters and at most sixty characters`() = runTest {
        val user = users.findOrCreate(phone)

        listOf("", "   ", "A", "12345", "-- --", "x".repeat(61)).forEach { name ->
            assertEquals(ProfileResult.NameInvalid, completeProfile(user.id, name, acceptTerms = true), name)
        }
        assertIs<ProfileResult.Completed>(completeProfile(user.id, "Li", acceptTerms = true))
    }

    @Test
    fun `an unknown user is reported`() = runTest {
        assertEquals(ProfileResult.UserNotFound, completeProfile(Uuid.generateV7(), "Ahmad", acceptTerms = true))
    }
}
