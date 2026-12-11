package com.khalodark.akfaaapp.client.core.localization

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

@OptIn(ExperimentalCoroutinesApi::class)
class LanguageControllerTest {

    private fun TestScope.controller(preferences: LanguagePreferences = InMemoryLanguagePreferences()) =
        LanguageController(preferences, backgroundScope).also { testScheduler.advanceUntilIdle() }

    @Test
    fun `follows the system language until the user picks one`() = runTest(UnconfinedTestDispatcher()) {
        assertNull(controller().selectedLanguage.value)
    }

    @Test
    fun `selecting a language publishes it and saves it`() = runTest(UnconfinedTestDispatcher()) {
        val preferences = InMemoryLanguagePreferences()
        val controller = controller(preferences)

        controller.select(AppLanguage.Arabic)

        assertEquals(AppLanguage.Arabic, controller.selectedLanguage.value)
        assertEquals(AppLanguage.Arabic, preferences.load())
    }

    @Test
    fun `selecting no language returns to the system language and forgets the choice`() = runTest(UnconfinedTestDispatcher()) {
        val preferences = InMemoryLanguagePreferences(AppLanguage.English)
        val controller = controller(preferences)

        controller.select(null)

        assertNull(controller.selectedLanguage.value)
        assertNull(preferences.load())
    }

    @Test
    fun `the saved choice is restored at start`() = runTest(UnconfinedTestDispatcher()) {
        assertEquals(AppLanguage.Arabic, controller(InMemoryLanguagePreferences(AppLanguage.Arabic)).selectedLanguage.value)
    }

    @Test
    fun `a choice made while the saved one is still loading wins`() = runTest(UnconfinedTestDispatcher()) {
        val loading = CompletableDeferred<AppLanguage?>()
        val slow = object : LanguagePreferences {
            var saved: AppLanguage? = null
            override suspend fun load(): AppLanguage? = loading.await()
            override suspend fun save(language: AppLanguage?) { saved = language }
        }
        val controller = LanguageController(slow, backgroundScope)

        controller.select(AppLanguage.English)
        loading.complete(AppLanguage.Arabic)

        assertEquals(AppLanguage.English, controller.selectedLanguage.value)
        assertEquals(AppLanguage.English, slow.saved)
    }
}
