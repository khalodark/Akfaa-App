package com.khalodark.akfaaapp.client.core.localization

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalCoroutinesApi::class)
class LanguageSwitchViewModelTest {
    private val scope = TestScope(UnconfinedTestDispatcher())

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `state lists every language and the current selection`() {
        val viewModel = LanguageSwitchViewModel(LanguageController(InMemoryLanguagePreferences(AppLanguage.English), scope).also { scope.testScheduler.advanceUntilIdle() })

        assertEquals(
            LanguageSwitchUiState(languages = AppLanguage.entries, selected = AppLanguage.English),
            viewModel.uiState.value,
        )
    }

    @Test
    fun `choosing a language selects it in the controller and the state`() {
        val controller = LanguageController(InMemoryLanguagePreferences(), scope)
        val viewModel = LanguageSwitchViewModel(controller)

        viewModel.onEvent(LanguageSwitchEvent.LanguageChosen(AppLanguage.Arabic))

        assertEquals(AppLanguage.Arabic, controller.selectedLanguage.value)
        assertEquals(AppLanguage.Arabic, viewModel.uiState.value.selected)
    }
}
