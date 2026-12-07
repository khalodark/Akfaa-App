package com.khalodark.akfaaapp.backend.infrastructure.logging

/**
 * Removes personal and secret data from log text (SECURITY.md: never log OTPs, tokens, full phone
 * numbers or precise locations). It is the last line of defence: code should not log these values in
 * the first place.
 */
object LogRedactor {
    private const val REDACTED = "[REDACTED]"

    private val bearerToken = Regex("""(?i)\bbearer\s+[A-Za-z0-9._~+/=-]+""")
    private val jwt = Regex("""eyJ[A-Za-z0-9_-]+\.[A-Za-z0-9_-]+\.[A-Za-z0-9_-]*""")
    private val secretValue = Regex(
        """(?i)(\b[a-z_]*(?:token|password|passcode|secret|api_?key|authorization)"?\s*[:=]\s*"?)([^"\s,&}]+)""",
    )
    private val otpValue = Regex("""(?i)(\b(?:otp|otp_?code|code|pin|passcode)"?\s*[:=]?\s*"?)\d{4,8}\b""")
    private val coordinate = Regex("""(?i)(\b(?:lat|lng|lon|latitude|longitude)"?\s*[:=]\s*"?)-?\d+(?:\.\d+)?""")
    private val jordanMobile = Regex("""(?<![\w+])(?:\+|00)?962[ -]?7[789][ -]?\d{3}[ -]?\d{2}(\d{2})(?!\d)""")
    private val jordanLocalMobile = Regex("""(?<![\w+])07[789]\d{5}(\d{2})(?!\d)""")
    private val internationalNumber = Regex("""(?<!\w)(?:\+|00)(\d{6,13})(\d{2})(?!\d)""")

    /** Returns [text] with tokens, secrets, OTP codes, phone numbers and coordinates masked. */
    fun redact(text: String): String = text
        .replace(bearerToken, "Bearer $REDACTED")
        .replace(jwt, REDACTED)
        .replace(secretValue) { it.groupValues[1] + REDACTED }
        .replace(otpValue) { it.groupValues[1] + REDACTED }
        .replace(coordinate) { it.groupValues[1] + REDACTED }
        .replace(jordanMobile) { maskedJordanMobile(it.groupValues[1]) }
        .replace(jordanLocalMobile) { maskedJordanMobile(it.groupValues[1]) }
        .replace(internationalNumber) { "+" + "X".repeat(it.groupValues[1].length) + it.groupValues[2] }

    /** The masked form from SECURITY.md: `+962 7X XXX XX17`. */
    private fun maskedJordanMobile(lastTwoDigits: String) = "+962 7X XXX XX$lastTwoDigits"
}
