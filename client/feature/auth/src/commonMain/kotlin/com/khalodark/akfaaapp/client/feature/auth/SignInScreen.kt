package com.khalodark.akfaaapp.client.feature.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaIcons
import com.khalodark.akfaaapp.client.core.designsystem.AkfaaSpacing
import com.khalodark.akfaaapp.client.core.localization.LanguageToggle
import com.khalodark.akfaaapp.client.feature.auth.resources.Res
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_back
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_change_number
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_code_input
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_code_safety
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_code_sent_to
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_code_title
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_country_code_label
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_phone_error_empty
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_phone_error_invalid
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_phone_error_not_mobile
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_phone_label
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_phone_placeholder
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_phone_supporting
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_resend
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_resend_in
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_sign_in
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_verify
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_welcome
import org.jetbrains.compose.resources.stringResource
import org.koin.compose.viewmodel.koinViewModel

/** Test tags of the controls UI tests drive. */
object SignInTags {
    const val PHONE_INPUT = "sign-in-phone"
    const val SEND_CODE = "sign-in-send-code"
    const val CODE_INPUT = "sign-in-code"
    const val VERIFY = "sign-in-verify"
}

/** Sign-in for an app named [appName], with its one-line [tagline] (design pages 1 and 3). */
@Composable
fun SignInScreen(appName: String, tagline: String, viewModel: SignInViewModel = koinViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    SignInContent(appName, tagline, state, viewModel::onEvent, languageToggle = {
        LanguageToggle(icon = { Icon(AkfaaIcons.Language, contentDescription = null, Modifier.size(20.dp)) })
    })
}

/**
 * The sign-in screens for [state]; every action goes to [onEvent]. The column is at most 480 dp wide,
 * so on the desktop it is a centred form rather than a stretched phone layout.
 */
@Composable
fun SignInContent(
    appName: String,
    tagline: String,
    state: SignInUiState,
    onEvent: (SignInEvent) -> Unit,
    languageToggle: @Composable () -> Unit = {},
) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier.widthIn(max = 480.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(AkfaaSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(AkfaaSpacing.md),
            ) {
                when (state.step) {
                    SignInStep.Phone -> PhoneStep(appName, tagline, state, onEvent, languageToggle)
                    SignInStep.Code -> CodeStep(state, onEvent)
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.PhoneStep(
    appName: String,
    tagline: String,
    state: SignInUiState,
    onEvent: (SignInEvent) -> Unit,
    languageToggle: @Composable () -> Unit,
) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { languageToggle() }
    Box(
        Modifier.size(72.dp).background(MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AkfaaIcons.Wrench, contentDescription = null, tint = MaterialTheme.colorScheme.onPrimary, modifier = Modifier.size(36.dp))
    }
    Text(stringResource(Res.string.auth_welcome, appName), style = MaterialTheme.typography.headlineLarge)
    Text(tagline, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(AkfaaSpacing.sm))
    // Phone numbers read left to right in Arabic too, so the code box stays before the number;
    // the hint under the field is a sentence, so it keeps the screen's direction.
    val screenDirection = androidx.compose.ui.platform.LocalLayoutDirection.current
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            OutlinedTextField(
                value = "+962",
                onValueChange = {},
                readOnly = true,
                label = { Text(stringResource(Res.string.auth_country_code_label)) },
                modifier = Modifier.width(96.dp),
                singleLine = true,
            )
            OutlinedTextField(
                value = state.phoneInput,
                onValueChange = { onEvent(SignInEvent.PhoneChanged(it)) },
                label = { Text(stringResource(Res.string.auth_phone_label)) },
                placeholder = { Text(stringResource(Res.string.auth_phone_placeholder)) },
                supportingText = {
                    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides screenDirection) {
                        Text(
                            state.phoneError?.let { phoneErrorText(it) } ?: stringResource(Res.string.auth_phone_supporting),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                },
                isError = state.phoneError != null,
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { onEvent(SignInEvent.SendCode) }),
                modifier = Modifier.weight(1f).testTag(SignInTags.PHONE_INPUT),
            )
        }
    }
    state.error?.let { ErrorText(authErrorText(it)) }
    Spacer(Modifier.height(AkfaaSpacing.sm))
    PrimaryButton(stringResource(Res.string.auth_sign_in), enabled = !state.busy, busy = state.busy, tag = SignInTags.SEND_CODE) {
        onEvent(SignInEvent.SendCode)
    }
}

@Composable
private fun ColumnScope.CodeStep(state: SignInUiState, onEvent: (SignInEvent) -> Unit) {
    IconButton(onClick = { onEvent(SignInEvent.ChangeNumber) }) {
        Icon(AkfaaIcons.ArrowBack, contentDescription = stringResource(Res.string.auth_back))
    }
    Box(
        Modifier.size(88.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(AkfaaIcons.Phone, contentDescription = null, tint = MaterialTheme.colorScheme.onSecondaryContainer, modifier = Modifier.size(36.dp))
    }
    Text(stringResource(Res.string.auth_code_title), style = MaterialTheme.typography.headlineMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(Res.string.auth_code_sent_to, "⁦${state.sentTo.orEmpty()}⁩"),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f, fill = false),
        )
        TextButton(onClick = { onEvent(SignInEvent.ChangeNumber) }) { Text(stringResource(Res.string.auth_change_number)) }
    }
    CodeInput(state.code, onChange = { onEvent(SignInEvent.CodeChanged(it)) }, onDone = { onEvent(SignInEvent.Verify) })
    if (state.secondsUntilResend > 0) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
            Icon(AkfaaIcons.Schedule, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(stringResource(Res.string.auth_resend_in, countdownText(state.secondsUntilResend)))
        }
    } else {
        TextButton(onClick = { onEvent(SignInEvent.Resend) }, enabled = state.canResend) { Text(stringResource(Res.string.auth_resend)) }
    }
    Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = MaterialTheme.shapes.large) {
        Row(Modifier.padding(AkfaaSpacing.md), horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.md)) {
            Icon(AkfaaIcons.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Text(stringResource(Res.string.auth_code_safety), style = MaterialTheme.typography.bodyMedium)
        }
    }
    state.error?.let { ErrorText(authErrorText(it)) }
    Spacer(Modifier.weight(1f))
    PrimaryButton(stringResource(Res.string.auth_verify), enabled = state.canVerify, busy = state.busy, tag = SignInTags.VERIFY) {
        onEvent(SignInEvent.Verify)
    }
}

/** Six boxes over one hidden text field, so paste and the keyboard work as in any field. Digits read left to right. */
@Composable
private fun CodeInput(code: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    val description = stringResource(Res.string.auth_code_input)
    val field = rememberTextFieldState(code)
    // Open the keyboard as soon as the code step shows; the code is the only thing to type here.
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val latestCode by rememberUpdatedState(code)
    val latestOnChange by rememberUpdatedState(onChange)
    // The ViewModel owns the code (it filters digits and clears wrong codes); mirror it both ways.
    LaunchedEffect(code) {
        if (field.text.toString() != code) field.setTextAndPlaceCursorAtEnd(code)
    }
    LaunchedEffect(field) {
        snapshotFlow { field.text.toString() }.collect { typed -> if (typed != latestCode) latestOnChange(typed) }
    }
    CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides LayoutDirection.Ltr) {
        BasicTextField(
            state = field,
            inputTransformation = CodeDigitsTransformation,
            lineLimits = TextFieldLineLimits.SingleLine,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            onKeyboardAction = { onDone() },
            modifier = Modifier.fillMaxWidth().focusRequester(focus).testTag(SignInTags.CODE_INPUT).semantics { contentDescription = description },
            decorator = { innerTextField ->
                Box {
                    Box(Modifier.alpha(0f)) { innerTextField() }
                    Row(horizontalArrangement = Arrangement.spacedBy(AkfaaSpacing.sm)) {
                        repeat(CODE_LENGTH) { index ->
                            val active = index == code.length
                            Box(
                                Modifier.weight(1f).aspectRatio(0.85f)
                                    .background(MaterialTheme.colorScheme.surface, MaterialTheme.shapes.medium)
                                    .border(
                                        width = if (active) 2.dp else 1.dp,
                                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = MaterialTheme.shapes.medium,
                                    ),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(code.getOrNull(index)?.toString().orEmpty(), style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            },
        )
    }
}

/** Keeps the field to what the ViewModel keeps (six ASCII digits), so a seventh digit never hides in the field. */
private val CodeDigitsTransformation = InputTransformation {
    val typed = asCharSequence().toString()
    val digits = codeDigits(typed)
    if (digits != typed) replace(0, length, digits)
}

@Composable
internal fun PrimaryButton(label: String, enabled: Boolean, busy: Boolean, tag: String, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, shape = CircleShape, modifier = Modifier.fillMaxWidth().height(56.dp).testTag(tag)) {
        if (busy) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
        } else {
            Text(label, style = MaterialTheme.typography.titleMedium)
        }
    }
}

@Composable
internal fun ErrorText(text: String) {
    Text(text, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun phoneErrorText(error: PhoneFieldError): String = stringResource(
    when (error) {
        PhoneFieldError.Empty -> Res.string.auth_phone_error_empty
        PhoneFieldError.Invalid -> Res.string.auth_phone_error_invalid
        PhoneFieldError.NotMobile -> Res.string.auth_phone_error_not_mobile
    },
)

/** `0:42` style; digits stay ASCII like the rest of the app (number formatting per locale is Phase 4). */
internal fun countdownText(seconds: Int): String = "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
