package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class OtpCryptoTest {

    private val pepper = ByteArray(32) { it.toByte() }
    private val hasher = HmacOtpHasher(pepper)
    private val phone = PhoneNumber.fromE164("+962791234567")!!
    private val otherPhone = PhoneNumber.fromE164("+962781234567")!!

    @Test
    fun `a code hashes to the same value every time and never contains the code`() {
        val hash = hasher.hash(phone, "482913")

        assertEquals(hash, hasher.hash(phone, "482913"))
        assertFalse("482913" in hash)
        assertEquals(64, hash.length, "hex of HMAC-SHA256")
    }

    @Test
    fun `the hash depends on the phone and the pepper`() {
        assertNotEquals(hasher.hash(phone, "482913"), hasher.hash(otherPhone, "482913"))
        assertNotEquals(hasher.hash(phone, "482913"), HmacOtpHasher(ByteArray(32) { 7 }).hash(phone, "482913"))
    }

    @Test
    fun `only the right code for the right phone matches`() {
        val hash = hasher.hash(phone, "482913")

        assertTrue(hasher.matches(phone, "482913", hash))
        assertFalse(hasher.matches(phone, "482914", hash))
        assertFalse(hasher.matches(otherPhone, "482913", hash))
        assertFalse(hasher.matches(phone, "482913", "not-a-hash"))
    }

    @Test
    fun `a short pepper is refused`() {
        assertFailsWith<IllegalArgumentException> { HmacOtpHasher(ByteArray(16)) }
    }

    @Test
    fun `generated codes are 6 random digits, leading zeros included`() {
        val generator = SecureRandomOtpCodeGenerator(codeLength = 6)
        val codes = List(5_000) { generator.next() }

        assertTrue(codes.all { it.length == 6 && it.all(Char::isDigit) })
        assertTrue(codes.any { it.startsWith('0') }, "leading zeros must be possible")
        assertTrue(codes.toSet().size > 4_900, "codes must not repeat much")
    }
}
