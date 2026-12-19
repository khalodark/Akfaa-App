package com.khalodark.akfaaapp.client.customer.booking

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.booking.BookingError
import com.khalodark.akfaaapp.client.data.booking.BookingRepository
import com.khalodark.akfaaapp.client.data.booking.BookingResult
import com.khalodark.akfaaapp.client.data.booking.JobDetail
import com.khalodark.akfaaapp.client.data.booking.Party
import com.khalodark.akfaaapp.client.data.booking.Proposal
import com.khalodark.akfaaapp.client.data.booking.Quote
import com.khalodark.akfaaapp.client.data.chat.RealtimeChannel
import com.khalodark.akfaaapp.client.data.chat.RealtimeEvent
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import kotlin.time.Clock
import kotlin.time.Instant

/** The job detail screen's state. [busy] is true while an action is being sent. */
sealed interface JobDetailState {
    data object Loading : JobDetailState
    data class Failed(val error: BookingError) : JobDetailState
    data class Loaded(
        val job: JobDetail,
        val busy: Boolean = false,
        val actionError: BookingError? = null,
        val counter: CounterForm? = null,
    ) : JobDetailState
}

/** The "propose another time" picker, open over the job. */
data class CounterForm(val days: List<LocalDate>, val day: LocalDate, val slots: List<VisitSlot>, val chosen: Instant? = null)

/** What the customer does on the job. */
sealed interface JobDetailEvent {
    data object Reload : JobDetailEvent
    data class Accept(val proposalId: String) : JobDetailEvent
    data object Cancel : JobDetailEvent
    data class DecideQuote(val quoteId: String, val approve: Boolean) : JobDetailEvent
    data object ConfirmPayment : JobDetailEvent

    /** Opens the picker to answer the technician's time with another one. */
    data object StartCounter : JobDetailEvent
    data class PickCounterDay(val day: LocalDate) : JobDetailEvent
    data class PickCounterSlot(val start: Instant) : JobDetailEvent
    data object SendCounter : JobDetailEvent
    data object CancelCounter : JobDetailEvent
}

/**
 * The buttons a customer gets on a job. This only hides what cannot work; the backend decides
 * (a cancel inside the 2-hour window is refused there, with a message).
 */
data class CustomerActions(
    val accept: Proposal? = null,
    val canCancel: Boolean = false,
    val quote: Quote? = null,
    val confirmPayment: Boolean = false,
)

/** The actions [job] allows the customer, following the job state machine (REQUIREMENTS.md §6). */
fun customerActions(job: JobDetail): CustomerActions = CustomerActions(
    accept = job.proposals.firstOrNull { it.pending && it.by == Party.PROVIDER }
        ?.takeIf { job.status == JobStatus.REQUESTED || job.status == JobStatus.NEGOTIATING },
    canCancel = job.status in CANCELLABLE,
    quote = job.quotes.firstOrNull { it.pending }?.takeIf { job.status == JobStatus.QUOTE_SENT },
    confirmPayment = job.status == JobStatus.COMPLETED && job.paymentConfirmedAt == null,
)

/** The design's five stages (page 9): Requested, Accepted, On the way, Working, Done; null when the job ended otherwise. */
fun progressStep(status: JobStatus): Int? = when (status) {
    JobStatus.AI_INTAKE, JobStatus.REQUESTED, JobStatus.NEGOTIATING -> 0
    JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED -> 1
    JobStatus.ON_THE_WAY, JobStatus.ARRIVED -> 2
    JobStatus.QUOTE_SENT, JobStatus.IN_PROGRESS -> 3
    JobStatus.COMPLETED, JobStatus.PAID -> 4
    else -> null
}

private val CANCELLABLE = setOf(JobStatus.REQUESTED, JobStatus.NEGOTIATING, JobStatus.SCHEDULED, JobStatus.WORKER_ASSIGNED)

/**
 * Reads one job and sends the customer's actions on it, reading the job again after each, and again
 * whenever the live channel says it changed (or reconnects, as a change may have been missed).
 */
class JobDetailViewModel(private val booking: BookingRepository, private val realtime: RealtimeChannel, clock: Clock) : ViewModel() {
    private val calendar = VisitCalendar(clock)
    private val state = MutableStateFlow<JobDetailState>(JobDetailState.Loading)
    private var jobId: String? = null
    private var listening: Job? = null

    val uiState: StateFlow<JobDetailState> = state.asStateFlow()

    /** Shows [id], reading it unless it is already the one shown. */
    fun show(id: String) {
        if (id == jobId) return
        jobId = id
        state.value = JobDetailState.Loading
        load(id)
        listening?.cancel()
        listening = viewModelScope.launch {
            realtime.events().collect { event ->
                if (event == RealtimeEvent.Connected || event == RealtimeEvent.JobChanged(id)) load(id)
            }
        }
    }

    /** The screen closed: stop listening; the next [show] reads the job again, so a revisit is never stale. */
    fun leave() {
        jobId = null
        listening?.cancel()
        listening = null
    }

    /** Handles one user action. */
    fun onEvent(event: JobDetailEvent) {
        val id = jobId ?: return
        when (event) {
            JobDetailEvent.Reload -> load(id)
            is JobDetailEvent.Accept -> act(id) { booking.accept(id, event.proposalId) }
            JobDetailEvent.Cancel -> act(id) { booking.cancel(id) }
            is JobDetailEvent.DecideQuote -> act(id) { booking.decideQuote(id, event.quoteId, event.approve) }
            JobDetailEvent.ConfirmPayment -> act(id) { booking.confirmPayment(id) }
            JobDetailEvent.StartCounter -> updateLoaded {
                val days = calendar.days()
                it.copy(counter = CounterForm(days, days.first(), calendar.slots(days.first())), actionError = null)
            }
            is JobDetailEvent.PickCounterDay -> updateCounter { it.copy(day = event.day, slots = calendar.slots(event.day), chosen = null) }
            is JobDetailEvent.PickCounterSlot -> updateCounter { it.copy(chosen = event.start) }
            JobDetailEvent.CancelCounter -> updateLoaded { it.copy(counter = null) }
            JobDetailEvent.SendCounter -> {
                val start = (state.value as? JobDetailState.Loaded)?.counter?.chosen ?: return
                act(id) { booking.counter(id, start) }
            }
        }
    }

    private fun updateLoaded(change: (JobDetailState.Loaded) -> JobDetailState.Loaded) =
        state.update { (it as? JobDetailState.Loaded)?.let(change) ?: it }

    private fun updateCounter(change: (CounterForm) -> CounterForm) = updateLoaded { loaded ->
        loaded.counter?.let { loaded.copy(counter = change(it)) } ?: loaded
    }

    private fun load(id: String) {
        viewModelScope.launch {
            state.value = when (val result = booking.detail(id)) {
                is BookingResult.Done -> JobDetailState.Loaded(result.value)
                is BookingResult.Failed -> (state.value as? JobDetailState.Loaded)?.copy(busy = false, actionError = result.error)
                    ?: JobDetailState.Failed(result.error)
            }
        }
    }

    /** Sends one action; on success, or when the job changed meanwhile, the job is read again. */
    private fun act(id: String, call: suspend () -> BookingResult<Unit>) {
        val shown = state.value as? JobDetailState.Loaded ?: return
        if (shown.busy) return
        state.value = shown.copy(busy = true, actionError = null)
        viewModelScope.launch {
            when (val result = call()) {
                is BookingResult.Done -> load(id)
                is BookingResult.Failed -> {
                    state.update { (it as? JobDetailState.Loaded)?.copy(busy = false, actionError = result.error) ?: it }
                    if (result.error == BookingError.Changed) load(id)
                }
            }
        }
    }
}
