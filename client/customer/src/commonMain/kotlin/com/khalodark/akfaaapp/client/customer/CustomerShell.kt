package com.khalodark.akfaaapp.client.customer

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaIcons
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.tab_home
import com.khalodark.akfaaapp.client.customer.resources.tab_nearby
import com.khalodark.akfaaapp.client.customer.resources.tab_profile
import com.khalodark.akfaaapp.client.customer.resources.tab_requests
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/** The customer app's top-level destinations, in bottom-bar order (design page 5). */
enum class CustomerTab(val label: StringResource, val icon: ImageVector) {
    Home(Res.string.tab_home, AkfaaIcons.Home),
    Nearby(Res.string.tab_nearby, AkfaaIcons.Place),
    Requests(Res.string.tab_requests, AkfaaIcons.List),
    Profile(Res.string.tab_profile, AkfaaIcons.Person),
}

/** The screen shown for each tab; passed in so the shell can be tested without the real screens. */
class CustomerTabs(
    val home: @Composable () -> Unit,
    val nearby: @Composable () -> Unit,
    val requests: @Composable () -> Unit,
    val profile: @Composable () -> Unit,
)

/** Test tags of the customer shell. */
object CustomerShellTags {
    /** The bottom-bar item of [tab]. */
    fun tab(tab: CustomerTab) = "customer_tab_${tab.name}"
}

/**
 * The signed-in customer app: a bottom bar with the four tabs and the [selected] tab's screen. The
 * choice is held outside (CustomerShellViewModel), because a language switch recreates this content.
 */
@Composable
fun CustomerShell(selected: CustomerTab, onSelect: (CustomerTab) -> Unit, tabs: CustomerTabs, modifier: Modifier = Modifier) {
    Scaffold(
        modifier = modifier,
        bottomBar = {
            NavigationBar {
                CustomerTab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selected == tab,
                        onClick = { onSelect(tab) },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(stringResource(tab.label)) },
                        modifier = Modifier.testTag(CustomerShellTags.tab(tab)),
                    )
                }
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            when (selected) {
                CustomerTab.Home -> tabs.home()
                CustomerTab.Nearby -> tabs.nearby()
                CustomerTab.Requests -> tabs.requests()
                CustomerTab.Profile -> tabs.profile()
            }
        }
    }
}
