package com.khalodark.akfaaapp.client.customer.booking

import com.khalodark.akfaaapp.client.customer.requests.AMMAN
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalTime
import kotlinx.datetime.atTime
import kotlinx.datetime.plus
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Clock
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/** A start time the customer can pick; [available] is false when it is too soon to book. */
data class VisitSlot(val label: String, val start: Instant, val available: Boolean)

/**
 * The times a customer may propose: the coming week, hourly from 08:00 to 20:00 Jordan time. Starts
 * within the 2-hour cancel cutoff are disabled; the backend checks again. Used by booking and counters.
 */
class VisitCalendar(private val clock: Clock) {
    /** Today and the six days after it, in Amman. */
    fun days(): List<LocalDate> {
        val today = clock.now().toLocalDateTime(AMMAN).date
        return List(DAYS_SHOWN) { today.plus(DatePeriod(days = it)) }
    }

    /** Hourly starts on [day]; those inside the cutoff (now + 2 hours) are disabled. */
    fun slots(day: LocalDate): List<VisitSlot> {
        val earliest = clock.now() + CUTOFF
        return (FIRST_HOUR..LAST_HOUR).map { hour ->
            val start = day.atTime(LocalTime(hour, 0)).toInstant(AMMAN)
            VisitSlot("${hour.toString().padStart(2, '0')}:00", start, available = start > earliest)
        }
    }

    private companion object {
        const val DAYS_SHOWN = 7
        const val FIRST_HOUR = 8
        const val LAST_HOUR = 20

        /** The cancel cutoff (platform setting, 120 min): a proposal must start after it. */
        val CUTOFF = 2.hours
    }
}
