package com.khalodark.akfaaapp.client.customer.booking

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.request_day
import com.khalodark.akfaaapp.client.customer.resources.request_day_label
import com.khalodark.akfaaapp.client.customer.resources.request_time
import com.khalodark.akfaaapp.client.customer.resources.request_today
import com.khalodark.akfaaapp.client.customer.resources.weekdays_short
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

/** Day chips for the coming week and hourly time chips; disabled times cannot be picked. Booking and counters share it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun VisitTimePicker(
    days: List<LocalDate>,
    day: LocalDate?,
    slots: List<VisitSlot>,
    chosen: Instant?,
    onDay: (LocalDate) -> Unit,
    onSlot: (Instant) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        Text(stringResource(Res.string.request_day), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            days.forEachIndexed { index, it ->
                FilterChip(selected = it == day, onClick = { onDay(it) }, label = { Text(dayLabel(it, today = index == 0)) })
            }
        }
        Text(stringResource(Res.string.request_time), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            slots.forEach { slot ->
                FilterChip(selected = slot.start == chosen, enabled = slot.available, onClick = { onSlot(slot.start) }, label = { Text(slot.label) })
            }
        }
    }
}

/** "Today" for the first day, then "Tue 15". */
@Composable
private fun dayLabel(day: LocalDate, today: Boolean): String =
    if (today) {
        stringResource(Res.string.request_today)
    } else {
        stringResource(Res.string.request_day_label, stringArrayResource(Res.array.weekdays_short)[day.dayOfWeek.ordinal], day.day)
    }
