package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.ui.unit.LayoutDirection

/**
 * Languages the apps can be switched to. Hebrew (RTL) is added here for the Israel expansion
 * (REQUIREMENTS.md §1.2); everything else already handles right-to-left layouts.
 */
enum class AppLanguage(val localeTag: String, val layoutDirection: LayoutDirection) {
    English(localeTag = "en", layoutDirection = LayoutDirection.Ltr),
    Arabic(localeTag = "ar", layoutDirection = LayoutDirection.Rtl),
    ;

    companion object {
        /** Used when nothing is selected and the phone's language is not supported (approved 2026-12-07). */
        val Fallback = English

        /** Finds the supported language of a BCP 47 or Java-style locale tag (`ar-JO`, `en_GB`). */
        fun fromLocaleTag(tag: String): AppLanguage? {
            val language = languageOf(tag)
            return entries.firstOrNull { it.localeTag == language }
        }

        /**
         * The language the app shows: the user's selection, otherwise the phone's language when it is
         * supported, otherwise English. A Hebrew phone therefore gets English, laid out left to right.
         */
        fun effective(selected: AppLanguage?, systemLocaleTag: String): AppLanguage =
            selected ?: fromLocaleTag(systemLocaleTag) ?: Fallback
    }
}

private fun languageOf(tag: String): String = tag.substringBefore('-').substringBefore('_').lowercase()
