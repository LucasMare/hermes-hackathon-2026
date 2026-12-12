package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.WellbeingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId
import kotlin.math.roundToInt

class DigitalStrainEngineTest {

    private val engine = DigitalStrainEngine()
    private val selected = setOf("com.instagram.android", "com.zhiliaoapp.musically")
    private val baseMs = 1_700_000_000_000L
    private val utc = ZoneId.of("UTC")

    private fun min(m: Long) = m * 60_000L

    private fun eval(
        checkpoint: BehavioralCheckpoint,
        nowMs: Long,
        events: List<UsageEventRecord>,
        selectedApps: Set<String> = selected,
        previousState: WellbeingState = WellbeingState(),
        elapsedRealtimeMs: Long? = 100_000L + (nowMs - baseMs).coerceAtLeast(0L),
        bootCount: Int? = 1,
        hadSanityEvents: Boolean = true,
        queryFailed: Boolean = false,
        zoneId: ZoneId = utc,
    ): EvaluationOutcome = engine.evaluate(
        selectedApps = selectedApps,
        previousState = previousState,
        checkpoint = checkpoint,
        nowMs = nowMs,
        elapsedRealtimeMs = elapsedRealtimeMs,
        bootCount = bootCount,
        zoneId = zoneId,
    ) { _, _, _ ->
        UsageQueryResult(
            events = events,
            hadAnyEventsInWindow = events.isNotEmpty(),
            hadAnySystemEventsInSanityWindow = hadSanityEvents,
            queryFailed = queryFailed,
        )
    }

    @Test
    fun gradualTransitionAcrossAllFourMoodsAndPaperDegradation() {
        val cp0 = BehavioralCheckpoint(
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )

        // 5 minutes -> HAPPY
        val r1 = eval(
            cp0,
            baseMs + min(5),
            listOf(
                UsageEventRecord("com.instagram.android", "Main", baseMs, UsageTransitionType.FOREGROUND_RESUMED),
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(5), UsageTransitionType.FOREGROUND_PAUSED),
            ),
        )
        assertTrue(r1.snapshot.wellbeing.available)
        assertEquals(ClipperMood.HAPPY, r1.snapshot.wellbeing.mood)
        assertTrue(r1.snapshot.wellbeing.strain in 1..24)

        // Continue another 20 min uninterrupted -> crosses into RESTLESS
        val r2 = eval(
            r1.nextCheckpoint,
            baseMs + min(25),
            listOf(
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(5), UsageTransitionType.FOREGROUND_RESUMED),
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(25), UsageTransitionType.FOREGROUND_PAUSED),
            ),
        )
        assertEquals(ClipperMood.RESTLESS, r2.snapshot.wellbeing.mood)
        assertTrue(r2.snapshot.wellbeing.condition in 51..75)

        // Continue 15 more min -> FRUSTRATED
        val r3 = eval(
            r2.nextCheckpoint,
            baseMs + min(40),
            listOf(
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(25), UsageTransitionType.FOREGROUND_RESUMED),
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(40), UsageTransitionType.FOREGROUND_PAUSED),
            ),
        )
        assertEquals(ClipperMood.FRUSTRATED, r3.snapshot.wellbeing.mood)
        assertTrue(UsagePattern.PROLONGED_SESSION in r3.snapshot.patterns)

        // Continue 20 more min -> EXHAUSTED
        val r4 = eval(
            r3.nextCheckpoint,
            baseMs + min(60),
            listOf(
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(40), UsageTransitionType.FOREGROUND_RESUMED),
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(60), UsageTransitionType.FOREGROUND_PAUSED),
            ),
        )
        assertEquals(ClipperMood.EXHAUSTED, r4.snapshot.wellbeing.mood)
        assertTrue(r4.snapshot.wellbeing.strain <= 100)
        assertEquals(100 - r4.snapshot.wellbeing.strain, r4.snapshot.wellbeing.condition)
    }

    @Test
    fun unselectedAppsDoNotIncreaseStrain() {
        val cp0 = BehavioralCheckpoint(
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )
        val events = listOf(
            UsageEventRecord("com.google.android.apps.messaging", "Chat", baseMs, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.google.android.apps.messaging", "Chat", baseMs + min(120), UsageTransitionType.FOREGROUND_PAUSED),
        )

        val outcome = eval(cp0, baseMs + min(120), events)
        assertTrue(outcome.snapshot.wellbeing.available)
        assertEquals(0, outcome.snapshot.wellbeing.strain)
        assertEquals(ClipperMood.HAPPY, outcome.snapshot.wellbeing.mood)
        assertEquals(0, outcome.snapshot.todaySelectedMinutes)
    }

    @Test
    fun intentionalBriefChecksRemainHappyWhileRepeatedOpeningsRaiseStrain() {
        val cp0 = BehavioralCheckpoint(
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )

        // Two intentional 2-minute checks spaced 25 minutes apart stay HAPPY.
        val gentleEvents = listOf(
            UsageEventRecord("com.instagram.android", "Main", baseMs + min(1), UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.android.launcher", "Home", baseMs + min(3), UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "Main", baseMs + min(28), UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.android.launcher", "Home", baseMs + min(30), UsageTransitionType.FOREGROUND_RESUMED),
        )
        val gentle = eval(cp0, baseMs + min(35), gentleEvents)
        assertEquals(ClipperMood.HAPPY, gentle.snapshot.wellbeing.mood)
        assertTrue(gentle.snapshot.wellbeing.strain < 15)

        // 8 brief 1-minute openings spaced 6 minutes apart -> high fragmentation raises strain to RESTLESS.
        val events = mutableListOf<UsageEventRecord>()
        for (i in 0 until 8) {
            val start = baseMs + min(i * 6L)
            val end = start + min(1)
            events.add(UsageEventRecord("com.instagram.android", "Main", start, UsageTransitionType.FOREGROUND_RESUMED))
            events.add(UsageEventRecord("com.android.launcher", "Home", end, UsageTransitionType.FOREGROUND_RESUMED))
        }

        val outcome = eval(cp0, baseMs + min(50), events)
        assertTrue(UsagePattern.REPEATED_OPENINGS in outcome.snapshot.patterns)
        assertTrue(outcome.snapshot.wellbeing.strain >= 25)
    }

    @Test
    fun rapidAppHoppingAcrossSelectedAppsDetected() {
        val cp0 = BehavioralCheckpoint(
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )
        val events = listOf(
            UsageEventRecord("com.instagram.android", "Main", baseMs + min(1), UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "Main", baseMs + min(4), UsageTransitionType.FOREGROUND_PAUSED),
            UsageEventRecord("com.zhiliaoapp.musically", "Main", baseMs + min(4) + 15_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.zhiliaoapp.musically", "Main", baseMs + min(8), UsageTransitionType.FOREGROUND_PAUSED),
        )

        val outcome = eval(cp0, baseMs + min(9), events)
        assertTrue(UsagePattern.RAPID_APP_HOPPING in outcome.snapshot.patterns)
    }

    @Test
    fun recoveryWorksWithElapsedTimeAwayAndRespectsSettleGrace() {
        val strainedCp = BehavioralCheckpoint(
            rawStrain = 60.0,
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )

        // 1.5 minutes away (< 2 min settle grace) -> no recovery yet.
        val rShort = eval(strainedCp, baseMs + 90_000L, emptyList())
        assertEquals(60, rShort.snapshot.wellbeing.strain)

        // 60 more minutes away -> settles and recovers substantially.
        val rHour = eval(rShort.nextCheckpoint, baseMs + 90_000L + min(60), emptyList())
        assertTrue(rHour.snapshot.wellbeing.strain < 35)
        assertTrue(UsagePattern.RECOVERING in rHour.snapshot.patterns)

        // Another 2 hours away -> returns all the way to HAPPY (0).
        val rFull = eval(rHour.nextCheckpoint, baseMs + 90_000L + min(180), emptyList())
        assertEquals(0, rFull.snapshot.wellbeing.strain)
        assertEquals(ClipperMood.HAPPY, rFull.snapshot.wellbeing.mood)
    }

    @Test
    fun repeatedRefreshAtSameTimestampIsIdempotentAndPollingFrequencyInvariant() {
        val cp0 = BehavioralCheckpoint(
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )
        val fullSessionEvents = listOf(
            UsageEventRecord("com.instagram.android", "Main", baseMs, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "Main", baseMs + min(25), UsageTransitionType.FOREGROUND_PAUSED),
        )

        // Batch evaluation once at +25 min.
        val batch = eval(cp0, baseMs + min(25), fullSessionEvents)

        // Repeated refresh at exact same timestamp (+25 min).
        val repeated = eval(batch.nextCheckpoint, baseMs + min(25), fullSessionEvents)
        assertEquals(batch.snapshot.wellbeing.strain, repeated.snapshot.wellbeing.strain)
        assertEquals(batch.nextCheckpoint.rawStrain, repeated.nextCheckpoint.rawStrain, 1e-6)

        // Incremental 5-minute polling across the exact same 25-minute continuous session.
        var stepCp = cp0
        for (step in 1..5) {
            val stepEnd = baseMs + min(step * 5L)
            val r = eval(stepCp, stepEnd, fullSessionEvents)
            stepCp = r.nextCheckpoint
        }
        assertEquals(batch.nextCheckpoint.rawStrain, stepCp.rawStrain, 1e-6)
        assertEquals(batch.snapshot.wellbeing.strain, stepCp.rawStrain.roundToInt().coerceIn(0, 100))
    }

    @Test
    fun coldStartWithEmptyOsHistoryMarksUnavailableWithoutFalsePenalty() {
        val outcome = eval(
            checkpoint = BehavioralCheckpoint(),
            nowMs = baseMs,
            events = emptyList(),
            previousState = WellbeingState(strain = 0, available = true),
            hadSanityEvents = false,
        )
        assertFalse(outcome.snapshot.wellbeing.available)
        assertEquals(MonitoringAvailability.EMPTY_HISTORY, outcome.snapshot.availability)
        assertEquals(0, outcome.snapshot.wellbeing.strain)
        assertEquals(null, outcome.nextCheckpoint.lastProcessedAtMs)
    }

    @Test
    fun clockRegressionAndManualForwardSkewDoNotFabricateRecovery() {
        val cp = BehavioralCheckpoint(
            rawStrain = 55.0,
            lastProcessedAtMs = baseMs + min(60),
            lastElapsedRealtimeMs = 500_000L,
            lastBootCount = 1,
        )

        // Backwards wall clock jump.
        val regressed = eval(
            checkpoint = cp,
            nowMs = baseMs + min(30),
            events = emptyList(),
            previousState = WellbeingState(strain = 55, available = true),
            elapsedRealtimeMs = 560_000L,
            bootCount = 1,
        )
        assertFalse(regressed.snapshot.wellbeing.available)
        assertEquals(MonitoringAvailability.CLOCK_SKEW, regressed.snapshot.availability)
        assertEquals(55, regressed.snapshot.wellbeing.strain)

        // Manual +4h forward clock jump on same boot while elapsedRealtime only grew by 1 minute.
        val jumpedForward = eval(
            checkpoint = cp,
            nowMs = baseMs + min(300),
            events = emptyList(),
            previousState = WellbeingState(strain = 55, available = true),
            elapsedRealtimeMs = 560_000L,
            bootCount = 1,
        )
        assertFalse(jumpedForward.snapshot.wellbeing.available)
        assertEquals(MonitoringAvailability.CLOCK_SKEW, jumpedForward.snapshot.availability)
        assertEquals(55.0, jumpedForward.nextCheckpoint.rawStrain, 1e-6)
    }

    @Test
    fun historyGapBeyond48HoursMarksGapWithoutGuessing() {
        val cp = BehavioralCheckpoint(
            rawStrain = 40.0,
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )
        val sixtyHoursLater = baseMs + 60L * 60L * 60_000L

        val outcome = eval(
            checkpoint = cp,
            nowMs = sixtyHoursLater,
            events = emptyList(),
            previousState = WellbeingState(strain = 40, available = true),
            elapsedRealtimeMs = 200_000L,
            bootCount = 2,
        )
        assertFalse(outcome.snapshot.wellbeing.available)
        assertEquals(MonitoringAvailability.HISTORY_GAP, outcome.snapshot.availability)
        assertEquals(40.0, outcome.nextCheckpoint.rawStrain, 1e-6)
    }

    @Test
    fun deviceRestartAllowsGenuineElapsedRecoveryWithoutCountingPreRebootOpenApp() {
        val cp = BehavioralCheckpoint(
            rawStrain = 50.0,
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 900_000L,
            lastBootCount = 1,
            activeSessionPackage = "com.instagram.android",
            activeSessionStartMs = baseMs - min(5),
        )
        val twoHoursLater = baseMs + min(120)

        // Device restarted (bootCount = 2, elapsedRealtime reset to 30_000ms), 2h elapsed away.
        val outcome = eval(
            checkpoint = cp,
            nowMs = twoHoursLater,
            events = listOf(
                UsageEventRecord("android", null, baseMs + min(118), UsageTransitionType.DEVICE_STARTUP),
            ),
            elapsedRealtimeMs = 30_000L,
            bootCount = 2,
        )
        assertTrue(outcome.snapshot.wellbeing.available)
        assertTrue(outcome.snapshot.wellbeing.strain < 10)
        assertEquals(ClipperMood.HAPPY, outcome.snapshot.wellbeing.mood)
    }

    @Test
    fun timezoneChangeDoesNotBreakSessionOrRecoveryCalculation() {
        val cp = BehavioralCheckpoint(
            rawStrain = 10.0,
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )
        val events = listOf(
            UsageEventRecord("com.instagram.android", "Main", baseMs + min(1), UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "Main", baseMs + min(11), UsageTransitionType.FOREGROUND_PAUSED),
        )
        val nyc = ZoneId.of("America/New_York")
        val tokyo = ZoneId.of("Asia/Tokyo")

        val outNyc = eval(cp, baseMs + min(15), events, zoneId = nyc)
        val outTokyo = eval(cp, baseMs + min(15), events, zoneId = tokyo)

        assertEquals(outNyc.nextCheckpoint.rawStrain, outTokyo.nextCheckpoint.rawStrain, 1e-6)
        assertEquals(outNyc.snapshot.wellbeing.strain, outTokyo.snapshot.wellbeing.strain)
    }

    @Test
    fun emptySelectedAppsAllowsPriorStrainToRecoverNaturally() {
        val cp = BehavioralCheckpoint(
            rawStrain = 30.0,
            lastProcessedAtMs = baseMs,
            lastElapsedRealtimeMs = 100_000L,
            lastBootCount = 1,
        )
        val outcome = eval(
            checkpoint = cp,
            nowMs = baseMs + min(40),
            events = emptyList(),
            selectedApps = emptySet(),
        )
        assertEquals(MonitoringAvailability.NO_APPS_SELECTED, outcome.snapshot.availability)
        assertTrue(outcome.snapshot.wellbeing.available)
        assertTrue(outcome.snapshot.wellbeing.strain < 15)
    }

    @Test
    fun simulatedScenarioProducesLabeledDemoOutput() {
        val scenario = SimulatedWellbeingScenario(engine)
        val snapshot = scenario.evaluateScriptedScenario(
            selectedApps = selected,
            events = listOf(
                UsageEventRecord("com.instagram.android", "Main", baseMs, UsageTransitionType.FOREGROUND_RESUMED),
                UsageEventRecord("com.instagram.android", "Main", baseMs + min(30), UsageTransitionType.FOREGROUND_PAUSED),
            ),
            windowStartMs = baseMs,
            windowEndMs = baseMs + min(30),
        )
        assertEquals(Mode.DEMO, snapshot.mode)
        assertEquals(MonitoringAvailability.SIMULATED, snapshot.availability)
        assertTrue(snapshot.wellbeing.strain >= 25)
    }
}
