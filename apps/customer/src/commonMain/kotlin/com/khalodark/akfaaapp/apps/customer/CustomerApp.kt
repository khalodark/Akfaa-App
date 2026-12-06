package com.khalodark.akfaaapp.apps.customer

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.customer.CustomerHomeScreen
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaTheme
import com.khalodark.akfaaapp.client.core.localization.LanguageController
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import org.koin.compose.koinInject

/** Root composable of the Customer app on Android and iOS. */
@Composable
fun CustomerApp(languageController: LanguageController = koinInject()) {
    val language by languageController.selectedLanguage.collectAsStateWithLifecycle()
    LocalizedAppEnvironment(language) {
        AkfaaTheme {
            CustomerHomeScreen()
        }
    }
}
