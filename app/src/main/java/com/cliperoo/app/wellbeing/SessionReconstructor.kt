package com.cliperoo.app.wellbeing

/**
 * Output of reconstructing foreground app intervals for `[windowStartMs, windowEndMs]`.
 *
 * @property sessions Merged foreground sessions clipped to `[windowStartMs, windowEndMs]`.
 * @property endingActivePackage Package still in foreground at `windowEndMs`, if any.
 * @property endingActiveStartMs Original start timestamp of [endingActivePackage], if open.
 */
data class ReconstructedWindow(
    val sessions: List<AppForegroundSession>,
    val endingActivePackage: String?,
    val endingActiveStartMs: Long?,
)

/**
 * Pure Kotlin state machine that turns raw activity/system usage events into clean app-level
 * foreground sessions without double counting or intra-app activity fragmentation.
 */
class SessionReconstructor(
    private val intraAppMergeGapMs: Long = DEFAULT_INTRA_APP_MERGE_GAP_MS,
    private val maxUnclosedTailMs: Long = DEFAULT_MAX_UNCLOSED_TAIL_MS,
) {

    private data class RawSession(
        val packageName: String,
        val startMs: Long,
        val endMs: Long,
        val isOngoingAtWindowEnd: Boolean = false,
    )

    private data class ComponentKey(
        val packageName: String,
        val className: String?,
    )

    /**
     * Reconstructs foreground sessions from [events] over `(windowStartMs, windowEndMs]`.
     *
     * Events before [windowStartMs] are used strictly as context so sessions that began before
     * the previous checkpoint are not cut in half or counted as fresh openings.
     */
    fun reconstruct(
        events: List<UsageEventRecord>,
        windowStartMs: Long,
        windowEndMs: Long,
        priorActivePackage: String? = null,
        priorActiveStartMs: Long? = null,
        deviceRestarted: Boolean = false,
    ): ReconstructedWindow {
        if (windowEndMs <= windowStartMs) {
            return ReconstructedWindow(
                sessions = emptyList(),
                endingActivePackage = if (deviceRestarted) null else priorActivePackage,
                endingActiveStartMs = if (deviceRestarted) null else priorActiveStartMs,
            )
        }

        val sortedEvents = events
            .asSequence()
            .filter { it.timestampMs <= windowEndMs }
            .withIndex()
            .sortedWith(compareBy<IndexedValue<UsageEventRecord>>({ it.value.timestampMs }, { it.index }))
            .map { it.value }
            .toList()

        var currentPackage: String? = if (!deviceRestarted) priorActivePackage else null
        var currentStartMs: Long? = if (currentPackage != null) {
            (priorActiveStartMs ?: windowStartMs).coerceAtMost(windowStartMs)
        } else {
            null
        }
        var currentLastEventMs: Long = currentStartMs ?: windowStartMs
        val activeComponents = mutableSetOf<ComponentKey>()
        if (currentPackage != null) {
            activeComponents.add(ComponentKey(currentPackage, null))
        }

        val rawSessions = mutableListOf<RawSession>()
        val systemBreakTimestamps = mutableListOf<Long>()

        fun closeCurrent(endMs: Long, ongoingAtEnd: Boolean = false) {
            val pkg = currentPackage ?: return
            val start = (currentStartMs ?: endMs).coerceAtMost(endMs)
            if (endMs > start) {
                rawSessions.add(
                    RawSession(
                        packageName = pkg,
                        startMs = start,
                        endMs = endMs,
                        isOngoingAtWindowEnd = ongoingAtEnd,
                    ),
                )
            }
            activeComponents.removeAll { it.packageName == pkg }
            currentPackage = null
            currentStartMs = null
        }

        for (event in sortedEvents) {
            val ts = event.timestampMs
            when (event.type) {
                UsageTransitionType.FOREGROUND_RESUMED -> {
                    if (currentPackage != null && currentPackage != event.packageName) {
                        closeCurrent(ts)
                    }
                    activeComponents.remove(ComponentKey(event.packageName, null))
                    activeComponents.add(ComponentKey(event.packageName, event.className))
                    if (currentPackage == null) {
                        currentPackage = event.packageName
                        currentStartMs = ts
                    }
                    currentLastEventMs = ts
                }

                UsageTransitionType.FOREGROUND_PAUSED -> {
                    val pkg = event.packageName
                    val exactKey = ComponentKey(pkg, event.className)
                    val removedExact = activeComponents.remove(exactKey)
                    if (!removedExact && event.className != null) {
                        activeComponents.remove(ComponentKey(pkg, null))
                    }
                    if (currentPackage == pkg) {
                        currentLastEventMs = ts
                        if (activeComponents.none { it.packageName == pkg }) {
                            closeCurrent(ts)
                        }
                    }
                }

                UsageTransitionType.ACTIVITY_STOPPED -> {
                    val pkg = event.packageName
                    val exactKey = ComponentKey(pkg, event.className)
                    val removedExact = activeComponents.remove(exactKey)
                    if (currentPackage == pkg && removedExact && activeComponents.none { it.packageName == pkg }) {
                        closeCurrent(ts)
                    }
                }

                UsageTransitionType.SCREEN_NON_INTERACTIVE,
                UsageTransitionType.KEYGUARD_SHOWN,
                UsageTransitionType.DEVICE_SHUTDOWN -> {
                    systemBreakTimestamps.add(ts)
                    if (currentPackage != null) {
                        closeCurrent(ts)
                    }
                }

                UsageTransitionType.DEVICE_STARTUP -> {
                    systemBreakTimestamps.add(ts)
                    if (currentPackage != null) {
                        // Do not credit unclosed pre-reboot runtime across downtime if shutdown was dropped.
                        val safeEnd = currentLastEventMs.coerceAtMost(ts)
                        closeCurrent(safeEnd)
                    }
                }

                UsageTransitionType.SCREEN_INTERACTIVE -> {
                    // Informative only; does not open or close an app session on its own.
                }
            }
        }

        var endingPackage: String? = null
        var endingStartMs: Long? = null

        val openPkg = currentPackage
        if (openPkg != null) {
            val openStart = currentStartMs ?: windowEndMs
            val uncappedDuration = windowEndMs - openStart
            if (uncappedDuration > maxUnclosedTailMs && (windowEndMs - currentLastEventMs) > maxUnclosedTailMs) {
                // Guard against an OEM ROM dropping both PAUSED and SCREEN_NON_INTERACTIVE over hours.
                val cappedEnd = (currentLastEventMs + maxUnclosedTailMs).coerceAtMost(windowEndMs)
                closeCurrent(cappedEnd, ongoingAtEnd = false)
            } else {
                endingPackage = openPkg
                endingStartMs = openStart
                closeCurrent(windowEndMs, ongoingAtEnd = true)
            }
        }

        val mergedSessions = mergeIntraAppSessions(rawSessions, systemBreakTimestamps)
        val clippedSessions = clipToWindow(mergedSessions, windowStartMs, windowEndMs)

        return ReconstructedWindow(
            sessions = clippedSessions,
            endingActivePackage = endingPackage,
            endingActiveStartMs = endingStartMs,
        )
    }

    private fun mergeIntraAppSessions(
        rawSessions: List<RawSession>,
        systemBreakTimestamps: List<Long>,
    ): List<AppForegroundSession> {
        if (rawSessions.isEmpty()) return emptyList()
        val merged = mutableListOf<RawSession>()

        for (next in rawSessions) {
            val prev = merged.lastOrNull()
            if (prev != null &&
                prev.packageName == next.packageName &&
                (next.startMs - prev.endMs) in 0L..intraAppMergeGapMs &&
                systemBreakTimestamps.none { it in prev.endMs..next.startMs }
            ) {
                merged[merged.lastIndex] = prev.copy(
                    endMs = maxOf(prev.endMs, next.endMs),
                    isOngoingAtWindowEnd = next.isOngoingAtWindowEnd,
                )
            } else {
                merged.add(next)
            }
        }

        return merged.map {
            AppForegroundSession(
                packageName = it.packageName,
                startMs = it.startMs,
                endMs = it.endMs,
                isContinuation = false,
                isOngoingAtWindowEnd = it.isOngoingAtWindowEnd,
            )
        }
    }

    private fun clipToWindow(
        sessions: List<AppForegroundSession>,
        windowStartMs: Long,
        windowEndMs: Long,
    ): List<AppForegroundSession> {
        val result = mutableListOf<AppForegroundSession>()
        for (session in sessions) {
            if (session.endMs <= windowStartMs || session.startMs >= windowEndMs) continue
            val clippedStart = maxOf(session.startMs, windowStartMs)
            val clippedEnd = minOf(session.endMs, windowEndMs)
            if (clippedEnd > clippedStart) {
                result.add(
                    session.copy(
                        startMs = clippedStart,
                        endMs = clippedEnd,
                        isContinuation = session.startMs < windowStartMs,
                    ),
                )
            }
        }
        return result
    }

    companion object {
        const val DEFAULT_INTRA_APP_MERGE_GAP_MS = 2_000L
        const val DEFAULT_MAX_UNCLOSED_TAIL_MS = 4 * 60 * 60_000L
    }
}
