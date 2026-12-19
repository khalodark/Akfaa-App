package com.khalodark.akfaaapp.client.customer.chat

import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class ChatContentTest {

    @Test
    fun `messages show with their Jordan time and an undelivered one can be sent again`() = runComposeUiTest {
        val events = mutableListOf<ChatEvent>()
        val state = ChatState(
            lines = listOf(
                ChatLine(chatMessage("m-1", text = "On my way")),
                ChatLine(chatMessage("m-2", mine = true, text = "Second floor")),
                ChatLine(chatMessage("m-3", mine = true, text = "Green door"), LineStatus.NOT_SENT),
                ChatLine(chatMessage("m-4", mine = true, text = "Thanks"), LineStatus.SENDING),
            ),
        )
        setContent { LocalizedAppEnvironment(AppLanguage.English) { ChatMessages(state) { events += it } } }

        onNodeWithText("On my way").assertExists()
        onNodeWithText("Second floor").assertExists()
        onAllNodesWithText("11:16").assertCountEquals(2)
        onNodeWithText("Sending…").assertExists()
        onNodeWithText("Not sent. Tap to try again.").performClick()
        assertEquals(listOf<ChatEvent>(ChatEvent.Retry("m-3")), events)
    }

    @Test
    fun `an empty chat invites a first message and a failed one can be read again`() = runComposeUiTest {
        val events = mutableListOf<ChatEvent>()
        var state by androidx.compose.runtime.mutableStateOf(ChatState())
        setContent { LocalizedAppEnvironment(AppLanguage.English) { ChatMessages(state) { events += it } } }
        onNodeWithText("No messages yet. Ask the technician anything about the visit.").assertExists()

        state = ChatState(failed = true)
        onNodeWithText("Messages could not be loaded.").assertExists()
        onNodeWithText("Try again").performClick()

        assertEquals(listOf<ChatEvent>(ChatEvent.Reload), events)
    }

    @Test
    fun `the composer sends typed text and warns about text too long`() = runComposeUiTest {
        val events = mutableListOf<ChatEvent>()
        var draft by androidx.compose.runtime.mutableStateOf("")
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                ChatComposer(ChatState(draft = draft)) { event ->
                    events += event
                    if (event is ChatEvent.Type) draft = event.text
                }
            }
        }
        onNodeWithContentDescription("Send").assertIsNotEnabled()

        onNodeWithText("Message the technician").performTextInput("Hi")
        onNodeWithContentDescription("Send").assertIsEnabled().performClick()
        assertEquals(listOf(ChatEvent.Type("Hi"), ChatEvent.Send), events)

        draft = "x".repeat(2001)
        onNodeWithText("Messages can be up to 2000 characters.").assertExists()
        onNodeWithContentDescription("Send").assertIsNotEnabled()
    }

    @Test
    fun `the chat reads in Arabic`() = runComposeUiTest {
        setContent { LocalizedAppEnvironment(AppLanguage.Arabic) { ChatComposer(ChatState()) {} } }

        onNodeWithText("اكتب رسالة للفني").assertExists()
    }
}
