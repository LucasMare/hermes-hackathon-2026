package com.cliperoo.app.wellbeing

import java.time.ZoneId
import com.cliperoo.app.wellbeing.ClipperNotificationPolicy.Companion.MINUTE

/** Derives alert timing from reconstructed app sessions, independently of accumulated strain. */
internal fun alertEvidence(
    events: List<UsageEventRecord>,
    selected: Set<String>,
    previous: BehavioralCheckpoint,
    outcome: EvaluationOutcome,
    now: Long,
    zone: ZoneId,
    interactive: Boolean,
    ownPackage: String?,
): AlertContext {
    val window = SessionReconstructor().reconstruct(events.filter { it.timestampMs >= now - 60 * MINUTE },
        now - 60 * MINUTE, now)
    val app = window.endingActivePackage?.takeIf { it in selected }
    val start = window.endingActiveStartMs?.takeIf { app != null }
    val prior = if (start == null) null else window.sessions.lastOrNull {
        it.packageName == app && it.endMs <= start
    }?.endMs ?: previous.lastSelectedEndedAtMs?.takeIf { previous.lastSelectedPackage == app && it <= start }
    val count = window.sessions.asSequence().filter {
        it.packageName == app && it.startMs in (now - InterventionTiming.REOPENING_WINDOW)..now
    }.map { it.startMs }.fold(emptyList<Long>()) { openings, time ->
        if (openings.lastOrNull()?.let { time - it < InterventionTiming.DISTINCT_OPENING_GAP } == true) openings else openings + time
    }
    val openings = count.size + if (start != null && window.sessions.none { it.startMs == start && it.packageName == app } &&
        (count.lastOrNull()?.let { start - it >= InterventionTiming.DISTINCT_OPENING_GAP } ?: true)) 1 else 0
    val recentActivity = events.any {
        now - it.timestampMs in 0..2 * MINUTE &&
            ((it.type == UsageTransitionType.FOREGROUND_RESUMED && it.packageName != ownPackage && it.packageName !in selected) ||
                it.type == UsageTransitionType.SCREEN_INTERACTIVE)
    }
    val selectedLastSeen = if (app != null) now else maxOf(
        window.sessions.lastOrNull { it.packageName in selected }?.endMs ?: 0L,
        outcome.nextCheckpoint.lastSelectedEndedAtMs ?: 0L
    ).takeIf { it > 0 }
    return AlertContext(
        outcome.snapshot, now, zone, app, start, openings, prior?.let { start?.minus(it) },
        engaged = interactive && recentActivity && window.endingActivePackage != ownPackage &&
            (selectedLastSeen == null || now - selectedLastSeen >= 5 * MINUTE),
        selectedLastSeen = selectedLastSeen,
        interactive = interactive,
        recovery = outcome.nextCheckpoint.rawStrain < previous.rawStrain &&
            UsagePattern.RECOVERING in outcome.snapshot.patterns,
        worsening = outcome.nextCheckpoint.rawStrain > previous.rawStrain
    )
}
