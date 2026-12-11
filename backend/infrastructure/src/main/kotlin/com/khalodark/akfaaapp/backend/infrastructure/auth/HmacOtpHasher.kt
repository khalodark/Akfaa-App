package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.backend.application.auth.OtpHasher
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * [OtpHasher] as HMAC-SHA256 over `phone:code`, keyed with a server-side pepper (SECURITY.md §2).
 * Without the pepper, a leaked table cannot be brute-forced even though codes have only 6 digits.
 */
class HmacOtpHasher(pepper: ByteArray) : OtpHasher {
    private val key = SecretKeySpec(pepper.copyOf(), ALGORITHM)

    init {
        require(pepper.size >= MIN_PEPPER_BYTES) { "The OTP pepper must be at least $MIN_PEPPER_BYTES bytes" }
    }

    override fun hash(phone: PhoneNumber, code: String): String =
        Mac.getInstance(ALGORITHM).apply { init(key) }
            .doFinal("${phone.e164}:$code".toByteArray(Charsets.UTF_8))
            .toHex()

    override fun matches(phone: PhoneNumber, code: String, hash: String): Boolean =
        MessageDigest.isEqual(hash(phone, code).toByteArray(Charsets.US_ASCII), hash.toByteArray(Charsets.US_ASCII))

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }

    companion object {
        private const val ALGORITHM = "HmacSHA256"

        /** 256 bits, the HMAC-SHA256 block of security. */
        const val MIN_PEPPER_BYTES = 32
    }
}
