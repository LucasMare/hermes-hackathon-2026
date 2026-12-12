package com.cliperoo.app.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.wellbeing.*
import java.time.Instant
import java.time.ZoneId

@Composable
internal fun SyntheticAlertControls(selected: Set<String>) {
    var result by remember { mutableStateOf("") }
    val app = selected.sorted().firstOrNull()
    Text("Synthetic notification scenarios", style = MaterialTheme.typography.titleLarge)
    Text("Run the production policy against isolated events. These scenarios never post or consume the real budget.")
    if (app == null) Text("Select an app in Settings to use these scenarios.")
    listOf("First selected app opening", "Three openings within five minutes", "Five-minute session",
        "Ten-minute session", "Recovery after excessive use").forEachIndexed { index, label ->
        TextButton(enabled = app != null, onClick = {
            if (app != null) result = syntheticAlert(app, index)
        }) { Text(label) }
    }
    if (result.isNotEmpty()) Text(result)
}

private fun syntheticAlert(app: String, scenario: Int): String {
    val now = Instant.parse("2026-04-04T13:00:00Z").toEpochMilli()
    val zone = ZoneId.of("UTC")
    fun event(secondsAgo: Long, type: UsageTransitionType, pkg: String = app) =
        UsageEventRecord(pkg, "Synthetic", now - secondsAgo * 1000, type)
    val open = UsageTransitionType.FOREGROUND_RESUMED
    val close = UsageTransitionType.FOREGROUND_PAUSED
    val events = when (scenario) {
        0 -> listOf(event(5, open))
        1 -> listOf(event(200, open), event(190, close), event(110, open), event(100, close), event(5, open))
        2 -> listOf(event(305, open))
        3 -> listOf(event(605, open))
        else -> listOf(event(1790, open), event(1450, close), event(10, open, "synthetic.neutral"))
    }
    val recovery = scenario == 4
    val initial = BehavioralCheckpoint(lastProcessedAtMs = now - 30 * 60_000, rawStrain = if (recovery) 75.0 else 0.0,
        firstQuestionDelivered = scenario != 0, lastTrackedSelectedApps = setOf(app))
    val outcome = DigitalStrainEngine().evaluate(setOf(app), WellbeingState(initial.rawStrain.toInt()),
        initial, now, null, null, zone) { _, _, _ -> UsageQueryResult(events, true) }
    val evidence = alertEvidence(events, setOf(app), initial, outcome, now, zone, true, "cliperoo")
    val decision = ClipperNotificationPolicy().evaluate(evidence, initial, AlertOptions(true, false))
    return decision.message?.let { "${it.category.name.lowercase()} · ${it.body}" } ?: "Suppressed · ${decision.reason}"
}
