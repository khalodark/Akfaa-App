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
    fun `with no selection a supported phone language is used`() {
        assertEquals(AppLanguage.Arabic, AppLanguage.effective(selected = null, systemLocaleTag = "ar-JO"))
        assertEquals(AppLanguage.English, AppLanguage.effective(selected = null, systemLocaleTag = "en_US"))
    }

    @Test
    fun `with no selection an unsupported phone language falls back to English`() {
        assertEquals(AppLanguage.English, AppLanguage.effective(selected = null, systemLocaleTag = "he-IL"))
        assertEquals(AppLanguage.English, AppLanguage.effective(selected = null, systemLocaleTag = "iw"))
        assertEquals(AppLanguage.English, AppLanguage.effective(selected = null, systemLocaleTag = "fr"))
        assertEquals(LayoutDirection.Ltr, AppLanguage.effective(selected = null, systemLocaleTag = "he-IL").layoutDirection)
    }

    @Test
    fun `a selected language wins over the phone language`() {
        assertEquals(AppLanguage.Arabic, AppLanguage.effective(selected = AppLanguage.Arabic, systemLocaleTag = "en-US"))
        assertEquals(AppLanguage.English, AppLanguage.effective(selected = AppLanguage.English, systemLocaleTag = "ar"))
    }

    @Test
    fun `a supported language is found by its locale tag`() {
        assertEquals(AppLanguage.Arabic, AppLanguage.fromLocaleTag("ar-JO"))
        assertEquals(AppLanguage.English, AppLanguage.fromLocaleTag("en_GB"))
        assertNull(AppLanguage.fromLocaleTag("fr"))
    }
}
