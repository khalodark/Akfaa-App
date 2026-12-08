package com.khalodark.akfaaapp.client.core.localization

/** [LanguagePreferences] in memory, for tests. */
class InMemoryLanguagePreferences(private var saved: AppLanguage? = null) : LanguagePreferences {
    override suspend fun load(): AppLanguage? = saved

    override suspend fun save(language: AppLanguage?) {
        saved = language
    }
}
