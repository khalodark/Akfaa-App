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
        /** Finds the supported language of a BCP 47 or Java-style locale tag (`ar-JO`, `en_GB`). */
        fun fromLocaleTag(tag: String): AppLanguage? {
            val language = languageOf(tag)
            return entries.firstOrNull { it.localeTag == language }
        }
    }
}

private val rightToLeftLanguages = setOf("ar", "he", "iw", "fa", "ur")

/** Layout direction for any locale tag, including the system locale when no language is selected. */
fun layoutDirectionForLocale(tag: String): LayoutDirection =
    if (languageOf(tag) in rightToLeftLanguages) LayoutDirection.Rtl else LayoutDirection.Ltr

private fun languageOf(tag: String): String = tag.substringBefore('-').substringBefore('_').lowercase()
