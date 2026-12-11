package com.khalodark.akfaaapp.shared.domain.identity

import kotlin.jvm.JvmInline

/**
 * A mobile number that can receive an OTP by SMS, in E.164 form (`+962791234567`). Only Jordanian
 * mobiles are accepted at launch (SECURITY.md §2); other countries join with their market.
 * [toString] is masked so a number cannot leak into logs by accident; use [e164] deliberately.
 */
@JvmInline
value class PhoneNumber private constructor(val e164: String) {

    /** The number for logs and support screens: `+962 7X XXX XX67`. */
    val masked: String
        get() = "+$JORDAN_COUNTRY_CODE ${e164[COUNTRY_PREFIX_LENGTH]}X XXX XX${e164.takeLast(2)}"

    override fun toString(): String = "PhoneNumber($masked)"

    companion object {
        private const val JORDAN_COUNTRY_CODE = "962"
        private const val COUNTRY_PREFIX_LENGTH = JORDAN_COUNTRY_CODE.length + 1
        private const val MAX_E164_DIGITS = 15
        private const val MOBILE_NATIONAL_LENGTH = 9
        private const val TRUNK_PREFIX = '0'

        /** Jordanian mobiles: 77, 78 or 79 followed by 7 digits (national significant number). */
        private val jordanMobile = Regex("""7[789]\d{7}""")

        /** Other valid-looking Jordanian numbers (landlines, other 7x ranges): real, but cannot get an SMS. */
        private val jordanOther = Regex("""[2-6]\d{7}|7\d{8}""")

        /** Spaces and punctuation people type inside numbers. */
        private val separators = Regex("""[\s\-().]""")

        /** Parses what a user typed: local (`079…`), national (`79…`) or international (`+962…`, `00962…`). */
        fun parse(input: String): PhoneNumberParse {
            val compact = toAsciiDigits(input).replace(separators, "")
            if (compact.isEmpty()) return PhoneNumberParse.Invalid(PhoneNumberError.EMPTY)

            val international = when {
                compact.startsWith('+') -> compact.drop(1)
                compact.startsWith("00") -> compact.drop(2)
                // 962 without + or 00: only when too long to be a national number.
                compact.startsWith(JORDAN_COUNTRY_CODE) && compact.length >= JORDAN_COUNTRY_CODE.length + MOBILE_NATIONAL_LENGTH -> compact
                else -> null
            }
            val digits = international ?: compact
            if (digits.isEmpty() || !digits.all { it in '0'..'9' }) return PhoneNumberParse.Invalid(PhoneNumberError.INVALID)

            val national = if (international != null) {
                if (digits.length > MAX_E164_DIGITS) return PhoneNumberParse.Invalid(PhoneNumberError.INVALID)
                if (!digits.startsWith(JORDAN_COUNTRY_CODE)) return PhoneNumberParse.Invalid(PhoneNumberError.UNSUPPORTED_COUNTRY)
                digits.removePrefix(JORDAN_COUNTRY_CODE)
            } else {
                digits
            }.removePrefix(TRUNK_PREFIX.toString())

            return when {
                jordanMobile.matches(national) -> PhoneNumberParse.Valid(PhoneNumber("+$JORDAN_COUNTRY_CODE$national"))
                jordanOther.matches(national) -> PhoneNumberParse.Invalid(PhoneNumberError.NOT_MOBILE)
                else -> PhoneNumberParse.Invalid(PhoneNumberError.INVALID)
            }
        }

        /** Rebuilds a number that was already normalized (for example read from the database); null if it is not. */
        fun fromE164(e164: String): PhoneNumber? =
            (parse(e164) as? PhoneNumberParse.Valid)?.phone?.takeIf { e164.startsWith('+') && it.e164 == e164 }

        /** Arabic-Indic (٠-٩) and Persian (۰-۹) digits, which Arabic keyboards produce, become 0-9. */
        private fun toAsciiDigits(input: String): String = buildString(input.length) {
            input.forEach { char ->
                append(
                    when (char) {
                        in '٠'..'٩' -> '0' + (char - '٠')
                        in '۰'..'۹' -> '0' + (char - '۰')
                        else -> char
                    },
                )
            }
        }

    }
}

/** The result of [PhoneNumber.parse]. */
sealed interface PhoneNumberParse {
    /** The input is a supported mobile number. */
    data class Valid(val phone: PhoneNumber) : PhoneNumberParse

    /** The input was rejected; [error] says why, so the app can show a localized message. */
    data class Invalid(val error: PhoneNumberError) : PhoneNumberParse
}

/** Why a phone number was rejected. */
enum class PhoneNumberError {
    /** Nothing was typed. */
    EMPTY,

    /** Not a phone number: letters, or the wrong number of digits. */
    INVALID,

    /** A real number that cannot receive an SMS (a landline). */
    NOT_MOBILE,

    /** A number from a country the platform does not serve yet. */
    UNSUPPORTED_COUNTRY,
}
