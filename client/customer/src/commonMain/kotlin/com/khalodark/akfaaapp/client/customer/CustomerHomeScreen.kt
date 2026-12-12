package com.khalodark.akfaaapp.client.customer

import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.PlaceholderScreen
import com.khalodark.akfaaapp.client.core.localization.LanguageSwitcher
import com.khalodark.akfaaapp.client.core.localization.resources.Res as SharedRes
import com.khalodark.akfaaapp.client.core.localization.resources.app_name_customer
import com.khalodark.akfaaapp.client.core.localization.resources.language_title
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_title
import com.khalodark.akfaaapp.client.core.localization.resources.sign_out
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsScreen
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.home_coming_body
import com.khalodark.akfaaapp.client.customer.resources.home_coming_title
import com.khalodark.akfaaapp.client.customer.resources.nearby_coming_body
import com.khalodark.akfaaapp.client.customer.resources.tab_nearby
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The signed-in customer app: the bottom-bar shell with My requests and Profile built; Home (services,
 * AI intake) and Nearby (discovery) wait for their backend endpoints.
 */
@Composable
fun CustomerHomeScreen(onSignOut: () -> Unit, shell: CustomerShellViewModel = koinViewModel()) {
    val selected by shell.selectedTab.collectAsStateWithLifecycle()
    CustomerShell(
        selected = selected,
        onSelect = shell::select,
        tabs = CustomerTabs(
            home = {
                PlaceholderScreen(
                    title = stringResource(SharedRes.string.app_name_customer),
                    headline = stringResource(Res.string.home_coming_title),
                    body = stringResource(Res.string.home_coming_body),
                )
            },
            nearby = {
                PlaceholderScreen(
                    title = stringResource(Res.string.tab_nearby),
                    headline = stringResource(SharedRes.string.placeholder_title),
                    body = stringResource(Res.string.nearby_coming_body),
                )
            },
            requests = { MyRequestsScreen() },
            profile = { ProfileTab(onSignOut) },
        ),
    )
}

/** Profile tab for now: the language switch and sign-out. Profile editing comes later. */
@Composable
private fun ProfileTab(onSignOut: () -> Unit) {
    PlaceholderScreen(
        title = stringResource(SharedRes.string.app_name_customer),
        headline = stringResource(SharedRes.string.language_title),
        body = "",
        actions = {
            LanguageSwitcher()
            OutlinedButton(onClick = onSignOut) { Text(stringResource(SharedRes.string.sign_out)) }
        },
    )
}
