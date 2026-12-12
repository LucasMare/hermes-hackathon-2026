package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.WellbeingState
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

class ClipperNotificationPolicyTest {
    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-04-04T13:00:00Z").toEpochMilli()
    private val policy = ClipperNotificationPolicy(Random(7), InterventionTiming.conservative)
    private val enabled = AlertOptions(true, false, companion = false)
    private val clean = BehavioralSnapshot(WellbeingState(), MonitoringAvailability.ACTIVE)
    private val first = AlertContext(clean, now, zone, app = "selected", sessionStart = now - 4_000, passiveOverlay = true)
    private val seenFirst = BehavioralCheckpoint(firstQuestionDelivered = true)

    @Test fun pristineFirstOpeningIsEligibleAndItsOpportunityCannotRepeat() {
        val delivery = policy.evaluate(first, BehavioralCheckpoint(), enabled).message!!
        assertEquals(AlertCategory.INTENTION, delivery.category)
        assertEquals(ClipperMood.HAPPY, delivery.mood)
        val state = seenFirst.copy(alertDeliveries = listOf(delivery.at(now)))
        assertNull(policy.evaluate(first, state, enabled).message)
        assertNull(policy.evaluate(first, BehavioralCheckpoint(), enabled.copy(intentionality = false)).message)
    }

    @Test fun threeActualReconstructedOpeningsAndShortReturnsAreEligible() {
        fun event(secondsAgo: Long, resumed: Boolean) = UsageEventRecord("selected", "Activity", now - secondsAgo * 1000,
            if (resumed) UsageTransitionType.FOREGROUND_RESUMED else UsageTransitionType.FOREGROUND_PAUSED)
        val events = listOf(event(280, true), event(265, false), event(190, true), event(170, false), event(5, true))
        val data = alertEvidence(events, setOf("selected"), seenFirst, EvaluationOutcome(seenFirst, clean),
            now, zone, true, "cliperoo").copy(passiveOverlay = true)
        assertEquals(3, data.openings)
        assertEquals(AlertCategory.INTENTION, policy.evaluate(data, seenFirst, enabled).message?.category)
        assertNull(policy.evaluate(data.copy(openings = 2), seenFirst, enabled).message)
        assertNotNull(policy.evaluate(data.copy(openings = 1, gapBeforeOpening = 50_000), seenFirst, enabled).message)
        assertNotNull(policy.evaluate(data.copy(openings = 1, gapBeforeOpening = 31 * 60_000), seenFirst, enabled).message)
    }

    @Test fun fiveAndTenMinuteMilestonesUseSessionDurationAndSendOnce() {
        val gentle = policy.evaluate(first.copy(sessionStart = now - 300_000), seenFirst, enabled).message!!
        val strong = policy.evaluate(first.copy(sessionStart = now - 600_000), seenFirst, enabled).message!!
        assertTrue(gentle.lineId.startsWith("GENTLE:"))
        assertTrue(strong.lineId.startsWith("STRONG:"))
        assertEquals(AlertCategory.WELLBEING, strong.category)
        val delivered = seenFirst.copy(alertDeliveries = listOf(gentle.at(now - 31 * 60_000)))
        val sameSessionLater = first.copy(now = now + 5 * 60_000, sessionStart = now - 300_000)
        assertNull(policy.evaluate(sameSessionLater, delivered, enabled).message)
    }

    @Test fun responseSuppressesOnlyTheIntendedScope() {
        assertNull(policy.evaluate(first.copy(appQuestionUntil = mapOf("selected" to now + 1)), BehavioralCheckpoint(), enabled).message)
        assertNotNull(policy.evaluate(first.copy(appQuestionUntil = mapOf("other" to now + 1)), BehavioralCheckpoint(), enabled).message)
        assertNull(policy.evaluate(first.copy(cooldownUntil = now + 1), BehavioralCheckpoint(), enabled).message)
        val pending = PendingClipperAlert("unique", now + 1, "selected", question = true)
        val choices = listOf(ClipperChoice.SPECIFIC, ClipperChoice.BREAK, ClipperChoice.UNSURE)
        assertEquals(listOf(60, 30, 30), choices.map { it.pauseMinutes })
        choices.forEach {
            assertTrue(pending.accepts(it, "unique", now))
            assertFalse(pending.accepts(it, "stale", now))
            assertFalse(pending.accepts(it, "unique", now + 1))
        }
        assertFalse(pending.accepts(ClipperChoice.LATER, "unique", now))
    }

    @Test fun sharedBudgetCooldownAndQuietHoursSurviveCheckpointRoundTrip() {
        val delivered = List(5) { AlertDelivery(now - (it + 1) * 60_000L, AlertCategory.WELLBEING, null, "$it", "") }
        val state = CheckpointJson.decode(CheckpointJson.encode(seenFirst.copy(alertDeliveries = delivered)))
        val prompt = first.copy(openings = 3)
        assertEquals(5, state.alertDeliveries.size)
        assertEquals("Daily budget reached", policy.evaluate(prompt, state, enabled).reason)
        assertEquals("Contextual intervention cooldown", policy.evaluate(prompt,
            state.copy(alertDeliveries = delivered.take(1)), enabled).reason)
        val overnight = Instant.parse("2026-04-04T23:00:00Z").toEpochMilli()
        assertEquals("Quiet hours", policy.evaluate(prompt.copy(now = overnight), seenFirst, enabled.copy(quietNights = true)).reason)
        assertEquals("Cliperoo is visible", policy.evaluate(prompt.copy(foreground = true), seenFirst, enabled).reason)
    }

    @Test fun positiveContextNeedsActivityAndDoesNotDelayTheNextQuestion() {
        val enabled = enabled.copy(companion = true)
        val healthy = AlertContext(clean, now, zone, engaged = true, selectedLastSeen = now - 40 * 60_000)
        val companion = policy.evaluate(healthy, seenFirst, enabled).message!!
        assertTrue(companion.lineId.startsWith("POSITIVE:"))
        assertNull(policy.evaluate(healthy.copy(engaged = false), seenFirst, enabled).message)
        val state = seenFirst.copy(alertDeliveries = listOf(companion.at(now - 30_000)))
        assertEquals(AlertCategory.INTENTION, policy.evaluate(first.copy(openings = 3), state, enabled).message?.category)
        assertNull(policy.evaluate(healthy, state, enabled).message)
    }

    @Test fun rotatesLinesBeforeRepeatingAndPreservesEscalation() {
        val history = mutableListOf<AlertDelivery>()
        repeat(ClipperDialogue.lines(Dialogue.CASUAL).size) {
            history.add(policy.message(Dialogue.CASUAL, ClipperMood.HAPPY, AlertCategory.COMPANION,
                history = history).at(now + it))
        }
        assertEquals(history.size, history.map { it.lineId }.distinct().size)
        val tired = first.copy(snapshot = clean.copy(wellbeing = WellbeingState(76)), worsening = true, selectedLastSeen = now)
        assertEquals(ClipperMood.EXHAUSTED, policy.evaluate(tired, seenFirst, enabled).message?.mood)
    }

    @Test fun livingClipperRequiresOverlayAndSharesThePresentationCooldown() {
        val enabled = enabled.copy(companion = true)
        val policy = ClipperNotificationPolicy(Random(7), InterventionTiming.presentation)
        val foregroundContext = first.copy(sessionStart = now - 7_000)
        assertNull(policy.evaluate(first, BehavioralCheckpoint(), enabled).message)
        assertNull(policy.evaluate(foregroundContext.copy(passiveOverlay = false), BehavioralCheckpoint(), enabled).message)
        assertNull(policy.evaluate(foregroundContext.copy(interactive = false), BehavioralCheckpoint(), enabled).message)
        val question = policy.evaluate(foregroundContext, BehavioralCheckpoint(), enabled).message!!
        assertEquals(AlertCategory.INTENTION, question.category)
        assertTrue(question.overlayOnly)

        val companion = policy.evaluate(foregroundContext, seenFirst, enabled).message!!
        assertEquals(AlertCategory.COMPANION, companion.category)
        assertEquals("selected", companion.app)
        assertTrue(companion.overlayOnly)
        assertNull(policy.evaluate(foregroundContext.copy(passiveOverlay = false), seenFirst, enabled).message)
        val delivered = seenFirst.copy(alertDeliveries = listOf(companion.at(now - 5_000)))
        assertNull(policy.evaluate(foregroundContext, delivered, enabled).message)
        assertNull(policy.evaluate(foregroundContext.copy(openings = 3), delivered, enabled).message)
    }

    @Test fun invalidFutureDeliveriesCannotConsumeTodayOrBlockTheOpening() {
        val policy = ClipperNotificationPolicy(Random(7), InterventionTiming.presentation)
        val question = first.copy(sessionStart = now - 7_000)
        val corrupted = BehavioralCheckpoint(lastNotifiedAtMs = now + 1,
            alertDeliveries = List(16) {
                AlertDelivery(now + it + 1, AlertCategory.INTENTION, "selected", "invalid-$it", "")
            })
        assertEquals(InterventionCooldowns(0, 0, 0), cooldowns(question, corrupted, InterventionTiming.presentation))
        assertEquals(AlertCategory.INTENTION, policy.evaluate(question, corrupted, enabled).message?.category)
    }

    @Test fun sameBootCooldownSurvivesAWallClockChangeAndFallsBackAcrossReboot() {
        val delivery = AlertDelivery(now, AlertCategory.INTENTION, "selected", "prior", "", elapsed = 50_000, boot = 5)
        val state = BehavioralCheckpoint(alertDeliveries = listOf(delivery))
        val moved = now - 60 * MINUTE_MS
        val restored = CheckpointJson.decode(CheckpointJson.encode(state))
        val sameBoot = restored.validAlertHistory(moved, 55_000, 5)
        assertEquals(moved - 5_000, sameBoot.alertDeliveries.single().at)
        assertEquals(115_000L, cooldowns(first.copy(now = moved), sameBoot, InterventionTiming.presentation).global)
        assertTrue(restored.validAlertHistory(moved, 55_000, 6).alertDeliveries.isEmpty())
        assertEquals(delivery, restored.validAlertHistory(now + 1, 200, 6).alertDeliveries.single())
    }

    @Test fun aMoodEscalationCannotStealAFirstOpeningQuestion() {
        val policy = ClipperNotificationPolicy(Random(7), InterventionTiming.presentation)
        val opening = first.copy(sessionStart = now - 6_000, worsening = true, selectedLastSeen = now,
            snapshot = clean.copy(wellbeing = WellbeingState(76)))
        assertNull(policy.evaluate(opening, BehavioralCheckpoint(), enabled).message)
        val eligible = opening.copy(now = now + 1_000)
        assertEquals(AlertCategory.INTENTION, policy.evaluate(eligible, BehavioralCheckpoint(), enabled).message?.category)
    }

    @Test fun presentationMilestonesAndSeparateBudgets() {
        val policy = ClipperNotificationPolicy(Random(4), InterventionTiming.presentation)
        val gentle = first.copy(sessionStart = now - 2 * MINUTE_MS)
        val firstReminder = policy.evaluate(gentle, seenFirst, enabled).message!!
        val later = gentle.copy(now = now + 3 * MINUTE_MS)
        val state = seenFirst.copy(alertDeliveries = listOf(firstReminder.at(now)))
        assertNull(policy.evaluate(gentle, state, enabled).message)
        assertTrue(policy.evaluate(later, state, enabled).message!!.lineId.startsWith("STRONG:"))
        val contextual = List(12) {
            AlertDelivery(now - (10 + it) * MINUTE_MS, AlertCategory.WELLBEING, null, "$it", "")
        }
        val spent = state.copy(alertDeliveries = contextual)
        assertEquals("Daily contextual budget reached", policy.evaluate(gentle, spent, enabled).reason)
        val outside = AlertContext(clean, now, zone, engaged = true)
        assertEquals(AlertCategory.COMPANION,
            policy.evaluate(outside, spent, enabled.copy(companion = true)).message?.category)
    }

    @Test fun presentationAppAndCompanionCooldownsKeepTheirOwnLimits() {
        val policy = ClipperNotificationPolicy(Random(1), InterventionTiming.presentation)
        val returned = first.copy(sessionStart = now - 7_000, openings = 3)
        val oldQuestion = AlertDelivery(now - 4 * MINUTE_MS, AlertCategory.INTENTION, "selected", "old-opening", "")
        val state = seenFirst.copy(alertDeliveries = listOf(oldQuestion))
        assertEquals("Question cooldown for this app", policy.evaluate(returned, state, enabled).reason)
        assertEquals(AlertCategory.INTENTION,
            policy.evaluate(returned.copy(app = "another"), state, enabled).message?.category)
        val atFiveMinutes = returned.copy(now = now + MINUTE_MS, sessionStart = now + MINUTE_MS - 7_000)
        assertEquals(AlertCategory.INTENTION, policy.evaluate(atFiveMinutes, state, enabled).message?.category)

        val engaged = AlertContext(clean, now, zone, engaged = true)
        val companion = AlertDelivery(now - 9 * MINUTE_MS, AlertCategory.COMPANION, null, "older-dialogue", "")
        val companionOptions = enabled.copy(companion = true)
        assertEquals("Companion notification cooldown", policy.evaluate(engaged,
            seenFirst.copy(alertDeliveries = listOf(companion)), companionOptions).reason)
        val four = List(4) { companion.copy(at = now - (20 + it * 15) * MINUTE_MS, opportunity = "previous:$it") }
        assertEquals("Daily companion allowance or contextual reserve reached", policy.evaluate(engaged,
            seenFirst.copy(alertDeliveries = four), companionOptions).reason)
    }

    private fun ClipperNotificationMessage.at(time: Long) = AlertDelivery(time, category, app, opportunity, lineId)
}
