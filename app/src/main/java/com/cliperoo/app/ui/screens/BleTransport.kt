package com.cliperoo.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.nfc.*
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
    fun start() {
        if (context.hasBlePermissions(isHost)) active = true
        else feedback = "Bluetooth permission required"
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { start() }
    SideEffect { activeChanged(active && available) }
    LifecycleResumeEffect(active, available, host) {
        var transport: BleInvitation? = null
        if (active && available) {
            transport = BleInvitation(context) { message -> scope.launch { feedback = message } }
            runCatching {
                if (host == null) transport.join { code -> scope.launch {
                    if (active) { active = false; callback(code) }
                } } else transport.host(host)
            }.onFailure { feedback = it.message ?: "Bluetooth unavailable"; transport.close() }
        }
        onPauseOrDispose { transport?.close() }
    }
    LaunchedEffect(active, host) {
        if (active && host == null) {
            delay(20_000)
            active = false
            feedback = "Discovery ended. Move closer and try again."
        }
    }
    TextButton(enabled = available, onClick = {
        if (active) active = false
        else if (context.hasBlePermissions(isHost)) start()
        else request.launch(blePermissions(isHost))
    }) { Text(if (active) "Stop Bluetooth" else if (isHost) "Host by Bluetooth" else "Join by Bluetooth") }
    if (feedback.isNotBlank()) Text(feedback)
}
