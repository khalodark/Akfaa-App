package com.khalodark.akfaaapp.client.customer

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class CustomerShellTest {

    /** The shell with its chosen tab held here, outside the language environment, as the app does. */
    @androidx.compose.runtime.Composable
    private fun Shell(language: AppLanguage) {
        var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(CustomerTab.Home) }
        LocalizedAppEnvironment(language) { CustomerShell(selected, { selected = it }, tabs()) }
    }

    private fun tabs() = CustomerTabs(
        home = { Text("home body") },
        nearby = { Text("nearby body") },
        requests = { Text("requests body") },
        profile = { Text("profile body") },
    )

    @Test
    fun `the app opens on Home with the four tabs of the design`() = runComposeUiTest {
        setContent { Shell(AppLanguage.English) }

        onNodeWithText("home body").assertExists()
        listOf("Home", "Nearby", "Requests", "Profile").forEach { onNodeWithText(it).assertExists() }
        onNodeWithTag(CustomerShellTags.tab(CustomerTab.Home)).assertIsSelected()
    }

    @Test
    fun `choosing a tab shows its screen`() = runComposeUiTest {
        setContent { Shell(AppLanguage.English) }

        onNodeWithTag(CustomerShellTags.tab(CustomerTab.Requests)).performClick()
        onNodeWithText("requests body").assertExists()
        onNodeWithText("home body").assertDoesNotExist()

        onNodeWithTag(CustomerShellTags.tab(CustomerTab.Profile)).performClick()
        onNodeWithText("profile body").assertExists()
    }

    @Test
    fun `the tabs are named in Arabic`() = runComposeUiTest {
        setContent { Shell(AppLanguage.Arabic) }

        listOf("الرئيسية", "بالقرب", "الطلبات", "الحساب").forEach { onNodeWithText(it).assertExists() }
    }

    @Test
    fun `switching language keeps the chosen tab`() = runComposeUiTest {
        var language by mutableStateOf(AppLanguage.English)
        setContent { Shell(language) }

        onNodeWithTag(CustomerShellTags.tab(CustomerTab.Requests)).performClick()
        language = AppLanguage.Arabic
        waitForIdle()

        onNodeWithText("requests body").assertExists()
    }
}
