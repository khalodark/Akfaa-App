package com.khalodark.akfaaapp.client.customer

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.khalodark.akfaaapp.client.core.designsystem.PlaceholderScreen
import com.khalodark.akfaaapp.client.core.localization.LanguageSwitcher
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_customer
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_customer_body
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_title
import com.khalodark.akfaaapp.client.core.localization.resources.sign_out
import org.jetbrains.compose.resources.stringResource

/** Phase 1 placeholder, with sign-out, until the customer navigation graph is built. */
@Composable
fun CustomerHomeScreen(onSignOut: () -> Unit, modifier: Modifier = Modifier) {
    PlaceholderScreen(
        title = stringResource(Res.string.app_name_customer),
        headline = stringResource(Res.string.placeholder_title),
        body = stringResource(Res.string.placeholder_customer_body),
        modifier = modifier,
        actions = {
            LanguageSwitcher()
            OutlinedButton(onClick = onSignOut) { Text(stringResource(Res.string.sign_out)) }
        },
    )
}
