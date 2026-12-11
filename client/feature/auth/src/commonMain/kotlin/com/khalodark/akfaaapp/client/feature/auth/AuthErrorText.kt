package com.khalodark.akfaaapp.client.feature.auth

import androidx.compose.runtime.Composable
import com.khalodark.akfaaapp.client.data.auth.AuthError
import com.khalodark.akfaaapp.client.feature.auth.resources.Res
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_blocked
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_code_expired
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_no_code
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_no_connection
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_not_allowed
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_too_soon
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_try_again_in
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_unexpected
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_wrong_code
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_error_wrong_code_last
import com.khalodark.akfaaapp.client.feature.auth.resources.auth_phone_error_invalid
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.ceil
import kotlin.time.Clock
import kotlin.time.Instant

/** The localized message for a sign-in failure. Times become whole minutes from now, rounded up. */
@Composable
fun authErrorText(error: AuthError): String = when (error) {
    is AuthError.WrongCode -> error.attemptsLeft?.takeIf { it > 0 }
        ?.let { pluralStringResource(Res.plurals.auth_error_wrong_code, it, it) }
        ?: stringResource(Res.string.auth_error_wrong_code_last)
    is AuthError.RateLimited -> tryAgainIn(error.retryAt)
    is AuthError.Locked -> tryAgainIn(error.until)
    is AuthError.TooSoon -> stringResource(Res.string.auth_error_too_soon)
    AuthError.CodeExpired -> stringResource(Res.string.auth_error_code_expired)
    AuthError.NoActiveCode -> stringResource(Res.string.auth_error_no_code)
    AuthError.InvalidPhone -> stringResource(Res.string.auth_phone_error_invalid)
    AuthError.NotAllowed -> stringResource(Res.string.auth_error_not_allowed)
    AuthError.AccountBlocked -> stringResource(Res.string.auth_error_blocked)
    AuthError.NoConnection -> stringResource(Res.string.auth_error_no_connection)
    AuthError.Unexpected -> stringResource(Res.string.auth_error_unexpected)
}

@Composable
private fun tryAgainIn(at: Instant?): String {
    val minutes = at?.let { ceil((it - Clock.System.now()).inWholeSeconds / 60.0).toInt().coerceAtLeast(1) } ?: 1
    return pluralStringResource(Res.plurals.auth_error_try_again_in, minutes, minutes)
}
