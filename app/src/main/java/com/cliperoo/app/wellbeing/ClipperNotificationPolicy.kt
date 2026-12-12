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

data class AlertDelivery(val at: Long, val category: AlertCategory, val app: String?,
                         val opportunity: String, val lineId: String)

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
)

internal data class AlertDecision(val reason: String, val message: ClipperNotificationMessage? = null)

class ClipperNotificationPolicy(private val random: Random = Random.Default) {
    internal fun evaluate(
        context: AlertContext,
        state: BehavioralCheckpoint,
        options: AlertOptions,
    ): AlertDecision {
        val c = context
        val now = c.now
        val local = Instant.ofEpochMilli(now).atZone(c.zone)
        val history = state.alertDeliveries
        val cooldownHistory = history.filter { it.at > state.alertCooldownResetAt }
        fun blocked(reason: String) = AlertDecision(reason)
        if (c.foreground) return blocked("Cliperoo is visible")
        if (!options.enabled) return blocked("Notifications disabled")
        if (!options.permits(true, true, local.hour)) return blocked("Quiet hours")
        if (!c.snapshot.wellbeing.available || c.snapshot.availability != MonitoringAvailability.ACTIVE)
            return blocked("Usage data unavailable or paused")
        if (now < c.cooldownUntil) return blocked("Response pause active")
        val today = deliveriesToday(state, now, c.zone)
        if (today.size >= DAILY_MAX) return blocked("Daily budget reached")

        val app = c.app
        val start = c.sessionStart
        val age = start?.let { now - it }
        val mood = c.snapshot.wellbeing.mood
        val question = app != null && age != null && age in 0..45_000L &&
            (!state.firstQuestionDelivered || c.openings >= 3 ||
                c.gapBeforeOpening?.let { it in 10_000..120_000L || it >= 30 * MINUTE } == true)
        val moodTopic = if (c.worsening && c.selectedLastSeen?.let { now - it in 0..2 * MINUTE } == true &&
            mood != ClipperMood.HAPPY && (state.lastNotifiedMood?.ordinal ?: -1) < mood.ordinal)
            topicForMood(mood) else null
        val sessionTopic = when {
            age != null && age in 10 * MINUTE until 15 * MINUTE -> Dialogue.STRONG
            age != null && age in 5 * MINUTE until 10 * MINUTE -> Dialogue.GENTLE
            else -> null
        }
        val canQuestion = options.intentionality && question &&
            (c.appQuestionUntil[app] ?: 0L) <= now &&
            cooldownHistory.none { it.category == AlertCategory.INTENTION && it.app == app && now - it.at < QUESTION_GAP }
        val reminder = if (options.wellbeing) moodTopic ?: sessionTopic else null
        val contextKey = "session:$app:$start"
        val intentKey = "opening:$app:$start"
        val candidates = buildList {
            if (moodTopic != null && options.wellbeing) add(Triple(AlertCategory.WELLBEING, moodTopic, "mood:${state.alertEpisode}:$mood"))
            if (canQuestion) add(Triple(AlertCategory.INTENTION, Dialogue.INTENTION, intentKey))
            if (sessionTopic != null && options.wellbeing) add(Triple(AlertCategory.WELLBEING, sessionTopic, contextKey))
        }
        val next = candidates.firstOrNull { (_, _, key) -> history.none { it.opportunity == key } }
        if (next != null) {
            // Reserve the interruption interval for questions and interventions. A quiet companion
            // message cannot delay either, but it still consumes a daily slot.
            val lastContextual = cooldownHistory.lastOrNull { it.category != AlertCategory.COMPANION }?.at
            if (listOfNotNull(lastContextual, state.lastNotifiedAtMs).any { now - it < GLOBAL_GAP })
                return blocked("Contextual notification cooldown")
            val (category, topic, key) = next
            return AlertDecision(topic.name.lowercase(), message(topic, mood, category, app, key, history))
        }
        if (candidates.isNotEmpty()) return blocked("Already delivered for this opportunity")
        if (question && options.intentionality) return blocked("Question cooldown for this app")
        if (reminder != null) return blocked("Intervention already delivered")

        if (!options.companion) return blocked("No contextual opportunity; companion messages disabled")
        val nearby = c.passiveOverlay && app != null && age != null && age in 0..45_000L
        if (!nearby && (!c.engaged || app != null)) return blocked("Waiting for an eligible foreground context")
        if (today.size >= 3 || today.count { it.category == AlertCategory.COMPANION } >= 2)
            return blocked("Daily companion allowance or contextual reserve reached")
        if (cooldownHistory.lastOrNull()?.let { now - it.at < GLOBAL_GAP } == true ||
            state.lastNotifiedAtMs?.let { now - it < GLOBAL_GAP } == true ||
            cooldownHistory.lastOrNull { it.category == AlertCategory.COMPANION }?.let { now - it.at < 6 * 60 * MINUTE } == true)
            return blocked("Companion notification cooldown")
        if (local.dayOfYear % 3 == 0) return blocked("Quiet companion day")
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
        internal const val MINUTE = 60_000L
        internal const val GLOBAL_GAP = 30 * MINUTE
        internal const val QUESTION_GAP = 60 * MINUTE
        internal const val DAILY_MAX = 5

        internal fun topicForMood(mood: ClipperMood) = when (mood) {
            ClipperMood.HAPPY -> Dialogue.POSITIVE
            ClipperMood.RESTLESS -> Dialogue.RESTLESS
            ClipperMood.FRUSTRATED -> Dialogue.FRUSTRATED
            ClipperMood.EXHAUSTED -> Dialogue.EXHAUSTED
        }

        internal fun deliveriesToday(state: BehavioralCheckpoint, now: Long, zone: ZoneId): List<AlertDelivery> {
            val day = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            return state.alertDeliveries.filter {
                it.at > state.alertBudgetResetAt && Instant.ofEpochMilli(it.at).atZone(zone).toLocalDate() == day
            }
        }
    }
}
