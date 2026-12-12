package com.cliperoo.app.ui.screens

import android.content.Intent
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.os.SystemClock
import android.provider.Settings
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.core.ClipStickerOffer
import com.cliperoo.app.nfc.ProximityDiagnostics
import com.cliperoo.app.nfc.rememberNfcNotice
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

@Composable
internal fun NfcClip(controller: AppController, allowed: Boolean, close: () -> Unit) {
    val context = LocalContext.current
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context.applicationContext) }
    val canHost = remember(context) {
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION)
    }
    val session = controller.session
    var resumed by remember { mutableStateOf(false) }
    var host by remember { mutableStateOf<ClipInvitation?>(null) }
    var reader by remember { mutableStateOf(false) }
    var token by remember { mutableStateOf<String?>(null) }
    var connecting by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var settingsUnavailable by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed = true
        onPauseOrDispose { resumed = false }
    }
    val notice = rememberNfcNotice(host.takeIf { allowed && resumed }, reader && allowed && resumed) {
        if (reader && token == null) token = it
    }
    LaunchedEffect(allowed, resumed, retry, controller) {
        if (!allowed || !resumed || adapter == null || failed) return@LaunchedEffect
        var readingSlot = !canHost || Random.nextBoolean()
        var nextSlot = SystemClock.elapsedRealtime() + Random.nextLong(1_750, 3_100)
        var requested = false
        var creationFinished = false
        var openedCode: String? = null
        try {
            ProximityDiagnostics.record("NFC waiting started")
            while (true) {
                val status = session.state.value
                if (status.completed || status.preview?.other != null) break
                val enabled = adapter.isEnabled
                if (enabled && token != null && !status.loading) {
                    val received = checkNotNull(token)
                    token = null
                    if (received == status.code) continue
                    reader = false
                    host = null
                    connecting = true
                    failed = !joinNearbyInvitation(session, received)
                    break
                }
                if (canHost && SystemClock.elapsedRealtime() >= nextSlot) {
                    readingSlot = !readingSlot
                    nextSlot = SystemClock.elapsedRealtime() + Random.nextLong(1_750, 3_100)
                }
                if (status.code != null) openedCode = status.code
                if (requested && creationFinished && status.code == null && !status.loading) {
                    if (openedCode != null && (status.error == "Invitation expired." || status.error == null)) {
                        requested = false
                        creationFinished = false
                        openedCode = null
                    } else {
                        failed = true
                        break
                    }
                }
                if (enabled && canHost && status.code == null && !status.loading && !requested) {
                    requested = true
                    // Prepare the card token while the initial reader slot can already detect a friend.
                    launch {
                        withContext(NonCancellable) { session.create(ClipStickerOffer()) }
                        creationFinished = true
                    }
                }
                val invite = status.preview?.invitation
                reader = enabled && (readingSlot || invite == null)
                host = invite.takeIf { enabled && canHost && !readingSlot }
                delay(120)
            }
        } finally {
            host = null
            reader = false
            token = null
            connecting = false
        }
    }

    Text("NFC", style = MaterialTheme.typography.headlineSmall)
    Text(if (connecting) "Connecting…" else "Bring your phones together.")
    if (!connecting) Text("Keep Clip-it open on both phones and hold their backs together.")
    notice?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    if (adapter != null && !adapter.isEnabled) {
        TextButton(onClick = {
            runCatching { context.startActivity(Intent(Settings.ACTION_NFC_SETTINGS)) }
                .onFailure { settingsUnavailable = true }
        }) { Text("Turn on NFC") }
        if (settingsUnavailable) Text("Open Android Settings to enable NFC.")
    }
    if (failed) TextButton(onClick = { failed = false; retry++ }) { Text("Try again") }
    TextButton(onClick = close) { Text("Cancel") }
}
