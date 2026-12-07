package com.khalodark.akfaaapp.backend.application.locale

/**
 * Languages the platform serves; [tag] is what `users.locale` stores. Hebrew joins with the Israel
 * expansion (REQUIREMENTS.md §1.2).
 */
enum class UserLocale(val tag: String) {
    AR("ar"),
    EN("en"),
    ;

    companion object {
        /** Used when the phone's language is not supported, Hebrew included (approved 2026-12-07). */
        val FALLBACK = EN

        /** The locale stored as [tag] in `users.locale`, or null for an unsupported tag. */
        fun fromTag(tag: String): UserLocale? = entries.firstOrNull { it.tag == tag }

        /**
         * The language for a user who has not picked one: the phone's most preferred language (highest
         * quality, first on a tie) when it is supported, otherwise English. Lower-ranked languages are
         * not considered, matching the apps, which follow the phone's primary language.
         */
        fun fromAcceptLanguage(header: String?): UserLocale {
            val preferred = header.orEmpty().split(',')
                .mapNotNull(::parseRange)
                .filter { it.quality > 0.0 }
                .maxByOrNull { it.quality } // the first of equal maxima wins
                ?: return FALLBACK
            return fromTag(preferred.language) ?: FALLBACK
        }

        private class LanguageRange(val language: String, val quality: Double)

        /** `ar-JO;q=0.8` → (ar, 0.8). Null for an empty range or an unreadable quality. */
        private fun parseRange(entry: String): LanguageRange? {
            val parts = entry.split(';').map(String::trim)
            val language = parts.first().substringBefore('-').lowercase().ifEmpty { return null }
            val qualityParam = parts.drop(1).firstOrNull { it.startsWith("q=") } ?: return LanguageRange(language, 1.0)
            val quality = qualityParam.removePrefix("q=").toDoubleOrNull() ?: return null
            return LanguageRange(language, quality)
        }
    }
}
