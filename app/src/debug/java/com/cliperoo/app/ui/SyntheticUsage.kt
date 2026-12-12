package com.cliperoo.app.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.wellbeing.*

/** A separate timeline driven by the production engine. Never written into Android's history. */
internal class SyntheticTimeline(start: Long = System.currentTimeMillis()) {
    private var now = start
    private var checkpoint = BehavioralCheckpoint(lastProcessedAtMs = start)
    private val events = ArrayDeque<UsageEventRecord>()
    private val engine = DigitalStrainEngine()
    private var previous = WellbeingState()
    fun inspect(): List<UsageEventRecord> = events.toList()

    fun run(app: String, action: String): BehavioralSnapshot {
        fun event(type: UsageTransitionType) {
            events.addLast(UsageEventRecord(app, "Synthetic", ++now, type))
            if (events.size > 200) events.removeFirst()
        }
        fun session(minutes: Int) {
            event(UsageTransitionType.FOREGROUND_RESUMED)
            now += minutes * 60_000L
            event(UsageTransitionType.FOREGROUND_PAUSED)
        }
        when (action) {
            "Open" -> event(UsageTransitionType.FOREGROUND_RESUMED)
            "Reopen" -> { event(UsageTransitionType.FOREGROUND_PAUSED); now += 20_000; event(UsageTransitionType.FOREGROUND_RESUMED) }
            "Leave" -> event(UsageTransitionType.FOREGROUND_PAUSED)
            "Lock" -> event(UsageTransitionType.KEYGUARD_SHOWN)
            "Unlock" -> event(UsageTransitionType.SCREEN_INTERACTIVE)
            "Inactivity" -> { event(UsageTransitionType.FOREGROUND_PAUSED); now += 30 * 60_000 }
            "Short sessions" -> repeat(6) { session(1); now += 30_000 }
            else -> session(action.toInt())
        }
        val outcome = engine.evaluate(setOf(app), previous, checkpoint, ++now, null, null) { _, context, _ ->
            val selected = events.filter { it.timestampMs >= context }
            UsageQueryResult(selected, selected.isNotEmpty(), true)
        }
        checkpoint = outcome.nextCheckpoint
        previous = outcome.snapshot.wellbeing
        return outcome.snapshot
    }
}

@Composable
internal fun SyntheticUsage(apps: Set<String>) {
    var timeline by remember { mutableStateOf(SyntheticTimeline()) }
    var result by remember { mutableStateOf<BehavioralSnapshot?>(null) }
    var showEvents by remember { mutableStateOf(false) }
    var selected by remember(apps) { mutableStateOf(apps.sorted().firstOrNull()) }
    var choose by remember { mutableStateOf(false) }
    HorizontalDivider()
    Text("Synthetic usage events", style = MaterialTheme.typography.titleLarge)
    Text("Separate in-memory timeline. Evaluates production rules without changing genuine Android history.")
    if (apps.isEmpty()) {
        Text("Select an app in Settings to begin.")
        return
    }
    TextButton(onClick = { choose = true }) { Text(selected.orEmpty()) }
    DropdownMenu(choose, { choose = false }) {
        apps.sorted().forEach { app ->
            DropdownMenuItem(text = { Text(app) }, onClick = { selected = app; choose = false })
        }
    }
    listOf("Open", "Reopen", "Short sessions", "5", "15", "30", "60", "Leave", "Inactivity", "Lock", "Unlock").forEach { action ->
        TextButton(onClick = { selected?.let { result = timeline.run(it, action) } }) {
            Text(if (action.toIntOrNull() != null) "$action minutes" else action)
        }
    }
    result?.let { Text("${it.wellbeing.strain}% · ${it.explanation}") }
    TextButton(onClick = { showEvents = !showEvents }) { Text("Inspect synthetic events") }
    if (showEvents) timeline.inspect().forEach { Text("${it.timestampMs} · ${it.type} · ${it.packageName}") }
    TextButton(onClick = { timeline = SyntheticTimeline(); result = null }) { Text("Reset synthetic events") }
}
