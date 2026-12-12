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
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
internal fun BleTransport(host: ClipInvitation? = null, available: Boolean = true,
                          activeChanged: (Boolean) -> Unit, token: (String) -> Unit) {
    val context = LocalContext.current
    val isHost = host != null
    val scope = rememberCoroutineScope()
    var active by remember(host) { mutableStateOf(false) }
    var feedback by remember(host) { mutableStateOf("") }
    val callback by rememberUpdatedState(token)
    fun fail(message: String) {
        active = false
        feedback = message
        ProximityDiagnostics.lastError = message
    }
    fun start() {
        when {
            !context.hasBlePermissions(isHost) -> fail("Allow the Bluetooth permissions to try again.")
            !context.isBleRadioOn() -> fail("Turn on Bluetooth and try again.")
            else -> { feedback = ""; active = true }
        }
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (available) start()
    }
    SideEffect { activeChanged(active && available) }
    LifecycleResumeEffect(active, available, host) {
        val attempt = Job(scope.coroutineContext[Job])
        val resumed = CoroutineScope(scope.coroutineContext + attempt)
        var transport: BleInvitation? = null
        var receiver: BroadcastReceiver? = null
        var timeoutJob: Job? = null
        var terminal = false
        fun finishWithError(message: String) {
            if (terminal) return
            terminal = true
            timeoutJob?.cancel()
            timeoutJob = null
            fail(message)
            transport?.close()
        }
        if (active && available) {
            transport = BleInvitation(
                context,
                notice = { message ->
                    resumed.launch {
                        if (!terminal && active) feedback = message
                    }
                },
                failed = { message ->
                    resumed.launch {
                        finishWithError(message)
                    }
                },
            )
            val adapterReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    if (!context.isBleRadioOn()) finishWithError("Bluetooth turned off. Turn it back on and retry.")
                }
            }
            runCatching {
                ContextCompat.registerReceiver(context, adapterReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                    ContextCompat.RECEIVER_EXPORTED)
                receiver = adapterReceiver
                if (host == null) {
                    transport.join { code ->
                        resumed.launch {
                            if (!terminal && active) {
                                terminal = true
                                timeoutJob?.cancel()
                                timeoutJob = null
                                active = false
                                callback(code)
                            }
                        }
                    }
                    timeoutJob = resumed.launch {
                        delay(20_000)
                        if (!terminal && active) {
                            finishWithError("Bluetooth timed out during ${ProximityDiagnostics.stage.lowercase()}. Move closer and retry.")
                        }
                    }
                } else transport.host(host)
            }.onFailure { finishWithError(it.message ?: "Bluetooth unavailable") }
        }
        onPauseOrDispose {
            timeoutJob?.cancel()
            attempt.cancel()
            receiver?.let { runCatching { context.unregisterReceiver(it) } }
            transport?.close()
        }
    }
    TextButton(enabled = available, onClick = {
        if (active) { active = false; feedback = "" }
        else if (context.hasBlePermissions(isHost)) start()
        else request.launch(blePermissions(isHost))
    }) { Text(if (active) "Stop Bluetooth" else if (isHost) "Host by Bluetooth" else "Join by Bluetooth") }
    if (feedback.isNotBlank()) Text(feedback)
}
