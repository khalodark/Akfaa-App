package com.khalodark.akfaaapp.client.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.auth.AuthError
import com.khalodark.akfaaapp.client.data.auth.AuthRepository
import com.khalodark.akfaaapp.client.data.auth.CodeRequest
import com.khalodark.akfaaapp.client.data.auth.CodeVerification
import com.khalodark.akfaaapp.client.data.auth.SessionState
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumber
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumberError
import com.khalodark.akfaaapp.shared.domain.identity.PhoneNumberParse
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Clock
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

/** The two steps of sign-in (design pages 1 and 3). */
enum class SignInStep { Phone, Code }

/** Why the typed phone number cannot be used, checked on the device before anything is sent. */
enum class PhoneFieldError { Empty, Invalid, NotMobile }

/** Everything the sign-in screens show. [error] is the last failure, cleared by the next action. */
data class SignInUiState(
    val step: SignInStep = SignInStep.Phone,
    val phoneInput: String = "",
    val phoneError: PhoneFieldError? = null,
    val sentTo: String? = null,
    val code: String = "",
    val secondsUntilResend: Int = 0,
    val busy: Boolean = false,
    val error: AuthError? = null,
) {
    /** Verify is offered once all six digits are typed and nothing is running. */
    val canVerify: Boolean get() = code.length == CODE_LENGTH && !busy

    /** A new code may be asked for once the countdown ends. */
    val canResend: Boolean get() = secondsUntilResend == 0 && !busy
}

/** What the user does on the sign-in screens. */
sealed interface SignInEvent {
    data class PhoneChanged(val text: String) : SignInEvent
    data object SendCode : SignInEvent
    data class CodeChanged(val text: String) : SignInEvent
    data object Verify : SignInEvent
    data object Resend : SignInEvent
    data object ChangeNumber : SignInEvent
}

/**
 * Phone and code sign-in. Checks the number on the device, asks for a code, counts down to when a new
 * code may be asked for, and verifies. On success the repository's session changes and the app's
 * session gate leaves sign-in; this ViewModel does no navigation. [now] is injectable for tests.
 */
class SignInViewModel(
    private val auth: AuthRepository,
    private val now: () -> Instant = { Clock.System.now() },
) : ViewModel() {
    private val state = MutableStateFlow(SignInUiState())
    private var phone: PhoneNumber? = null
    private var countdown: Job? = null

    val uiState: StateFlow<SignInUiState> = state.asStateFlow()

    init {
        // After a sign-in the screen leaves; start fresh so a later sign-out shows an empty phone step.
        viewModelScope.launch {
            auth.session.collect { session ->
                if (session is SessionState.SignedIn) reset()
            }
        }
    }

    /** Handles one user action. */
    fun onEvent(event: SignInEvent) {
        when (event) {
            is SignInEvent.PhoneChanged -> state.update { it.copy(phoneInput = event.text, phoneError = null, error = null) }
            SignInEvent.SendCode -> sendCode()
            is SignInEvent.CodeChanged -> codeChanged(event.text)
            SignInEvent.Verify -> verify()
            SignInEvent.Resend -> if (state.value.canResend) phone?.let(::requestCode)
            SignInEvent.ChangeNumber -> {
                countdown?.cancel()
                state.update { it.copy(step = SignInStep.Phone, code = "", error = null, secondsUntilResend = 0) }
            }
        }
    }

    private fun sendCode() {
        if (state.value.busy) return
        when (val parsed = PhoneNumber.parse(state.value.phoneInput)) {
            is PhoneNumberParse.Invalid -> state.update { it.copy(phoneError = parsed.error.toFieldError()) }
            is PhoneNumberParse.Valid -> {
                phone = parsed.phone
                requestCode(parsed.phone)
            }
        }
    }

    private fun requestCode(phone: PhoneNumber) {
        state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (val result = auth.requestCode(phone)) {
                is CodeRequest.Sent -> showCodeStep(phone, resendAt = result.resendAt, error = null)
                is CodeRequest.Failed -> {
                    val error = result.error
                    // A code sent moments ago is still valid: go on to the code step and count down.
                    if (error is AuthError.TooSoon) {
                        showCodeStep(phone, resendAt = error.retryAt ?: now(), error = null)
                    } else {
                        state.update { it.copy(busy = false, error = error) }
                    }
                }
            }
        }
    }

    private fun showCodeStep(phone: PhoneNumber, resendAt: Instant, error: AuthError?) {
        state.update {
            it.copy(step = SignInStep.Code, sentTo = phone.display(), busy = false, error = error, code = if (it.step == SignInStep.Code) it.code else "")
        }
        startCountdown(resendAt)
    }

    /** Keeps the typed digits; the sixth new digit verifies at once, so the keypad needs no Done key. */
    private fun codeChanged(text: String) {
        val before = state.value.code
        val digits = codeDigits(text)
        if (digits == before) return
        state.update { it.copy(code = digits, error = null) }
        if (digits.length == CODE_LENGTH) verify()
    }

    private fun verify() {
        val phone = phone ?: return
        if (!state.value.canVerify) return
        val code = state.value.code
        state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            when (val result = auth.verifyCode(phone, code)) {
                // The session gate takes over; keep the spinner until this screen leaves.
                CodeVerification.SignedIn -> Unit
                is CodeVerification.Failed -> state.update { it.copy(busy = false, code = "", error = result.error) }
            }
        }
    }

    private fun reset() {
        countdown?.cancel()
        phone = null
        state.value = SignInUiState()
    }

    /** Updates [SignInUiState.secondsUntilResend] once a second until [resendAt]. */
    private fun startCountdown(resendAt: Instant) {
        countdown?.cancel()
        countdown = viewModelScope.launch {
            while (true) {
                val left = (resendAt - now()).inWholeSeconds.coerceAtLeast(0).toInt()
                state.update { it.copy(secondsUntilResend = left) }
                if (left == 0) break
                delay(1.seconds)
            }
        }
    }
}

/** Six-digit codes; Arabic-Indic and Persian digits typed on Arabic keyboards become ASCII. */
internal const val CODE_LENGTH = 6

internal fun codeDigits(text: String): String = text.mapNotNull { char ->
    when (char) {
        in '0'..'9' -> char
        in '٠'..'٩' -> '0' + (char - '٠')
        in '۰'..'۹' -> '0' + (char - '۰')
        else -> null
    }
}.take(CODE_LENGTH).joinToString("")

private fun PhoneNumberError.toFieldError() = when (this) {
    PhoneNumberError.EMPTY -> PhoneFieldError.Empty
    PhoneNumberError.NOT_MOBILE -> PhoneFieldError.NotMobile
    PhoneNumberError.INVALID, PhoneNumberError.UNSUPPORTED_COUNTRY -> PhoneFieldError.Invalid
}

/** The user's own number for the code screen: `+962 79 123 4567`. */
internal fun PhoneNumber.display(): String {
    val national = e164.removePrefix("+962")
    return "+962 ${national.take(2)} ${national.drop(2).take(3)} ${national.drop(5)}"
}
