package com.khalodark.akfaaapp.client.customer.nearby

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryError
import com.khalodark.akfaaapp.client.data.discovery.DiscoveryRepository
import com.khalodark.akfaaapp.client.data.discovery.ProfileResult
import com.khalodark.akfaaapp.client.data.discovery.TechnicianProfile
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The technician profile screen's state (design page 8). */
sealed interface TechnicianProfileState {
    data object Loading : TechnicianProfileState
    data class Loaded(val profile: TechnicianProfile) : TechnicianProfileState
    data class Failed(val error: DiscoveryError) : TechnicianProfileState

    /** The technician is no longer live. */
    data object Gone : TechnicianProfileState
}

/** Reads one technician's public profile; showing the same technician again does not re-read it. */
class TechnicianProfileViewModel(private val discovery: DiscoveryRepository) : ViewModel() {
    private val state = MutableStateFlow<TechnicianProfileState>(TechnicianProfileState.Loading)
    private var shownId: String? = null

    val uiState: StateFlow<TechnicianProfileState> = state.asStateFlow()

    /** Shows [id]'s profile, reading it unless it is already the one shown. */
    fun show(id: String) {
        if (id == shownId) return
        shownId = id
        load(id)
    }

    /** Reads the current profile again after a failure. */
    fun retry() {
        shownId?.let(::load)
    }

    private fun load(id: String) {
        state.value = TechnicianProfileState.Loading
        viewModelScope.launch {
            state.value = when (val result = discovery.profile(id)) {
                is ProfileResult.Loaded -> TechnicianProfileState.Loaded(result.profile)
                ProfileResult.NotFound -> TechnicianProfileState.Gone
                is ProfileResult.Failed -> TechnicianProfileState.Failed(result.error)
            }
        }
    }
}
