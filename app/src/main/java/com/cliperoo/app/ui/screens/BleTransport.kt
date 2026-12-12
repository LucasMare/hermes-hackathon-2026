package com.cliperoo.app.ui.screens

import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.nfc.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

private sealed interface BleResult {
    data object Advertising : BleResult
    data class Token(val value: String) : BleResult
    data class Failure(val error: BleFailure) : BleResult
}

@Composable
internal fun BleTransport(host: ClipInvitation? = null, available: Boolean = true,
                          activeChanged: (Boolean) -> Unit, token: (String) -> Unit) {
    val context = LocalContext.current
    val isHost = host != null
    val scope = rememberCoroutineScope()
    val resetEpoch by ProximityDiagnostics.resetEpoch.collectAsState()
    var requestedAt by remember(host) { mutableStateOf<Int?>(null) }
    val active = requestedAt == resetEpoch
    var feedback by remember(host, resetEpoch) { mutableStateOf("") }
    val callback by rememberUpdatedState(token)
    fun fail(message: String) {
        requestedAt = null
        feedback = message
        ProximityDiagnostics.lastError = message
        ProximityDiagnostics.record(message)
    }
    fun start() {
        when {
            !context.hasBlePermissions(isHost) -> fail("Allow the Bluetooth permissions to try again.")
            !context.isBleRadioOn() -> fail("Turn on Bluetooth and try again.")
            else -> {
                ProximityDiagnostics.lastHandshake = null
                ProximityDiagnostics.lastError = null
                feedback = ""
                requestedAt = resetEpoch
            }
        }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (available) start()
    }
    SideEffect { activeChanged(active && available) }
    LifecycleResumeEffect(active, available, host, resetEpoch) {
        val radio = MutableStateFlow(BleRadioState(context.isBleRadioOn()))
        var transport: BleInvitation? = null
        var receiver: BroadcastReceiver? = null
        val job = if (active && available) {
            val adapterReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val state = context.bleAdapterState()
                    ProximityDiagnostics.record("adapter state=$state")
                    val on = state == BluetoothAdapter.STATE_ON
                    if (!on) transport?.close()
                    radio.value = radio.value.changed(on)
                }
            }
            runCatching {
                ContextCompat.registerReceiver(context, adapterReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED)
                receiver = adapterReceiver
                radio.value = radio.value.changed(context.isBleRadioOn())
            }.onFailure { fail("Bluetooth listener could not start (${it.javaClass.simpleName}).") }
            if (receiver == null) null else scope.launch {
                // Both initial startup and radio recovery acquire fresh Android handles.
                val recovery = BleRecoveryBudget()
                radio.collectLatest { state ->
                    if (!state.on) {
                        feedback = "Bluetooth is off. Cliperoo will retry when it is back on."
                        ProximityDiagnostics.stage = "Waiting for Bluetooth"
                        return@collectLatest
                    }
                    var retryDelay = 350L
                    while (requestedAt == resetEpoch && ProximityDiagnostics.resetEpoch.value == resetEpoch) {
                        delay(retryDelay)
                        if (!context.hasBlePermissions(isHost)) {
                            fail("Allow the Bluetooth permissions to try again.")
                            return@collectLatest
                        }
                        val events = Channel<BleResult>(Channel.BUFFERED)
                        val attempt = BleInvitation(context, { feedback = it },
                            { events.trySend(BleResult.Failure(it)) })
                        transport = attempt
                        val result = try {
                            if (host == null) attempt.join { events.trySend(BleResult.Token(it)) }
                            else attempt.host(host) { events.trySend(BleResult.Advertising) }
                            val initialTimeout = if (host == null) 20_000L else
                                (host.expiresAt - System.currentTimeMillis()).coerceIn(1L, 10_000L)
                            val first = withTimeoutOrNull(initialTimeout) { events.receive() }
                            if (first == BleResult.Advertising && host != null) {
                                withTimeoutOrNull((host.expiresAt - System.currentTimeMillis()).coerceAtLeast(1L)) {
                                    events.receive()
                                } ?: BleResult.Failure(BleFailure("Bluetooth invitation expired. Create a new invitation.", false))
                            } else first ?: BleResult.Failure(BleFailure(
                                "Bluetooth timed out during ${ProximityDiagnostics.stage.lowercase()}.",
                                host == null || System.currentTimeMillis() < host.expiresAt))
                        } finally {
                            attempt.close()
                            events.cancel()
                            transport = null
                        }
                        if (requestedAt != resetEpoch || ProximityDiagnostics.resetEpoch.value != resetEpoch ||
                            radio.value != state) return@collectLatest
                        when (result) {
                            is BleResult.Token -> {
                                requestedAt = null
                                callback(result.value)
                                return@collectLatest
                            }
                            is BleResult.Failure -> {
                                if (!recovery.mayRetry(result.error.retryable) ||
                                    (host != null && System.currentTimeMillis() + 1_500 >= host.expiresAt)) {
                                    fail(result.error.message)
                                    return@collectLatest
                                }
                                ProximityDiagnostics.record("transport retry: ${result.error.message}")
                                feedback = "Retrying Bluetooth…"
                                retryDelay = 1_500
                            }
                            BleResult.Advertising -> return@collectLatest
                        }
                    }
                }
            }
        } else null
        onPauseOrDispose {
            job?.cancel()
            receiver?.let { runCatching { context.unregisterReceiver(it) } }
            transport?.close()
        }
    }
    TextButton(enabled = available, onClick = {
        if (active) {
            requestedAt = null
            feedback = ""
        } else if (context.hasBlePermissions(isHost)) start()
        else request.launch(blePermissions(isHost))
    }) { Text(if (active) "Stop Bluetooth" else if (isHost) "Host by Bluetooth" else "Join by Bluetooth") }
    if (feedback.isNotBlank()) Text(feedback)
}
