package com.khalodark.akfaaapp.apps.provider

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaTheme
import com.khalodark.akfaaapp.client.core.localization.LanguageController
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_provider
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_provider_body
import com.khalodark.akfaaapp.client.feature.auth.SessionGate
import com.khalodark.akfaaapp.client.provider.ProviderHomeScreen
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Root composable of the Provider app on Android and iOS: sign-in until a session exists, then the home screen. */
@Composable
fun ProviderApp(languageController: LanguageController = koinInject()) {
    val language by languageController.selectedLanguage.collectAsStateWithLifecycle()
    LocalizedAppEnvironment(language) {
        AkfaaTheme {
            SessionGate(
                appName = stringResource(Res.string.app_name_provider),
                tagline = stringResource(Res.string.placeholder_provider_body),
            ) { _, signOut ->
                ProviderHomeScreen(onSignOut = signOut)
            }
        }
    }
}
