package com.khalodark.akfaaapp.client.customer

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.khalodark.akfaaapp.client.core.designsystem.PlaceholderScreen
import com.khalodark.akfaaapp.client.core.localization.LanguageSwitcher
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_customer
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_customer_body
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_title
import org.jetbrains.compose.resources.stringResource

/** Phase 1 placeholder until the customer navigation graph is built. */
@Composable
fun CustomerHomeScreen(modifier: Modifier = Modifier) {
    PlaceholderScreen(
        title = stringResource(Res.string.app_name_customer),
        headline = stringResource(Res.string.placeholder_title),
        body = stringResource(Res.string.placeholder_customer_body),
        modifier = modifier,
        actions = { LanguageSwitcher() },
    )
}
