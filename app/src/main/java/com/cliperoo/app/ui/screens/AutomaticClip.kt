package com.cliperoo.app.ui.screens

import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.ClipStickerOffer
import com.cliperoo.app.core.SocialSession
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

private enum class ClipTransport { NFC, BLUETOOTH }

@Composable
internal fun AutomaticClip(controller: AppController, owner: String, displayName: String, allowed: Boolean, close: () -> Unit) {
    var transport by rememberSaveable { mutableStateOf(ClipTransport.NFC) }
    var next by remember { mutableStateOf<ClipTransport?>(null) }
    var switchError by remember { mutableStateOf(false) }
    val session = controller.session
    LaunchedEffect(allowed) {
        if (!allowed) {
            transport = ClipTransport.NFC
            next = null
            switchError = false
        }
    }
    LaunchedEffect(next, allowed) {
        val requested = next ?: return@LaunchedEffect
        if (!allowed) return@LaunchedEffect
        // The previous transport has left composition. Wait for any invitation write it owned.
        val before = session.state.first { !it.loading }
        if (before.code != null && before.preview?.other == null && !before.completed) {
            session.cancel(notify = false, onlyOpen = true)
        }
        val after = session.state.value
        if (after.code == null || after.preview?.other != null || after.completed) {
            transport = requested
        } else {
            switchError = true
        }
        next = null
    }
    if (next != null) {
        LinearProgressIndicator()
        Text("Switching connection…")
        TextButton(onClick = close) { Text("Cancel") }
        return
    }
    if (transport == ClipTransport.NFC) NfcClip(controller, allowed, close)
    else BluetoothClip(controller, owner, displayName, allowed, close)
    TextButton(onClick = {
        switchError = false
        next = if (transport == ClipTransport.NFC) ClipTransport.BLUETOOTH else ClipTransport.NFC
    }) {
        Text(if (transport == ClipTransport.NFC) "Use Bluetooth" else "Use NFC")
    }
    if (switchError) Text("Couldn’t switch connections. You can try again.", style = MaterialTheme.typography.bodyMedium)
}

/** Finish a received local token before a transport switch can move on to another invitation. */
internal suspend fun joinNearbyInvitation(session: SocialSession, code: String): Boolean =
    withContext(NonCancellable) {
        if (session.state.value.code != null) session.cancel(notify = false, onlyOpen = true)
        if (session.state.value.code == null) session.join(code, ClipStickerOffer())
        session.state.value.code != null
    }
