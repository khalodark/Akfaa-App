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
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalAppLocale
import com.khalodark.akfaaapp.client.customer.booking.JobDetailScreen
import com.khalodark.akfaaapp.client.customer.home.HomeScreen
import com.khalodark.akfaaapp.client.customer.home.HomeViewModel
import com.khalodark.akfaaapp.client.customer.home.ServicesState
import com.khalodark.akfaaapp.client.customer.nearby.NearbyEvent
import com.khalodark.akfaaapp.client.customer.nearby.NearbyScreen
import com.khalodark.akfaaapp.client.customer.nearby.NearbyViewModel
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsEvent
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsScreen
import com.khalodark.akfaaapp.client.customer.requests.MyRequestsViewModel
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/**
 * The signed-in customer app: the bottom-bar shell with Home, Nearby, My requests (with job detail) and
 * Profile. The ViewModels shared between tabs are created here. The AI intake card waits for its endpoints.
 */
@Composable
fun CustomerHomeScreen(
    onSignOut: () -> Unit,
    shell: CustomerShellViewModel = koinViewModel(),
    nearby: NearbyViewModel = koinViewModel(),
    home: HomeViewModel = koinViewModel(),
    requests: MyRequestsViewModel = koinViewModel(),
) {
    val selected by shell.selectedTab.collectAsStateWithLifecycle()
    val openJobId by shell.openJobId.collectAsStateWithLifecycle()
    val homeState by home.uiState.collectAsStateWithLifecycle()
    val arabic = AppLanguage.effective(null, LocalAppLocale.current) == AppLanguage.Arabic
    CustomerShell(
        selected = selected,
        onSelect = shell::select,
        tabs = CustomerTabs(
            // Choosing a service searches Nearby for it; a job opens its detail on the Requests tab.
            home = {
                HomeScreen(
                    onService = { service ->
                        nearby.onEvent(NearbyEvent.Choose(service.id))
                        shell.select(CustomerTab.Nearby)
                    },
                    onOpenJob = shell::openJob,
                    viewModel = home,
                )
            },
            nearby = { NearbyScreen(onChooseService = { shell.select(CustomerTab.Home) }, onVisitRequested = shell::openJob, viewModel = nearby) },
            requests = {
                val jobId = openJobId
                if (jobId == null) {
                    MyRequestsScreen(onOpenJob = shell::openJob, viewModel = requests)
                } else {
                    val services = (homeState.services as? ServicesState.Loaded)?.categories.orEmpty()
                    JobDetailScreen(jobId, serviceName = { id -> services.firstOrNull { it.id == id }?.name(arabic) }, onBack = {
                        // The job may have changed (or be new), so the list is read again.
                        shell.closeJob()
                        requests.onEvent(MyRequestsEvent.Refresh)
                    })
                }
            },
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
