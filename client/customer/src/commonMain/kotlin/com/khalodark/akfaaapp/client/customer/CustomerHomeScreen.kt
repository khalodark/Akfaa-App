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
import com.khalodark.akfaaapp.client.core.localization.resources.sign_out
import com.khalodark.akfaaapp.client.customer.home.HomeScreen
import com.khalodark.akfaaapp.client.customer.nearby.NearbyEvent
import com.khalodark.akfaaapp.client.customer.nearby.NearbyScreen
import com.khalodark.akfaaapp.client.customer.nearby.NearbyViewModel
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsScreen
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The signed-in customer app: the bottom-bar shell with Home, Nearby, My requests and Profile. The AI
 * intake card waits for its backend endpoints.
 */
@Composable
fun CustomerHomeScreen(
    onSignOut: () -> Unit,
    shell: CustomerShellViewModel = koinViewModel(),
    nearby: NearbyViewModel = koinViewModel(),
) {
    val selected by shell.selectedTab.collectAsStateWithLifecycle()
    CustomerShell(
        selected = selected,
        onSelect = shell::select,
        tabs = CustomerTabs(
            // Choosing a service searches Nearby for it; a job opens My requests until job detail exists.
            home = {
                HomeScreen(
                    onService = { service ->
                        nearby.onEvent(NearbyEvent.Choose(service.id))
                        shell.select(CustomerTab.Nearby)
                    },
                    onOpenJob = { shell.select(CustomerTab.Requests) },
                )
            },
            nearby = { NearbyScreen(onChooseService = { shell.select(CustomerTab.Home) }, viewModel = nearby) },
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
