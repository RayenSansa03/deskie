package com.deskcompanion.pairing

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import com.deskcompanion.core.theme.Sizes
import com.deskcompanion.core.theme.Space
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions
import com.google.mlkit.vision.codescanner.GmsBarcodeScanning

@Composable
fun PairingScreen(viewModel: PairingViewModel = hiltViewModel(), modifier: Modifier = Modifier) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    PairingContent(
        uiState = uiState,
        onScan = {
            viewModel.onScanStarted()
            // Google's code scanner runs in Play services: no camera permission and no CameraX needed here.
            val options = GmsBarcodeScannerOptions.Builder().setBarcodeFormats(Barcode.FORMAT_QR_CODE).enableAutoZoom().build()
            GmsBarcodeScanning.getClient(context, options).startScan()
                .addOnSuccessListener { barcode -> viewModel.onQrScanned(barcode.rawValue.orEmpty()) }
                .addOnCanceledListener { viewModel.onScanCancelled() }
                .addOnFailureListener { e -> viewModel.onScanFailed(e.message ?: "unknown error") }
        },
        onManualEntry = viewModel::onManualEntry,
        modifier = modifier,
    )
}

@Composable
fun PairingContent(
    uiState: PairingUiState,
    onScan: () -> Unit,
    onManualEntry: (host: String, port: String, token: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val busy = uiState == PairingUiState.Pairing
    Row(modifier.fillMaxSize().padding(Space.L), horizontalArrangement = Arrangement.spacedBy(Space.XL)) {
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Text("Pair with your PC", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(Space.M))
            Text(
                "Start the server on your PC, then scan its QR code.",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Space.L))
            Button(onClick = onScan, enabled = !busy, modifier = Modifier.height(Sizes.Touch)) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, modifier = Modifier.size(Sizes.Icon))
                Spacer(Modifier.size(Space.S))
                Text("Scan QR code", style = MaterialTheme.typography.labelLarge)
            }
            Spacer(Modifier.height(Space.M))
            StatusLine(uiState)
        }
        ManualEntry(busy = busy, onManualEntry = onManualEntry, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun StatusLine(uiState: PairingUiState) {
    when (uiState) {
        PairingUiState.Pairing -> Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(Sizes.Icon), strokeWidth = Sizes.Stroke)
            Spacer(Modifier.size(Space.S))
            Text("Pairing…", style = MaterialTheme.typography.bodyLarge)
        }
        is PairingUiState.Error -> Text(uiState.message, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.error)
        PairingUiState.Idle, PairingUiState.Scanning -> Unit
    }
}

@Composable
private fun ManualEntry(busy: Boolean, onManualEntry: (String, String, String) -> Unit, modifier: Modifier = Modifier) {
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("8765") }
    var token by rememberSaveable { mutableStateOf("") }
    Column(
        modifier.fillMaxHeight().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Or enter it by hand", style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(Space.M))
        OutlinedTextField(
            value = host, onValueChange = { host = it }, label = { Text("PC address") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        )
        Spacer(Modifier.height(Space.S))
        OutlinedTextField(
            value = port, onValueChange = { port = it }, label = { Text("Port") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        )
        Spacer(Modifier.height(Space.S))
        OutlinedTextField(
            value = token, onValueChange = { token = it }, label = { Text("Pairing code") },
            singleLine = true, modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.M))
        OutlinedButton(onClick = { onManualEntry(host, port, token) }, enabled = !busy, modifier = Modifier.height(Sizes.Touch)) {
            Text("Connect", style = MaterialTheme.typography.labelLarge)
        }
    }
}
