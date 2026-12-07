package com.khalodark.akfaaapp.client.core.localization

import android.content.res.Configuration
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.ui.platform.LocalConfiguration
import java.util.Locale

/** Android: switches the locale through the default `Locale` and the Compose `Configuration`. */
actual object LocalAppLocale {
    private var systemDefault: Locale? = null

    actual val current: String
        @Composable get() = Locale.getDefault().toLanguageTag()

    /** Applies [value], or the locale the app started with when null. */
    @Composable
    actual infix fun provides(value: String?): ProvidedValue<*> {
        val default = systemDefault ?: Locale.getDefault().also { systemDefault = it }
        val locale = value?.let(Locale::forLanguageTag) ?: default
        Locale.setDefault(locale)
        val configuration = Configuration(LocalConfiguration.current).apply { setLocale(locale) }
        return LocalConfiguration.provides(configuration)
    }
}
