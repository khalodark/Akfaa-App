package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumberParse
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class HmacOriginHasherTest {

    private val pepper = ByteArray(32) { it.toByte() }

    @Test
    fun `the same origin always gets the same hash and different origins different hashes`() {
        val hasher = HmacOriginHasher(pepper)

        assertEquals(hasher.hash("203.0.113.7"), hasher.hash("203.0.113.7"))
        assertNotEquals(hasher.hash("203.0.113.7"), hasher.hash("203.0.113.8"))
    }

    @Test
    fun `the hash hides the value and depends on the pepper`() {
        val hash = HmacOriginHasher(pepper).hash("device-1")

        assertFalse("device-1" in hash)
        assertTrue(hash.matches(Regex("[0-9a-f]{64}")))
        assertNotEquals(hash, HmacOriginHasher(ByteArray(32) { 7 }).hash("device-1"))
    }

    @Test
    fun `origin hashes cannot be confused with OTP hashes under the same pepper`() {
        val phone = (PhoneNumber.parse("0791234567") as PhoneNumberParse.Valid).phone

        assertNotEquals(HmacOtpHasher(pepper).hash(phone, "123456"), HmacOriginHasher(pepper).hash("${phone.e164}:123456"))
    }

    @Test
    fun `a short pepper is rejected`() {
        assertFailsWith<IllegalArgumentException> { HmacOriginHasher(ByteArray(31)) }
    }
}
