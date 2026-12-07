package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.ui.unit.LayoutDirection
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppLanguageTest {

    @Test
    fun `launch languages are English and Arabic`() {
        assertEquals(listOf(AppLanguage.English, AppLanguage.Arabic), AppLanguage.entries)
    }

    @Test
    fun `Arabic is laid out right to left and English left to right`() {
        assertEquals(LayoutDirection.Rtl, AppLanguage.Arabic.layoutDirection)
        assertEquals(LayoutDirection.Ltr, AppLanguage.English.layoutDirection)
    }

    @Test
    fun `layout direction follows the language of a locale tag`() {
        assertEquals(LayoutDirection.Rtl, layoutDirectionForLocale("ar"))
        assertEquals(LayoutDirection.Rtl, layoutDirectionForLocale("ar_JO"))
        assertEquals(LayoutDirection.Rtl, layoutDirectionForLocale("ar-JO"))
        assertEquals(LayoutDirection.Rtl, layoutDirectionForLocale("he-IL"))
        assertEquals(LayoutDirection.Ltr, layoutDirectionForLocale("en-US"))
        assertEquals(LayoutDirection.Ltr, layoutDirectionForLocale("fr"))
    }

    @Test
    fun `a supported language is found by its locale tag`() {
        assertEquals(AppLanguage.Arabic, AppLanguage.fromLocaleTag("ar-JO"))
        assertEquals(AppLanguage.English, AppLanguage.fromLocaleTag("en_GB"))
        assertNull(AppLanguage.fromLocaleTag("fr"))
    }
}
