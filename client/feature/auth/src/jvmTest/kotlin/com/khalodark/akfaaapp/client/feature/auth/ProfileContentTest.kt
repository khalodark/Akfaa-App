package com.khalodark.akfaaapp.client.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.data.auth.ProfileError
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ProfileContentTest {

    @Test
    fun `the Arabic profile step is right to left and points technicians to the provider app`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                ProfileContent(ProfileUiState(), onEvent = {})
            }
        }

        onNodeWithText("أنشئ حسابك").assertExists()
        onNodeWithText("هل أنت فني؟ حمّل تطبيق أكفاء برو.").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }

    @Test
    fun `typing a name and ticking the terms enables create account`() = runComposeUiTest {
        val events = mutableListOf<ProfileEvent>()
        setContent {
            var state by remember { mutableStateOf(ProfileUiState()) }
            LocalizedAppEnvironment(AppLanguage.English) {
                ProfileContent(state, onEvent = { event ->
                    events += event
                    state = when (event) {
                        is ProfileEvent.NameChanged -> state.copy(name = event.text)
                        is ProfileEvent.TermsChanged -> state.copy(acceptedTerms = event.accepted)
                        ProfileEvent.Submit -> state
                    }
                })
            }
        }

        onNodeWithTag(ProfileTags.SUBMIT).assertIsNotEnabled()
        onNodeWithTag(ProfileTags.NAME).performTextInput("Ahmad Saleh")
        onNodeWithTag(ProfileTags.TERMS).performClick()
        onNodeWithTag(ProfileTags.SUBMIT).assertIsEnabled().performClick()

        assertEquals(
            listOf(ProfileEvent.NameChanged("Ahmad Saleh"), ProfileEvent.TermsChanged(true), ProfileEvent.Submit),
            events,
        )
    }

    @Test
    fun `a rejected name is explained`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                ProfileContent(ProfileUiState(name = "A1", acceptedTerms = true, error = ProfileError.NameInvalid), onEvent = {})
            }
        }

        onNodeWithText("Enter your name: 2 to 60 characters, at least 2 letters.").assertExists()
    }
}
