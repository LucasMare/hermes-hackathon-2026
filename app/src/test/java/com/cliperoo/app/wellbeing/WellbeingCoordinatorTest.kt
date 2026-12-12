package com.cliperoo.app.wellbeing

import android.content.Intent
import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.WellbeingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.ZoneId

class WellbeingCoordinatorTest {

    private class FakeUsageAccessChecker(
        var status: UsageAccessStatus = UsageAccessStatus.GRANTED,
    ) : UsageAccessChecker {
        override fun checkUsageAccess(): UsageAccessStatus = status
        override fun createUsageAccessSettingsIntent(): Intent =
            error("Not invoked in JVM coordinator unit tests")
        override fun isNotificationPermissionGranted(): Boolean = true
        override fun createNotificationSettingsIntent(): Intent =
            error("Not invoked in JVM coordinator unit tests")
    }

    private class FakeUsageEventSource : UsageEventSource {
        var events: List<UsageEventRecord> = emptyList()
        var sanityHasEvents: Boolean = true
        var queryFailed: Boolean = false

        override fun queryEvents(
            startMs: Long,
            endMs: Long,
            sanityLookbackStartMs: Long,
        ): UsageQueryResult = UsageQueryResult(
            events = events.filter { it.timestampMs in startMs..endMs },
            hadAnyEventsInWindow = events.any { it.timestampMs in startMs..endMs },
            hadAnySystemEventsInSanityWindow = sanityHasEvents,
            queryFailed = queryFailed,
        )
    }

    private class FakeClockProvider(
        var nowMs: Long,
        var elapsedMs: Long = 50_000L,
        var boot: Int = 1,
    ) : SystemClockProvider {
        override fun currentTimeMillis(): Long = nowMs
        override fun elapsedRealtimeMillis(): Long = elapsedMs
        override fun bootCount(): Int = boot
        override fun zoneId(): ZoneId = ZoneId.of("UTC")

        fun advanceMinutes(minutes: Long) {
            val delta = minutes * 60_000L
            nowMs += delta
            elapsedMs += delta
        }
    }

    private class RecordingNotifier : ClipperNotifier {
        val sent = mutableListOf<ClipperNotificationMessage>()
        override fun notify(message: ClipperNotificationMessage): Boolean {
            sent.add(message)
            return true
        }
    }

    private val t0 = 1_700_000_000_000L
    private val selected = setOf("com.instagram.android")

    @Test fun manualTestSurvivesProcessRestartAndPausesBothEvaluationPaths() {
        val store = InMemoryCheckpointStore(BehavioralCheckpoint(rawStrain = 12.0))
        val clock = FakeClockProvider(t0)
        val notifier = RecordingNotifier()
        fun coordinator(debug: Boolean) = WellbeingCoordinator(
            FakeUsageAccessChecker(UsageAccessStatus.DENIED), FakeUsageEventSource(), store,
            clock, notifier = notifier, allowManualTest = debug
        )
        coordinator(true).setManualTest(140)
        val rebuilt = coordinator(true)
        assertEquals(100, rebuilt.evaluateBlocking(selected, WellbeingState(), false, true).wellbeing.strain)
        assertTrue(notifier.sent.isEmpty())
        assertFalse(coordinator(false).evaluateBlocking(selected, WellbeingState()).wellbeing.available)
        rebuilt.setManualTest(null)
        assertEquals(null, store.load().manualTestStrain)
        assertEquals(12.0, store.load().rawStrain, 0.0)
        assertFalse(rebuilt.evaluateBlocking(selected, WellbeingState()).wellbeing.available)
    }

    @Test
    fun missingPermissionMarksUnavailableWithoutFalsePenalty() {
        val access = FakeUsageAccessChecker(UsageAccessStatus.DENIED)
        val store = InMemoryCheckpointStore()
        val clock = FakeClockProvider(t0)
        val coordinator = WellbeingCoordinator(
            usageAccessChecker = access,
            eventSource = FakeUsageEventSource(),
            checkpointStore = store,
            clockProvider = clock,
        )

        val snap = coordinator.evaluateBlocking(
            selectedApps = selected,
            previous = WellbeingState(strain = 12, available = true),
        )
        assertFalse(snap.wellbeing.available)
        assertEquals(MonitoringAvailability.PERMISSION_MISSING, snap.availability)
        assertEquals(12, snap.wellbeing.strain)
        assertEquals(selected, store.load().lastTrackedSelectedApps)
    }

    @Test
    fun appRestartPersistsStateAndRecoversNaturallyWhileCliperooWasClosed() {
        val store = InMemoryCheckpointStore()
        val access = FakeUsageAccessChecker(UsageAccessStatus.GRANTED)
        val source = FakeUsageEventSource()
        val clock = FakeClockProvider(t0)

        // Session 1: Cliperoo establishes baseline when opened.
        val coordinator1 = WellbeingCoordinator(access, source, store, clock)
        val baseline = coordinator1.evaluateBlocking(selected, WellbeingState())
        assertTrue(baseline.wellbeing.available)
        assertEquals(0, baseline.wellbeing.strain)

        // User closes Cliperoo and uses Instagram for 35 minutes.
        source.events = listOf(
            UsageEventRecord("com.instagram.android", "Main", t0 + 60_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "Main", t0 + 36 * 60_000L, UsageTransitionType.FOREGROUND_PAUSED),
        )
        clock.advanceMinutes(38)

        // Session 2 (fresh coordinator simulating app restart): picks up usage cleanly.
        val coordinator2 = WellbeingCoordinator(access, source, store, clock)
        val afterBinge = coordinator2.evaluateBlocking(selected, baseline.wellbeing)
        assertTrue(afterBinge.wellbeing.available)
        assertTrue(afterBinge.wellbeing.strain >= 50)
        assertEquals(ClipperMood.FRUSTRATED, afterBinge.wellbeing.mood)

        // User stays off Instagram for 2.5 hours with Cliperoo closed, then restarts Cliperoo.
        clock.advanceMinutes(150)
        val coordinator3 = WellbeingCoordinator(access, source, store, clock)
        val recovered = coordinator3.evaluateBlocking(selected, afterBinge.wellbeing)
        assertTrue(recovered.wellbeing.available)
        assertEquals(ClipperMood.HAPPY, recovered.wellbeing.mood)
        assertEquals(0, recovered.wellbeing.strain)
    }

    @Test fun firstActualOpeningNotifiesBeforeMoodChangesAndSurvivesCoordinatorRestart() {
        val store = InMemoryCheckpointStore()
        val access = FakeUsageAccessChecker()
        val source = FakeUsageEventSource()
        val clock = FakeClockProvider(t0)
        val notifier = RecordingNotifier()
        fun coordinator() = WellbeingCoordinator(access, source, store, clock, notifier = notifier,
            alertContext = { it.copy(passiveOverlay = true) })
        coordinator().evaluateBlocking(selected, WellbeingState())
        source.events = listOf(UsageEventRecord(selected.single(), "Main", t0 + 1_000,
            UsageTransitionType.FOREGROUND_RESUMED))
        clock.nowMs += 8_000
        clock.elapsedMs += 8_000
        val opened = coordinator().evaluateBlocking(selected, WellbeingState(), false, true)
        assertEquals(ClipperMood.HAPPY, opened.wellbeing.mood)
        assertEquals(AlertCategory.INTENTION, notifier.sent.single().category)
        val persisted = CheckpointJson.decode(CheckpointJson.encode(store.load()))
        assertTrue(persisted.firstQuestionDelivered)
        store.save(persisted)
        clock.nowMs += 5_000
        clock.elapsedMs += 5_000
        coordinator().evaluateBlocking(selected, opened.wellbeing, false, true)
        assertEquals(1, notifier.sent.size)
    }

    @Test fun failedOverlayDeliveryDoesNotConsumeTheOpportunity() {
        val store = InMemoryCheckpointStore()
        val source = FakeUsageEventSource()
        val clock = FakeClockProvider(t0)
        var delivered = false
        val coordinator = WellbeingCoordinator(FakeUsageAccessChecker(), source, store, clock,
            notifier = object : ClipperNotifier {
                override fun notify(message: ClipperNotificationMessage) = delivered
            }, alertContext = { it.copy(passiveOverlay = true) })
        coordinator.evaluateBlocking(selected, WellbeingState())
        source.events = listOf(UsageEventRecord(selected.single(), "Main", t0 + 1_000,
            UsageTransitionType.FOREGROUND_RESUMED))
        clock.nowMs += 8_000
        clock.elapsedMs += 8_000
        assertEquals(DELIVERY_UNAVAILABLE,
            coordinator.evaluateBlocking(selected, WellbeingState(), false, true).intervention)
        assertTrue(store.load().alertDeliveries.isEmpty())
        assertFalse(store.load().firstQuestionDelivered)
        delivered = true
        clock.nowMs += 1_000
        clock.elapsedMs += 1_000
        coordinator.evaluateBlocking(selected, WellbeingState(), false, true)
        assertEquals(AlertCategory.INTENTION, store.load().alertDeliveries.single().category)
        assertTrue(store.load().firstQuestionDelivered)
    }

    @Test
    fun backgroundEvaluationSendsRateLimitedNotificationsAcrossMoodEscalation() {
        val store = InMemoryCheckpointStore()
        val access = FakeUsageAccessChecker(UsageAccessStatus.GRANTED)
        val source = FakeUsageEventSource()
        val clock = FakeClockProvider(t0)
        val notifier = RecordingNotifier()
        val coordinator = WellbeingCoordinator(
            usageAccessChecker = access,
            eventSource = source,
            checkpointStore = store,
            clockProvider = clock,
            notifier = notifier,
            notificationPolicy = ClipperNotificationPolicy(timing = InterventionTiming.conservative),
        )

        // Cold baseline.
        coordinator.evaluateBlocking(selected, WellbeingState(), isAppInForeground = false, notifyIfEligible = true)
        assertTrue(notifier.sent.isEmpty())

        // 25 min in Instagram -> RESTLESS -> 1 notification sent.
        source.events = listOf(
            UsageEventRecord("com.instagram.android", "Main", t0 + 60_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "Main", t0 + 26 * 60_000L, UsageTransitionType.FOREGROUND_PAUSED),
        )
        clock.advanceMinutes(27)
        val s1 = coordinator.evaluateBlocking(selected, WellbeingState(), isAppInForeground = false, notifyIfEligible = true)
        assertEquals(ClipperMood.RESTLESS, s1.wellbeing.mood)
        assertEquals(1, notifier.sent.size)
        assertEquals(ClipperMood.RESTLESS, notifier.sent[0].mood)

        // Escalates to EXHAUSTED only 25 min later -> blocked by 30 min contextual cooldown.
        source.events = source.events + listOf(
            UsageEventRecord("com.instagram.android", "Main", clock.nowMs, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "Main", clock.nowMs + 25 * 60_000L, UsageTransitionType.FOREGROUND_PAUSED),
        )
        clock.advanceMinutes(26)
        val s2 = coordinator.evaluateBlocking(selected, s1.wellbeing, isAppInForeground = false, notifyIfEligible = true)
        assertEquals(ClipperMood.EXHAUSTED, s2.wellbeing.mood)
        assertEquals(1, notifier.sent.size)
    }
}
