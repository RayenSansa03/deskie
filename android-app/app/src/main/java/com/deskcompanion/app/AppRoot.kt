package com.deskcompanion.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.deskcompanion.pairing.PairingScreen

/** Two destinations, chosen purely from pairing state, so no NavHost is needed. */
@Composable
fun AppRoot(viewModel: AppViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    Surface(Modifier.fillMaxSize().safeDrawingPadding(), color = MaterialTheme.colorScheme.background) {
        when (val s = state) {
            AppUiState.Loading -> Unit
            AppUiState.NeedsPairing -> PairingScreen()
            is AppUiState.Paired -> HomeShell(serverName = s.server.serverName, onForget = viewModel::onForget)
        }
    }
}
