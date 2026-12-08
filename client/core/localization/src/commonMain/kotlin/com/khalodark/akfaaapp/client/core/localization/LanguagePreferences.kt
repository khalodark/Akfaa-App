package com.khalodark.akfaaapp.client.core.localization

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import okio.Path.Companion.toPath

/** Keeps the user's language choice between launches. `null` means "follow the phone's language". */
interface LanguagePreferences {
    /** The saved choice, or null when the user never picked one. */
    suspend fun load(): AppLanguage?

    /** Saves [language]; null forgets the choice. */
    suspend fun save(language: AppLanguage?)
}

/** [LanguagePreferences] in a DataStore preferences file (ADR-018), as the language's locale tag. */
class DataStoreLanguagePreferences(private val dataStore: DataStore<Preferences>) : LanguagePreferences {

    override suspend fun load(): AppLanguage? =
        dataStore.data.first()[LANGUAGE]?.let(AppLanguage::fromLocaleTag)

    override suspend fun save(language: AppLanguage?) {
        dataStore.edit { preferences ->
            if (language == null) preferences.remove(LANGUAGE) else preferences[LANGUAGE] = language.localeTag
        }
    }

    companion object {
        private val LANGUAGE = stringPreferencesKey("language")

        /** File name inside the app's data directory. */
        const val FILE_NAME = "settings.preferences_pb"

        /** Opens the preferences file in [directory]. Create one per process: DataStore forbids two on a file. */
        fun create(directory: String, scope: CoroutineScope): DataStoreLanguagePreferences =
            DataStoreLanguagePreferences(
                PreferenceDataStoreFactory.createWithPath(scope = scope) { "$directory/$FILE_NAME".toPath() },
            )
    }
}
