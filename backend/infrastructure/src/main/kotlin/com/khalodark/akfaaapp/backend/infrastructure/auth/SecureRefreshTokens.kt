package com.khalodark.akfaaapp.backend.infrastructure.auth

import com.khalodark.akfaaapp.backend.application.auth.RefreshTokens
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/**
 * [RefreshTokens]: 256 random bits as URL-safe base64. A plain SHA-256 is enough for storage because
 * the token itself is unguessable (unlike a 6-digit OTP, which needs a keyed hash).
 */
class SecureRefreshTokens : RefreshTokens {
    private val random = SecureRandom()
    private val encoder = Base64.getUrlEncoder().withoutPadding()

    override fun newToken(): String = encoder.encodeToString(ByteArray(TOKEN_BYTES).also(random::nextBytes))

    override fun hash(token: String): String =
        MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.US_ASCII)).joinToString("") { "%02x".format(it) }

    private companion object {
        const val TOKEN_BYTES = 32
    }
}
