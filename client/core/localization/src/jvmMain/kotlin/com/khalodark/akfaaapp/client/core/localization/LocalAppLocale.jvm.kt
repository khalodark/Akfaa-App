package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import java.util.Locale

/** Desktop: switches the locale through the JVM default `Locale`. */
actual object LocalAppLocale {
    private var systemDefault: Locale? = null
    private val localAppLocale = staticCompositionLocalOf { Locale.getDefault().toLanguageTag() }

    actual val current: String
        @Composable get() = localAppLocale.current

    /** Applies [value], or the locale the app started with when null. */
    @Composable
    actual infix fun provides(value: String?): ProvidedValue<*> {
        val default = systemDefault ?: Locale.getDefault().also { systemDefault = it }
        val locale = value?.let(Locale::forLanguageTag) ?: default
        Locale.setDefault(locale)
        return localAppLocale.provides(locale.toLanguageTag())
    }
}
