package com.khalodark.akfaaapp.client.customer.booking

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaIcons
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.customer.requests.dinars
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.nearby_no_location
import com.khalodark.akfaaapp.client.customer.resources.profile_back
import com.khalodark.akfaaapp.client.customer.resources.request_address
import com.khalodark.akfaaapp.client.customer.resources.request_address_hint
import com.khalodark.akfaaapp.client.customer.resources.request_day
import com.khalodark.akfaaapp.client.customer.resources.request_day_label
import com.khalodark.akfaaapp.client.customer.resources.request_description
import com.khalodark.akfaaapp.client.customer.resources.request_fee
import com.khalodark.akfaaapp.client.customer.resources.request_send
import com.khalodark.akfaaapp.client.customer.resources.request_time
import com.khalodark.akfaaapp.client.customer.resources.request_title
import com.khalodark.akfaaapp.client.customer.resources.request_today
import com.khalodark.akfaaapp.client.customer.resources.request_with
import com.khalodark.akfaaapp.client.customer.resources.weekdays_short
import com.khalodark.akfaaapp.shared.domain.money.Money
import kotlinx.datetime.LocalDate
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of the Request a visit form. */
object RequestVisitTags {
    const val ADDRESS = "request_address"
}

/** The form bound to its ViewModel; [onCreated] gets the new job's id once the backend has it. */
@Composable
fun RequestVisitScreen(
    providerId: String,
    providerName: String,
    categoryId: String,
    visitFee: Money?,
    onBack: () -> Unit,
    onCreated: (String) -> Unit,
    viewModel: RequestVisitViewModel = koinViewModel(),
) {
    LaunchedEffect(providerId, categoryId) { viewModel.start(providerId, categoryId) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(state.createdJobId) { state.createdJobId?.let(onCreated) }
    RequestVisitContent(state, providerName, visitFee, viewModel::onEvent, onBack)
}

/**
 * Request a visit for [state]: day chips for the coming week, hourly time chips, the address and an
 * optional description. There is no design page for this yet, so it follows the app's components.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RequestVisitContent(state: RequestVisitState, providerName: String, visitFee: Money?, onEvent: (RequestVisitEvent) -> Unit, onBack: () -> Unit) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AkfaaSpacing.md), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.md)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(AkfaaIcons.ArrowBack, contentDescription = stringResource(Res.string.profile_back)) }
            Column {
                Text(stringResource(Res.string.request_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(Res.string.request_with, providerName), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        visitFee?.let { Text(stringResource(Res.string.request_fee, it.dinars())) }

        Text(stringResource(Res.string.request_day), style = MaterialTheme.typography.titleMedium)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            state.days.forEachIndexed { index, day ->
                FilterChip(selected = day == state.day, onClick = { onEvent(RequestVisitEvent.PickDay(day)) }, label = { Text(dayLabel(day, today = index == 0)) })
            }
        }

        Text(stringResource(Res.string.request_time), style = MaterialTheme.typography.titleMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            state.slots.forEach { slot ->
                FilterChip(
                    selected = slot.start == state.chosen,
                    enabled = slot.available,
                    onClick = { onEvent(RequestVisitEvent.PickSlot(slot.start)) },
                    label = { Text(slot.label) },
                )
            }
        }

        OutlinedTextField(
            value = state.address,
            onValueChange = { onEvent(RequestVisitEvent.Address(it)) },
            label = { Text(stringResource(Res.string.request_address)) },
            placeholder = { Text(stringResource(Res.string.request_address_hint)) },
            modifier = Modifier.fillMaxWidth().testTag(RequestVisitTags.ADDRESS),
        )
        OutlinedTextField(
            value = state.description,
            onValueChange = { onEvent(RequestVisitEvent.Description(it)) },
            label = { Text(stringResource(Res.string.request_description)) },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        state.error?.let { Text(stringResource(it.message()), color = MaterialTheme.colorScheme.error) }
        if (state.noLocation) Text(stringResource(Res.string.nearby_no_location), color = MaterialTheme.colorScheme.error)

        Button(onClick = { onEvent(RequestVisitEvent.Send) }, enabled = state.canSend, modifier = Modifier.fillMaxWidth()) {
            if (state.sending) CircularProgressIndicator(Modifier.padding(end = AkfaaSpacing.sm).size(18.dp), strokeWidth = 2.dp)
            Text(stringResource(Res.string.request_send))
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
