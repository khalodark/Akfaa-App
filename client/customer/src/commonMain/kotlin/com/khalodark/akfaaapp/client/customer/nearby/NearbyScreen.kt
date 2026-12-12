package com.khalodark.akfaaapp.client.customer.nearby

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.customer.booking.RequestVisitScreen
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalAppLocale
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.home_job_title
import com.khalodark.akfaaapp.client.customer.resources.nearby_choose_action
import com.khalodark.akfaaapp.client.customer.resources.nearby_choose_body
import com.khalodark.akfaaapp.client.customer.resources.nearby_closed
import com.khalodark.akfaaapp.client.customer.resources.nearby_count
import com.khalodark.akfaaapp.client.customer.resources.nearby_empty
import com.khalodark.akfaaapp.client.customer.resources.nearby_error_unavailable
import com.khalodark.akfaaapp.client.customer.resources.nearby_filter_nearest
import com.khalodark.akfaaapp.client.customer.resources.nearby_filter_open_now
import com.khalodark.akfaaapp.client.customer.resources.nearby_filter_top_rated
import com.khalodark.akfaaapp.client.customer.resources.nearby_filter_verified
import com.khalodark.akfaaapp.client.customer.resources.nearby_id_verified
import com.khalodark.akfaaapp.client.customer.resources.nearby_km
import com.khalodark.akfaaapp.client.customer.resources.nearby_no_location
import com.khalodark.akfaaapp.client.customer.resources.nearby_no_match
import com.khalodark.akfaaapp.client.customer.resources.nearby_open
import com.khalodark.akfaaapp.client.customer.resources.nearby_rating
import com.khalodark.akfaaapp.client.customer.resources.nearby_row_details
import com.khalodark.akfaaapp.client.customer.resources.nearby_unrated
import com.khalodark.akfaaapp.client.customer.resources.requests_error_no_connection
import com.khalodark.akfaaapp.client.customer.resources.requests_retry
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryError
import com.khalodark.akfaaapp.client.data.discovery.Technician
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of the Nearby tab. */
object NearbyTags {
    const val LOADING = "nearby_loading"
}

/**
 * The Nearby tab bound to its ViewModel: the list, the open technician's profile over it, or the
 * Request a visit form over that. [onVisitRequested] gets the new job's id.
 */
@Composable
fun NearbyScreen(
    onChooseService: () -> Unit,
    onVisitRequested: (String) -> Unit,
    viewModel: NearbyViewModel = koinViewModel(),
    profile: TechnicianProfileViewModel = koinViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val opened = state.opened
    val categoryId = state.categoryId
    when {
        opened == null || categoryId == null -> NearbyContent(state, viewModel::onEvent, onChooseService)
        state.requesting -> {
            val profileState by profile.uiState.collectAsStateWithLifecycle()
            RequestVisitScreen(
                providerId = opened.id,
                providerName = opened.name,
                categoryId = categoryId,
                visitFee = (profileState as? TechnicianProfileState.Loaded)?.profile?.visitFee,
                onBack = { viewModel.onEvent(NearbyEvent.CloseRequest) },
                onCreated = { jobId ->
                    viewModel.onEvent(NearbyEvent.CloseProfile)
                    onVisitRequested(jobId)
                },
            )
        }
        else -> TechnicianProfileScreen(
            opened,
            state.categories,
            onBack = { viewModel.onEvent(NearbyEvent.CloseProfile) },
            onRequestVisit = { viewModel.onEvent(NearbyEvent.RequestVisit) },
            viewModel = profile,
        )
    }
}

/**
 * The technician list for [state] (design page 7): title, filter chips and rows. The map above the list
 * is left out until a map library is approved.
 */
@Composable
fun NearbyContent(state: NearbyUiState, onEvent: (NearbyEvent) -> Unit, onChooseService: () -> Unit, modifier: Modifier = Modifier) {
    val arabic = AppLanguage.effective(null, LocalAppLocale.current) == AppLanguage.Arabic
    if (state.categoryId == null) {
        Message(stringResource(Res.string.nearby_choose_body), stringResource(Res.string.nearby_choose_action), onChooseService)
        return
    }
    Column(modifier.fillMaxSize().padding(horizontal = AkfaaSpacing.md), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        state.category?.let {
            Text(stringResource(Res.string.home_job_title, it.name(arabic)), style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = AkfaaSpacing.md))
        }
        FilterChips(state.filters, onEvent)
        when (val results = state.results) {
            NearbyResults.Idle -> Unit
            NearbyResults.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(Modifier.testTag(NearbyTags.LOADING))
            }
            NearbyResults.NoLocation -> Message(stringResource(Res.string.nearby_no_location))
            is NearbyResults.Failed -> Message(stringResource(results.error.message()), stringResource(Res.string.requests_retry)) {
                onEvent(NearbyEvent.Retry)
            }
            is NearbyResults.Loaded -> when {
                results.technicians.isEmpty() -> Message(stringResource(Res.string.nearby_empty))
                state.shown.isEmpty() -> Message(stringResource(Res.string.nearby_no_match))
                else -> TechnicianList(state.shown, onEvent)
            }
        }
    }
}

/** Open now, 4.5+, Nearest and Verified, scrolling sideways on narrow screens. */
@Composable
private fun FilterChips(selected: Set<NearbyFilter>, onEvent: (NearbyEvent) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        NearbyFilter.entries.forEach { filter ->
            FilterChip(
                selected = filter in selected,
                onClick = { onEvent(NearbyEvent.Toggle(filter)) },
                label = { Text(stringResource(filter.label())) },
            )
        }
    }
}

@Composable
private fun TechnicianList(technicians: List<Technician>, onEvent: (NearbyEvent) -> Unit) {
    Text(pluralStringResource(Res.plurals.nearby_count, technicians.size, technicians.size), style = MaterialTheme.typography.titleMedium)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        items(technicians, key = { it.id }) { TechnicianRow(it, onOpen = { onEvent(NearbyEvent.Open(it)) }) }
    }
}

/** One technician: initials, name, the verified line and "rating (count) · distance · open". */
@Composable
private fun TechnicianRow(technician: Technician, onOpen: () -> Unit) {
    ElevatedCard(Modifier.fillMaxWidth().clickable(onClick = onOpen)) {
        Row(Modifier.padding(AkfaaSpacing.md), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.md)) {
            Initials(technician.name)
            Column(Modifier.weight(1f)) {
                Text(technician.name, style = MaterialTheme.typography.titleMedium)
                if (technician.verified) {
                    Text(stringResource(Res.string.nearby_id_verified), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(technicianDetails(technician), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "4.8 (126) · 1.2 km · Open", or "New" while nobody has rated them. */
@Composable
internal fun technicianDetails(technician: Technician): String {
    val stars = technician.ratingAvg?.let { stringResource(Res.string.nearby_rating, rating(it), technician.ratingCount) }
        ?: stringResource(Res.string.nearby_unrated)
    val distance = stringResource(Res.string.nearby_km, kilometres(technician.distanceM))
    val open = stringResource(if (technician.openNow) Res.string.nearby_open else Res.string.nearby_closed)
    return stringResource(Res.string.nearby_row_details, stars, distance, open)
}

/** The avatar circle with the technician's initials. */
@Composable
internal fun Initials(name: String, size: Int = 56) {
    Box(Modifier.size(size.dp).background(MaterialTheme.colorScheme.tertiaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Text(initials(name), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onTertiaryContainer)
    }
}

/** A centred message with an optional action. */
@Composable
internal fun Message(text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxSize().padding(AkfaaSpacing.lg), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Text(text, textAlign = TextAlign.Center)
        action?.let { Button(onClick = onAction, modifier = Modifier.padding(top = AkfaaSpacing.md)) { Text(it) } }
    }
}

private fun NearbyFilter.label(): StringResource = when (this) {
    NearbyFilter.OpenNow -> Res.string.nearby_filter_open_now
    NearbyFilter.TopRated -> Res.string.nearby_filter_top_rated
    NearbyFilter.Nearest -> Res.string.nearby_filter_nearest
    NearbyFilter.Verified -> Res.string.nearby_filter_verified
}

/** The message for a failed discovery call. */
internal fun DiscoveryError.message(): StringResource = when (this) {
    DiscoveryError.NoConnection -> Res.string.requests_error_no_connection
    DiscoveryError.Unavailable -> Res.string.nearby_error_unavailable
}
