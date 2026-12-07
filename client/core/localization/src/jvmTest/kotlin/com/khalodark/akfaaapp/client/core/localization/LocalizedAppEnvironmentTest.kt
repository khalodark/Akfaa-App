package com.khalodark.akfaaapp.client.core.localization

import androidx.compose.material3.Text
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.khalodark.akfaaapp.client.core.localization.resources.Res
import com.khalodark.akfaaapp.client.core.localization.resources.placeholder_title
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class LocalizedAppEnvironmentTest {

    @Test
    fun `Arabic renders right to left with Arabic strings`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(language = AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                Text(stringResource(Res.string.placeholder_title))
            }
        }

        onNodeWithText("قريباً").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }

    @Test
    fun `English renders left to right with English strings`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(language = AppLanguage.English) {
                direction = LocalLayoutDirection.current
                Text(stringResource(Res.string.placeholder_title))
            }
        }

        onNodeWithText("Coming soon").assertExists()
        assertEquals(LayoutDirection.Ltr, direction)
    }
}
