package com.khalodark.akfaaapp.client.customer.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.customer.nearby.CustomerLocation
import com.khalodark.akfaaapp.client.data.booking.BookingError
import com.khalodark.akfaaapp.client.data.booking.BookingRepository
import com.khalodark.akfaaapp.client.data.booking.BookingResult
import com.khalodark.akfaaapp.client.data.booking.NewVisit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.uuid.Uuid

/** The Request a visit form. [createdJobId] is set once the request is accepted by the backend. */
data class RequestVisitState(
    val days: List<LocalDate> = emptyList(),
    val day: LocalDate? = null,
    val slots: List<VisitSlot> = emptyList(),
    val chosen: Instant? = null,
    val address: String = "",
    val description: String = "",
    val sending: Boolean = false,
    val error: BookingError? = null,
    val noLocation: Boolean = false,
    val createdJobId: String? = null,
) {
    val canSend: Boolean get() = chosen != null && address.isNotBlank() && !sending
}

/** What the customer does on the form. */
sealed interface RequestVisitEvent {
    data class PickDay(val day: LocalDate) : RequestVisitEvent
    data class PickSlot(val start: Instant) : RequestVisitEvent
    data class Address(val text: String) : RequestVisitEvent
    data class Description(val text: String) : RequestVisitEvent
    data object Send : RequestVisitEvent
}

/**
 * Books a visit with one technician (REQUIREMENTS.md §4.5): a time from [VisitCalendar], the address
 * and an optional description.
 */
class RequestVisitViewModel(
    private val booking: BookingRepository,
    private val location: CustomerLocation,
    private val clock: Clock,
) : ViewModel() {
    private val calendar = VisitCalendar(clock)
    private val state = MutableStateFlow(RequestVisitState())
    private var providerId = ""
    private var categoryId = ""

    /** The last request sent and its key: an unchanged retry reuses the key, so only one job is made. */
    private var lastAttempt: Pair<NewVisit, String>? = null

    val uiState: StateFlow<RequestVisitState> = state.asStateFlow()

    /** Sets whom and what the visit is for; the form starts on today, fresh after a request was made. */
    fun start(providerId: String, categoryId: String) {
        val same = this.providerId == providerId && this.categoryId == categoryId
        if (same && state.value.createdJobId == null) return
        lastAttempt = null
        this.providerId = providerId
        this.categoryId = categoryId
        val days = calendar.days()
        state.value = RequestVisitState(days = days, day = days.first(), slots = calendar.slots(days.first()))
    }

    /** Handles one user action. */
    fun onEvent(event: RequestVisitEvent) {
        when (event) {
            is RequestVisitEvent.PickDay -> state.update { it.copy(day = event.day, slots = calendar.slots(event.day), chosen = null) }
            is RequestVisitEvent.PickSlot -> state.update { it.copy(chosen = event.start, error = null) }
            is RequestVisitEvent.Address -> state.update { it.copy(address = event.text, error = null) }
            is RequestVisitEvent.Description -> state.update { it.copy(description = event.text, error = null) }
            RequestVisitEvent.Send -> send()
        }
    }

    private fun send() {
        val form = state.value
        val start = form.chosen ?: return
        if (!form.canSend) return
        state.update { it.copy(sending = true, error = null, noLocation = false) }
        viewModelScope.launch {
            val point = location.current()
            if (point == null) {
                state.update { it.copy(sending = false, noLocation = true) }
                return@launch
            }
            val visit = NewVisit(providerId, categoryId, form.address.trim(), point, start, form.description.trim().ifEmpty { null })
            val key = lastAttempt?.takeIf { it.first == visit }?.second ?: Uuid.random().toString()
            lastAttempt = visit to key
            when (val result = booking.request(visit, key)) {
                is BookingResult.Done -> state.update { it.copy(sending = false, createdJobId = result.value) }
                is BookingResult.Failed -> state.update { it.copy(sending = false, error = result.error) }
            }
        }
    }
}
