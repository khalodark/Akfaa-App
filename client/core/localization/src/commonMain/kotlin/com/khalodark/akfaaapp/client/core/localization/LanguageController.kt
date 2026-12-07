package com.khalodark.akfaaapp.client.core.localization

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the in-app language choice. `null` means "follow the system language".
 * The choice is kept in memory only; persisting it arrives with the settings feature.
 */
class LanguageController(initial: AppLanguage? = null) {
    private val selected = MutableStateFlow(initial)

    val selectedLanguage: StateFlow<AppLanguage?> = selected.asStateFlow()

    /** Selects [language]; null goes back to following the phone's language. */
    fun select(language: AppLanguage?) {
        selected.value = language
    }
}
