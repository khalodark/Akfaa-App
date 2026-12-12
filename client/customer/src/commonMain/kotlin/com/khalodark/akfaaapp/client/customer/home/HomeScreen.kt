package com.khalodark.akfaaapp.client.customer.home

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaIcons
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.core.designsystem.StatusChip
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalAppLocale
import com.khalodark.akfaaapp.client.customer.requests.label
import com.khalodark.akfaaapp.client.customer.requests.tone
import com.khalodark.akfaaapp.client.customer.requests.visitTime
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.home_choose_service
import com.khalodark.akfaaapp.client.customer.resources.home_greeting
import com.khalodark.akfaaapp.client.customer.resources.home_greeting_plain
import com.khalodark.akfaaapp.client.customer.resources.home_job_title
import com.khalodark.akfaaapp.client.customer.resources.home_services_error
import com.khalodark.akfaaapp.client.customer.resources.home_track_chat
import com.khalodark.akfaaapp.client.customer.resources.requests_code
import com.khalodark.akfaaapp.client.customer.resources.requests_retry
import com.khalodark.akfaaapp.client.customer.resources.requests_visit_at
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.jobs.JobSummary
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of Home. */
object HomeTags {
    const val SERVICES_LOADING = "home_services_loading"
}

/** Home, bound to its ViewModel; re-reads the active job each time it comes into view. */
@Composable
fun HomeScreen(onService: (ServiceCategory) -> Unit, onOpenJob: (String) -> Unit, viewModel: HomeViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { viewModel.onEvent(HomeEvent.Shown) }
    HomeContent(state, viewModel::onEvent, onService, onOpenJob)
}

/**
 * Home for [state] (design page 5): greeting, "Choose a service" grid and the active job card. The
 * address line, notifications and the AI intake card come with their backend features.
 */
@Composable
fun HomeContent(
    state: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    onService: (ServiceCategory) -> Unit,
    onOpenJob: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val arabic = AppLanguage.effective(null, LocalAppLocale.current) == AppLanguage.Arabic
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(AkfaaSpacing.md),
        verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.lg),
    ) {
        Greeting(state.firstName)
        Text(stringResource(Res.string.home_choose_service), style = MaterialTheme.typography.titleLarge)
        when (val services = state.services) {
            ServicesState.Loading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.testTag(HomeTags.SERVICES_LOADING))
            }
            ServicesState.Failed -> Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(stringResource(Res.string.home_services_error), textAlign = TextAlign.Center)
                Button(onClick = { onEvent(HomeEvent.RetryServices) }) { Text(stringResource(Res.string.requests_retry)) }
            }
            is ServicesState.Loaded -> ServiceGrid(services.categories, arabic, onService)
        }
        state.activeJob?.let { job ->
            val service = (state.services as? ServicesState.Loaded)?.categories?.firstOrNull { it.id == job.categoryId }
            ActiveJobCard(job, service?.name(arabic), onOpenJob)
        }
    }
}

/** "Hi, Ahmad" with the initial in a circle, or a plain "Hi" before the name is known. */
@Composable
private fun Greeting(firstName: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            firstName?.let { stringResource(Res.string.home_greeting, it) } ?: stringResource(Res.string.home_greeting_plain),
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.weight(1f),
        )
        firstName?.firstOrNull()?.let { initial ->
            Box(
                Modifier.size(48.dp).background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Text(initial.uppercase(), style = MaterialTheme.typography.titleMedium) }
        }
    }
}

/** The services, three to a row as in the design. */
@Composable
private fun ServiceGrid(categories: List<ServiceCategory>, arabic: Boolean, onService: (ServiceCategory) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        categories.chunked(COLUMNS).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
                row.forEach { ServiceTile(it, arabic, onService, Modifier.weight(1f)) }
                repeat(COLUMNS - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** One service: its icon in a tinted circle above its name. */
@Composable
private fun ServiceTile(category: ServiceCategory, arabic: Boolean, onService: (ServiceCategory) -> Unit, modifier: Modifier) {
    Surface(
        modifier.clickable { onService(category) },
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
    ) {
        Column(Modifier.padding(AkfaaSpacing.md), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            Box(Modifier.size(56.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                Icon(serviceIcon(category.iconKey), contentDescription = null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
            Text(category.name(arabic), style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }
}

/** The newest unfinished job: service, status, request number, visit time and Track & chat. */
@Composable
private fun ActiveJobCard(job: JobSummary, serviceName: String?, onOpenJob: (String) -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AkfaaSpacing.md), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        serviceName?.let { stringResource(Res.string.home_job_title, it) } ?: stringResource(Res.string.requests_code, job.code),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    job.scheduledStart?.let {
                        Text(stringResource(Res.string.requests_visit_at, visitTime(it)), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Spacer(Modifier.width(AkfaaSpacing.sm))
                StatusChip(stringResource(job.status.label()), job.status.tone())
            }
            Button(
                onClick = { onOpenJob(job.id) },
                modifier = Modifier.fillMaxWidth(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            ) {
                Icon(AkfaaIcons.Chat, contentDescription = null)
                Spacer(Modifier.width(AkfaaSpacing.sm))
                Text(stringResource(Res.string.home_track_chat))
            }
        }
    }
}

/** The drawn icon of a service; unknown keys (a category added later) get the wrench. */
internal fun serviceIcon(iconKey: String): ImageVector = when (iconKey) {
    "fridge" -> AkfaaIcons.Fridge
    "washer" -> AkfaaIcons.Washer
    "ac" -> AkfaaIcons.AirConditioner
    "plumbing" -> AkfaaIcons.Drop
    "electrical" -> AkfaaIcons.Bolt
    else -> AkfaaIcons.Wrench
}

private const val COLUMNS = 3
