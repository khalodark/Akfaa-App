package com.khalodark.akfaaapp.client.admin

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.khalodark.akfaaapp.client.core.designsystem.PlaceholderScreen
import com.khalodark.akfaaapp.client.core.localization.LanguageSwitcher
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_admin
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_admin_body
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_title
import com.khalodark.akfaaapp.client.core.localization.resources.sign_out
import org.jetbrains.compose.resources.stringResource

/** Phase 1 placeholder, with sign-out, until the admin navigation graph is built. */
@Composable
fun AdminHomeScreen(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    PlaceholderScreen(
        title = stringResource(Res.string.app_name_admin),
        headline = stringResource(Res.string.placeholder_title),
        body = stringResource(Res.string.placeholder_admin_body),
        modifier = modifier,
        actions = {
            LanguageSwitcher()
            OutlinedButton(onClick = onSignOut) { Text(stringResource(Res.string.sign_out)) }
        },
    )
}
