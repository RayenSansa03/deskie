package com.deskcompanion.pairing

import android.os.Build
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface PairingUiState {
    data object Idle : PairingUiState
    data object Scanning : PairingUiState
    data object Pairing : PairingUiState
    data class Error(val message: String) : PairingUiState
}

/**
 * Turns a scanned QR code (or typed address) into a pairing attempt. Success is not reported here:
 * the repository's `paired` flow flips and the app root switches to the Deck.
 */
@HiltViewModel
class PairingViewModel internal constructor(
    private val repository: PairingRepository,
    private val deviceName: () -> String,
) : ViewModel() {

    @Inject constructor(repository: PairingRepository) : this(
        repository,
        { Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android phone" },
    )

    private val _uiState = MutableStateFlow<PairingUiState>(PairingUiState.Idle)
    val uiState: StateFlow<PairingUiState> = _uiState.asStateFlow()

    fun onScanStarted() {
        if (_uiState.value != PairingUiState.Pairing) _uiState.value = PairingUiState.Scanning
    }

    fun onScanCancelled() {
        if (_uiState.value == PairingUiState.Scanning) _uiState.value = PairingUiState.Idle
    }

    fun onScanFailed(reason: String) {
        _uiState.value = PairingUiState.Error("Could not open the scanner: $reason")
    }

    fun onQrScanned(text: String) {
        val payload = PairingPayload.parse(text)
        if (payload == null) {
            _uiState.value = PairingUiState.Error("That is not a Desk Companion pairing code. Scan the QR shown by the PC server.")
            return
        }
        pair(payload)
    }

    fun onManualEntry(host: String, port: String, token: String) {
        val portNumber = port.trim().toIntOrNull()?.takeIf { it in 1..65535 }
        when {
            host.isBlank() -> fail("Enter the PC's address, for example 192.168.1.20.")
            portNumber == null -> fail("The port must be a number between 1 and 65535.")
            token.isBlank() -> fail("Enter the pairing code shown under the QR on the PC.")
            else -> pair(PairingPayload(host.trim(), portNumber, token.trim(), null))
        }
    }

    private fun fail(message: String) {
        _uiState.value = PairingUiState.Error(message)
    }

    private fun pair(payload: PairingPayload) {
        if (_uiState.value == PairingUiState.Pairing) return
        _uiState.value = PairingUiState.Pairing
        viewModelScope.launch {
            repository.pair(payload, deviceName()).fold(
                onSuccess = { _uiState.value = PairingUiState.Idle },
                onFailure = { _uiState.value = PairingUiState.Error(it.message ?: "Pairing failed.") },
            )
        }
    }
}
