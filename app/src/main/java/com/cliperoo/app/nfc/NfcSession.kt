package com.cliperoo.app.nfc

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager
import android.nfc.NfcAdapter
import android.nfc.tech.IsoDep
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cliperoo.app.core.ClipInvitation
import java.util.concurrent.atomic.AtomicBoolean

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

/** The host capability lives only in this process, while the CLIP destination is resumed. */
@Composable
internal fun rememberNfcNotice(host: ClipInvitation?, reading: Boolean, onToken: (String) -> Unit): String? {
    val context = LocalContext.current
    val activity = remember(context) { context.activity() }
    val adapter = remember(context) { NfcAdapter.getDefaultAdapter(context.applicationContext) }
    val callback by rememberUpdatedState(onToken)
    var notice by remember(host, reading) { mutableStateOf<String?>(null) }
    var radioEnabled by remember(adapter) { mutableStateOf(adapter?.isEnabled == true) }
    LifecycleResumeEffect(adapter) {
        radioEnabled = adapter?.isEnabled == true
        val changes = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                radioEnabled = adapter?.isEnabled == true
            }
        }
        if (adapter != null) ContextCompat.registerReceiver(context, changes,
            IntentFilter(NfcAdapter.ACTION_ADAPTER_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        onPauseOrDispose { if (adapter != null) context.unregisterReceiver(changes) }
    }
    LifecycleResumeEffect(host, reading, activity, radioEnabled) {
        val active = AtomicBoolean(true)
        val delivered = AtomicBoolean(false)
        var readerEnabled = false
        notice = when {
            activity == null || adapter == null -> "NFC unavailable. Use Bluetooth."
            !radioEnabled -> "NFC is off. Enable it in Android Settings or use Bluetooth."
            host != null && !context.applicationContext.packageManager.hasSystemFeature(PackageManager.FEATURE_NFC_HOST_CARD_EMULATION) ->
                "This phone cannot host by NFC. Use Bluetooth."
            else -> null
        }
        if (notice == null && activity != null && adapter != null) {
            if (host != null && !reading) {
                ClipHostService.foregroundInvite = host
                ProximityDiagnostics.nfcRole = "NFC host"
            }
            else if (reading && host == null) {
                try {
                    adapter.enableReaderMode(activity, { tag ->
                        if (!active.get() || delivered.get()) return@enableReaderMode
                        val token = runCatching {
                            IsoDep.get(tag)?.use {
                                it.connect()
                                it.timeout = 1500
                                ClipApdu.decode(it.transceive(ClipApdu.select))
                            }
                        }.getOrNull()
                        activity.runOnUiThread {
                            if (active.get() && !delivered.get()) {
                                if (token == null) notice = "Couldn’t read this invitation. Hold the phones together again, or use Bluetooth."
                                else if (delivered.compareAndSet(false, true)) {
                                    ProximityDiagnostics.lastHandshake = "NFC token received"
                                    callback(token)
                                }
                            }
                        }
                    }, NfcAdapter.FLAG_READER_NFC_A or NfcAdapter.FLAG_READER_SKIP_NDEF_CHECK, null)
                    readerEnabled = true
                    ProximityDiagnostics.nfcRole = "NFC reader"
                } catch (_: RuntimeException) {
                    notice = "Reader unavailable. Use Bluetooth."
                }
            }
        }
        onPauseOrDispose {
            active.set(false)
            if (host != null || readerEnabled) ProximityDiagnostics.nfcRole = "idle"
            if (host != null && ClipHostService.foregroundInvite == host) ClipHostService.foregroundInvite = null
            if (readerEnabled && activity != null) runCatching { adapter?.disableReaderMode(activity) }
        }
    }
    return notice
}
