package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.ClipperMood

/**
 * Payload for a rate-limited contextual Clipper notification.
 */
data class ClipperNotificationMessage(
    val mood: ClipperMood,
    val title: String,
    val body: String,
)

/**
 * Pure policy governing when Clipper may send a contextual notification.
 *
 * Product rules enforced here:
 * - Never fire reminders just to open Cliperoo when Clipper is HAPPY.
 * - Never notify while Cliperoo itself is already in the foreground.
 * - Never notify on missing/unavailable usage data.
 * - Rate-limit strictly by cooldown and mood escalation to prevent spam.
 * - Never shame the user or claim literal doomscrolling.
 */
class ClipperNotificationPolicy(
    private val minCooldownMs: Long = DEFAULT_COOLDOWN_MS,
) {

    fun evaluate(
        snapshot: BehavioralSnapshot,
        previousNotifiedMood: ClipperMood?,
        lastNotifiedAtMs: Long?,
        nowMs: Long,
        isAppInForeground: Boolean,
    ): ClipperNotificationMessage? {
        if (isAppInForeground || !snapshot.wellbeing.available) return null
        if (snapshot.availability != MonitoringAvailability.ACTIVE) return null

        val mood = snapshot.wellbeing.mood
        if (mood == ClipperMood.HAPPY) return null

        if (lastNotifiedAtMs != null && nowMs - lastNotifiedAtMs < minCooldownMs) {
            // Allow breaking cooldown only if mood escalated sharply to EXHAUSTED from a milder tier?
            // Keep strict cooldown by default so Clipper never feels nagging.
            return null
        }

        if (previousNotifiedMood != null && mood.ordinal <= previousNotifiedMood.ordinal) {
            // Wait until Clipper either recovers (resets previousNotifiedMood) or worsens further.
            return null
        }

        return messageFor(mood, snapshot.patterns)
    }

    /**
     * Clears the remembered notification mood once Clipper has genuinely settled back to HAPPY,
     * allowing a future episode later in the day (subject to cooldown) to notify cleanly.
     */
    fun nextTrackedNotifiedMood(
        currentMood: ClipperMood,
        previousNotifiedMood: ClipperMood?,
        didSend: Boolean,
        sentMood: ClipperMood?,
    ): ClipperMood? = when {
        didSend && sentMood != null -> sentMood
        currentMood == ClipperMood.HAPPY -> null
        else -> previousNotifiedMood
    }

    private fun messageFor(
        mood: ClipperMood,
        patterns: Set<UsagePattern>,
    ): ClipperNotificationMessage = when (mood) {
        ClipperMood.RESTLESS -> ClipperNotificationMessage(
            mood = mood,
            title = "Clipper's starting to fidget",
            body = if (UsagePattern.REPEATED_OPENINGS in patterns) {
                "Lots of quick check-ins lately. A brief pause away lets your paper smooth back out."
            } else {
                "A few quiet minutes away from your selected apps will smooth things out."
            },
        )

        ClipperMood.FRUSTRATED -> ClipperNotificationMessage(
            mood = mood,
            title = "Your paper is getting creased",
            body = "Your selected apps have had plenty of attention. Stepping away gives Clipper room to breathe.",
        )

        ClipperMood.EXHAUSTED -> ClipperNotificationMessage(
            mood = mood,
            title = "Clipper needs a breather",
            body = "Heavy selected-app time today. Time off those apps helps both Clipper and your paper recover.",
        )

        ClipperMood.HAPPY -> error("HAPPY never emits a notification")
    }

    companion object {
        const val DEFAULT_COOLDOWN_MS = 2 * 60 * 60_000L
    }
}
