package com.khalodark.akfaaapp.client.customer.booking

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.LayoutDirection
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalizedAppEnvironment
import com.khalodark.akfaaapp.client.data.booking.BookingError
import com.khalodark.akfaaapp.client.data.booking.Party
import com.khalodark.akfaaapp.client.data.booking.Proposal
import com.khalodark.akfaaapp.client.data.booking.Quote
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant

@OptIn(ExperimentalTestApi::class)
class JobDetailContentTest {
    private val theirs = Proposal("pr-2", Party.PROVIDER, Instant.parse("2026-12-15T10:00:00Z"), pending = true)

    @Test
    fun `a requested job shows the service and code and the progress and can be cancelled after confirming`() = runComposeUiTest {
        val events = mutableListOf<JobDetailEvent>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                JobDetailContent(JobDetailState.Loaded(jobDetail()), serviceName = "Washer", onEvent = { events += it }, onBack = {})
            }
        }

        onNodeWithText("Washer repair").assertExists()
        onNodeWithText("Request #FX-2041").assertExists()
        onNodeWithText("Requested").assertExists()
        onNodeWithText("Done").assertExists()
        onNodeWithText("Address: Al-Salam St. 12").assertExists()
        onNodeWithText("Waiting for the technician to answer.").assertExists()
        onNodeWithText("Cancel request").performClick()
        onNodeWithText("Keep it").performClick()
        assertEquals(emptyList(), events)
        onNodeWithText("Cancel request").performClick()
        onNodeWithText("Yes, cancel").performClick()
        assertEquals(listOf<JobDetailEvent>(JobDetailEvent.Cancel), events)
    }

    @Test
    fun `the technician's proposal can be accepted`() = runComposeUiTest {
        val events = mutableListOf<JobDetailEvent>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                JobDetailContent(JobDetailState.Loaded(jobDetail(JobStatus.NEGOTIATING, proposals = listOf(theirs))), "Washer", { events += it }, {})
            }
        }

        onNodeWithText("The technician proposed 15 Dec, 13:00").assertExists()
        onNodeWithText("Accept this time").performClick()
        assertEquals(listOf<JobDetailEvent>(JobDetailEvent.Accept("pr-2")), events)
    }

    @Test
    fun `a quote can be approved or rejected and cash payment confirmed`() = runComposeUiTest {
        var job by mutableStateOf(jobDetail(JobStatus.QUOTE_SENT, quotes = listOf(Quote("q-1", Money(7_000), "Drain pump", pending = true))))
        val events = mutableListOf<JobDetailEvent>()
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) { JobDetailContent(JobDetailState.Loaded(job), "Washer", { events += it }, {}) }
        }

        onNodeWithText("Repair price: 7.000 JOD").assertExists()
        onNodeWithText("Drain pump").assertExists()
        onNodeWithText("Approve").performClick()
        onNodeWithText("Reject").performClick()
        job = jobDetail(JobStatus.COMPLETED).copy(amountDue = Money(12_000))
        onNodeWithText("To pay in cash: 12.000 JOD").assertExists()
        onNodeWithText("I paid in cash").performClick()

        assertEquals(
            listOf(JobDetailEvent.DecideQuote("q-1", approve = true), JobDetailEvent.DecideQuote("q-1", approve = false), JobDetailEvent.ConfirmPayment),
            events,
        )
    }

    @Test
    fun `loading and failure and refused actions are shown`() = runComposeUiTest {
        var state by mutableStateOf<JobDetailState>(JobDetailState.Loading)
        val events = mutableListOf<JobDetailEvent>()
        var back = 0
        setContent { LocalizedAppEnvironment(AppLanguage.English) { JobDetailContent(state, null, { events += it }, { back++ }) } }

        onNodeWithTag(JobDetailTags.LOADING).assertExists()
        state = JobDetailState.Failed(BookingError.NoConnection)
        onNodeWithText("Try again").performClick()
        state = JobDetailState.Loaded(jobDetail(JobStatus.SCHEDULED), actionError = BookingError.CancelWindowClosed)
        onNodeWithText("You can’t cancel within 2 hours of the visit.").assertExists()
        state = JobDetailState.Loaded(jobDetail(JobStatus.CANCELLED_BY_CUSTOMER))
        onNodeWithText("Cancelled").assertExists()
        onNodeWithContentDescription("Back").performClick()

        assertEquals(listOf<JobDetailEvent>(JobDetailEvent.Reload), events)
        assertEquals(1, back)
    }

    @Test
    fun `the Arabic job is right to left`() = runComposeUiTest {
        var direction: LayoutDirection? = null
        setContent {
            LocalizedAppEnvironment(AppLanguage.Arabic) {
                direction = LocalLayoutDirection.current
                JobDetailContent(JobDetailState.Loaded(jobDetail()), "غسالات", {}, {})
            }
        }

        onNodeWithText("صيانة غسالات").assertExists()
        onNodeWithText("إلغاء الطلب").assertExists()
        assertEquals(LayoutDirection.Rtl, direction)
    }

    @Test
    fun `the customer can propose another time`() = runComposeUiTest {
        val job = jobDetail(JobStatus.NEGOTIATING, proposals = listOf(theirs))
        var state by mutableStateOf<JobDetailState>(JobDetailState.Loaded(job))
        val events = mutableListOf<JobDetailEvent>()
        setContent { LocalizedAppEnvironment(AppLanguage.English) { JobDetailContent(state, "Washer", { events += it }, {}) } }

        onNodeWithText("Propose another time").performClick()
        val day = kotlinx.datetime.LocalDate(2026, 12, 14)
        val slot = VisitSlot("13:00", Instant.parse("2026-12-14T10:00:00Z"), available = true)
        state = JobDetailState.Loaded(job, counter = CounterForm(listOf(day, kotlinx.datetime.LocalDate(2026, 12, 15)), day, listOf(slot)))
        onNodeWithText("Tue 15").performClick()
        onNodeWithText("13:00").performClick()
        state = JobDetailState.Loaded(job, counter = CounterForm(listOf(day), day, listOf(slot), chosen = slot.start))
        onNodeWithText("Send this time").performClick()
        onNodeWithText("Keep their time").performClick()

        assertEquals(
            listOf(
                JobDetailEvent.StartCounter,
                JobDetailEvent.PickCounterDay(kotlinx.datetime.LocalDate(2026, 12, 15)),
                JobDetailEvent.PickCounterSlot(slot.start),
                JobDetailEvent.SendCounter,
                JobDetailEvent.CancelCounter,
            ),
            events,
        )
    }

    @Test
    fun `the chat sits under a loaded job with its composer and not while loading`() = runComposeUiTest {
        var state by mutableStateOf<JobDetailState>(JobDetailState.Loading)
        setContent {
            LocalizedAppEnvironment(AppLanguage.English) {
                JobDetailContent(state, "Washer", {}, {}, chat = { androidx.compose.material3.Text("chat here") }, composer = { androidx.compose.material3.Text("composer here") })
            }
        }
        onNodeWithText("chat here").assertDoesNotExist()
        onNodeWithText("composer here").assertDoesNotExist()

        state = JobDetailState.Loaded(jobDetail())

        onNodeWithText("chat here").assertExists()
        onNodeWithText("composer here").assertExists()
    }
}
