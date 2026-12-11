package com.khalodark.akfaaapp.backend.infrastructure.auth

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class SecureRefreshTokensTest {

    private val tokens = SecureRefreshTokens()

    @Test
    fun `tokens are 256 random bits in URL-safe base64`() {
        val all = List(1_000) { tokens.newToken() }

        assertEquals(1_000, all.toSet().size)
        assertTrue(all.all { it.length == 43 && it.matches(Regex("[A-Za-z0-9_-]+")) })
    }

    @Test
    fun `the stored hash is SHA-256 hex and never the token`() {
        val token = tokens.newToken()
        val hash = tokens.hash(token)

        assertEquals(hash, tokens.hash(token))
        assertEquals(64, hash.length)
        assertFalse(token in hash)
        assertNotEquals(hash, tokens.hash(tokens.newToken()))
    }
}
