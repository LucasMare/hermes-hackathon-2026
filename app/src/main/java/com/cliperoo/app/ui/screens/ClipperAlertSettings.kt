package com.cliperoo.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.ui.semantics.Role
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
    var living by remember { mutableStateOf(LivingClipperPreference.enabled(context)) }
    var overlayGranted by remember { mutableStateOf(false) }
    var explainOverlay by remember { mutableStateOf(false) }
    var permitted by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf("") }
    fun refresh() {
        permitted = access.isNotificationPermissionGranted() && notifier.channelEnabled()
        overlayGranted = android.provider.Settings.canDrawOverlays(context)
    }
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
            val selected = if (!options.enabled) 2 else if (living) 0 else 1
            listOf("Clipper appearances and notifications", "Notifications only", "No Clipper interventions")
                .forEachIndexed { index, label ->
                    val choose = {
                        living = index == 0
                        LivingClipperPreference.set(context, living)
                        update(options.copy(enabled = index != 2, nativeReminders = index != 2))
                        if (living && !overlayGranted) explainOverlay = true
                    }
                    Row(Modifier.fillMaxWidth().selectable(selected == index, role = Role.RadioButton, onClick = choose)
                        .padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected == index, onClick = null, modifier = Modifier.padding(end = 9.dp))
                        Text(label)
                    }
                }
            if (living) {
                Text(if (overlayGranted) "Living Clipper is allowed. Start faster habit checks below."
                    else "Appearances need Android’s display-over-other-apps permission.")
                if (!overlayGranted) TextButton({ explainOverlay = true }) { Text("Allow Clipper appearances") }
            }
            if (options.enabled && !permitted && Build.VERSION.SDK_INT >= 33) {
                TextButton({ request.launch(Manifest.permission.POST_NOTIFICATIONS) }) { Text("Request notification permission") }
            }
            if (options.enabled) {
                if (living) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Contextual Android notifications", Modifier.weight(1f))
                    Switch(options.nativeReminders, { update(options.copy(nativeReminders = it)) })
                }
                if (living) Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Questions in Clipper’s speech cloud", Modifier.weight(1f))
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
                        .fold({
                            context.getSharedPreferences("cliperoo_ui", 0).edit().putBoolean("habits_enabled", true).apply()
                            "Monitoring requested"
                        }, { "Android could not start monitoring" })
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
    if (explainOverlay) AlertDialog(
        onDismissRequest = { explainOverlay = false },
        title = { Text("Let Clipper visit?") },
        text = { Text("Allow Clipper to briefly appear in the corner of your selected apps. He will occasionally share a thought or reminder without interrupting what you're doing. Clipper cannot read your screen, messages or application contents. You can turn appearances off any time.") },
        confirmButton = { TextButton({
            explainOverlay = false
            val intent = android.content.Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                android.net.Uri.parse("package:${context.packageName}"))
            runCatching { context.startActivity(intent) }
                .onFailure { feedback = "Open Android Settings → Special app access → Display over other apps." }
        }) { Text("Open Android Settings") } },
        dismissButton = { TextButton({ explainOverlay = false }) { Text("Later") } }
    )

}
