package com.khalodark.akfaaapp.client.customer.booking

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.data.booking.BookingError
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class RequestVisitContentTest {
    private val monday = LocalDate(2026, 12, 14)
    private val noon = VisitSlot("12:00", Instant.parse("2026-12-14T09:00:00Z"), available = false)
    private val one = VisitSlot("13:00", Instant.parse("2026-12-14T10:00:00Z"), available = true)
    private val form = RequestVisitState(
        days = listOf(monday, LocalDate(2026, 12, 15)),
        day = monday,
        slots = listOf(noon, one),
    )

    @Test
    fun `the form names the technician and the fee and lets the customer pick a day and time`() = runComposeUiTest {
        val events = mutableListOf<RequestVisitEvent>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                RequestVisitContent(form, "Khaled Nasser", Money(5_000), onEvent = { events += it }, onBack = {})
            }
        }

        onNodeWithText("Request a visit").assertExists()
        onNodeWithText("with Khaled Nasser").assertExists()
        onNodeWithText("Visit fee: 5.000 JOD, paid in cash").assertExists()
        onNodeWithText("Today").assertExists()
        onNodeWithText("Tue 15").performClick()
        onNodeWithText("12:00").assertIsNotEnabled()
        onNodeWithText("13:00").performClick()
        onNodeWithTag(RequestVisitTags.ADDRESS).performTextInput("Al-Salam St. 12")
        onNodeWithText("Send request").assertIsNotEnabled()

        assertEquals(
            listOf(RequestVisitEvent.PickDay(LocalDate(2026, 12, 15)), RequestVisitEvent.PickSlot(one.start), RequestVisitEvent.Address("Al-Salam St. 12")),
            events,
        )
    }

    @Test
    fun `a complete form can be sent and errors are explained`() = runComposeUiTest {
        var state by mutableStateOf(form.copy(chosen = one.start, address = "Al-Salam St. 12"))
        val events = mutableListOf<RequestVisitEvent>()
        var back = 0
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                RequestVisitContent(state, "Khaled Nasser", null, onEvent = { events += it }, onBack = { back++ })
            }
        }

        onNodeWithText("Send request").performClick()
        assertEquals(listOf<RequestVisitEvent>(RequestVisitEvent.Send), events)
        state = state.copy(error = BookingError.TooSoon)
        onNodeWithText("That time is too soon. Pick one at least 2 hours from now.").assertExists()
        state = state.copy(error = null, noLocation = true)
        onNodeWithText("We need your address to find technicians near you.").assertExists()
        onNodeWithContentDescription("Back").performClick()
        assertEquals(1, back)
    }

    @Test
    fun `the Arabic form is right to left`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                RequestVisitContent(form, "Khaled Nasser", Money(5_000), onEvent = {}, onBack = {})
            }
        }

        onNodeWithText("اطلب زيارة").assertExists()
        onNodeWithText("رسوم الزيارة: 5.000 د.أ، تُدفع نقدًا").assertExists()
        onNodeWithText("اليوم").assertExists()
        onNodeWithText("أرسل الطلب").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }
}
