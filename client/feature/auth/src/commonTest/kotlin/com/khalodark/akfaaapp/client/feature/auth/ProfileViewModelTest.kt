package com.khalodark.akfaaapp.client.feature.auth

import com.khalodark.akfaaapp.client.data.auth.ProfileError
import com.khalodark.akfaaapp.client.data.auth.ProfileUpdate
import com.khalodark.akfaaapp.client.data.auth.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ProfileViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private val repository = FakeAuthRepository().apply {
        session.value = SessionState.SignedIn("u-1", "CUSTOMER", listOf("CUSTOMER"), profileComplete = false)
    }

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun `create account is offered only with a name and the terms accepted`() = runTest(dispatcher) {
        val viewModel = ProfileViewModel(repository)
        assertFalse(viewModel.uiState.value.canSubmit)

        viewModel.onEvent(ProfileEvent.NameChanged("   "))
        viewModel.onEvent(ProfileEvent.TermsChanged(true))
        assertFalse(viewModel.uiState.value.canSubmit)

        viewModel.onEvent(ProfileEvent.NameChanged("Ahmad"))
        assertTrue(viewModel.uiState.value.canSubmit)

        viewModel.onEvent(ProfileEvent.TermsChanged(false))
        assertFalse(viewModel.uiState.value.canSubmit)
    }

    @Test
    fun `submitting sends the trimmed name and the session becomes complete`() = runTest(dispatcher) {
        val viewModel = ProfileViewModel(repository)
        viewModel.onEvent(ProfileEvent.NameChanged("  Ahmad Saleh "))
        viewModel.onEvent(ProfileEvent.TermsChanged(true))

        viewModel.onEvent(ProfileEvent.Submit)
        assertTrue(viewModel.uiState.value.busy)
        runCurrent()

        assertEquals(listOf("Ahmad Saleh" to true), repository.profiles)
        assertEquals(true, (repository.session.value as SessionState.SignedIn).profileComplete)
        assertFalse(viewModel.uiState.value.busy)
    }

    @Test
    fun `a rejected name is explained and cleared by the next change`() = runTest(dispatcher) {
        repository.nextProfile = { ProfileUpdate.Failed(ProfileError.NameInvalid) }
        val viewModel = ProfileViewModel(repository)
        viewModel.onEvent(ProfileEvent.NameChanged("A1"))
        viewModel.onEvent(ProfileEvent.TermsChanged(true))

        viewModel.onEvent(ProfileEvent.Submit)
        runCurrent()
        assertEquals(ProfileError.NameInvalid, viewModel.uiState.value.error)
        assertFalse(viewModel.uiState.value.busy)

        viewModel.onEvent(ProfileEvent.NameChanged("Ahmad"))
        assertNull(viewModel.uiState.value.error)
    }

    @Test
    fun `a second tap while saving sends nothing more`() = runTest(dispatcher) {
        val viewModel = ProfileViewModel(repository)
        viewModel.onEvent(ProfileEvent.NameChanged("Ahmad"))
        viewModel.onEvent(ProfileEvent.TermsChanged(true))

        viewModel.onEvent(ProfileEvent.Submit)
        viewModel.onEvent(ProfileEvent.Submit)
        runCurrent()

        assertEquals(1, repository.profiles.size)
    }
}
