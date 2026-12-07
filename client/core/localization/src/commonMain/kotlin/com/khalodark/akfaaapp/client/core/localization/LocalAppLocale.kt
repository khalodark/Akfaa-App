package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidedValue

/**
 * Overrides the locale that Compose resources read, per platform. This follows the approach in the
 * Compose Multiplatform resources documentation until a common public API exists.
 * `null` restores the system locale.
 */
expect object LocalAppLocale {
    val current: String
        @Composable get

    /** Overrides the locale for the content below; null means the system locale. */
    @Composable
    infix fun provides(value: String?): ProvidedValue<*>
}
