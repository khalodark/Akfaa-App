package com.khalodark.akfaaapp.client.customer.booking

import com.khalodark.akfaaapp.client.customer.nearby.CustomerLocation
import com.khalodark.akfaaapp.client.data.booking.BookingError
import com.khalodark.akfaaapp.client.data.booking.BookingResult
import com.khalodark.akfaaapp.client.data.booking.NewVisit
import com.khalodark.akfaaapp.shared.domain.geo.GeoPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlinx.datetime.LocalDate
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue
import kotlin.time.Clock
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class RequestVisitViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val here = GeoPoint(31.95, 35.91)

    /** Monday 14 Dec 2026, 10:30 in Amman (UTC+3). */
    private val now = Instant.parse("2026-12-14T07:30:00Z")
    private val clock = object : Clock {
        override fun now() = now
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun viewModel(repository: FakeBookingRepository, location: GeoPoint? = here) =
        RequestVisitViewModel(repository, CustomerLocation { location }, clock).also { it.start(providerId = "p-1", categoryId = "c-2") }

    @Test
    fun `the week starts today and slots less than 2 hours away cannot be chosen`() = runTest {
        val vm = viewModel(FakeBookingRepository())

        val state = vm.uiState.value
        assertEquals(LocalDate(2026, 12, 14), state.days.first())
        assertEquals(7, state.days.size)
        assertEquals(LocalDate(2026, 12, 14), state.day)
        val slots = state.slots.associate { it.label to it.available }
        assertEquals(false, slots["12:00"])
        assertEquals(true, slots["13:00"])
        assertEquals(true, slots["20:00"])
        assertEquals("08:00", state.slots.first().label)
    }

    @Test
    fun `sending needs a slot and an address`() = runTest {
        val vm = viewModel(FakeBookingRepository())
        assertFalse(vm.uiState.value.canSend)

        vm.onEvent(RequestVisitEvent.PickSlot(Instant.parse("2026-12-14T12:00:00Z")))
        assertFalse(vm.uiState.value.canSend)
        vm.onEvent(RequestVisitEvent.Address("  "))
        assertFalse(vm.uiState.value.canSend)
        vm.onEvent(RequestVisitEvent.Address("Al-Salam St. 12"))
        assertTrue(vm.uiState.value.canSend)
    }

    @Test
    fun `a sent request gives the new job and carries the place and time`() = runTest {
        val repository = FakeBookingRepository(requests = listOf(BookingResult.Done("j-1")))
        val vm = viewModel(repository)
        vm.onEvent(RequestVisitEvent.PickDay(LocalDate(2026, 12, 15)))
        vm.onEvent(RequestVisitEvent.PickSlot(Instant.parse("2026-12-15T06:00:00Z")))
        vm.onEvent(RequestVisitEvent.Address(" Al-Salam St. 12 "))
        vm.onEvent(RequestVisitEvent.Description("Not draining"))

        vm.onEvent(RequestVisitEvent.Send)
        advanceUntilIdle()

        assertEquals(
            NewVisit("p-1", "c-2", "Al-Salam St. 12", here, Instant.parse("2026-12-15T06:00:00Z"), "Not draining"),
            repository.sent.single().first,
        )
        assertEquals("j-1", vm.uiState.value.createdJobId)
    }

    @Test
    fun `retrying the same request reuses its key and a changed request gets a new one`() = runTest {
        val offline = BookingResult.Failed(BookingError.NoConnection)
        val repository = FakeBookingRepository(requests = listOf(offline, offline, BookingResult.Done("j-1")))
        val vm = viewModel(repository)
        vm.onEvent(RequestVisitEvent.PickSlot(Instant.parse("2026-12-14T12:00:00Z")))
        vm.onEvent(RequestVisitEvent.Address("Al-Salam St. 12"))

        vm.onEvent(RequestVisitEvent.Send)
        advanceUntilIdle()
        assertEquals(BookingError.NoConnection, vm.uiState.value.error)
        vm.onEvent(RequestVisitEvent.Send)
        advanceUntilIdle()
        vm.onEvent(RequestVisitEvent.Description("Leaking"))
        vm.onEvent(RequestVisitEvent.Send)
        advanceUntilIdle()

        val keys = repository.sent.map { it.second }
        assertEquals(keys[0], keys[1])
        assertNotEquals(keys[1], keys[2])
        assertEquals(null, vm.uiState.value.error)
    }

    @Test
    fun `an empty description is not sent and without a location nothing is sent`() = runTest {
        val repository = FakeBookingRepository(requests = listOf(BookingResult.Done("j-1")))
        val vm = viewModel(repository)
        vm.onEvent(RequestVisitEvent.PickSlot(Instant.parse("2026-12-14T12:00:00Z")))
        vm.onEvent(RequestVisitEvent.Address("Al-Salam St. 12"))
        vm.onEvent(RequestVisitEvent.Description("   "))
        vm.onEvent(RequestVisitEvent.Send)
        advanceUntilIdle()
        assertEquals(null, repository.sent.single().first.description)

        val nowhere = FakeBookingRepository()
        val lost = viewModel(nowhere, location = null)
        lost.onEvent(RequestVisitEvent.PickSlot(Instant.parse("2026-12-14T12:00:00Z")))
        lost.onEvent(RequestVisitEvent.Address("Al-Salam St. 12"))
        lost.onEvent(RequestVisitEvent.Send)
        advanceUntilIdle()
        assertEquals(emptyList(), nowhere.sent)
        assertTrue(lost.uiState.value.noLocation)
    }

    @Test
    fun `after a request is made the next start gives a fresh form`() = runTest {
        val vm = viewModel(FakeBookingRepository(requests = listOf(BookingResult.Done("j-1"))))
        vm.onEvent(RequestVisitEvent.PickSlot(Instant.parse("2026-12-14T12:00:00Z")))
        vm.onEvent(RequestVisitEvent.Address("Al-Salam St. 12"))
        vm.onEvent(RequestVisitEvent.Send)
        advanceUntilIdle()

        vm.start(providerId = "p-1", categoryId = "c-2")

        assertEquals(null, vm.uiState.value.createdJobId)
        assertEquals("", vm.uiState.value.address)
    }
}
