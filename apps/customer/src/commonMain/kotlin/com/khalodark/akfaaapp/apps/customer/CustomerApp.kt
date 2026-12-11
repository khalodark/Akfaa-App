package com.khalodark.akfaaapp.apps.customer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaTheme
import com.khalodark.akfaaapp.client.core.localization.LanguageController
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_customer
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_customer_body
import com.khalodark.akfaaapp.client.customer.CustomerHomeScreen
import com.khalodark.akfaaapp.client.feature.auth.SessionGate
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/** Root composable of the Customer app on Android and iOS: sign-in until a session exists, then the home screen. */
@Composable
fun CustomerApp(languageController: LanguageController = koinInject()) {
    val language by languageController.selectedLanguage.collectAsStateWithLifecycle()
    LocalizedAppEnvironment(language) {
        AkfaaTheme {
            SessionGate(
                appName = stringResource(Res.string.app_name_customer),
                tagline = stringResource(Res.string.placeholder_customer_body),
                // Customers give their name and accept the terms once, after the first sign-in.
                requireProfile = true,
            ) { _, signOut ->
                CustomerHomeScreen(onSignOut = signOut)
            }
        }
    }
}
