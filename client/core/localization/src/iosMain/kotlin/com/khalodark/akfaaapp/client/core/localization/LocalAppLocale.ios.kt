package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue
import androidx.compose.runtime.staticCompositionLocalOf
import platform.Foundation.NSLocale
import platform.Foundation.NSUserDefaults
import platform.Foundation.preferredLanguages

/** iOS: switches the locale through the app's `AppleLanguages` preference. */
actual object LocalAppLocale {
    private const val APPLE_LANGUAGES_KEY = "AppleLanguages"
    private val systemDefault = NSLocale.preferredLanguages.first() as String
    private val localAppLocale = staticCompositionLocalOf { systemDefault }

    actual val current: String
        @Composable get() = localAppLocale.current

    /** Applies [value]; null removes the override so the phone's languages apply again. */
    @Composable
    actual infix fun provides(value: String?): ProvidedValue<*> {
        val defaults = NSUserDefaults.standardUserDefaults
        if (value == null) {
            defaults.removeObjectForKey(APPLE_LANGUAGES_KEY)
        } else {
            defaults.setObject(listOf(value), APPLE_LANGUAGES_KEY)
        }
        return localAppLocale.provides(value ?: systemDefault)
    }
}
