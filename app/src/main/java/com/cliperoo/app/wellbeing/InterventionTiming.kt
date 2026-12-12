package com.cliperoo.app.wellbeing

internal const val MINUTE_MS = 60_000L

/** Intervention cadence only. The strain engine has its own independent thresholds. */
internal data class InterventionTiming(
    val openingDelay: Long,
    val openingWindow: Long,
    val gentleAfter: Long,
    val strongAfter: Long,
    val sessionWindowEnd: Long,
    val minimumGap: Long,
    val sameAppQuestionGap: Long,
    val companionGap: Long,
    val dailyTotal: Int,
    val dailyContextual: Int,
    val dailyCompanion: Int,
    val contextualReserve: Int,
    val quietCompanionDays: Boolean,
    val separateSessionMilestones: Boolean,
    val companionSharesMinimumGap: Boolean,
) {
    companion object {
        val presentation = InterventionTiming(
            7_000, MINUTE_MS, 2 * MINUTE_MS, 5 * MINUTE_MS, 10 * MINUTE_MS,
            2 * MINUTE_MS, 5 * MINUTE_MS, 10 * MINUTE_MS, 16, 12, 4, 0,
            quietCompanionDays = false, separateSessionMilestones = true, companionSharesMinimumGap = true
        )
        val conservative = InterventionTiming(
            0, 45_000, 5 * MINUTE_MS, 10 * MINUTE_MS, 15 * MINUTE_MS,
            30 * MINUTE_MS, 60 * MINUTE_MS, 6 * 60 * MINUTE_MS, 5, 5, 2, 2,
            quietCompanionDays = true, separateSessionMilestones = false, companionSharesMinimumGap = false
        )
        // Change this assignment to conservative to restore the V3.2 cadence.
        val active = presentation

        const val REOPENING_COUNT = 3
        const val REOPENING_WINDOW = 5 * MINUTE_MS
        const val DISTINCT_OPENING_GAP = 10_000L
        const val SHORT_RETURN_END = 2 * MINUTE_MS
        const val LONG_BREAK = 30 * MINUTE_MS
        const val PASSIVE_VISIBLE = 5_000
        const val QUESTION_VISIBLE = 14_000
        const val REPLY_VISIBLE = 2_500
        const val PREVIEW_DELAY = 5_000L
        const val SPECIFIC_PAUSE_MINUTES = 60
        const val GENERAL_PAUSE_MINUTES = 30
    }
}
