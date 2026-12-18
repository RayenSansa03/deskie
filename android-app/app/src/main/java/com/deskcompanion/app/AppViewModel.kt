package com.deskcompanion.app

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.deskcompanion.core.network.ServerConnection
import com.deskcompanion.pairing.PairedServer
import com.deskcompanion.pairing.PairingRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface AppUiState {
    data object Loading : AppUiState
    data object NeedsPairing : AppUiState
    data class Paired(val server: PairedServer) : AppUiState
}

/** Root state holder: decides pairing vs. home, and keeps the PC connection in step with the pairing. */
@HiltViewModel
class AppViewModel @Inject constructor(
    private val pairing: PairingRepository,
    private val connection: ServerConnection,
) : ViewModel() {

    // Eagerly: the connection must follow the pairing for as long as the app process shows its UI.
    val uiState: StateFlow<AppUiState> = pairing.paired
        .distinctUntilChanged()
        .onEach { server -> if (server != null) connection.start(server) else connection.stop() }
        .map { server -> if (server == null) AppUiState.NeedsPairing else AppUiState.Paired(server) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, AppUiState.Loading)

    fun onForget() {
        viewModelScope.launch { pairing.forget() }
    }
}
