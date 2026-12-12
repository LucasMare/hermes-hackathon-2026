package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.WellbeingState
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Tunable internal parameters for Cliperoo's deterministic behavioral strain model.
 *
 * All thresholds are internal heuristics, not user-configured time limits or validated clinical metrics.
 */
data class StrainConfig(
    val tier1RatePerMin: Double = 0.9,
    val tier2ThresholdMin: Double = 10.0,
    val tier2RatePerMin: Double = 1.4,
    val tier3ThresholdMin: Double = 25.0,
    val tier3RatePerMin: Double = 2.0,
    val continuousBreakGraceMin: Double = 3.0,
    val recoverySettleMin: Double = 2.0,
    val recoveryRatePerMin: Double = 0.55,
    val openingBaseStrain: Double = 1.8,
    val openingCooldownMs: Long = 15_000L,
    val repeatedWindowMs: Long = 60 * 60_000L,
    val repeatedTier1Count: Int = 3,
    val repeatedTier1Extra: Double = 2.5,
    val repeatedTier2Count: Int = 6,
    val repeatedTier2Extra: Double = 4.5,
    val appHoppingGapMs: Long = 2 * 60_000L,
    val appHoppingPenalty: Double = 1.5,
    val initialBaselineLookbackMs: Long = 0L,
    val contextLookbackMs: Long = 60 * 60_000L,
    val sanityLookbackMs: Long = 24 * 60 * 60_000L,
    val maxTrustedGapMs: Long = 48 * 60 * 60_000L,
    val clockSkewToleranceMs: Long = 5 * 60_000L,
    val prolongedPatternThresholdMin: Double = 20.0,
    val repeatedPatternThresholdCount: Int = 3,
)

/**
 * Combined deterministic evaluation output: updated checkpoint state + user-facing snapshot.
 */
data class EvaluationOutcome(
    val nextCheckpoint: BehavioralCheckpoint,
    val snapshot: BehavioralSnapshot,
)

/**
 * Pure, deterministic behavioral strain calculator.
 *
 * Units:
 * - Strain: `[0.0, 100.0]` floating-point accumulator rounded to `0..100` for [WellbeingState.strain].
 * - Condition: `100 - strain` (100 = smooth paper).
 * - Time: milliseconds from UsageEvents / wall clock, converted to minutes (`ms / 60_000.0`).
 *
 * Properties:
 * - Selected apps contribute piecewise-linear duration strain plus repeated-opening / hopping strain.
 * - Unselected apps never increase strain, though they terminate selected sessions cleanly.
 * - Time away from selected apps decays strain gradually after a short settle grace period.
 * - Evaluation is monotonic and idempotent across repeated refreshes at the same timestamp.
 * - Missing permission, empty history, clock skew, and over-retention gaps never fabricate penalties.
 */
class DigitalStrainEngine(
    private val config: StrainConfig = StrainConfig(),
    private val sessionReconstructor: SessionReconstructor = SessionReconstructor(),
) {

    /**
     * Evaluates `(checkpoint.lastProcessedAtMs, nowMs]` using [queryResult] and returns the updated
     * [BehavioralCheckpoint] and [BehavioralSnapshot].
     */
    fun evaluate(
        selectedApps: Set<String>,
        previousState: WellbeingState,
        checkpoint: BehavioralCheckpoint,
        nowMs: Long,
        elapsedRealtimeMs: Long?,
        bootCount: Int?,
        zoneId: ZoneId = ZoneId.systemDefault(),
        queryEventsForWindow: (windowStartMs: Long, contextStartMs: Long, sanityStartMs: Long) -> UsageQueryResult,
    ): EvaluationOutcome {
        val todayKey = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate().toString()
        val previousTodayMs = if (checkpoint.dailySelectedDateKey == todayKey) {
            checkpoint.dailySelectedMs
        } else {
            0L
        }
        val previousTodayMinutes = (previousTodayMs / 60_000.0).roundToInt()

        val lastProcessed = checkpoint.lastProcessedAtMs
        val deviceRestarted = isDeviceRestarted(
            lastBootCount = checkpoint.lastBootCount,
            currentBootCount = bootCount,
            lastElapsedMs = checkpoint.lastElapsedRealtimeMs,
            currentElapsedMs = elapsedRealtimeMs,
        )

        // 1. Clock jumped backwards.
        if (lastProcessed != null && nowMs < lastProcessed) {
            val resetCheckpoint = checkpoint.copy(
                lastProcessedAtMs = nowMs,
                lastElapsedRealtimeMs = elapsedRealtimeMs,
                lastBootCount = bootCount,
                activeSessionPackage = null,
                activeSessionStartMs = null,
                recentOpeningTimestampsMs = checkpoint.recentOpeningTimestampsMs.filter { it <= nowMs },
                lastOpeningByPackageMs = checkpoint.lastOpeningByPackageMs.filterValues { it <= nowMs },
                dailySelectedMs = previousTodayMs,
                dailySelectedDateKey = todayKey,
            )
            return EvaluationOutcome(
                nextCheckpoint = resetCheckpoint,
                snapshot = BehavioralSnapshot(
                    wellbeing = previousState.copy(available = false),
                    availability = MonitoringAvailability.CLOCK_SKEW,
                    todaySelectedMinutes = previousTodayMinutes,
                    recentOpeningsCount = resetCheckpoint.recentOpeningTimestampsMs.size,
                    explanation = "Device clock moved backwards; waiting for new events without changing Clipper.",
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                ),
            )
        }

        // 2. Clock jumped abnormally forward on the same boot (manual clock change).
        if (lastProcessed != null && !deviceRestarted &&
            elapsedRealtimeMs != null && checkpoint.lastElapsedRealtimeMs != null
        ) {
            val wallDelta = nowMs - lastProcessed
            val uptimeDelta = elapsedRealtimeMs - checkpoint.lastElapsedRealtimeMs
            if (uptimeDelta >= 0L && abs(wallDelta - uptimeDelta) > config.clockSkewToleranceMs) {
                val resetCheckpoint = checkpoint.copy(
                    lastProcessedAtMs = nowMs,
                    lastElapsedRealtimeMs = elapsedRealtimeMs,
                    lastBootCount = bootCount,
                    activeSessionPackage = null,
                    activeSessionStartMs = null,
                    recentOpeningTimestampsMs = emptyList(),
                    lastOpeningByPackageMs = emptyMap(),
                    dailySelectedMs = previousTodayMs,
                    dailySelectedDateKey = todayKey,
                )
                return EvaluationOutcome(
                    nextCheckpoint = resetCheckpoint,
                    snapshot = BehavioralSnapshot(
                        wellbeing = previousState.copy(available = false),
                        availability = MonitoringAvailability.CLOCK_SKEW,
                        todaySelectedMinutes = previousTodayMinutes,
                        explanation = "Device time changed unexpectedly; monitoring resumed from current time.",
                        evaluatedAtMs = nowMs,
                        mode = Mode.LIVE,
                    ),
                )
            }
        }

        // 3. Exceeded Android's trusted UsageEvents retention window.
        if (lastProcessed != null && (nowMs - lastProcessed) > config.maxTrustedGapMs) {
            val resetCheckpoint = checkpoint.copy(
                lastProcessedAtMs = nowMs,
                lastElapsedRealtimeMs = elapsedRealtimeMs,
                lastBootCount = bootCount,
                continuousSelectedMinutes = 0.0,
                awayStreakMinutes = 0.0,
                activeSessionPackage = null,
                activeSessionStartMs = null,
                recentOpeningTimestampsMs = emptyList(),
                lastOpeningByPackageMs = emptyMap(),
                dailySelectedMs = previousTodayMs,
                dailySelectedDateKey = todayKey,
            )
            return EvaluationOutcome(
                nextCheckpoint = resetCheckpoint,
                snapshot = BehavioralSnapshot(
                    wellbeing = previousState.copy(available = false),
                    availability = MonitoringAvailability.HISTORY_GAP,
                    todaySelectedMinutes = previousTodayMinutes,
                    explanation = "More than 48h elapsed since last check; resetting baseline without guessing.",
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                ),
            )
        }

        val windowStartMs = lastProcessed
            ?: (nowMs - config.initialBaselineLookbackMs).coerceAtLeast(0L)
        val contextStartMs = (windowStartMs - config.contextLookbackMs).coerceAtLeast(0L)
        val sanityStartMs = (nowMs - config.sanityLookbackMs).coerceAtLeast(0L)

        // 4. Idempotent short-circuit if refreshed within the same millisecond.
        if (lastProcessed != null && nowMs == lastProcessed) {
            val currentStrain = checkpoint.rawStrain.roundToInt().coerceIn(0, 100)
            val prunedOpenings = checkpoint.recentOpeningTimestampsMs.filter {
                it >= nowMs - config.repeatedWindowMs && it <= nowMs
            }
            val availability = if (selectedApps.isEmpty()) {
                MonitoringAvailability.NO_APPS_SELECTED
            } else {
                MonitoringAvailability.ACTIVE
            }
            return EvaluationOutcome(
                nextCheckpoint = checkpoint.copy(
                    lastElapsedRealtimeMs = elapsedRealtimeMs,
                    lastBootCount = bootCount,
                    recentOpeningTimestampsMs = prunedOpenings,
                    lastTrackedSelectedApps = selectedApps,
                    dailySelectedMs = previousTodayMs,
                    dailySelectedDateKey = todayKey,
                ),
                snapshot = BehavioralSnapshot(
                    wellbeing = WellbeingState(strain = currentStrain, available = true),
                    availability = availability,
                    todaySelectedMinutes = previousTodayMinutes,
                    recentOpeningsCount = prunedOpenings.size,
                    explanation = buildExplanation(
                        availability = availability,
                        selectedMinutes = 0,
                        openingsCount = prunedOpenings.size,
                        patterns = emptySet(),
                        strain = currentStrain,
                    ),
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                ),
            )
        }

        // 5. Query OS usage events.
        val queryResult = queryEventsForWindow(windowStartMs, contextStartMs, sanityStartMs)
        if (queryResult.queryFailed) {
            return EvaluationOutcome(
                nextCheckpoint = checkpoint.copy(
                    lastElapsedRealtimeMs = elapsedRealtimeMs,
                    lastBootCount = bootCount,
                ),
                snapshot = BehavioralSnapshot(
                    wellbeing = previousState.copy(available = false),
                    availability = MonitoringAvailability.SERVICE_UNAVAILABLE,
                    todaySelectedMinutes = previousTodayMinutes,
                    explanation = "Usage history could not be read right now.",
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                ),
            )
        }

        // 6. Cold start with zero OS events anywhere in 24h -> missing/uninitialized OS history.
        if (lastProcessed == null && !queryResult.hadAnySystemEventsInSanityWindow) {
            return EvaluationOutcome(
                nextCheckpoint = checkpoint.copy(
                    lastElapsedRealtimeMs = elapsedRealtimeMs,
                    lastBootCount = bootCount,
                    lastTrackedSelectedApps = selectedApps,
                    dailySelectedMs = previousTodayMs,
                    dailySelectedDateKey = todayKey,
                ),
                snapshot = BehavioralSnapshot(
                    wellbeing = previousState.copy(available = false),
                    availability = MonitoringAvailability.EMPTY_HISTORY,
                    todaySelectedMinutes = previousTodayMinutes,
                    explanation = "Waiting for initial Android usage history before updating Clipper.",
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                ),
            )
        }

        // 7. Handle empty selectedApps: no new penalties, allow natural recovery if previously strained.
        if (selectedApps.isEmpty()) {
            val elapsedMin = (nowMs - windowStartMs).coerceAtLeast(0L) / 60_000.0
            var rawStrain = checkpoint.rawStrain.coerceIn(0.0, 100.0)
            var awayStreak = checkpoint.awayStreakMinutes
            var continuous = checkpoint.continuousSelectedMinutes
            if (elapsedMin > 0.0) {
                val recoveryResult = applyAwayInterval(
                    rawStrain = rawStrain,
                    awayStreakMinutes = awayStreak,
                    continuousSelectedMinutes = continuous,
                    gapMinutes = elapsedMin,
                )
                rawStrain = recoveryResult.rawStrain
                awayStreak = recoveryResult.awayStreakMinutes
                continuous = recoveryResult.continuousSelectedMinutes
            }
            val roundedStrain = rawStrain.roundToInt().coerceIn(0, 100)
            val nextCheckpoint = checkpoint.copy(
                rawStrain = rawStrain,
                lastProcessedAtMs = nowMs,
                lastElapsedRealtimeMs = elapsedRealtimeMs,
                lastBootCount = bootCount,
                continuousSelectedMinutes = continuous,
                awayStreakMinutes = awayStreak,
                activeSessionPackage = null,
                activeSessionStartMs = null,
                recentOpeningTimestampsMs = emptyList(),
                lastOpeningByPackageMs = emptyMap(),
                lastTrackedSelectedApps = emptySet(),
                dailySelectedMs = previousTodayMs,
                dailySelectedDateKey = todayKey,
            )
            return EvaluationOutcome(
                nextCheckpoint = nextCheckpoint,
                snapshot = BehavioralSnapshot(
                    wellbeing = WellbeingState(strain = roundedStrain, available = true),
                    availability = MonitoringAvailability.NO_APPS_SELECTED,
                    todaySelectedMinutes = previousTodayMinutes,
                    patterns = if (rawStrain < checkpoint.rawStrain) setOf(UsagePattern.RECOVERING) else emptySet(),
                    explanation = "Select apps you want to use less to begin tracking.",
                    evaluatedAtMs = nowMs,
                    mode = Mode.LIVE,
                ),
            )
        }

        // 8. Reconstruct foreground intervals from all packages, then score selected apps chronologically.
        val reconstructed = sessionReconstructor.reconstruct(
            events = queryResult.events,
            windowStartMs = windowStartMs,
            windowEndMs = nowMs,
            priorActivePackage = checkpoint.activeSessionPackage,
            priorActiveStartMs = checkpoint.activeSessionStartMs,
            deviceRestarted = deviceRestarted,
        )

        val selectedSessions = reconstructed.sessions.filter { it.packageName in selectedApps }
        var rawStrain = checkpoint.rawStrain.coerceIn(0.0, 100.0)
        val initialStrain = rawStrain
        var continuousSelectedMin = checkpoint.continuousSelectedMinutes
        var awayStreakMin = checkpoint.awayStreakMinutes
        var lastSelectedPkg = checkpoint.lastSelectedPackage
        var lastSelectedEndedAtMs = checkpoint.lastSelectedEndedAtMs
        val recentOpenings = checkpoint.recentOpeningTimestampsMs
            .filter { it >= windowStartMs - config.repeatedWindowMs && it <= nowMs }
            .toMutableList()
        val lastOpeningByPackage = checkpoint.lastOpeningByPackageMs
            .filterKeys { it in selectedApps }
            .toMutableMap()

        val patterns = mutableSetOf<UsagePattern>()
        var cursorMs = windowStartMs
        var totalSelectedMs = 0L
        var longestContinuousSessionMin = continuousSelectedMin

        for (session in selectedSessions) {
            if (session.startMs > cursorMs) {
                val gapMin = (session.startMs - cursorMs) / 60_000.0
                val awayResult = applyAwayInterval(
                    rawStrain = rawStrain,
                    awayStreakMinutes = awayStreakMin,
                    continuousSelectedMinutes = continuousSelectedMin,
                    gapMinutes = gapMin,
                )
                rawStrain = awayResult.rawStrain
                awayStreakMin = awayResult.awayStreakMinutes
                continuousSelectedMin = awayResult.continuousSelectedMinutes
            }

            // Detect distinct new opening vs continuation across checkpoint / cooldown bounce.
            if (!session.isContinuation) {
                val prevOpeningForPkg = lastOpeningByPackage[session.packageName]
                val outsideCooldown = prevOpeningForPkg == null ||
                    (session.startMs - prevOpeningForPkg) >= config.openingCooldownMs
                if (outsideCooldown) {
                    recentOpenings.add(session.startMs)
                    recentOpenings.removeAll { it < session.startMs - config.repeatedWindowMs }
                    lastOpeningByPackage[session.packageName] = session.startMs

                    rawStrain = (rawStrain + openingPenalty(recentOpenings.size)).coerceIn(0.0, 100.0)

                    if (recentOpenings.size >= config.repeatedPatternThresholdCount) {
                        patterns.add(UsagePattern.REPEATED_OPENINGS)
                    }
                }

                // Detect rapid switching from one selected app directly to another selected app.
                if (lastSelectedPkg != null &&
                    lastSelectedPkg != session.packageName &&
                    lastSelectedEndedAtMs != null &&
                    (session.startMs - lastSelectedEndedAtMs) in 0L..config.appHoppingGapMs
                ) {
                    rawStrain = (rawStrain + config.appHoppingPenalty).coerceIn(0.0, 100.0)
                    patterns.add(UsagePattern.RAPID_APP_HOPPING)
                }
            }

            val sessionDurationMs = session.durationMs
            totalSelectedMs += sessionDurationMs
            val sessionMinutes = sessionDurationMs / 60_000.0
            if (sessionMinutes > 0.0) {
                awayStreakMin = 0.0
                rawStrain = applySelectedDuration(
                    rawStrain = rawStrain,
                    startingContinuousMin = continuousSelectedMin,
                    addedMinutes = sessionMinutes,
                )
                continuousSelectedMin += sessionMinutes
                if (continuousSelectedMin > longestContinuousSessionMin) {
                    longestContinuousSessionMin = continuousSelectedMin
                }
                if (continuousSelectedMin >= config.prolongedPatternThresholdMin) {
                    patterns.add(UsagePattern.PROLONGED_SESSION)
                }
            }

            lastSelectedPkg = session.packageName
            lastSelectedEndedAtMs = session.endMs
            cursorMs = maxOf(cursorMs, session.endMs)
        }

        // Trailing away time from last selected session up to nowMs.
        if (nowMs > cursorMs) {
            val tailGapMin = (nowMs - cursorMs) / 60_000.0
            val awayResult = applyAwayInterval(
                rawStrain = rawStrain,
                awayStreakMinutes = awayStreakMin,
                continuousSelectedMinutes = continuousSelectedMin,
                gapMinutes = tailGapMin,
            )
            rawStrain = awayResult.rawStrain
            awayStreakMin = awayResult.awayStreakMinutes
            continuousSelectedMin = awayResult.continuousSelectedMinutes
        }

        recentOpenings.removeAll { it < nowMs - config.repeatedWindowMs }
        if (recentOpenings.size >= config.repeatedPatternThresholdCount) {
            patterns.add(UsagePattern.REPEATED_OPENINGS)
        }
        if (rawStrain < initialStrain && selectedSessions.isEmpty()) {
            patterns.add(UsagePattern.RECOVERING)
        } else if (rawStrain < initialStrain && patterns.isEmpty()) {
            patterns.add(UsagePattern.RECOVERING)
        }

        val addedSelectedMinutes = (totalSelectedMs / 60_000.0).roundToInt()
        val updatedTodayMs = previousTodayMs + totalSelectedMs
        val updatedTodayMinutes = (updatedTodayMs / 60_000.0).roundToInt()
        val roundedStrain = rawStrain.roundToInt().coerceIn(0, 100)

        val endingSelectedPkg = reconstructed.endingActivePackage?.takeIf { it in selectedApps }
        val endingSelectedStart = if (endingSelectedPkg != null) reconstructed.endingActiveStartMs else null

        val nextCheckpoint = BehavioralCheckpoint(
            rawStrain = rawStrain,
            lastProcessedAtMs = nowMs,
            lastElapsedRealtimeMs = elapsedRealtimeMs,
            lastBootCount = bootCount,
            continuousSelectedMinutes = continuousSelectedMin,
            awayStreakMinutes = awayStreakMin,
            activeSessionPackage = endingSelectedPkg,
            activeSessionStartMs = endingSelectedStart,
            lastSelectedPackage = lastSelectedPkg,
            lastSelectedEndedAtMs = lastSelectedEndedAtMs,
            recentOpeningTimestampsMs = recentOpenings,
            lastOpeningByPackageMs = lastOpeningByPackage,
            lastTrackedSelectedApps = selectedApps,
            lastNotifiedAtMs = checkpoint.lastNotifiedAtMs,
            lastNotifiedMood = checkpoint.lastNotifiedMood,
            dailySelectedMs = updatedTodayMs,
            dailySelectedDateKey = todayKey,
        )

        val snapshot = BehavioralSnapshot(
            wellbeing = WellbeingState(strain = roundedStrain, available = true),
            availability = MonitoringAvailability.ACTIVE,
            selectedMinutesInWindow = addedSelectedMinutes,
            todaySelectedMinutes = updatedTodayMinutes,
            longestContinuousSessionMinutes = longestContinuousSessionMin.roundToInt(),
            recentOpeningsCount = recentOpenings.size,
            patterns = patterns,
            explanation = buildExplanation(
                availability = MonitoringAvailability.ACTIVE,
                selectedMinutes = addedSelectedMinutes,
                openingsCount = recentOpenings.size,
                patterns = patterns,
                strain = roundedStrain,
            ),
            evaluatedAtMs = nowMs,
            mode = Mode.LIVE,
        )

        return EvaluationOutcome(nextCheckpoint = nextCheckpoint, snapshot = snapshot)
    }

    private data class AwayOutcome(
        val rawStrain: Double,
        val awayStreakMinutes: Double,
        val continuousSelectedMinutes: Double,
    )

    private fun applyAwayInterval(
        rawStrain: Double,
        awayStreakMinutes: Double,
        continuousSelectedMinutes: Double,
        gapMinutes: Double,
    ): AwayOutcome {
        if (gapMinutes <= 0.0) {
            return AwayOutcome(rawStrain, awayStreakMinutes, continuousSelectedMinutes)
        }
        val newAwayStreak = awayStreakMinutes + gapMinutes
        val prevEffective = (awayStreakMinutes - config.recoverySettleMin).coerceAtLeast(0.0)
        val newEffective = (newAwayStreak - config.recoverySettleMin).coerceAtLeast(0.0)
        val recoveredMinutes = (newEffective - prevEffective).coerceAtLeast(0.0)
        val updatedStrain = (rawStrain - recoveredMinutes * config.recoveryRatePerMin).coerceIn(0.0, 100.0)
        val updatedContinuous = if (newAwayStreak >= config.continuousBreakGraceMin) {
            0.0
        } else {
            continuousSelectedMinutes
        }
        return AwayOutcome(
            rawStrain = updatedStrain,
            awayStreakMinutes = newAwayStreak,
            continuousSelectedMinutes = updatedContinuous,
        )
    }

    /**
     * Piecewise-linear integration over continuous immersion tiers so polling frequency
     * never alters total accumulated strain.
     */
    private fun applySelectedDuration(
        rawStrain: Double,
        startingContinuousMin: Double,
        addedMinutes: Double,
    ): Double {
        if (addedMinutes <= 0.0) return rawStrain
        val start = startingContinuousMin
        val end = startingContinuousMin + addedMinutes

        val tier1Span = overlap(start, end, 0.0, config.tier2ThresholdMin)
        val tier2Span = overlap(start, end, config.tier2ThresholdMin, config.tier3ThresholdMin)
        val tier3Span = overlap(start, end, config.tier3ThresholdMin, Double.POSITIVE_INFINITY)

        val delta = tier1Span * config.tier1RatePerMin +
            tier2Span * config.tier2RatePerMin +
            tier3Span * config.tier3RatePerMin

        return (rawStrain + delta).coerceIn(0.0, 100.0)
    }

    private fun openingPenalty(openingsInWindow: Int): Double {
        val extra = when {
            openingsInWindow >= config.repeatedTier2Count -> config.repeatedTier2Extra
            openingsInWindow >= config.repeatedTier1Count -> config.repeatedTier1Extra
            else -> 0.0
        }
        return config.openingBaseStrain + extra
    }

    private fun overlap(aStart: Double, aEnd: Double, bStart: Double, bEnd: Double): Double {
        val lo = maxOf(aStart, bStart)
        val hi = minOf(aEnd, bEnd)
        return (hi - lo).coerceAtLeast(0.0)
    }

    private fun isDeviceRestarted(
        lastBootCount: Int?,
        currentBootCount: Int?,
        lastElapsedMs: Long?,
        currentElapsedMs: Long?,
    ): Boolean {
        if (lastBootCount != null && currentBootCount != null && lastBootCount >= 0 && currentBootCount >= 0) {
            if (currentBootCount != lastBootCount) return true
        }
        if (lastElapsedMs != null && currentElapsedMs != null && currentElapsedMs < lastElapsedMs) {
            return true
        }
        return false
    }

    private fun buildExplanation(
        availability: MonitoringAvailability,
        selectedMinutes: Int,
        openingsCount: Int,
        patterns: Set<UsagePattern>,
        strain: Int,
    ): String = when (availability) {
        MonitoringAvailability.NO_APPS_SELECTED ->
            if (strain > 0) "No distracting apps selected; recovering naturally over time."
            else "No distracting apps selected."
        MonitoringAvailability.ACTIVE -> when {
            UsagePattern.PROLONGED_SESSION in patterns ->
                "Long continuous time in selected apps ($selectedMinutes min recently)."
            UsagePattern.REPEATED_OPENINGS in patterns ->
                "Repeated checks of selected apps ($openingsCount times in the past hour)."
            UsagePattern.RAPID_APP_HOPPING in patterns ->
                "Quick back-and-forth switching across selected apps."
            UsagePattern.RECOVERING in patterns ->
                "Time away from selected apps is helping Clipper and your paper settle."
            selectedMinutes > 0 ->
                "$selectedMinutes min in selected apps recently."
            else ->
                "Staying away from selected apps."
        }
        else -> ""
    }
}
