package com.khalodark.akfaaapp.client.feature.auth

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.khalodark.akfaaapp.client.data.auth.AuthRepository
import com.khalodark.akfaaapp.client.data.auth.SessionState
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.koin.compose.viewmodel.koinViewModel

/** The app's session for the gate: `null` while the stored session is still being read. */
class SessionViewModel(private val auth: AuthRepository) : ViewModel() {
    val session: StateFlow<SessionState?> = auth.session.map<SessionState, SessionState?> { it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    /** Signs out on the backend when reachable and always wipes the tokens. */
    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }
}

/**
 * Shows sign-in while signed out and [content] while signed in, switching by itself when a session
 * starts or ends (including when the backend ends it). Blank while the stored session is read.
 */
@Composable
fun SessionGate(
    appName: String,
    tagline: String,
    viewModel: SessionViewModel = koinViewModel(),
    content: @Composable (session: SessionState.SignedIn, signOut: () -> Unit) -> Unit,
) {
    val session by viewModel.session.collectAsStateWithLifecycle()
    when (val current = session) {
        null -> Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {}
        SessionState.SignedOut -> SignInScreen(appName, tagline)
        is SessionState.SignedIn -> content(current, viewModel::signOut)
    }
}
