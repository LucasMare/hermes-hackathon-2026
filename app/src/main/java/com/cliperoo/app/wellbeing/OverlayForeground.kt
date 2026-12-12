package com.cliperoo.app.wellbeing

/** Tracks transitions across overlapping UsageStats reads, including distinct events sharing a timestamp. */
internal class OverlayForeground {
    var packageName: String? = null
        private set
    var startedAt: Long? = null
        private set
    var startedElapsed: Long? = null
        private set
    private var watermark = 0L
    private val seenAtWatermark = mutableSetOf<UsageEventRecord>()
    private var activeClass: String? = null

    fun reset(floor: Long) {
        clear()
        watermark = floor
        seenAtWatermark.clear()
    }

    private fun clear() {
        packageName = null
        startedAt = null
        startedElapsed = null
        activeClass = null
    }

    fun sample(result: UsageQueryResult, wall: Long, elapsed: Long) {
        if (result.queryFailed) {
            reset(wall)
            return
        }
        for (event in result.events.sortedBy { it.timestampMs }) {
            val at = event.timestampMs
            if (at < watermark || at > wall) continue
            if (at > watermark) {
                watermark = at
                seenAtWatermark.clear()
            }
            if (!seenAtWatermark.add(event)) continue
            when (event.type) {
                UsageTransitionType.FOREGROUND_RESUMED -> {
                    if (packageName != event.packageName) {
                        startedAt = at
                        startedElapsed = (elapsed - (wall - at)).coerceAtLeast(0)
                    }
                    packageName = event.packageName
                    activeClass = event.className
                }
                UsageTransitionType.FOREGROUND_PAUSED, UsageTransitionType.ACTIVITY_STOPPED ->
                    if (event.packageName == packageName &&
                        (activeClass == null || event.className == null || activeClass == event.className)) clear()
                UsageTransitionType.SCREEN_NON_INTERACTIVE, UsageTransitionType.KEYGUARD_SHOWN,
                UsageTransitionType.DEVICE_SHUTDOWN, UsageTransitionType.DEVICE_STARTUP -> clear()
                UsageTransitionType.SCREEN_INTERACTIVE -> Unit
            }
        }
    }

    fun age(elapsed: Long): Long? = startedElapsed?.let { (elapsed - it).coerceAtLeast(0) }
}
