package com.khalodark.akfaaapp.client.core.localization

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

/** What the language switcher shows: the choices and the current selection (null: follow the phone). */
data class LanguageSwitchUiState(
    val languages: List<AppLanguage>,
    val selected: AppLanguage?,
)

/** User actions of the language switcher. */
sealed interface LanguageSwitchEvent {
    /** The user tapped [language]. */
    data class LanguageChosen(val language: AppLanguage) : LanguageSwitchEvent
}

class LanguageSwitchViewModel(private val controller: LanguageController) : ViewModel() {

    val uiState: StateFlow<LanguageSwitchUiState> = controller.selectedLanguage
        .map(::stateFor)
        .stateIn(viewModelScope, SharingStarted.Eagerly, stateFor(controller.selectedLanguage.value))

    /** Handles one user action. */
    fun onEvent(event: LanguageSwitchEvent) {
        when (event) {
            is LanguageSwitchEvent.LanguageChosen -> controller.select(event.language)
        }
    }

    private fun stateFor(selected: AppLanguage?) =
        LanguageSwitchUiState(languages = AppLanguage.entries, selected = selected)
}
