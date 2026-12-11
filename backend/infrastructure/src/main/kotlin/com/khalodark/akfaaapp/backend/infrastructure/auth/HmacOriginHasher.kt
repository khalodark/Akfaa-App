package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.backend.application.auth.OriginHasher
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * [OriginHasher] as HMAC-SHA256 keyed with the server pepper, so OTP rate limits can count per client
 * IP and device without storing either. The `origin|` prefix keeps these hashes apart from OTP hashes.
 */
class HmacOriginHasher(pepper: ByteArray) : OriginHasher {
    private val key = SecretKeySpec(pepper.copyOf(), ALGORITHM)

    init {
        require(pepper.size >= HmacOtpHasher.MIN_PEPPER_BYTES) {
            "The pepper must be at least ${HmacOtpHasher.MIN_PEPPER_BYTES} bytes"
        }
    }

    override fun hash(value: String): String =
        Mac.getInstance(ALGORITHM).apply { init(key) }
            .doFinal("origin|$value".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val ALGORITHM = "HmacSHA256"
    }
}
