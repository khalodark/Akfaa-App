package com.khalodark.akfaaapp.apps.admindesktop

import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_admin
import org.jetbrains.compose.resources.stringResource

/** Entry point of the management desktop app: starts Koin, then opens the main window. */
fun main() {
    startAdminKoin()
    application {
        Window(
            onCloseRequest = ::exitApplication,
            title = stringResource(Res.string.app_name_admin),
            state = rememberWindowState(width = 1200.dp, height = 800.dp),
        ) {
            AdminApp()
        }
    }
}
