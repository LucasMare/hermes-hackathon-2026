package com.cliperoo.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cliperoo.app.BuildConfig
import com.cliperoo.app.wellbeing.*

@Composable
internal fun ClipperAlertSettings(live: Boolean) {
    if (!live && !BuildConfig.DEBUG) return
    val context = LocalContext.current
    val access = remember(context) { AndroidUsageAccessChecker(context) }
    val notifier = remember(context) { AndroidClipperNotifier(context) }
    var options by remember { mutableStateOf(AlertOptions.read(context)) }
    var permitted by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    fun refresh() { permitted = access.isNotificationPermissionGranted() && notifier.channelEnabled() }
    LifecycleResumeEffect(context) {
        refresh()
        onPauseOrDispose {}
    }
    fun update(next: AlertOptions) {
        options = next
        next.save(context)
    }
    val request = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        refresh()
        if (!permitted) feedback = "Notifications are blocked. You can allow them in Android settings."
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (live) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Contextual Clipper notifications", Modifier.weight(1f))
                Switch(options.enabled, {
                    update(options.copy(enabled = it))
                    if (it && !permitted && Build.VERSION.SDK_INT >= 33)
                        request.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
            if (options.enabled) {
                Text("With Usage Access, Clipper can suggest a break after repeated or extended use. Android may delay these checks.",
                    style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Quiet from 22:00 to 08:00", Modifier.weight(1f))
                    Switch(options.quietNights, { update(options.copy(quietNights = it)) })
                }
            }
        }
        if (!permitted) {
            TextButton(onClick = {
                runCatching { context.startActivity(access.createNotificationSettingsIntent()) }
                    .onFailure { feedback = "Open Android Settings → Apps → Cliperoo → Notifications." }
            }) { Text("Allow notifications in settings") }
        }
        var developer by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
        if (BuildConfig.DEBUG) TextButton(onClick = { developer = !developer }) { Text("Developer tools") }
        if (BuildConfig.DEBUG && developer) OutlinedButton(onClick = {
            feedback = if (notifier.test()) "Test posted. Check the notification shade."
                else "Test blocked. Check permission and the Clipper channel."
        }) { Text("Developer • Test notification") }
        if (feedback.isNotEmpty()) Text(feedback, style = MaterialTheme.typography.bodySmall)
    }
}
