package com.khalodark.akfaaapp.apps.provider

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.provider.ProviderHomeScreen
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaTheme
import com.khalodark.akfaaapp.client.core.localization.LanguageController
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import org.koin.compose.koinInject

/** Root composable of the Provider app on Android and iOS. */
@Composable
fun ProviderApp(languageController: LanguageController = koinInject()) {
    val language by languageController.selectedLanguage.collectAsStateWithLifecycle()
    LocalizedAppEnvironment(language) {
        AkfaaTheme {
            ProviderHomeScreen()
        }
    }
}
