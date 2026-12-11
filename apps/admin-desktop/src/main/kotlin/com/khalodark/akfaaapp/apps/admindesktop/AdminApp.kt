package com.khalodark.akfaaapp.apps.admindesktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.khalodark.akfaaapp.client.admin.AdminHomeScreen
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaTheme
import com.khalodark.akfaaapp.client.core.localization.LanguageController
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_admin
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_admin_body
import com.khalodark.akfaaapp.client.feature.auth.SessionGate
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.koinInject

/**
 * Root composable of the management app. The sidebar and master-detail layout replace the
 * placeholder in Phase 6.
 */
@Composable
fun AdminApp(languageController: LanguageController = koinInject()) {
    val language by languageController.selectedLanguage.collectAsState()
    LocalizedAppEnvironment(language) {
        AkfaaTheme {
            SessionGate(
                appName = stringResource(Res.string.app_name_admin),
                tagline = stringResource(Res.string.placeholder_admin_body),
            ) { _, signOut ->
                AdminHomeScreen(onSignOut = signOut)
            }
        }
    }
}
