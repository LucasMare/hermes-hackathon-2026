package com.cliperoo.app.wellbeing

import com.cliperoo.app.core.ClipperMood
import java.time.Instant
import java.time.ZoneId
import kotlin.random.Random

enum class AlertCategory { INTENTION, WELLBEING, COMPANION }

data class ClipperNotificationMessage(
    val mood: ClipperMood,
    val title: String,
    val body: String,
    val category: AlertCategory = AlertCategory.WELLBEING,
    val app: String? = null,
    val opportunity: String = "",
    val lineId: String = "",
    val overlayOnly: Boolean = false,
)

data class AlertDelivery(
    val at: Long, val category: AlertCategory, val app: String?,
    val opportunity: String, val lineId: String, val elapsed: Long? = null, val boot: Int? = null
)

internal data class AlertContext(
    val snapshot: BehavioralSnapshot,
    val now: Long,
    val zone: ZoneId,
    val app: String? = null,
    val sessionStart: Long? = null,
    val openings: Int = 0,
    val gapBeforeOpening: Long? = null,
    val engaged: Boolean = false,
    val selectedLastSeen: Long? = null,
    val recovery: Boolean = false,
    val worsening: Boolean = false,
    val foreground: Boolean = false,
    val cooldownUntil: Long = 0,
    val appQuestionUntil: Map<String, Long> = emptyMap(),
    val clipAt: Long? = null,
    val passiveOverlay: Boolean = false,
    val interactive: Boolean = true,
    val sessionAge: Long? = null,
)

internal data class AlertDecision(
    val reason: String, val message: ClipperNotificationMessage? = null, val retryAfterMs: Long? = null
)

class ClipperNotificationPolicy internal constructor(
    private val random: Random = Random.Default,
    private val timing: InterventionTiming = InterventionTiming.active,
) {
    internal fun evaluate(
        context: AlertContext,
        state: BehavioralCheckpoint,
        options: AlertOptions,
    ): AlertDecision {
        val c = context
        val now = c.now
        val local = Instant.ofEpochMilli(now).atZone(c.zone)
        val history = state.alertDeliveries.filter { it.at in 0..now }
        val gates = cooldowns(context, state, timing)
        fun blocked(reason: String) = AlertDecision(reason)
        if (c.foreground) return blocked("Cliperoo is visible")
        if (!c.interactive) return blocked("Screen locked or inactive")
        if (!options.enabled) return blocked("Notifications disabled")
        if (!options.permits(true, true, local.hour)) return blocked("Quiet hours")
        if (!c.snapshot.wellbeing.available || c.snapshot.availability != MonitoringAvailability.ACTIVE)
            return blocked("Usage data unavailable or paused")
        if (now < c.cooldownUntil) return blocked("Response pause active")
        val today = deliveriesToday(state, now, c.zone)
        if (today.size >= timing.dailyTotal) return blocked("Daily budget reached")

        val app = c.app
        val start = c.sessionStart
        val age = c.sessionAge ?: start?.let { now - it }
        val mood = c.snapshot.wellbeing.mood
        val qualifyingOpening = app != null && age != null && age in 0..timing.openingWindow &&
            (!state.firstQuestionDelivered || c.openings >= InterventionTiming.REOPENING_COUNT ||
                c.gapBeforeOpening?.let { it in InterventionTiming.DISTINCT_OPENING_GAP..InterventionTiming.SHORT_RETURN_END || it >= InterventionTiming.LONG_BREAK } == true)
        val moodTopic = if (c.worsening && c.selectedLastSeen?.let { now - it in 0..2 * MINUTE } == true &&
            mood != ClipperMood.HAPPY && (state.lastNotifiedMood?.ordinal ?: -1) < mood.ordinal)
            topicForMood(mood) else null
        val sessionTopic = when {
            age != null && age in timing.strongAfter until timing.sessionWindowEnd -> Dialogue.STRONG
            age != null && age in timing.gentleAfter until timing.strongAfter -> Dialogue.GENTLE
            else -> null
        }
        val question = qualifyingOpening && age >= timing.openingDelay
        val canQuestion = options.intentionality && c.passiveOverlay && question && gates.question == 0L
        if (qualifyingOpening && options.intentionality && c.passiveOverlay && !question && gates.question == 0L)
            return AlertDecision("Waiting for the opening delay", retryAfterMs = timing.openingDelay - age)
        val reminder = if (options.wellbeing) moodTopic ?: sessionTopic else null
        val legacySessionKey = "session:$app:$start"
        val contextKey = if (timing.separateSessionMilestones) "$legacySessionKey:$sessionTopic" else legacySessionKey
        val intentKey = "opening:$app:$start"
        val candidates = buildList {
            if (canQuestion) add(Triple(AlertCategory.INTENTION, Dialogue.INTENTION, intentKey))
            if (moodTopic != null && options.wellbeing) add(Triple(AlertCategory.WELLBEING, moodTopic, "mood:${state.alertEpisode}:$mood"))
            if (sessionTopic != null && options.wellbeing && history.none { it.opportunity == legacySessionKey }) add(Triple(AlertCategory.WELLBEING, sessionTopic, contextKey))
        }
        val next = candidates.firstOrNull { (_, _, key) -> history.none { it.opportunity == key } }
        if (next != null) {
            if (today.count { it.category != AlertCategory.COMPANION } >= timing.dailyContextual)
                return blocked("Daily contextual budget reached")
            if (gates.global > 0) return blocked("Contextual intervention cooldown")
            val (category, topic, key) = next
            return AlertDecision(topic.name.lowercase(), message(topic, mood, category, app, key, history)
                .copy(overlayOnly = category == AlertCategory.INTENTION))
        }
        if (candidates.isNotEmpty()) return blocked("Already delivered for this opportunity")
        if (question && options.intentionality && c.passiveOverlay) return blocked("Question cooldown for this app")
        if (reminder != null) return blocked("Intervention already delivered")

        if (!options.companion) return blocked("No contextual opportunity; companion messages disabled")
        val nearby = c.passiveOverlay && app != null && age != null && age in timing.openingDelay..timing.openingWindow
        if (!nearby && (!c.engaged || app != null)) return blocked("Waiting for an eligible foreground context")
        if (today.size >= timing.dailyTotal - timing.contextualReserve ||
            today.count { it.category == AlertCategory.COMPANION } >= timing.dailyCompanion)
            return blocked("Daily companion allowance or contextual reserve reached")
        if (gates.casual > 0) return blocked("Companion notification cooldown")
        if (timing.quietCompanionDays && local.dayOfYear % 3 == 0) return blocked("Quiet companion day")
        val recentClip = c.clipAt?.takeIf { now - it in 0..60 * MINUTE }
        val topic = when {
            nearby && c.recovery -> Dialogue.RECOVERY
            nearby && mood == ClipperMood.HAPPY -> listOf(Dialogue.CASUAL, Dialogue.REFLECTIVE, Dialogue.POSITIVE).random(random)
            nearby -> return blocked("Waiting for a settled period")
            recentClip != null && history.none { it.opportunity == "clip:$recentClip" } -> Dialogue.CLIP
            c.recovery -> Dialogue.RECOVERY
            mood != ClipperMood.HAPPY -> return blocked("Waiting for a settled period")
            local.hour in 8..10 -> Dialogue.MORNING
            local.hour in 19..21 -> Dialogue.EVENING
            c.selectedLastSeen?.let { now - it >= 30 * MINUTE } == true -> Dialogue.POSITIVE
            else -> listOf(Dialogue.CASUAL, Dialogue.REFLECTIVE).random(random)
        }
        val key = if (topic == Dialogue.CLIP) "clip:$recentClip" else "companion:${local.toLocalDate()}:$topic"
        if (history.any { it.opportunity == key }) return blocked("Companion topic already delivered today")
        return AlertDecision(topic.name.lowercase(), message(topic, mood, AlertCategory.COMPANION,
            if (nearby) app else null, key, history).copy(overlayOnly = nearby))
    }

    internal fun message(topic: Dialogue, mood: ClipperMood, category: AlertCategory,
                         app: String? = null, key: String = "", history: List<AlertDelivery> = emptyList()): ClipperNotificationMessage {
        val lines = ClipperDialogue.lines(topic)
        val recent = history.takeLast(8).map { it.lineId }.toSet()
        val indexes = lines.indices.filter { "${topic.name}:$it" !in recent }
        val index = if (indexes.isEmpty()) lines.indices.minBy { i ->
            history.indexOfLast { it.lineId == "${topic.name}:$i" }
        } else indexes.random(random)
        return ClipperNotificationMessage(mood, ClipperDialogue.title(topic), lines[index], category, app, key, "${topic.name}:$index")
    }

    companion object {
        internal const val MINUTE = MINUTE_MS

        internal fun topicForMood(mood: ClipperMood) = when (mood) {
            ClipperMood.HAPPY -> Dialogue.POSITIVE
            ClipperMood.RESTLESS -> Dialogue.RESTLESS
            ClipperMood.FRUSTRATED -> Dialogue.FRUSTRATED
            ClipperMood.EXHAUSTED -> Dialogue.EXHAUSTED
        }

        internal fun deliveriesToday(state: BehavioralCheckpoint, now: Long, zone: ZoneId): List<AlertDelivery> {
            val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return state.alertDeliveries.filter {
                it.at in 0..now && it.at > state.alertBudgetResetAt && Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == day
            }
        }
    }
}


internal data class InterventionCooldowns(val global: Long, val question: Long, val casual: Long)

internal fun cooldowns(context: AlertContext, state: BehavioralCheckpoint, timing: InterventionTiming): InterventionCooldowns {
    val now = context.now
    val recent = state.alertDeliveries.filter { it.at in 0..now && it.at > state.alertCooldownResetAt }
    fun remaining(at: Long?, gap: Long) =
        if (at != null && at in 0..now) (gap - (now - at)).coerceAtLeast(0) else 0L
    val legacy = remaining(state.lastNotifiedAtMs, timing.minimumGap)
    val shared = recent.filter { timing.companionSharesMinimumGap || it.category != AlertCategory.COMPANION }
    val global = maxOf(legacy, remaining(shared.maxOfOrNull { it.at }, timing.minimumGap))
    val question = maxOf(
        remaining(recent.filter { it.category == AlertCategory.INTENTION && it.app == context.app }.maxOfOrNull { it.at },
            timing.sameAppQuestionGap),
        ((context.appQuestionUntil[context.app] ?: 0L) - now).coerceAtLeast(0)
    )
    val casual = maxOf(legacy, remaining(recent.maxOfOrNull { it.at }, timing.minimumGap),
        remaining(recent.filter { it.category == AlertCategory.COMPANION }.maxOfOrNull { it.at }, timing.companionGap))
    return InterventionCooldowns(global, question, casual)
}
