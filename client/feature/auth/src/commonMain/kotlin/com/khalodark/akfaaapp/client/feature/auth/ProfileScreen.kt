package com.khalodark.akfaaapp.client.feature.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.data.auth.ProfileError
import com.khalodark.akfaaapp.client.feature.auth.resources.Res
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_no_connection
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_unexpected
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_error_name
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_error_terms
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_name_label
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_submit
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_subtitle
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_technician
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_terms
import com.khalodark.akfaaapp.client.feature.auth.resources.profile_title
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of the profile step's controls. */
object ProfileTags {
    const val NAME = "profile-name"
    const val TERMS = "profile-terms"
    const val SUBMIT = "profile-submit"
}

/** The first sign-in profile step, driven by [ProfileViewModel]. */
@Composable
fun ProfileScreen(viewModel: ProfileViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    ProfileContent(state, viewModel::onEvent)
}

/**
 * Name, terms and Create account for [state]; every action goes to [onEvent]. The technician line only
 * points to the provider app: there is no store link yet. At most 480 dp wide, like sign-in.
 */
@Composable
fun ProfileContent(state: ProfileUiState, onEvent: (ProfileEvent) -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(AkfaaSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.md),
            ) {
                Text(stringResource(Res.string.profile_title), style = MaterialTheme.typography.headlineLarge)
                Text(
                    stringResource(Res.string.profile_subtitle),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = state.name,
                    onValueChange = { onEvent(ProfileEvent.NameChanged(it)) },
                    label = { Text(stringResource(Res.string.profile_name_label)) },
                    isError = state.error == ProfileError.NameInvalid,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth().testTag(ProfileTags.NAME),
                )
                Row(
                    Modifier.fillMaxWidth()
                        .toggleable(state.acceptedTerms, role = Role.Checkbox) { onEvent(ProfileEvent.TermsChanged(it)) }
                        .testTag(ProfileTags.TERMS),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // The row handles the tap, so the box itself takes none.
                    Checkbox(checked = state.acceptedTerms, onCheckedChange = null)
                    Text(stringResource(Res.string.profile_terms), Modifier.padding(start = AkfaaSpacing.sm), style = MaterialTheme.typography.bodyMedium)
                }
                state.error?.let { ErrorText(profileErrorText(it)) }
                Spacer(Modifier.height(AkfaaSpacing.sm))
                PrimaryButton(stringResource(Res.string.profile_submit), enabled = state.canSubmit, busy = state.busy, tag = ProfileTags.SUBMIT) {
                    onEvent(ProfileEvent.Submit)
                }
                Text(
                    stringResource(Res.string.profile_technician),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** The localized message for a profile failure. */
@Composable
fun profileErrorText(error: ProfileError): String = when (error) {
    ProfileError.NameInvalid -> stringResource(Res.string.profile_error_name)
    ProfileError.TermsRequired -> stringResource(Res.string.profile_error_terms)
    ProfileError.NoConnection -> stringResource(Res.string.auth_error_no_connection)
    ProfileError.Unexpected -> stringResource(Res.string.auth_error_unexpected)
}
