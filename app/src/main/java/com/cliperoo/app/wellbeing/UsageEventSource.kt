package com.cliperoo.app.wellbeing

import android.annotation.SuppressLint
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context

/**
 * Result of reading usage transition events over a bounded time window.
 *
 * @property events Relevant normalized transitions inside `[startMs, endMs]`.
 * @property hadAnyEventsInWindow True if the source contained at least one event in `[startMs, endMs]`.
 * @property hadAnySystemEventsInSanityWindow True if recent device history exists when cold-starting.
 * @property queryFailed True if the OS returned null or threw while reading events.
 */
data class UsageQueryResult(
    val events: List<UsageEventRecord>,
    val hadAnyEventsInWindow: Boolean,
    val hadAnySystemEventsInSanityWindow: Boolean = hadAnyEventsInWindow,
    val queryFailed: Boolean = false,
)

/**
 * Abstraction over Android [UsageStatsManager.queryEvents] so behavioral logic is deterministic
 * and testable on the JVM with fake event streams.
 */
interface UsageEventSource {
    fun queryEvents(startMs: Long, endMs: Long, sanityLookbackStartMs: Long = startMs): UsageQueryResult
}

/**
 * Real Android [UsageStatsManager.queryEvents] implementation. Keeps all queried events local.
 */
class AndroidUsageStatsSource(
    context: Context,
) : UsageEventSource {

    private val appContext = context.applicationContext
    private val usageStatsManager: UsageStatsManager?
        get() = appContext.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager

    override fun queryEvents(
        startMs: Long,
        endMs: Long,
        sanityLookbackStartMs: Long,
    ): UsageQueryResult {
        val manager = usageStatsManager
            ?: return UsageQueryResult(
                events = emptyList(),
                hadAnyEventsInWindow = false,
                hadAnySystemEventsInSanityWindow = false,
                queryFailed = true,
            )

        if (endMs <= startMs) {
            return UsageQueryResult(
                events = emptyList(),
                hadAnyEventsInWindow = false,
                hadAnySystemEventsInSanityWindow = hasAnyEventInWindow(manager, sanityLookbackStartMs, endMs),
                queryFailed = false,
            )
        }

        val rawEvents = try {
            manager.queryEvents(startMs, endMs)
        } catch (_: SecurityException) {
            return UsageQueryResult(
                events = emptyList(),
                hadAnyEventsInWindow = false,
                hadAnySystemEventsInSanityWindow = false,
                queryFailed = true,
            )
        } catch (_: Exception) {
            return UsageQueryResult(
                events = emptyList(),
                hadAnyEventsInWindow = false,
                hadAnySystemEventsInSanityWindow = false,
                queryFailed = true,
            )
        } ?: return UsageQueryResult(
            events = emptyList(),
            hadAnyEventsInWindow = false,
            hadAnySystemEventsInSanityWindow = false,
            queryFailed = true,
        )

        val records = mutableListOf<UsageEventRecord>()
        val reusableEvent = UsageEvents.Event()
        var sawAnyEvent = false

        while (rawEvents.hasNextEvent()) {
            rawEvents.getNextEvent(reusableEvent)
            sawAnyEvent = true
            val mappedType = mapEventType(reusableEvent.eventType) ?: continue
            val pkg = reusableEvent.packageName ?: continue
            records.add(
                UsageEventRecord(
                    packageName = pkg,
                    className = reusableEvent.className,
                    timestampMs = reusableEvent.timeStamp,
                    type = mappedType,
                ),
            )
        }

        val hasSanityHistory = if (sawAnyEvent || sanityLookbackStartMs >= startMs) {
            sawAnyEvent
        } else {
            hasAnyEventInWindow(manager, sanityLookbackStartMs, endMs)
        }

        return UsageQueryResult(
            events = records,
            hadAnyEventsInWindow = sawAnyEvent,
            hadAnySystemEventsInSanityWindow = hasSanityHistory,
            queryFailed = false,
        )
    }

    private fun hasAnyEventInWindow(
        manager: UsageStatsManager,
        startMs: Long,
        endMs: Long,
    ): Boolean {
        if (endMs <= startMs) return false
        return try {
            manager.queryEvents(startMs, endMs)?.hasNextEvent() == true
        } catch (_: Exception) {
            false
        }
    }

    @SuppressLint("InlinedApi")
    private fun mapEventType(eventType: Int): UsageTransitionType? = when (eventType) {
        UsageEvents.Event.ACTIVITY_RESUMED -> UsageTransitionType.FOREGROUND_RESUMED
        UsageEvents.Event.ACTIVITY_PAUSED -> UsageTransitionType.FOREGROUND_PAUSED
        UsageEvents.Event.ACTIVITY_STOPPED -> UsageTransitionType.ACTIVITY_STOPPED
        UsageEvents.Event.SCREEN_INTERACTIVE -> UsageTransitionType.SCREEN_INTERACTIVE
        UsageEvents.Event.SCREEN_NON_INTERACTIVE -> UsageTransitionType.SCREEN_NON_INTERACTIVE
        UsageEvents.Event.KEYGUARD_SHOWN -> UsageTransitionType.KEYGUARD_SHOWN
        UsageEvents.Event.DEVICE_SHUTDOWN -> UsageTransitionType.DEVICE_SHUTDOWN
        UsageEvents.Event.DEVICE_STARTUP -> UsageTransitionType.DEVICE_STARTUP
        else -> null
    }
}
