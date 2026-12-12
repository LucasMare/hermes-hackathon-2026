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
        val timing = InterventionTiming.active
        Text("Delivered today · ${today.size}/${timing.dailyTotal} · companion ${today.count { it.category == AlertCategory.COMPANION }}/${timing.dailyCompanion}")
        val cooldowns = saved.alertDeliveries.filter { it.at > saved.alertCooldownResetAt }
        fun time(ms: Long?) = ms?.let { java.time.Instant.ofEpochMilli(it).toString() } ?: "none"
        Text("Contextual cooldown until · ${time(cooldowns.lastOrNull { it.category != AlertCategory.COMPANION }?.at?.plus(timing.minimumGap))}")
        Text("Companion cooldown until · ${time(cooldowns.lastOrNull { it.category == AlertCategory.COMPANION }?.at?.plus(timing.companionGap))}")
        cooldowns.filter { it.category == AlertCategory.INTENTION && it.app != null }.groupBy { it.app }
            .forEach { (app, alerts) -> Text("$app · question cooldown until ${time(alerts.last().at + timing.sameAppQuestionGap)}") }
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
        "Send restless notification" to Dialogue.RESTLESS,
        "Send frustrated notification" to Dialogue.FRUSTRATED,
        "Send exhausted notification" to Dialogue.EXHAUSTED,
        "Send positive notification" to Dialogue.POSITIVE,
        "Send random casual message" to Dialogue.CASUAL,
        "Send recovery notification" to Dialogue.RECOVERY,
        "Send completed CLIP message" to Dialogue.CLIP,
    ).forEach { (label, topic) ->
        TextButton(onClick = {
            feedback = if (notifier.testDialogue(topic)) "Test notification posted."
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
    var window by remember { mutableStateOf("Hidden") }
    var eligibility by remember { mutableStateOf("Waiting for an evaluation") }
    var response by remember { mutableStateOf<String?>(null) }
    val timing = InterventionTiming.active
    LaunchedEffect(context, gateway) {
        while (true) {
            permission = android.provider.Settings.canDrawOverlays(context)
            foreground = HabitMonitorService.detectedForeground
            error = HabitMonitorService.overlayError
            decision = HabitMonitorService.lastEvaluation?.intervention
            window = HabitMonitorService.overlayWindowState
            response = NotificationResponses.last(context)
            eligibility = withContext(Dispatchers.IO) {
                val checkpoint = gateway?.checkpoint() ?: return@withContext "LIVE wellbeing is required"
                val now = System.currentTimeMillis()
                val zone = java.time.ZoneId.systemDefault()
                val lastTarget = foreground ?: HabitMonitorService.lastSelectedForeground
                val evidence = NotificationResponses.enrich(context, AlertContext(
                    BehavioralSnapshot(WellbeingState(), MonitoringAvailability.ACTIVE), now, zone,
                    app = lastTarget))
                val gates = cooldowns(evidence, checkpoint, timing)
                val options = AlertOptions.effective(context)
                val local = java.time.Instant.ofEpochMilli(now).atZone(zone)
                val delivered = ClipperNotificationPolicy.deliveriesToday(checkpoint, now, zone)
                val contextUsed = delivered.count { it.category != AlertCategory.COMPANION }
                val last = checkpoint.alertDeliveries.filter { it.at in 0..now }.maxByOrNull { it.at }
                fun seconds(ms: Long) = "${(ms.coerceAtLeast(0) + 999) / 1000}s"
                val nextDay = local.toLocalDate().plusDays(1)
                val budgetGate = if (contextUsed >= timing.dailyContextual)
                    nextDay.atStartOfDay(zone).toInstant().toEpochMilli() else now
                val quietGate = when {
                    !options.quietNights -> now
                    local.hour < 8 -> local.toLocalDate().atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
                    local.hour >= 22 -> nextDay.atTime(8, 0).atZone(zone).toInstant().toEpochMilli()
                    else -> now
                }
                val age = HabitMonitorService.sessionDuration
                val openingGate = (timing.openingDelay - (age ?: timing.openingDelay)).coerceAtLeast(0)
                val earliest = maxOf(now + gates.global, quietGate, budgetGate, evidence.cooldownUntil, now + openingGate)
                buildString {
                    appendLine("Last successful intervention · ${last?.let { "${it.category.name.lowercase()} at ${java.time.Instant.ofEpochMilli(it.at)}" } ?: "none"}")
                    appendLine("Shared cooldown · ${seconds(gates.global)}")
                    appendLine(if (lastTarget == null) "App question cooldown · no monitored app"
                        else "App question cooldown ($lastTarget) · ${seconds(gates.question)}")
                    appendLine("Casual cooldown · ${seconds(gates.casual)}")
                    appendLine("Today · $contextUsed/${timing.dailyContextual} contextual · ${delivered.size - contextUsed}/${timing.dailyCompanion} casual")
                    append("Next contextual opportunity · ")
                    append(when {
                        checkpoint.manualTestStrain != null -> "paused by manual wellbeing test"
                        !options.enabled -> "disabled"
                        !HabitMonitorService.running -> "monitoring stopped"
                        earliest > now -> "in ${seconds(earliest - now)}, if context qualifies"
                        age == null -> "waiting for a selected app"
                        else -> "now, if context qualifies"
                    })
                }
            }
            kotlinx.coroutines.delay(750L)
        }
    }
    Text("Start faster habit checks in Settings. For a window test, turn on the five-second delay and switch to a selected app.")
    Text("Overlay permission · ${if (permission) "granted" else "unavailable"}")
    val material = com.cliperoo.app.ui.components.ClipperAppearance.read(context)
    val current by controller.state.collectAsStateWithLifecycle()
    val actualMood = HabitMonitorService.lastEvaluation?.wellbeing?.mood ?: current.wellbeing.mood
    val asset = com.cliperoo.app.ui.components.clipperDrawableFor(actualMood, material)
    Text("Monitoring service · ${if (HabitMonitorService.running) "running" else "stopped"}")
    Text("Detected foreground · ${foreground ?: if (ClipperWorker.visible) context.packageName else "unknown"} · ${if (HabitMonitorService.foregroundSelected) "selected" else "not selected"}")
    Text("Last detected opening · ${HabitMonitorService.lastOpening?.let(java.time.Instant::ofEpochMilli) ?: "none"}")
    Text("Current session · ${HabitMonitorService.sessionDuration?.let { "${it / 1000}s" } ?: "none"}")
    Text("Clipper · ${material.title} · ${actualMood.name.lowercase()} · ${context.resources.getResourceEntryName(asset)}")
    Text("Last policy result · ${decision ?: "none"}")
    Text("Last rendering result · ${HabitMonitorService.overlayResult ?: "none"}")
    Text("Last overlay error · ${error ?: "none"}")
    Text("WindowManager · $window · last error ${HabitMonitorService.overlayWindowError ?: "none"}")
    Text(eligibility)
    Text("Last answer · ${response ?: "none"}")
    Text("Timing · opening ${timing.openingDelay / 1000}s · reminders ${timing.gentleAfter / MINUTE_MS} and ${timing.strongAfter / MINUTE_MS} min")
    Text("Cooldowns · shared ${timing.minimumGap / MINUTE_MS} min · app question ${timing.sameAppQuestionGap / MINUTE_MS} min · companion ${timing.companionGap / MINUTE_MS} min")
    Text("Daily limits · ${timing.dailyContextual} contextual · ${timing.dailyCompanion} companion")
    Text("Question test · tap any response, use Dismiss, or wait ${InterventionTiming.QUESTION_VISIBLE / 1000}s to test timeout.")
    com.cliperoo.app.ui.components.ClipperMascot(mood, size = 52.dp, showAura = false)
    ClipperMood.entries.forEach { option ->
        TextButton({ mood = option }) { Text("Preview ${option.name.lowercase()}") }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Switch(delay, { delay = it })
        Text("Five-second delay")
    }
    mapOf("Casual Clipper" to Dialogue.CASUAL, "Reflective Clipper" to Dialogue.REFLECTIVE,
        "Concerned Clipper" to Dialogue.RESTLESS, "Positive Clipper" to Dialogue.POSITIVE,
        "interactive question" to Dialogue.INTENTION).forEach { (label, topic) ->
        TextButton({
            val category = if (topic == Dialogue.INTENTION) AlertCategory.INTENTION else AlertCategory.COMPANION
            val message = ClipperNotificationPolicy().message(topic, mood, category)
            feedback = if (HabitMonitorService.testOverlay(message, if (delay) InterventionTiming.PREVIEW_DELAY else 0L))
                "Appearance queued. Open a selected app." else "Faster habit checks are stopped."
        }) { Text("Show ${label.replaceFirstChar { it.lowercase() }}") }
    }
    TextButton({ HabitMonitorService.removeTestOverlay(); feedback = "Window removal requested." }) { Text("Remove active overlay") }
    TextButton({
        scope.launch {
            withContext(Dispatchers.IO) { gateway?.resetCooldown() }
            feedback = "Intervention cooldowns reset."
        }
    }, enabled = gateway != null) { Text("Reset intervention cooldowns") }
    TextButton({
        scope.launch {
            withContext(Dispatchers.IO) { gateway?.resetAlertBudget() }
            feedback = "Daily intervention budget reset."
        }
    }, enabled = gateway != null) { Text("Reset daily intervention budget") }
    if (feedback.isNotBlank()) Text(feedback)
}
