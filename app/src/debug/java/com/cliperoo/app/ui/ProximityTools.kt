package com.cliperoo.app.ui

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.pm.PackageManager
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.core.AppController
import com.cliperoo.app.nfc.ProximityDiagnostics
import com.cliperoo.app.nfc.hasBlePermissions
import com.cliperoo.app.ui.screens.BleTransport
import kotlinx.coroutines.launch

@SuppressLint("MissingPermission")
@Composable internal fun ProximityTools(controller: AppController) {
    val context = LocalContext.current
    val pm = context.packageManager
    val state by controller.session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    val scan = context.hasBlePermissions(false)
    val advertise = context.hasBlePermissions(true)
    Text("NFC hardware · ${pm.hasSystemFeature(PackageManager.FEATURE_NFC)}")
    Text("NFC host card emulation · ${pm.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)}")
    Text("BLE hardware · ${pm.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)}")
    Text("Discovery permission · $scan")
    Text("Hosting permission · $advertise")
    Text("Scanner available · ${scan && runCatching { adapter?.bluetoothLeScanner != null }.getOrDefault(false)}")
    Text("Advertiser available · ${advertise && runCatching { adapter?.bluetoothLeAdvertiser != null }.getOrDefault(false)}")
    var tick by remember { mutableIntStateOf(0) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(750); tick++ }
    }
    val observed = remember(tick) { listOf(ProximityDiagnostics.role, ProximityDiagnostics.nfcRole,
        ProximityDiagnostics.connected.toString(), ProximityDiagnostics.lastHandshake.orEmpty(),
        ProximityDiagnostics.lastError.orEmpty()) }
    Text("NFC mode · ${observed[1]}")
    Text("Role · ${observed[0]}")
    Text("Connected · ${observed[2]}")
    Text("Last transfer · ${observed[3].ifBlank { "none" }}")
    Text("Last transport error · ${observed[4].ifBlank { "none" }}")
    Text("Bluetooth stage · ${ProximityDiagnostics.stage}")
    state.error?.let { Text("Invitation sync · $it") }
    Text("Invitation expires · ${state.preview?.invitation?.expiresAt ?: "none"}")
    if (state.code != null && !state.completed) {
        TextButton(enabled = !state.loading, onClick = { scope.launch { controller.session.cancel() } }) {
            Text("Cancel server invitation")
        }
    }
    if (state.signedIn && !state.loading && !state.syncing) {
        val preview = state.preview
        if (state.code == null || (preview != null && preview.other == null)) {
            Text("Bluetooth testing uses the real local radio. Any resulting consent remains in Let’s CLIP.")
            key(attempt) {
                BleTransport(preview?.invitation, activeChanged = {}) { code ->
                    scope.launch { controller.session.join(code) }
                }
            }
            TextButton(onClick = {
                attempt++
                ProximityDiagnostics.lastHandshake = null
                ProximityDiagnostics.lastError = null
                tick++
            }) { Text("Reset local discovery and diagnostics") }
        }
        if (state.code == null) TextButton(onClick = { scope.launch { controller.session.create() } }) {
            Text("Create real Bluetooth test invitation")
        }
    }
}
