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
import com.cliperoo.app.wellbeing.*

@Composable
internal fun ClipperAlertSettings(live: Boolean) {
    if (!live) return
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
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Intentionality questions", Modifier.weight(1f))
                    Switch(options.intentionality, { update(options.copy(intentionality = it)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Wellbeing reminders", Modifier.weight(1f))
                    Switch(options.wellbeing, { update(options.copy(wellbeing = it)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Casual Clipper messages", Modifier.weight(1f))
                    Switch(options.companion, { update(options.copy(companion = it)) })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Quiet from 22:00 to 08:00", Modifier.weight(1f))
                    Switch(options.quietNights, { update(options.copy(quietNights = it)) })
                }
            }
        }
        if (live) {
            Text("Faster habit checks run with an ongoing Android notification until you stop them.")
            TextButton(onClick = {
                if (access.checkUsageAccess() != UsageAccessStatus.GRANTED || !permitted) {
                    feedback = "Enable Usage Access and notifications first."
                } else {
                    val intent = android.content.Intent(context, HabitMonitorService::class.java)
                    feedback = runCatching { androidx.core.content.ContextCompat.startForegroundService(context, intent) }
                        .fold({ "Monitoring requested" }, { "Android could not start monitoring" })
                }
            }) { Text("Start faster habit checks") }
            TextButton(onClick = {
                context.stopService(android.content.Intent(context, HabitMonitorService::class.java))
                feedback = "Faster monitoring stopped"
            }) { Text("Stop faster habit checks") }
        }
        if (!permitted) {
            TextButton(onClick = {
                runCatching { context.startActivity(access.createNotificationSettingsIntent()) }
                    .onFailure { feedback = "Open Android Settings → Apps → Cliperoo → Notifications." }
            }) { Text("Allow notifications in settings") }
        }
        if (feedback.isNotEmpty()) Text(feedback, style = MaterialTheme.typography.bodySmall)
    }
}
