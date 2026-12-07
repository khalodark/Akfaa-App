package com.khalodark.akfaaapp.client.core.localization

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LanguageControllerTest {

    @Test
    fun `follows the system language until the user picks one`() {
        val controller = LanguageController()

        assertNull(controller.selectedLanguage.value)
    }

    @Test
    fun `selecting a language publishes it`() {
        val controller = LanguageController()

        controller.select(AppLanguage.Arabic)

        assertEquals(AppLanguage.Arabic, controller.selectedLanguage.value)
    }

    @Test
    fun `selecting no language returns to the system language`() {
        val controller = LanguageController(initial = AppLanguage.English)

        controller.select(null)

        assertNull(controller.selectedLanguage.value)
    }
}
