package com.khalodark.akfaaapp.client.feature.auth

import com.khalodark.akfaaapp.client.data.auth.AuthError
import com.khalodark.akfaaapp.client.data.auth.CodeRequest
import com.khalodark.akfaaapp.client.data.auth.CodeVerification
import com.khalodark.akfaaapp.client.data.auth.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant

@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val start = Instant.parse("2026-12-08T09:00:00Z")
    private val repository = FakeAuthRepository()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private fun TestScope.viewModel() =
        SignInViewModel(repository) { start + testScheduler.currentTime.milliseconds }

    private fun sentFor(seconds: Int) = CodeRequest.Sent(resendAt = start + seconds.seconds, expiresAt = start + 300.seconds)

    @Test
    fun `an invalid number is explained without calling the backend`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onEvent(SignInEvent.PhoneChanged("06 123 4567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        assertEquals(PhoneFieldError.NotMobile, viewModel.uiState.value.phoneError)
        assertTrue(repository.requested.isEmpty())
    }

    @Test
    fun `a valid number is sent in E164 and the code step shows it with a resend countdown`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        val viewModel = viewModel()

        viewModel.onEvent(SignInEvent.PhoneChanged("٠٧٩ ١٢٣ ٤٥٦٧"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        assertEquals("+962791234567", repository.requested.single().e164)
        val state = viewModel.uiState.value
        assertEquals(SignInStep.Code, state.step)
        assertEquals("+962 79 123 4567", state.sentTo)
        assertEquals(60, state.secondsUntilResend)
        assertNull(state.error)
    }

    @Test
    fun `the resend countdown runs down to zero and then a new code can be asked for`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        val viewModel = viewModel()
        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        advanceTimeBy(42.seconds)
        runCurrent()
        assertEquals(18, viewModel.uiState.value.secondsUntilResend)

        advanceTimeBy(18.seconds)
        runCurrent()
        assertEquals(0, viewModel.uiState.value.secondsUntilResend)

        repository.nextRequest = { sentFor(60 + 60) }
        viewModel.onEvent(SignInEvent.Resend)
        runCurrent()
        assertEquals(2, repository.requested.size)
        assertEquals(60, viewModel.uiState.value.secondsUntilResend)
    }

    @Test
    fun `resend does nothing while the countdown runs`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        val viewModel = viewModel()
        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        viewModel.onEvent(SignInEvent.Resend)
        runCurrent()

        assertEquals(1, repository.requested.size)
    }

    @Test
    fun `a code sent moments ago still opens the code step with the server's retry time`() = runTest(dispatcher) {
        repository.nextRequest = { CodeRequest.Failed(AuthError.TooSoon(start + 45.seconds)) }
        val viewModel = viewModel()

        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        assertEquals(SignInStep.Code, viewModel.uiState.value.step)
        assertEquals(45, viewModel.uiState.value.secondsUntilResend)
    }

    @Test
    fun `the code field keeps at most six ASCII digits`() = runTest(dispatcher) {
        val viewModel = viewModel()

        viewModel.onEvent(SignInEvent.CodeChanged("٤٨٢ 9a1-35"))

        assertEquals("482913", viewModel.uiState.value.code)
    }

    @Test
    fun `a wrong code is cleared and the attempts left are shown`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        repository.nextVerification = { CodeVerification.Failed(AuthError.WrongCode(attemptsLeft = 3)) }
        val viewModel = viewModel()
        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        viewModel.onEvent(SignInEvent.CodeChanged("111111"))
        viewModel.onEvent(SignInEvent.Verify)
        runCurrent()

        assertEquals("+962791234567" to "111111", repository.verified.single().let { it.first.e164 to it.second })
        assertEquals("", viewModel.uiState.value.code)
        assertEquals(AuthError.WrongCode(3), viewModel.uiState.value.error)
        assertEquals(false, viewModel.uiState.value.busy)
    }

    @Test
    fun `typing the sixth digit verifies without tapping verify`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        val viewModel = viewModel()
        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        viewModel.onEvent(SignInEvent.CodeChanged("48291"))
        runCurrent()
        assertTrue(repository.verified.isEmpty())
        viewModel.onEvent(SignInEvent.CodeChanged("482913"))
        runCurrent()

        assertEquals(listOf("482913"), repository.verified.map { it.second })
    }

    @Test
    fun `the same six digits are sent once even if the field reports them again`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        val viewModel = viewModel()
        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        viewModel.onEvent(SignInEvent.CodeChanged("482913"))
        viewModel.onEvent(SignInEvent.CodeChanged("482913"))
        viewModel.onEvent(SignInEvent.Verify)
        runCurrent()

        assertEquals(1, repository.verified.size)
    }

    @Test
    fun `verify waits for all six digits`() = runTest(dispatcher) {
        val viewModel = viewModel()
        viewModel.onEvent(SignInEvent.CodeChanged("12345"))

        viewModel.onEvent(SignInEvent.Verify)
        runCurrent()

        assertTrue(repository.verified.isEmpty())
        assertEquals(false, viewModel.uiState.value.canVerify)
    }

    @Test
    fun `change number goes back to the phone step and keeps what was typed`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        val viewModel = viewModel()
        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        viewModel.onEvent(SignInEvent.ChangeNumber)

        assertEquals(SignInStep.Phone, viewModel.uiState.value.step)
        assertEquals("0791234567", viewModel.uiState.value.phoneInput)
        assertEquals("", viewModel.uiState.value.code)
    }

    @Test
    fun `a failure to send keeps the phone step and shows why`() = runTest(dispatcher) {
        repository.nextRequest = { CodeRequest.Failed(AuthError.NoConnection) }
        val viewModel = viewModel()

        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()

        assertEquals(SignInStep.Phone, viewModel.uiState.value.step)
        assertEquals(AuthError.NoConnection, viewModel.uiState.value.error)
    }

    @Test
    fun `once signed in the screen starts fresh for the next sign-in`() = runTest(dispatcher) {
        repository.nextRequest = { sentFor(60) }
        val viewModel = viewModel()
        runCurrent()
        viewModel.onEvent(SignInEvent.PhoneChanged("0791234567"))
        viewModel.onEvent(SignInEvent.SendCode)
        runCurrent()
        viewModel.onEvent(SignInEvent.CodeChanged("123456"))
        viewModel.onEvent(SignInEvent.Verify)
        runCurrent()

        repository.session.value = SessionState.SignedIn("u-1", "CUSTOMER", listOf("CUSTOMER"), profileComplete = true)
        runCurrent()

        assertEquals(SignInUiState(), viewModel.uiState.value)
    }
}
