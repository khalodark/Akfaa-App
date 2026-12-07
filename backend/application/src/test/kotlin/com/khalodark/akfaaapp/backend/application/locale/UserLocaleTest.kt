package com.khalodark.akfaaapp.backend.application.locale

import kotlin.test.Test
import kotlin.test.assertEquals

class UserLocaleTest {

    @Test
    fun `a supported phone language is used`() {
        assertEquals(UserLocale.AR, UserLocale.fromAcceptLanguage("ar-JO"))
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage("en-US,en;q=0.9"))
        assertEquals(UserLocale.AR, UserLocale.fromAcceptLanguage("AR"))
    }

    @Test
    fun `an unsupported phone language falls back to English`() {
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage("he-IL"))
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage("he-IL,ar;q=0.8"))
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage("fr"))
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage("*"))
    }

    @Test
    fun `a missing or malformed header falls back to English`() {
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage(null))
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage(""))
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage(" ;q=x, ,"))
    }

    @Test
    fun `the most preferred language decides, by quality then order`() {
        assertEquals(UserLocale.AR, UserLocale.fromAcceptLanguage("en;q=0.5, ar"))
        assertEquals(UserLocale.AR, UserLocale.fromAcceptLanguage("ar;q=0.9, en;q=0.9"))
        assertEquals(UserLocale.EN, UserLocale.fromAcceptLanguage("ar;q=0, en;q=0.1"))
    }

    @Test
    fun `the stored tag round-trips`() {
        assertEquals(listOf("ar", "en"), UserLocale.entries.map { it.tag })
        UserLocale.entries.forEach { assertEquals(it, UserLocale.fromTag(it.tag)) }
        assertEquals(null, UserLocale.fromTag("he"))
    }
}
