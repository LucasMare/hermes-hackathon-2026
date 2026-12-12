package com.cliperoo.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.core.*
import com.cliperoo.app.wellbeing.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

@Composable internal fun DeveloperToolsEntry(open: () -> Unit) {
    TextButton(onClick = open) { Text("Developer tools") }
}

@Composable internal fun DeveloperTools(controller: AppController, back: () -> Unit) {
    var section by rememberSaveable { mutableStateOf("Wellbeing") }
    val sections = listOf("Wellbeing", "Notifications", "Account Manager", "Firebase Inspector",
        "Proximity Diagnostics", "Living Clipper", "Application Reset")
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = back) { Text("Back to Settings") }
        Text("Developer Tools", style = MaterialTheme.typography.headlineLarge)
        Box {
            OutlinedButton(onClick = { expanded = true }) { Text(section) }
            DropdownMenu(expanded, { expanded = false }) {
                sections.forEach { name ->
                    DropdownMenuItem(text = { Text(name) }, onClick = { section = name; expanded = false })
                }
            }
        }
        when (section) {
            "Wellbeing" -> WellbeingEditor(controller)
            "Notifications" -> NotificationTools(controller)
            "Living Clipper" -> LivingClipperTools(controller)
            "Proximity Diagnostics" -> ProximityTools(controller)
            "Account Manager" -> AccountTools(controller)
            "Firebase Inspector" -> FirestoreInspector(controller)
            "Application Reset" -> ResetTools(controller)
        }
    }
}

@Composable
private fun WellbeingEditor(controller: AppController) {
    val gateway = controller.wellbeing as? AndroidWellbeingGateway
    val current by controller.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var checkpoint by remember { mutableStateOf<BehavioralCheckpoint?>(null) }
    var amount by rememberSaveable { mutableStateOf("10") }
    var desired by rememberSaveable { mutableFloatStateOf(current.wellbeing.strain.toFloat()) }
    var confirmation by remember { mutableStateOf(false) }
    val evaluated = gateway?.latestSnapshot?.collectAsStateWithLifecycle()?.value
    LaunchedEffect(gateway, evaluated) { checkpoint = withContext(Dispatchers.IO) { gateway?.checkpoint() } }
    fun change(action: AndroidWellbeingGateway.() -> Unit) {
        if (gateway == null) return
        scope.launch {
            checkpoint = withContext(Dispatchers.IO) { gateway.action(); gateway.checkpoint() }
            controller.refresh()
        }
    }
    fun set(value: Int) = change { setManualTest(value) }
    Text("Local device state · ${current.wellbeing.strain}% deterioration")
    if (gateway == null) Text("Select LIVE wellbeing at build time to edit the Android checkpoint.")
    else {
        Text(if (checkpoint?.manualTestStrain != null) "Automatic monitoring paused" else "Automatic monitoring active")
        Slider(desired, { desired = it }, valueRange = 0f..100f)
        Button(onClick = { set(desired.toInt()) }) { Text("Apply ${desired.toInt()}% and pause monitoring") }
        OutlinedTextField(amount, { amount = it.filter(Char::isDigit).take(3) }, label = { Text("Adjustment (%)") })
        val delta = amount.toIntOrNull()?.coerceIn(0, 100) ?: 0
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { set(current.wellbeing.strain + delta) }) { Text("Increase") }
            OutlinedButton(onClick = { set(current.wellbeing.strain - delta) }) { Text("Decrease") }
        }
        TextButton(onClick = { set(100) }) { Text("Fully deteriorate Paper") }
        TextButton(onClick = { set(0) }) { Text("Fully revive Paper") }
        ClipperMood.entries.forEachIndexed { index, mood ->
            TextButton(onClick = { set(index * 25) }) { Text("Set mood · ${mood.name.lowercase()}") }
        }
        Button(onClick = { change { setManualTest(null) } }, enabled = checkpoint?.manualTestStrain != null) {
            Text("Resume automatic monitoring")
        }
        TextButton(onClick = controller::refresh) { Text("Check habits now") }
        TextButton(onClick = { change { resetStrain() } }) { Text("Reset accumulated strain") }
        TextButton(onClick = { confirmation = true }) { Text("Reset local wellbeing history") }
        if (confirmation) AlertDialog(
            onDismissRequest = { confirmation = false }, title = { Text("Reset wellbeing history?") },
            text = { Text("Clears Cliperoo’s local checkpoint and cooldown. Android usage records, Papers and Archive are preserved.") },
            confirmButton = { TextButton(onClick = {
                confirmation = false
                change { resetBehavioralState() }
            }) { Text("Reset local history") } },
            dismissButton = { TextButton(onClick = { confirmation = false }) { Text("Cancel") } }
        )
        Text(evaluated?.explanation.orEmpty())
        checkpoint?.let { Text(CheckpointJson.encode(it), style = MaterialTheme.typography.bodySmall) }
    }
    SyntheticUsage(current.selectedApps)
}

@Composable
private fun NotificationTools(controller: AppController) {
    val context = LocalContext.current
    val notifier = remember(context) { AndroidClipperNotifier(context) }
    val gateway = controller.wellbeing as? AndroidWellbeingGateway
    val scope = rememberCoroutineScope()
    var feedback by remember { mutableStateOf("") }
    var checkpoint by remember { mutableStateOf<BehavioralCheckpoint?>(null) }
    var worker by remember { mutableStateOf("Unknown") }
    val latest = gateway?.latestSnapshot?.collectAsStateWithLifecycle()?.value
    val job = (HabitMonitorService.lastEvaluation ?: latest)
    var response by remember { mutableStateOf(NotificationResponses.last(context)) }
    Text("Service · ${if (HabitMonitorService.running) "running" else "stopped"}")
    Text("Last selected opening · ${HabitMonitorService.lastOpening ?: "none"}")
    Text("Last evaluation · ${job?.evaluatedAtMs ?: "none"}")
    Text("Evaluation · ${job?.explanation.orEmpty()}")
    Text("Intervention · ${job?.intervention.orEmpty()}")
    Text("Strain change · ${job?.strainDelta ?: 0.0}")
    Text("Last monitoring error · ${HabitMonitorService.lastError ?: "none"}")
    Text("Response · ${response ?: "none"}")
    val now = System.currentTimeMillis()
    val zone = java.time.ZoneId.systemDefault()
    val saved = checkpoint
    val policyState = NotificationResponses.enrich(context, AlertContext(
        BehavioralSnapshot(WellbeingState(), MonitoringAvailability.ACTIVE), now, zone))
    Text("Response pause until · ${policyState.cooldownUntil.takeIf { it > now }?.let(java.time.Instant::ofEpochMilli) ?: "none"}")
    policyState.appQuestionUntil.forEach { (app, until) ->
        Text("$app · response pause until ${java.time.Instant.ofEpochMilli(until)}")
    }
    if (saved != null) {
        val today = ClipperNotificationPolicy.deliveriesToday(saved, now, zone)
        Text("Delivered today · ${today.size}/5 · companion ${today.count { it.category == AlertCategory.COMPANION }}/2")
        val cooldowns = saved.alertDeliveries.filter { it.at > saved.alertCooldownResetAt }
        fun time(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).toString() } ?: "none"
        Text("Contextual cooldown until · ${time(cooldowns.lastOrNull { it.category != AlertCategory.COMPANION }?.at?.plus(30 * 60_000L))}")
        Text("Companion cooldown until · ${time(cooldowns.lastOrNull { it.category == AlertCategory.COMPANION }?.at?.plus(6 * 60 * 60_000L))}")
        cooldowns.filter { it.category == AlertCategory.INTENTION && it.app != null }.groupBy { it.app }
            .forEach { (app, alerts) -> Text("$app · question cooldown until ${time(alerts.last().at + 60 * 60_000L)}") }
    }
    Text("Foreground session · ${checkpoint?.activeSessionPackage ?: "none"}")
    Text("WorkManager · $worker")
    TextButton(onClick = {
        scope.launch {
            checkpoint = withContext(Dispatchers.IO) { gateway?.checkpoint() }
            worker = withContext(Dispatchers.IO) {
                androidx.work.WorkManager.getInstance(context).getWorkInfosForUniqueWorkFlow(AlertOptions.WORK)
                    .first().joinToString { it.state.name }.ifBlank { "unscheduled" }
            }
            response = NotificationResponses.last(context)
        }
    }) { Text("Refresh diagnostics") }
    TextButton(onClick = {
        scope.launch {
            val state = controller.state.value
            val evaluated = gateway?.inspectAlertDecision(state.selectedApps, state.wellbeing)
            checkpoint = withContext(Dispatchers.IO) { gateway?.checkpoint() }
            feedback = evaluated?.intervention ?: "LIVE wellbeing is required"
        }
    }) { Text("Evaluate notification policy now") }
    TextButton(onClick = {
        AlertOptions.setQuietBypass(context, true)
        feedback = "Quiet hours bypassed for 30 minutes"
    }) { Text("Bypass quiet hours for 30 minutes") }
    TextButton(onClick = {
        AlertOptions.setQuietBypass(context, false)
        feedback = "Quiet hours bypass cleared"
    }) { Text("End quiet-hours bypass") }
    TextButton(onClick = {
        AlertOptions.setQuietBypass(context, false)
        AlertOptions(enabled = false, quietNights = true).save(context)
        NotificationResponses.clear(context)
        response = null
        feedback = "Default notification preferences restored"
    }) { Text("Restore notification defaults") }
    mapOf(
        "Send intention question" to Dialogue.INTENTION,
        "Send restless notification" to Dialogue.RESTLESS,
        "Send frustrated notification" to Dialogue.FRUSTRATED,
        "Send exhausted notification" to Dialogue.EXHAUSTED,
        "Send positive notification" to Dialogue.POSITIVE,
        "Send random casual message" to Dialogue.CASUAL,
        "Send recovery notification" to Dialogue.RECOVERY,
        "Send completed CLIP message" to Dialogue.CLIP,
    ).forEach { (label, topic) ->
        TextButton(onClick = {
            feedback = if (notifier.testDialogue(topic)) "Test posted. Expand the question in Android’s shade to try its three responses."
            else "Android blocked posting"
        }) { Text(label) }
    }
    Text("Channel enabled · ${notifier.channelEnabled()}")
    Text("App permission · ${AndroidUsageAccessChecker(context).isNotificationPermissionGranted()}")
    Button(onClick = { feedback = if (notifier.test()) "Native test posted" else "Android blocked posting" }) {
        Text("Developer • Test notification")
    }
    TextButton(enabled = gateway != null, onClick = {
        scope.launch { checkpoint = withContext(Dispatchers.IO) { gateway?.resetCooldown(); gateway?.checkpoint() }; feedback = "Local cooldown cleared" }
    }) { Text("Reset notification cooldown") }
    TextButton(enabled = gateway != null, onClick = {
        scope.launch { checkpoint = withContext(Dispatchers.IO) { gateway?.resetAlertBudget(); gateway?.checkpoint() } }
    }) { Text("Reset daily notification budget") }
    TextButton(enabled = gateway != null, onClick = {
        scope.launch { checkpoint = withContext(Dispatchers.IO) { gateway?.resetFirstQuestion(); gateway?.checkpoint() } }
    }) { Text("Re-arm first-opening question for the next new session") }
    SyntheticAlertControls(controller.state.collectAsStateWithLifecycle().value.selectedApps)
    Text(feedback)
}

@Composable
private fun LivingClipperTools(controller: AppController) {
    val context = LocalContext.current
    val gateway = controller.wellbeing as? AndroidWellbeingGateway
    val scope = rememberCoroutineScope()
    var mood by remember { mutableStateOf(ClipperMood.HAPPY) }
    var delay by remember { mutableStateOf(true) }
    var feedback by remember { mutableStateOf("") }
    var permission by remember { mutableStateOf(false) }
    var foreground by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var decision by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(context) {
        while (true) {
            permission = android.provider.Settings.canDrawOverlays(context)
            foreground = HabitMonitorService.detectedForeground
            error = HabitMonitorService.overlayError
            decision = HabitMonitorService.lastEvaluation?.intervention
            kotlinx.coroutines.delay(750L)
        }
    }
    Text("Start faster habit checks in Settings. For a window test, turn on the five-second delay and switch to a selected app.")
    Text("Overlay permission · ${if (permission) "granted" else "unavailable"}")
    Text("Detected foreground · ${foreground ?: "unknown"}")
    Text("Last intervention · ${decision ?: "none"}")
    Text("Last overlay error · ${error ?: "none"}")
    com.cliperoo.app.ui.components.ClipperMascot(mood, size = 52.dp, showAura = false)
    ClipperMood.entries.forEach { option ->
        TextButton({ mood = option }) { Text("Preview ${option.name.lowercase()}") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Switch(delay, { delay = it })
        Text("Five-second delay")
    }
    mapOf("Casual" to Dialogue.CASUAL, "Reflective" to Dialogue.REFLECTIVE,
        "Concerned" to Dialogue.RESTLESS, "Positive" to Dialogue.POSITIVE).forEach { (label, topic) ->
        TextButton({
            val message = ClipperNotificationPolicy().message(topic, mood, AlertCategory.COMPANION)
            feedback = if (HabitMonitorService.testOverlay(message, if (delay) 5_000L else 0L))
                "Appearance queued. Open a selected app." else "Faster habit checks are stopped."
        }) { Text("Show ${label.lowercase()} Clipper") }
    }
    TextButton({ HabitMonitorService.removeTestOverlay(); feedback = "Window removal requested." }) { Text("Remove active overlay") }
    TextButton({
        scope.launch {
            withContext(Dispatchers.IO) { gateway?.resetCooldown() }
            feedback = "Intervention cooldowns reset."
        }
    }, enabled = gateway != null) { Text("Reset intervention cooldowns") }
    if (feedback.isNotBlank()) Text(feedback)
}
