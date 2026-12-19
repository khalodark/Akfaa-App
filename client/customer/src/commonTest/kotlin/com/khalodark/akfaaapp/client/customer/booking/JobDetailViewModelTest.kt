package com.khalodark.akfaaapp.client.customer.booking

import com.khalodark.akfaaapp.client.customer.chat.FakeRealtimeChannel
import com.khalodark.akfaaapp.client.data.booking.BookingError
import com.khalodark.akfaaapp.client.data.chat.RealtimeEvent
import com.khalodark.akfaaapp.client.data.booking.BookingResult
import com.khalodark.akfaaapp.client.data.booking.Party
import com.khalodark.akfaaapp.client.data.booking.Proposal
import com.khalodark.akfaaapp.client.data.booking.Quote
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class JobDetailViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val realtime = FakeRealtimeChannel()
    private val theirs = Proposal("pr-2", Party.PROVIDER, Instant.parse("2026-12-15T10:00:00Z"), pending = true)
    private val quote = Quote("q-1", Money(7_000), "Drain pump", pending = true)

    /** Monday 14 Dec 2026, 10:30 in Amman. */
    private val clock = object : Clock {
        override fun now() = Instant.parse("2026-12-14T07:30:00Z")
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `the job is read once for the job shown and can be retried`() = runTest {
        val repository = FakeBookingRepository(details = listOf(BookingResult.Failed(BookingError.NoConnection), BookingResult.Done(jobDetail())))
        val vm = JobDetailViewModel(repository, realtime, clock)

        vm.show("j-1")
        vm.show("j-1")
        advanceUntilIdle()
        assertEquals(JobDetailState.Failed(BookingError.NoConnection), vm.uiState.value)

        vm.onEvent(JobDetailEvent.Reload)
        advanceUntilIdle()
        assertEquals(JobDetailState.Loaded(jobDetail()), vm.uiState.value)
        assertEquals(listOf("detail j-1", "detail j-1"), repository.calls)
    }

    @Test
    fun `the job shown is read again when it changes live or the channel reconnects`() = runTest {
        val repository = FakeBookingRepository(details = List(3) { BookingResult.Done(jobDetail()) })
        val vm = JobDetailViewModel(repository, realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()

        realtime.emit(RealtimeEvent.JobChanged("j-2"))
        realtime.emit(RealtimeEvent.JobChanged("j-1"))
        advanceUntilIdle()
        realtime.emit(RealtimeEvent.Connected)
        advanceUntilIdle()

        assertEquals(List(3) { "detail j-1" }, repository.calls)
    }

    @Test
    fun `a job left stops listening to the channel`() = runTest {
        val vm = JobDetailViewModel(FakeBookingRepository(details = listOf(BookingResult.Done(jobDetail()))), realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()
        assertEquals(1, realtime.listeners)

        vm.leave()
        advanceUntilIdle()

        assertEquals(0, realtime.listeners)
    }

    @Test
    fun `a job left and shown again is read again`() = runTest {
        val repository = FakeBookingRepository(details = List(2) { BookingResult.Done(jobDetail()) })
        val vm = JobDetailViewModel(repository, realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()

        vm.leave()
        vm.show("j-1")
        advanceUntilIdle()

        assertEquals(listOf("detail j-1", "detail j-1"), repository.calls)
    }

    @Test
    fun `an action is sent and the job is read again`() = runTest {
        val negotiating = jobDetail(JobStatus.NEGOTIATING, proposals = listOf(theirs))
        val scheduled = jobDetail(JobStatus.SCHEDULED)
        val repository = FakeBookingRepository(details = listOf(BookingResult.Done(negotiating), BookingResult.Done(scheduled)), actions = listOf(BookingResult.Done(Unit)))
        val vm = JobDetailViewModel(repository, realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()

        vm.onEvent(JobDetailEvent.Accept("pr-2"))
        advanceUntilIdle()

        assertEquals(listOf("detail j-1", "accept pr-2", "detail j-1"), repository.calls)
        assertEquals(JobDetailState.Loaded(scheduled), vm.uiState.value)
    }

    @Test
    fun `a refused action keeps the job on screen with the reason`() = runTest {
        val scheduled = jobDetail(JobStatus.SCHEDULED)
        val repository = FakeBookingRepository(details = listOf(BookingResult.Done(scheduled)), actions = listOf(BookingResult.Failed(BookingError.CancelWindowClosed)))
        val vm = JobDetailViewModel(repository, realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()

        vm.onEvent(JobDetailEvent.Cancel)
        advanceUntilIdle()

        assertEquals(JobDetailState.Loaded(scheduled, actionError = BookingError.CancelWindowClosed), vm.uiState.value)
    }

    @Test
    fun `quotes and payment confirmation go to their calls`() = runTest {
        val detail = BookingResult.Done(jobDetail(JobStatus.QUOTE_SENT, quotes = listOf(quote)))
        val repository = FakeBookingRepository(details = List(4) { detail }, actions = List(3) { BookingResult.Done(Unit) })
        val vm = JobDetailViewModel(repository, realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()

        vm.onEvent(JobDetailEvent.DecideQuote("q-1", approve = true))
        advanceUntilIdle()
        vm.onEvent(JobDetailEvent.DecideQuote("q-1", approve = false))
        advanceUntilIdle()
        vm.onEvent(JobDetailEvent.ConfirmPayment)
        advanceUntilIdle()

        assertEquals(listOf("approve q-1", "reject q-1", "confirm payment"), repository.calls.filterNot { it.startsWith("detail") })
    }

    @Test
    fun `the customer sees only the actions the job allows`() {
        assertEquals(CustomerActions(accept = theirs, canCancel = true), customerActions(jobDetail(JobStatus.NEGOTIATING, proposals = listOf(theirs))))
        val ours = theirs.copy(by = Party.CUSTOMER)
        assertEquals(CustomerActions(canCancel = true), customerActions(jobDetail(JobStatus.REQUESTED, proposals = listOf(ours))))
        assertEquals(CustomerActions(canCancel = true), customerActions(jobDetail(JobStatus.WORKER_ASSIGNED)))
        assertEquals(CustomerActions(), customerActions(jobDetail(JobStatus.ON_THE_WAY)))
        assertEquals(CustomerActions(quote = quote), customerActions(jobDetail(JobStatus.QUOTE_SENT, quotes = listOf(quote))))
        assertEquals(CustomerActions(confirmPayment = true), customerActions(jobDetail(JobStatus.COMPLETED)))
        assertEquals(CustomerActions(), customerActions(jobDetail(JobStatus.COMPLETED).copy(paymentConfirmedAt = Instant.parse("2026-12-14T12:00:00Z"))))
    }

    @Test
    fun `the progress steps follow the design's five stages`() {
        assertEquals(0, progressStep(JobStatus.REQUESTED))
        assertEquals(0, progressStep(JobStatus.NEGOTIATING))
        assertEquals(1, progressStep(JobStatus.SCHEDULED))
        assertEquals(1, progressStep(JobStatus.WORKER_ASSIGNED))
        assertEquals(2, progressStep(JobStatus.ON_THE_WAY))
        assertEquals(2, progressStep(JobStatus.ARRIVED))
        assertEquals(3, progressStep(JobStatus.QUOTE_SENT))
        assertEquals(3, progressStep(JobStatus.IN_PROGRESS))
        assertEquals(4, progressStep(JobStatus.COMPLETED))
        assertEquals(4, progressStep(JobStatus.PAID))
        assertEquals(null, progressStep(JobStatus.CANCELLED_BY_CUSTOMER))
        assertEquals(null, progressStep(JobStatus.DISPUTED))
    }

    @Test
    fun `the customer can answer the technician's time with another one`() = runTest {
        val negotiating = BookingResult.Done(jobDetail(JobStatus.NEGOTIATING, proposals = listOf(theirs)))
        val repository = FakeBookingRepository(details = List(2) { negotiating }, actions = listOf(BookingResult.Done(Unit)))
        val vm = JobDetailViewModel(repository, realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()

        vm.onEvent(JobDetailEvent.StartCounter)
        val form = (vm.uiState.value as JobDetailState.Loaded).counter!!
        assertEquals(LocalDate(2026, 12, 14), form.day)
        assertEquals(false, form.slots.first { it.label == "12:00" }.available)
        vm.onEvent(JobDetailEvent.PickCounterDay(LocalDate(2026, 12, 16)))
        vm.onEvent(JobDetailEvent.PickCounterSlot(Instant.parse("2026-12-16T07:00:00Z")))
        vm.onEvent(JobDetailEvent.SendCounter)
        advanceUntilIdle()

        assertEquals("counter 2026-12-16T07:00:00Z", repository.calls[1])
        assertEquals(null, (vm.uiState.value as JobDetailState.Loaded).counter)
    }

    @Test
    fun `a counter can be dropped and a refused one keeps the form open with the reason`() = runTest {
        val negotiating = BookingResult.Done(jobDetail(JobStatus.NEGOTIATING, proposals = listOf(theirs)))
        val repository = FakeBookingRepository(details = listOf(negotiating), actions = listOf(BookingResult.Failed(BookingError.TooSoon)))
        val vm = JobDetailViewModel(repository, realtime, clock)
        vm.show("j-1")
        advanceUntilIdle()

        vm.onEvent(JobDetailEvent.StartCounter)
        vm.onEvent(JobDetailEvent.CancelCounter)
        assertEquals(null, (vm.uiState.value as JobDetailState.Loaded).counter)

        vm.onEvent(JobDetailEvent.StartCounter)
        vm.onEvent(JobDetailEvent.PickCounterSlot(Instant.parse("2026-12-14T12:00:00Z")))
        vm.onEvent(JobDetailEvent.SendCounter)
        advanceUntilIdle()
        val shown = vm.uiState.value as JobDetailState.Loaded
        assertEquals(BookingError.TooSoon, shown.actionError)
        assertEquals(Instant.parse("2026-12-14T12:00:00Z"), shown.counter?.chosen)
    }
}
