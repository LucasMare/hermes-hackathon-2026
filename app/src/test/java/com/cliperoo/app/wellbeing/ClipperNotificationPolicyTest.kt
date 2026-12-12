package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.WellbeingState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ClipperNotificationPolicyTest {

    private val policy = ClipperNotificationPolicy(minCooldownMs = 120 * 60_000L)
    private val now = 1_700_000_000_000L

    private fun snapshot(
        strain: Int,
        availability: MonitoringAvailability = MonitoringAvailability.ACTIVE,
        patterns: Set<UsagePattern> = emptySet(),
    ) = BehavioralSnapshot(
        wellbeing = WellbeingState(strain = strain, available = availability == MonitoringAvailability.ACTIVE),
        availability = availability,
        patterns = patterns,
        evaluatedAtMs = now,
    )

    @Test fun applicationCooldownCanSuppressAfterGlobalCooldownEnds() {
        val threeHours = now + 3 * 60 * 60_000
        assertEquals("Selected app cooldown active",
            policy.suppression(snapshot(60), null, now, threeHours, false, now))
        assertNotNull(policy.evaluate(snapshot(60), null, now, threeHours, false))
        assertNotNull(policy.evaluate(snapshot(60), null, now,
            now + ClipperNotificationPolicy.APP_COOLDOWN_MS, false, now))
    }

    @Test
    fun suppressesNotificationsWhenHappyOrForegroundOrUnavailable() {
        assertNull(policy.evaluate(snapshot(10), null, null, now, isAppInForeground = false))
        assertNull(policy.evaluate(snapshot(60), null, null, now, isAppInForeground = true))
        assertNull(policy.evaluate(snapshot(60, MonitoringAvailability.PERMISSION_MISSING), null, null, now, false))
    }

    @Test
    fun emitsOnEscalationAndRespectsCooldownAndSameTierSuppression() {
        val restless = policy.evaluate(
            snapshot(30, patterns = setOf(UsagePattern.REPEATED_OPENINGS)),
            previousNotifiedMood = null,
            lastNotifiedAtMs = null,
            nowMs = now,
            isAppInForeground = false,
        )
        assertNotNull(restless)
        assertEquals(ClipperMood.RESTLESS, restless?.mood)

        // Inside 2h cooldown -> suppressed even if EXHAUSTED.
        assertNull(
            policy.evaluate(
                snapshot(85),
                previousNotifiedMood = ClipperMood.RESTLESS,
                lastNotifiedAtMs = now,
                nowMs = now + 30 * 60_000L,
                isAppInForeground = false,
            ),
        )

        // Past cooldown, same RESTLESS tier -> suppressed until recovery or further escalation.
        assertNull(
            policy.evaluate(
                snapshot(35),
                previousNotifiedMood = ClipperMood.RESTLESS,
                lastNotifiedAtMs = now,
                nowMs = now + 180 * 60_000L,
                isAppInForeground = false,
            ),
        )

        // Past cooldown, escalated to FRUSTRATED -> allowed.
        val frustrated = policy.evaluate(
            snapshot(60),
            previousNotifiedMood = ClipperMood.RESTLESS,
            lastNotifiedAtMs = now,
            nowMs = now + 180 * 60_000L,
            isAppInForeground = false,
        )
        assertNotNull(frustrated)
        assertEquals(ClipperMood.FRUSTRATED, frustrated?.mood)

        // Recovering to HAPPY clears tracked notified mood.
        assertNull(
            policy.nextTrackedNotifiedMood(
                currentMood = ClipperMood.HAPPY,
                previousNotifiedMood = ClipperMood.FRUSTRATED,
                didSend = false,
                sentMood = null,
            ),
        )
    }

    @Test fun consentAndNightBoundaries() {
        val options = AlertOptions(true, true)
        assertEquals(false, options.permits(true, false, 12))
        assertEquals(false, options.permits(false, true, 12))
        assertEquals(false, options.copy(enabled = false).permits(true, true, 12))
        for (hour in 0..23) assertEquals(hour in 8..21, options.permits(true, true, hour))
        assertEquals(true, options.copy(quietNights = false).permits(true, true, 1))
    }

    @Test fun restartRetainsSuppressionAndContext() {
        val message = policy.evaluate(snapshot(32, patterns = setOf(UsagePattern.REPEATED_OPENINGS)),
            null, null, now, false)!!
        assertEquals(true, message.body.contains("check-ins"))
        val restored = CheckpointJson.decode(CheckpointJson.encode(BehavioralCheckpoint(
            lastNotifiedAtMs = now, lastNotifiedMood = message.mood)))
        assertNull(policy.evaluate(snapshot(35), restored.lastNotifiedMood, restored.lastNotifiedAtMs,
            now + 10000000, false))
        assertNull(policy.evaluate(snapshot(90), restored.lastNotifiedMood, restored.lastNotifiedAtMs,
            now - 100, false))
    }
}
