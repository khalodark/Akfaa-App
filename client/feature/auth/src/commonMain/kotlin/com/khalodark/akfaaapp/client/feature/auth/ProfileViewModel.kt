package com.khalodark.akfaaapp.client.feature.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.auth.AuthRepository
import com.khalodark.akfaaapp.client.data.auth.ProfileError
import com.khalodark.akfaaapp.client.data.auth.ProfileUpdate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the first sign-in profile step shows. [error] is the last failure, cleared by the next change. */
data class ProfileUiState(
    val name: String = "",
    val acceptedTerms: Boolean = false,
    val busy: Boolean = false,
    val error: ProfileError? = null,
) {
    /** Create account is offered with a name and the terms accepted; the backend checks the name. */
    val canSubmit: Boolean get() = name.isNotBlank() && acceptedTerms && !busy
}

/** What the user does on the profile step. */
sealed interface ProfileEvent {
    data class NameChanged(val text: String) : ProfileEvent
    data class TermsChanged(val accepted: Boolean) : ProfileEvent
    data object Submit : ProfileEvent
}

/**
 * First sign-in profile step: name and terms. On success the repository marks the session complete and
 * the session gate shows the app; this ViewModel does no navigation.
 */
class ProfileViewModel(private val auth: AuthRepository) : ViewModel() {
    private val state = MutableStateFlow(ProfileUiState())

    val uiState: StateFlow<ProfileUiState> = state.asStateFlow()

    /** Handles one user action. */
    fun onEvent(event: ProfileEvent) {
        when (event) {
            is ProfileEvent.NameChanged -> state.update { it.copy(name = event.text, error = null) }
            is ProfileEvent.TermsChanged -> state.update { it.copy(acceptedTerms = event.accepted, error = null) }
            ProfileEvent.Submit -> submit()
        }
    }

    private fun submit() {
        val current = state.value
        if (!current.canSubmit) return
        state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val result = auth.completeProfile(current.name.trim(), current.acceptedTerms)
            state.update { it.copy(busy = false, error = (result as? ProfileUpdate.Failed)?.error) }
        }
    }
}
