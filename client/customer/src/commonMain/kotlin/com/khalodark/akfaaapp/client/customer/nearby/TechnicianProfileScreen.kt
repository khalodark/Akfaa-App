package com.khalodark.akfaaapp.client.customer.nearby

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaIcons
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.core.designsystem.StatusChip
import com.khalodark.akfaaapp.client.core.designsystem.StatusTone
import com.khalodark.akfaaapp.client.core.localization.AppLanguage
import com.khalodark.akfaaapp.client.core.localization.LocalAppLocale
import com.khalodark.akfaaapp.client.customer.requests.dinars
import com.khalodark.akfaaapp.client.customer.requests.inAmman
import com.khalodark.akfaaapp.client.customer.resources.Res
import com.khalodark.akfaaapp.client.customer.resources.date_day_month
import com.khalodark.akfaaapp.client.customer.resources.months_short
import com.khalodark.akfaaapp.client.customer.resources.nearby_closed
import com.khalodark.akfaaapp.client.customer.resources.nearby_filter_open_now
import com.khalodark.akfaaapp.client.customer.resources.nearby_id_verified
import com.khalodark.akfaaapp.client.customer.resources.nearby_rating
import com.khalodark.akfaaapp.client.customer.resources.nearby_unrated
import com.khalodark.akfaaapp.client.customer.resources.profile_about
import com.khalodark.akfaaapp.client.customer.resources.profile_area
import com.khalodark.akfaaapp.client.customer.resources.profile_area_value
import com.khalodark.akfaaapp.client.customer.resources.profile_back
import com.khalodark.akfaaapp.client.customer.resources.profile_fee
import com.khalodark.akfaaapp.client.customer.resources.profile_gone
import com.khalodark.akfaaapp.client.customer.resources.profile_hours
import com.khalodark.akfaaapp.client.customer.resources.profile_hours_range
import com.khalodark.akfaaapp.client.customer.resources.profile_inspection
import com.khalodark.akfaaapp.client.customer.resources.profile_no_ratings
import com.khalodark.akfaaapp.client.customer.resources.profile_ratings
import com.khalodark.akfaaapp.client.customer.resources.profile_services
import com.khalodark.akfaaapp.client.customer.resources.profile_summary
import com.khalodark.akfaaapp.client.customer.resources.profile_years
import com.khalodark.akfaaapp.client.customer.resources.request_title
import com.khalodark.akfaaapp.client.customer.resources.requests_retry
import com.khalodark.akfaaapp.client.customer.resources.weekdays
import com.khalodark.akfaaapp.client.data.catalog.ServiceCategory
import com.khalodark.akfaaapp.client.data.discovery.Technician
import com.khalodark.akfaaapp.client.data.discovery.TechnicianProfile
import com.khalodark.akfaaapp.client.data.discovery.TechnicianReview
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringArrayResource
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of the technician profile. */
object TechnicianProfileTags {
    const val LOADING = "technician_profile_loading"
}

/** The profile of [technician] bound to its ViewModel; the list row's data shows while the rest loads. */
@Composable
fun TechnicianProfileScreen(
    technician: Technician,
    categories: List<ServiceCategory>,
    onBack: () -> Unit,
    onRequestVisit: () -> Unit,
    viewModel: TechnicianProfileViewModel = koinViewModel(),
) {
    LaunchedEffect(technician.id) { viewModel.show(technician.id) }
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    TechnicianProfileContent(technician, state, categories, onBack, viewModel::retry, onRequestVisit)
}

/**
 * A technician's profile (design page 8): header, about, services with the visit fee, hours and app
 * reviews, and Request a visit once it has loaded. Per-service starting prices, the rating histogram,
 * Google reviews, favourites, sharing, chat and call are left out until their rules or features exist.
 */
@Composable
fun TechnicianProfileContent(
    technician: Technician,
    state: TechnicianProfileState,
    categories: List<ServiceCategory>,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRequestVisit: () -> Unit = {},
) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(AkfaaSpacing.md),
            verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.md),
        ) {
            IconButton(onClick = onBack) { Icon(AkfaaIcons.ArrowBack, contentDescription = stringResource(Res.string.profile_back)) }
            Header(technician, (state as? TechnicianProfileState.Loaded)?.profile)
            when (state) {
                TechnicianProfileState.Loading -> Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(Modifier.testTag(TechnicianProfileTags.LOADING))
                }
                is TechnicianProfileState.Failed -> Message(stringResource(state.error.message()), stringResource(Res.string.requests_retry), onRetry)
                TechnicianProfileState.Gone -> Message(stringResource(Res.string.profile_gone))
                is TechnicianProfileState.Loaded -> Details(state.profile, technician.openNow, categories)
            }
        }
        // Pinned under the scrolling details, as in the design's bottom bar.
        if (state is TechnicianProfileState.Loaded) {
            Button(onClick = onRequestVisit, modifier = Modifier.fillMaxWidth().padding(AkfaaSpacing.md)) {
                Text(stringResource(Res.string.request_title))
            }
        }
    }
}

/** Initials, name, "rating · distance away" and the verified and experience chips. */
@Composable
private fun Header(technician: Technician, profile: TechnicianProfile?) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
        Initials(technician.name, size = 96)
        Text(technician.name, style = MaterialTheme.typography.headlineSmall)
        val stars = technician.ratingAvg?.let { stringResource(Res.string.nearby_rating, rating(it), technician.ratingCount) }
            ?: stringResource(Res.string.nearby_unrated)
        Text(stringResource(Res.string.profile_summary, stars, kilometres(technician.distanceM)), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            if (technician.verified) AssistChip(onClick = {}, label = { Text(stringResource(Res.string.nearby_id_verified)) })
            (profile?.yearsExperience ?: technician.yearsExperience)?.let { years ->
                AssistChip(onClick = {}, label = { Text(pluralStringResource(Res.plurals.profile_years, years, years)) })
            }
        }
    }
}

@Composable
private fun Details(profile: TechnicianProfile, openNow: Boolean, categories: List<ServiceCategory>) {
    val arabic = AppLanguage.effective(null, LocalAppLocale.current) == AppLanguage.Arabic
    profile.bio?.takeIf { it.isNotBlank() }?.let {
        Section(stringResource(Res.string.profile_about))
        Text(it)
    }
    Section(stringResource(Res.string.profile_services))
    profile.visitFee?.let { Line(stringResource(Res.string.profile_inspection), stringResource(Res.string.profile_fee, it.dinars())) }
    profile.categoryIds.mapNotNull { id -> categories.firstOrNull { it.id == id } }.forEach { Line(it.name(arabic), "") }

    Row(verticalAlignment = Alignment.CenterVertically) {
        Section(stringResource(Res.string.profile_hours), Modifier.weight(1f))
        if (openNow) StatusChip(stringResource(Res.string.nearby_filter_open_now), StatusTone.Pending)
    }
    WeeklyHours(profile)
    profile.travelRadiusM?.let { Line(stringResource(Res.string.profile_area), stringResource(Res.string.profile_area_value, kilometres(it))) }

    Section(stringResource(Res.string.profile_ratings))
    val average = profile.ratingAvg
    if (average == null) {
        Text(stringResource(Res.string.profile_no_ratings), color = MaterialTheme.colorScheme.onSurfaceVariant)
    } else {
        Text(stringResource(Res.string.nearby_rating, rating(average), profile.ratingCount), style = MaterialTheme.typography.headlineMedium)
    }
    profile.reviews.forEach { ReviewCard(it) }
}

/** Every weekday from Saturday, the start of the Jordanian week, with its hours or "Closed". */
@Composable
private fun WeeklyHours(profile: TechnicianProfile) {
    val names = stringArrayResource(Res.array.weekdays)
    JORDAN_WEEK.forEach { weekday ->
        val ranges = profile.hours.filter { it.weekday == weekday }
        val value = if (ranges.isEmpty()) {
            stringResource(Res.string.nearby_closed)
        } else {
            ranges.map { stringResource(Res.string.profile_hours_range, it.opens, it.closes) }.joinToString(", ")
        }
        Line(names[weekday - 1], value)
    }
}

/** One app review: stars, date and comment. The reviewer is not named. */
@Composable
private fun ReviewCard(review: TechnicianReview) {
    OutlinedCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(AkfaaSpacing.md), verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.xs)) {
            Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
                Text("★".repeat(review.stars), color = MaterialTheme.colorScheme.tertiary)
                val local = review.at.inAmman()
                Text(
                    stringResource(Res.string.date_day_month, local.day, stringArrayResource(Res.array.months_short)[local.month - 1]),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            review.comment?.let { Text(it) }
        }
    }
}

@Composable
private fun Section(title: String, modifier: Modifier = Modifier) {
    Text(title, style = MaterialTheme.typography.titleMedium, modifier = modifier.padding(top = AkfaaSpacing.sm))
}

/** A label and its value on one line, with a divider below. */
@Composable
private fun Line(label: String, value: String) {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = AkfaaSpacing.xs)) {
            Text(label, Modifier.weight(1f))
            Text(value, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        HorizontalDivider()
    }
}

/** ISO weekdays in the order the Jordanian week runs: Saturday to Friday. */
private val JORDAN_WEEK = listOf(6, 7, 1, 2, 3, 4, 5)
