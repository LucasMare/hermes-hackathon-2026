package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.WellbeingState

/**
 * Deterministic, clearly labeled simulation harness driven by synthetic [UsageEventRecord] scripts
 * through the same [DigitalStrainEngine] math used in LIVE mode.
 *
 * Useful for QA demos, Compose previews, and unit verification without needing Android Usage Access.
 * Always reports [Mode.DEMO] and [MonitoringAvailability.SIMULATED].
 */
class SimulatedWellbeingScenario(
    private val engine: DigitalStrainEngine = DigitalStrainEngine(),
) {
    val mode: Mode = Mode.DEMO

    fun evaluateScriptedScenario(
        selectedApps: Set<String>,
        events: List<UsageEventRecord>,
        windowStartMs: Long,
        windowEndMs: Long,
        initialStrain: Double = 0.0,
    ): BehavioralSnapshot {
        val checkpoint = BehavioralCheckpoint(
            rawStrain = initialStrain.coerceIn(0.0, 100.0),
            lastProcessedAtMs = windowStartMs,
            lastElapsedRealtimeMs = 10_000L,
            lastBootCount = 1,
        )
        val outcome = engine.evaluate(
            selectedApps = selectedApps,
            previousState = WellbeingState(
                strain = initialStrain.toInt().coerceIn(0, 100),
                available = true,
            ),
            checkpoint = checkpoint,
            nowMs = windowEndMs,
            elapsedRealtimeMs = 10_000L + (windowEndMs - windowStartMs).coerceAtLeast(0L),
            bootCount = 1,
        ) { _, _, _ ->
            UsageQueryResult(
                events = events,
                hadAnyEventsInWindow = events.isNotEmpty(),
                hadAnySystemEventsInSanityWindow = true,
                queryFailed = false,
            )
        }
        return outcome.snapshot.copy(
            availability = MonitoringAvailability.SIMULATED,
            mode = Mode.DEMO,
        )
    }
}
