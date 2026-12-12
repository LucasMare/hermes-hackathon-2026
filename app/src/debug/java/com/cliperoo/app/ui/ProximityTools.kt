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
import com.cliperoo.app.nfc.rememberNfcNotice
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
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    LaunchedEffect(Unit) {
        while (true) { kotlinx.coroutines.delay(750); tick++ }
    }
    val report = remember(tick) { ProximityDiagnostics.report(context) }
    Text("NFC mode · ${ProximityDiagnostics.nfcRole}")
    Text("Role · ${ProximityDiagnostics.role}")
    Text("Last transfer · ${ProximityDiagnostics.lastHandshake ?: "none"}")
    Text("Last transport error · ${ProximityDiagnostics.lastError ?: "none"}")
    TextButton(onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(ProximityDiagnostics.report(context))) }) {
        Text("Copy diagnostics")
    }
    TextButton(onClick = { ProximityDiagnostics.resetTransport(); tick++ }) { Text("Reset BLE transport") }
    Text("Reset releases Cliperoo’s local Bluetooth resources. Cancel server invitation ends the Firebase exchange.")
    Text(report.lineSequence().take(3).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
    Text(report.lineSequence().drop(3).toList().takeLast(10).joinToString("\n"), style = MaterialTheme.typography.bodySmall)
    state.error?.let { Text("Invitation sync · $it") }
    Text("Invitation expires · ${state.preview?.invitation?.expiresAt ?: "none"}")
    if (state.code != null && !state.completed) {
        TextButton(enabled = !state.loading, onClick = { scope.launch { controller.session.cancel() } }) {
            Text("Cancel server invitation")
        }
    }
    var nfc by remember(state.code) { mutableStateOf(false) }
    val host = state.preview?.takeIf { it.other == null }?.invitation
    val nfcNotice = rememberNfcNotice(host.takeIf { nfc }, nfc && state.code == null) { code ->
        nfc = false
        scope.launch { controller.session.join(code, com.cliperoo.app.core.ClipStickerOffer()) }
    }
    if (nfc) nfcNotice?.let { Text(it) }
    if (state.signedIn && !state.loading && !state.syncing) {
        if (state.code == null || host != null) TextButton({ nfc = !nfc }) {
            Text(if (nfc) "Stop NFC test" else if (host == null) "Join by NFC (test)" else "Host by NFC (test)")
        }
        val preview = state.preview
        if (state.code == null || (preview != null && preview.other == null)) {
            Text("Bluetooth testing uses the real local radio. Any resulting consent remains in Let’s CLIP.")
            BleTransport(preview?.invitation, available = !nfc, activeChanged = {}) { code ->
                scope.launch {
                    ProximityDiagnostics.record("Firebase join requested (Developer Tools)")
                    controller.session.join(code, com.cliperoo.app.core.ClipStickerOffer())
                    val result = controller.session.state.value
                    ProximityDiagnostics.firebase("join", result.code != null, result.error)
                }
            }
        }
        if (state.code == null) TextButton(onClick = { scope.launch {
            ProximityDiagnostics.record("Firebase create requested (Developer Tools)")
            controller.session.create(com.cliperoo.app.core.ClipStickerOffer())
            val result = controller.session.state.value
            ProximityDiagnostics.firebase("create", result.code != null, result.error)
        } }) {
            Text("Create real Bluetooth test invitation")
        }
    }
}
