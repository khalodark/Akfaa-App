package com.khalodark.akfaaapp.client.feature.auth

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.text.AnnotatedString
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
import com.khalodark.akfaaapp.client.data.auth.AuthError
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalTestApi::class)
class SignInContentTest {

    @Test
    fun `the Arabic phone step is laid out right to left with Arabic text`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                SignInContent("أكفاء", "احجز فنيين", SignInUiState(), onEvent = {})
            }
        }

        onNodeWithText("أهلاً بك في أكفاء").assertExists()
        onNodeWithText("تسجيل الدخول").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }

    @Test
    fun `typing a number and tapping sign in sends both events`() = runComposeUiTest {
        val events = mutableListOf<SignInEvent>()
        setContent {
            // Hoisted like the ViewModel does, so the field shows what was typed.
            var state by remember { mutableStateOf(SignInUiState()) }
            LocalizedAppEnvironment(AppLanguage.English) {
                SignInContent("Akfaa", "Trusted technicians", state, onEvent = { event ->
                    events += event
                    if (event is SignInEvent.PhoneChanged) state = state.copy(phoneInput = event.text)
                })
            }
        }

        onNodeWithTag(SignInTags.PHONE_INPUT).performTextInput("0791234567")
        onNodeWithTag(SignInTags.SEND_CODE).performClick()

        assertEquals(listOf(SignInEvent.PhoneChanged("0791234567"), SignInEvent.SendCode), events)
    }

    @Test
    fun `the code step shows the number, the countdown and verify only with six digits`() = runComposeUiTest {
        val state = SignInUiState(step = SignInStep.Code, sentTo = "+962 79 123 4567", code = "4829", secondsUntilResend = 42)
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                SignInContent("Akfaa", "", state, onEvent = {})
            }
        }

        onNodeWithText("Sent by SMS to ⁦+962 79 123 4567⁩").assertExists()
        onNodeWithText("Resend code in 0:42").assertExists()
        onNodeWithTag(SignInTags.VERIFY).assertIsNotEnabled()
    }

    @Test
    fun `six digits enable verify and a wrong code explains the attempts left`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                SignInContent(
                    "Akfaa",
                    "",
                    SignInUiState(step = SignInStep.Code, sentTo = "+962 79 123 4567", code = "482913", error = AuthError.WrongCode(2)),
                    onEvent = {},
                )
            }
        }

        onNodeWithTag(SignInTags.VERIFY).assertIsEnabled()
        onNodeWithText("Wrong code. 2 attempts left.").assertExists()
    }

    @Test
    fun `typing in the code boxes reaches the ViewModel`() = runComposeUiTest {
        val events = mutableListOf<SignInEvent>()
        setContent {
            var state by remember { mutableStateOf(SignInUiState(step = SignInStep.Code, sentTo = "+962 79 123 4567")) }
            LocalizedAppEnvironment(AppLanguage.English) {
                SignInContent("Akfaa", "", state, onEvent = { event ->
                    events += event
                    if (event is SignInEvent.CodeChanged) state = state.copy(code = event.text)
                })
            }
        }

        onNodeWithTag(SignInTags.CODE_INPUT).performTextInput("482913")
        waitForIdle()

        assertEquals(SignInEvent.CodeChanged("482913"), events.last())
        onNodeWithTag(SignInTags.VERIFY).assertIsEnabled()
    }

    @Test
    fun `a seventh digit is not kept in the code field`() = runComposeUiTest {
        setContent {
            // Trimmed like the ViewModel does, so a seventh digit leaves the state unchanged.
            var state by remember { mutableStateOf(SignInUiState(step = SignInStep.Code, sentTo = "+962 79 123 4567")) }
            LocalizedAppEnvironment(AppLanguage.English) {
                SignInContent("Akfaa", "", state, onEvent = { event ->
                    if (event is SignInEvent.CodeChanged) state = state.copy(code = codeDigits(event.text))
                })
            }
        }

        onNodeWithTag(SignInTags.CODE_INPUT).performTextInput("482913")
        waitForIdle()
        onNodeWithTag(SignInTags.CODE_INPUT).performTextInput("0")
        waitForIdle()

        onNodeWithTag(SignInTags.CODE_INPUT)
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("482913")))
    }

    @Test
    fun `the code step opens the keyboard on the code field`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                SignInContent("Akfaa", "", SignInUiState(step = SignInStep.Code, sentTo = "+962 79 123 4567"), onEvent = {})
            }
        }
        waitForIdle()

        onNodeWithTag(SignInTags.CODE_INPUT).assertIsFocused()
    }

    @Test
    fun `the Arabic hint under the phone field reads from the right`() = runComposeUiTest {
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                SignInContent("أكفاء", "", SignInUiState(), onEvent = {})
            }
        }

        val node = onNodeWithText("يُستخدم للتحقق من حسابك", useUnmergedTree = true).fetchSemanticsNode()
        val layouts = mutableListOf<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(layouts)
        val layout = layouts.single()

        // Right-aligned: the line ends at the right edge of a full-width hint.
        assertEquals(layout.size.width.toFloat(), layout.getLineRight(0), absoluteTolerance = 1f)
        assertTrue(layout.getLineLeft(0) > layout.size.width / 4f, "hint is left-aligned")
    }
}
