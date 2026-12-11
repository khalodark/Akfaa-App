package com.khalodark.akfaaapp.client.core.localization

import kotlinx.coroutines.CoroutineScope
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Holds the in-app language choice. `null` means "follow the system language". The saved choice is
 * restored when the controller starts, and every selection is saved through [preferences] in [scope].
 */
class LanguageController(private val preferences: LanguagePreferences, private val scope: CoroutineScope) {
    private val selected = MutableStateFlow<AppLanguage?>(null)
    private val saving = Mutex()
    @Volatile
    private var chosenBeforeRestore = false

    val selectedLanguage: StateFlow<AppLanguage?> = selected.asStateFlow()

    init {
        scope.launch {
            val saved = preferences.load()
            // A choice the user made while the file was loading is newer than the saved one.
            if (!chosenBeforeRestore) selected.value = saved
        }
    }

    /** Selects [language] and saves it; null goes back to following the phone's language. */
    fun select(language: AppLanguage?) {
        chosenBeforeRestore = true
        selected.value = language
        // Saves the latest value, so saves that run late never store an older choice.
        scope.launch { saving.withLock { preferences.save(selected.value) } }
    }
}
