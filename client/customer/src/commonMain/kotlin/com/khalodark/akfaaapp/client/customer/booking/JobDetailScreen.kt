package com.khalodark.akfaaapp.client.customer.booking

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaIcons
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.core.designsystem.StatusChip
import com.khalodark.akfaaapp.client.customer.chat.ChatComposer
import com.khalodark.akfaaapp.client.customer.chat.ChatMessages
import com.khalodark.akfaaapp.client.customer.chat.ChatViewModel
import com.khalodark.akfaaapp.client.customer.requests.dinars
import com.khalodark.akfaaapp.client.customer.requests.label
import com.khalodark.akfaaapp.client.customer.requests.tone
import com.khalodark.akfaaapp.client.customer.requests.visitTime
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.home_job_title
import com.khalodark.akfaaapp.client.customer.resources.job_accept_time
import com.khalodark.akfaaapp.client.customer.resources.job_address
import com.khalodark.akfaaapp.client.customer.resources.job_amount_due
import com.khalodark.akfaaapp.client.customer.resources.job_cancel
import com.khalodark.akfaaapp.client.customer.resources.job_cancel_confirm
import com.khalodark.akfaaapp.client.customer.resources.job_cancel_no
import com.khalodark.akfaaapp.client.customer.resources.job_cancel_yes
import com.khalodark.akfaaapp.client.customer.resources.job_confirm_payment
import com.khalodark.akfaaapp.client.customer.resources.job_counter
import com.khalodark.akfaaapp.client.customer.resources.job_counter_keep
import com.khalodark.akfaaapp.client.customer.resources.job_counter_send
import com.khalodark.akfaaapp.client.customer.resources.job_proposal
import com.khalodark.akfaaapp.client.customer.resources.job_quote
import com.khalodark.akfaaapp.client.customer.resources.job_quote_approve
import com.khalodark.akfaaapp.client.customer.resources.job_quote_reject
import com.khalodark.akfaaapp.client.customer.resources.job_steps
import com.khalodark.akfaaapp.client.customer.resources.job_waiting
import com.khalodark.akfaaapp.client.customer.resources.profile_back
import com.khalodark.akfaaapp.client.customer.resources.requests_code
import com.khalodark.akfaaapp.client.customer.resources.requests_retry
import com.khalodark.akfaaapp.client.customer.resources.requests_visit_at
import com.khalodark.akfaaapp.shared.domain.job.JobStatus
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of the job detail. */
object JobDetailTags {
    const val LOADING = "job_detail_loading"
}

/** One job and its chat, bound to their ViewModels. [serviceName] titles it once the catalog is known. */
@Composable
fun JobDetailScreen(
    jobId: String,
    serviceName: (String) -> String?,
    onBack: () -> Unit,
    viewModel: JobDetailViewModel = koinViewModel(),
    chatViewModel: ChatViewModel = koinViewModel(),
) {
    DisposableEffect(jobId) {
        viewModel.show(jobId)
        chatViewModel.show(jobId)
        onDispose {
            viewModel.leave()
            chatViewModel.leave()
        }
    }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val chat by chatViewModel.uiState.collectAsStateWithLifecycle()
    val categoryId = (state as? JobDetailState.Loaded)?.job?.categoryId
    val scroll = rememberScrollState()
    // A message added to a chat already shown (sent or received) scrolls down to it; opening the job does not.
    val lastId = chat.lines.lastOrNull()?.message?.id
    var previousLast by remember(jobId) { mutableStateOf<String?>(null) }
    LaunchedEffect(lastId) {
        if (previousLast != null && lastId != previousLast && !chat.loading) scroll.animateScrollTo(scroll.maxValue)
        previousLast = lastId
    }
    JobDetailContent(
        state,
        categoryId?.let(serviceName),
        viewModel::onEvent,
        onBack,
        scroll = scroll,
        chat = { ChatMessages(chat, chatViewModel::onEvent) },
        composer = { ChatComposer(chat, chatViewModel::onEvent) },
    )
}

/**
 * A job for the customer (design page 9 without the map): title and code, the five-stage progress,
 * visit time and address, the actions the job allows, then [chat]; [composer] stays pinned at the bottom.
 */
@Composable
fun JobDetailContent(
    state: JobDetailState,
    serviceName: String?,
    onEvent: (JobDetailEvent) -> Unit,
    onBack: () -> Unit,
    scroll: ScrollState = rememberScrollState(),
    chat: @Composable () -> Unit = {},
    composer: @Composable () -> Unit = {},
) {
    Column(Modifier.fillMaxSize()) {
        Column(Modifier.weight(1f).verticalScroll(scroll).padding(AkfaaSpacing.md), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.md)) {
            val job = (state as? JobDetailState.Loaded)?.job
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(AkfaaIcons.ArrowBack, contentDescription = stringResource(Res.string.profile_back)) }
                if (job != null) {
                    Column {
                        serviceName?.let { Text(stringResource(Res.string.home_job_title, it), style = MaterialTheme.typography.titleLarge) }
                        Text(stringResource(Res.string.requests_code, job.code), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            when (state) {
                JobDetailState.Loading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.testTag(JobDetailTags.LOADING))
                }
                is JobDetailState.Failed -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(state.error.message()), textAlign = TextAlign.Center)
                    Button(onClick = { onEvent(JobDetailEvent.Reload) }) { Text(stringResource(Res.string.requests_retry)) }
                }
                is JobDetailState.Loaded -> {
                    LoadedJob(state, onEvent)
                    HorizontalDivider()
                    chat()
                }
            }
        }
        if (state is JobDetailState.Loaded) composer()
    }
}

@Composable
private fun LoadedJob(state: JobDetailState.Loaded, onEvent: (JobDetailEvent) -> Unit) {
    val job = state.job
    val actions = customerActions(job)
    val step = progressStep(job.status)
    if (step == null) StatusChip(stringResource(job.status.label()), job.status.tone()) else Progress(step)
    job.scheduledStart?.let { Text(stringResource(Res.string.requests_visit_at, visitTime(it))) }
    job.address?.let { Text(stringResource(Res.string.job_address, it)) }

    val waiting = actions.accept == null && (job.status == JobStatus.REQUESTED || job.status == JobStatus.NEGOTIATING)
    if (waiting) Text(stringResource(Res.string.job_waiting), color = MaterialTheme.colorScheme.onSurfaceVariant)
    actions.accept?.let { proposal ->
        Card {
            Text(stringResource(Res.string.job_proposal, visitTime(proposal.start)))
            val counter = state.counter
            if (counter == null) {
                Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
                    Button(onClick = { onEvent(JobDetailEvent.Accept(proposal.id)) }, enabled = !state.busy) { Text(stringResource(Res.string.job_accept_time)) }
                    OutlinedButton(onClick = { onEvent(JobDetailEvent.StartCounter) }, enabled = !state.busy) { Text(stringResource(Res.string.job_counter)) }
                }
            } else {
                CounterPicker(counter, state.busy, onEvent)
            }
        }
    }
    actions.quote?.let { quote ->
        Card {
            Text(stringResource(Res.string.job_quote, quote.amount.dinars()), style = MaterialTheme.typography.titleMedium)
            quote.description?.let { Text(it) }
            Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
                Button(onClick = { onEvent(JobDetailEvent.DecideQuote(quote.id, approve = true)) }, enabled = !state.busy) {
                    Text(stringResource(Res.string.job_quote_approve))
                }
                OutlinedButton(onClick = { onEvent(JobDetailEvent.DecideQuote(quote.id, approve = false)) }, enabled = !state.busy) {
                    Text(stringResource(Res.string.job_quote_reject))
                }
            }
        }
    }
    job.amountDue?.let { Text(stringResource(Res.string.job_amount_due, it.dinars()), style = MaterialTheme.typography.titleMedium) }
    if (actions.confirmPayment) {
        Button(onClick = { onEvent(JobDetailEvent.ConfirmPayment) }, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(Res.string.job_confirm_payment))
        }
    }
    state.actionError?.let { Text(stringResource(it.message()), color = MaterialTheme.colorScheme.error) }
    if (actions.canCancel) CancelButton(enabled = !state.busy) { onEvent(JobDetailEvent.Cancel) }
}

/** Picks another time to send back; the technician then accepts or counters it. */
@Composable
private fun CounterPicker(form: CounterForm, busy: Boolean, onEvent: (JobDetailEvent) -> Unit) {
    VisitTimePicker(
        form.days,
        form.day,
        form.slots,
        form.chosen,
        onDay = { onEvent(JobDetailEvent.PickCounterDay(it)) },
        onSlot = { onEvent(JobDetailEvent.PickCounterSlot(it)) },
    )
    Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        Button(onClick = { onEvent(JobDetailEvent.SendCounter) }, enabled = form.chosen != null && !busy) { Text(stringResource(Res.string.job_counter_send)) }
        TextButton(onClick = { onEvent(JobDetailEvent.CancelCounter) }) { Text(stringResource(Res.string.job_counter_keep)) }
    }
}

/** The five stages as dots with labels; reached stages are filled. */
@Composable
private fun Progress(step: Int) {
    val labels = stringArrayResource(Res.array.job_steps)
    Row(Modifier.fillMaxWidth()) {
        labels.forEachIndexed { index, label ->
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                val reached = index <= step
                Box(
                    Modifier.size(20.dp).background(
                        if (reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        CircleShape,
                    ),
                )
                Text(
                    label,
                    style = MaterialTheme.typography.labelMedium,
                    textAlign = TextAlign.Center,
                    color = if (index == step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Cancel, after a confirmation: cancelling cannot be undone. */
@Composable
private fun CancelButton(enabled: Boolean, onCancel: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    OutlinedButton(
        onClick = { asking = true },
        enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
    ) { Text(stringResource(Res.string.job_cancel)) }
    if (asking) {
        AlertDialog(
            onDismissRequest = { asking = false },
            title = { Text(stringResource(Res.string.job_cancel_confirm)) },
            confirmButton = {
                TextButton(onClick = {
                    asking = false
                    onCancel()
                }) { Text(stringResource(Res.string.job_cancel_yes)) }
            },
            dismissButton = { TextButton(onClick = { asking = false }) { Text(stringResource(Res.string.job_cancel_no)) } },
        )
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AkfaaSpacing.md), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) { content() }
    }
}

