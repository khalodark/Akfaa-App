package com.khalodark.akfaaapp.client.customer.requests

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.core.designsystem.StatusChip
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.requests_code
import com.khalodark.akfaaapp.client.customer.resources.requests_empty_body
import com.khalodark.akfaaapp.client.customer.resources.requests_empty_title
import com.khalodark.akfaaapp.client.customer.resources.requests_error_no_connection
import com.khalodark.akfaaapp.client.customer.resources.requests_error_unavailable
import com.khalodark.akfaaapp.client.customer.resources.requests_load_more
import com.khalodark.akfaaapp.client.customer.resources.requests_refresh
import com.khalodark.akfaaapp.client.customer.resources.requests_retry
import com.khalodark.akfaaapp.client.customer.resources.requests_title
import com.khalodark.akfaaapp.client.customer.resources.requests_total
import com.khalodark.akfaaapp.client.customer.resources.requests_visit_at
import com.khalodark.akfaaapp.client.data.jobs.JobSummary
import com.khalodark.akfaaapp.client.data.jobs.JobsError
import com.khalodark.akfaaapp.client.customer.resources.date_day_month_time
import com.khalodark.akfaaapp.client.customer.resources.months_short
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of the "My requests" tab. */
object MyRequestsTags {
    const val LOADING = "requests_loading"
    const val LIST = "requests_list"
}

/** The "My requests" tab, bound to its ViewModel; tapping a job opens it with [onOpenJob]. */
@Composable
fun MyRequestsScreen(onOpenJob: (String) -> Unit, viewModel: MyRequestsViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    MyRequestsContent(state, viewModel::onEvent, onOpenJob = onOpenJob)
}

/** Renders [state]: loading, empty, failed or the job list; actions go to [onEvent], a tapped job to [onOpenJob]. */
@Composable
fun MyRequestsContent(
    state: MyRequestsUiState,
    onEvent: (MyRequestsEvent) -> Unit,
    modifier: Modifier = Modifier,
    onOpenJob: (String) -> Unit = {},
) {
    Column(modifier.fillMaxSize().padding(horizontal = AkfaaSpacing.md)) {
        Row(Modifier.fillMaxWidth().padding(vertical = AkfaaSpacing.md), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(Res.string.requests_title), style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            if (state is MyRequestsUiState.Loaded) {
                TextButton(onClick = { onEvent(MyRequestsEvent.Refresh) }, enabled = !state.refreshing) {
                    Text(stringResource(Res.string.requests_refresh))
                }
            }
        }
        when (state) {
            MyRequestsUiState.Loading -> Centered { CircularProgressIndicator(Modifier.testTag(MyRequestsTags.LOADING)) }
            MyRequestsUiState.Empty -> Centered {
                Text(stringResource(Res.string.requests_empty_title), style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(Res.string.requests_empty_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            is MyRequestsUiState.Failed -> Centered {
                Text(errorText(state.error), textAlign = TextAlign.Center)
                Button(onClick = { onEvent(MyRequestsEvent.Retry) }) { Text(stringResource(Res.string.requests_retry)) }
            }
            is MyRequestsUiState.Loaded -> JobList(state, onEvent, onOpenJob)
        }
    }
}

/** The loaded list, with the last failure on top and "older requests" at the end while pages remain. */
@Composable
private fun JobList(state: MyRequestsUiState.Loaded, onEvent: (MyRequestsEvent) -> Unit, onOpenJob: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize().testTag(MyRequestsTags.LIST), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        state.moreError?.let { error ->
            item { Text(errorText(error), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
        }
        items(state.jobs, key = { it.id }) { job -> JobRow(job, onOpen = { onOpenJob(job.id) }) }
        if (state.canLoadMore) {
            item {
                Box(Modifier.fillMaxWidth().padding(vertical = AkfaaSpacing.sm), contentAlignment = Alignment.Center) {
                    if (state.loadingMore) {
                        CircularProgressIndicator()
                    } else {
                        OutlinedButton(onClick = { onEvent(MyRequestsEvent.LoadMore) }) { Text(stringResource(Res.string.requests_load_more)) }
                    }
                }
            }
        }
    }
}

/** One job: code and status chip, then the visit time and total when known. */
@Composable
private fun JobRow(job: JobSummary, onOpen: () -> Unit) {
    OutlinedCard(onClick = onOpen, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AkfaaSpacing.md), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.xs)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(Res.string.requests_code, job.code), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                StatusChip(stringResource(job.status.label()), job.status.tone())
            }
            job.scheduledStart?.let { Text(stringResource(Res.string.requests_visit_at, visitTime(it)), style = MaterialTheme.typography.bodyMedium) }
            job.total?.let { Text(stringResource(Res.string.requests_total, it.dinars()), style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

/** A visit time as "14 Dec, 12:00" in the app language. */
@Composable
internal fun visitTime(at: kotlin.time.Instant): String {
    val local = at.inAmman()
    val month = stringArrayResource(Res.array.months_short)[local.month - 1]
    return stringResource(Res.string.date_day_month_time, local.day, month, local.time)
}

/** Centres a message block in the remaining space. */
@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(AkfaaSpacing.lg),
        verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.md, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) { content() }
}

/** The message for a failed jobs call. */
@Composable
private fun errorText(error: JobsError): String = when (error) {
    JobsError.NoConnection -> stringResource(Res.string.requests_error_no_connection)
    JobsError.Unavailable -> stringResource(Res.string.requests_error_unavailable)
}
