package com.khalodark.akfaaapp.backend.api.auth

import com.khalodark.akfaaapp.backend.application.auth.ClientApp
import com.khalodark.akfaaapp.backend.application.auth.Principal
import com.khalodark.akfaaapp.backend.application.auth.Role
import java.util.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlin.uuid.Uuid

class JwtAccessTokensTest {

    private val now = Instant.parse("2026-12-08T09:00:00Z")
    private val keys = JwtKeys.generate(keyId = "test-1")
    private val tokens = JwtAccessTokens(keys, ttl = 15.minutes)
    private val principal = Principal(
        userId = Uuid.parse("00000000-0000-7000-8000-00000000a11c"),
        sessionId = Uuid.parse("00000000-0000-7000-8000-0000000000e1"),
        app = ClientApp.PROVIDER,
        roles = setOf(Role.PROVIDER_OWNER),
    )

    @Test
    fun `a token round-trips the principal and lasts 15 minutes`() {
        val token = tokens.issue(principal, now)

        assertEquals(now + 15.minutes, token.expiresAt)
        assertEquals(principal, tokens.verify(token.value, now + 14.minutes))
    }

    @Test
    fun `the token is ES256 with a key id and carries no phone number`() {
        val token = tokens.issue(principal, now).value
        val header = String(Base64.getUrlDecoder().decode(token.substringBefore('.')))
        val payload = String(Base64.getUrlDecoder().decode(token.split('.')[1]))

        assertEquals(true, "\"alg\":\"ES256\"" in header && "\"kid\":\"test-1\"" in header)
        assertFalse("+962" in payload)
    }

    @Test
    fun `an expired token is refused`() {
        val token = tokens.issue(principal, now).value

        assertNull(tokens.verify(token, now + 15.minutes + 1.seconds))
    }

    @Test
    fun `a token signed by another key or altered is refused`() {
        val foreign = JwtAccessTokens(JwtKeys.generate(keyId = "test-1"), ttl = 15.minutes).issue(principal, now).value
        assertNull(tokens.verify(foreign, now))

        val token = tokens.issue(principal, now).value
        val parts = token.split('.')
        val forged = Base64.getUrlEncoder().withoutPadding()
            .encodeToString(String(Base64.getUrlDecoder().decode(parts[1])).replace("PROVIDER_OWNER", "ADMIN").toByteArray())
        assertNull(tokens.verify("${parts[0]}.$forged.${parts[2]}", now))
        assertNull(tokens.verify("not-a-token", now))
    }

    @Test
    fun `a key survives a PEM round trip, so production can load it from the environment`() {
        val reloaded = JwtKeys.fromPem(keys.privateKeyPem(), keys.publicKeyPem(), keyId = "test-1")
        val token = JwtAccessTokens(reloaded, ttl = 15.minutes).issue(principal, now).value

        assertEquals(principal, tokens.verify(token, now))
    }
}
