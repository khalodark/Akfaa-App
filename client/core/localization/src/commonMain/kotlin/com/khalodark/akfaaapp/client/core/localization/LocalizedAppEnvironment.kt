package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.platform.LocalLayoutDirection

/**
 * Applies the selected language (or the system language when `null`) to string resources and sets the
 * matching layout direction. Content is recreated when the language changes so that every string
 * re-resolves; state that must survive a switch belongs in ViewModels.
 */
@Composable
fun LocalizedAppEnvironment(language: AppLanguage?, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalAppLocale provides language?.localeTag) {
        val localeTag = LocalAppLocale.current
        key(localeTag) {
            CompositionLocalProvider(
                LocalLayoutDirection provides (language?.layoutDirection ?: layoutDirectionForLocale(localeTag)),
                content = content,
            )
        }
    }
}
