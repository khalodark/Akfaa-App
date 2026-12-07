package com.khalodark.akfaaapp.shared.domain.identity

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PhoneNumberTest {

    private fun e164(input: String): String? = (PhoneNumber.parse(input) as? PhoneNumberParse.Valid)?.phone?.e164

    private fun error(input: String): PhoneNumberError? = (PhoneNumber.parse(input) as? PhoneNumberParse.Invalid)?.error

    @Test
    fun `local and national and international forms of a Jordanian mobile normalize to E164`() {
        listOf(
            "0791234567", "791234567", "+962791234567", "00962791234567", "962791234567",
            "+962 79 123 4567", "079-123-4567", "(079) 123 4567", "+9620791234567",
        ).forEach { assertEquals("+962791234567", e164(it), it) }
    }

    @Test
    fun `all three Jordanian mobile prefixes are accepted`() {
        assertEquals("+962771234567", e164("0771234567"))
        assertEquals("+962781234567", e164("0781234567"))
        assertEquals("+962791234567", e164("0791234567"))
    }

    @Test
    fun `Arabic-Indic and Persian digits typed on an Arabic keyboard are understood`() {
        assertEquals("+962791234567", e164("٠٧٩١٢٣٤٥٦٧"))
        assertEquals("+962791234567", e164("۰۷۹۱۲۳۴۵۶۷"))
    }

    @Test
    fun `a blank input is empty`() {
        assertEquals(PhoneNumberError.EMPTY, error(""))
        assertEquals(PhoneNumberError.EMPTY, error("  - "))
    }

    @Test
    fun `letters or a wrong length are invalid`() {
        assertEquals(PhoneNumberError.INVALID, error("07912345a7"))
        assertEquals(PhoneNumberError.INVALID, error("079123456"))
        assertEquals(PhoneNumberError.INVALID, error("07912345678"))
        assertEquals(PhoneNumberError.INVALID, error("+"))
    }

    @Test
    fun `a Jordanian landline or other non-mobile number is rejected because OTP goes by SMS`() {
        assertEquals(PhoneNumberError.NOT_MOBILE, error("065001234"))
        assertEquals(PhoneNumberError.NOT_MOBILE, error("+96265001234"))
        assertEquals(PhoneNumberError.NOT_MOBILE, error("0761234567"))
    }

    @Test
    fun `numbers outside Jordan are not supported at launch`() {
        assertEquals(PhoneNumberError.UNSUPPORTED_COUNTRY, error("+972501234567"))
        assertEquals(PhoneNumberError.UNSUPPORTED_COUNTRY, error("00447911123456"))
    }

    @Test
    fun `the masked form hides all but the last two digits`() {
        val phone = (PhoneNumber.parse("0791234567") as PhoneNumberParse.Valid).phone
        assertEquals("+962 7X XXX XX67", phone.masked)
    }

    @Test
    fun `toString never reveals the full number so it cannot leak into logs`() {
        val phone = (PhoneNumber.parse("0791234567") as PhoneNumberParse.Valid).phone
        assertFalse("791234567" in phone.toString())
        assertTrue("+962 7X XXX XX67" in phone.toString())
    }

    @Test
    fun `fromE164 accepts only an already normalized number`() {
        assertEquals("+962791234567", PhoneNumber.fromE164("+962791234567")?.e164)
        assertEquals(null, PhoneNumber.fromE164("0791234567"))
    }
}
