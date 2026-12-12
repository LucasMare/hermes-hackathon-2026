package com.cliperoo.app.wellbeing

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionReconstructorTest {

    private val reconstructor = SessionReconstructor()

    @Test
    fun reconstructsSingleSelectedSession() {
        val t0 = 1_000_000L
        val events = listOf(
            UsageEventRecord("com.instagram.android", "MainActivity", t0 + 60_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "MainActivity", t0 + 360_000L, UsageTransitionType.FOREGROUND_PAUSED),
        )

        val result = reconstructor.reconstruct(events, windowStartMs = t0, windowEndMs = t0 + 600_000L)
        assertEquals(1, result.sessions.size)
        assertEquals("com.instagram.android", result.sessions[0].packageName)
        assertEquals(300_000L, result.sessions[0].durationMs)
        assertFalse(result.sessions[0].isContinuation)
        assertNull(result.endingActivePackage)
    }

    @Test
    fun mergesIntraAppActivitySwitchesWithoutSplittingSession() {
        val t0 = 1_000_000L
        val events = listOf(
            UsageEventRecord("com.instagram.android", "FeedActivity", t0 + 10_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "FeedActivity", t0 + 120_000L, UsageTransitionType.FOREGROUND_PAUSED),
            UsageEventRecord("com.instagram.android", "ReelsActivity", t0 + 120_250L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.instagram.android", "FeedActivity", t0 + 121_000L, UsageTransitionType.ACTIVITY_STOPPED),
            UsageEventRecord("com.instagram.android", "ReelsActivity", t0 + 300_000L, UsageTransitionType.FOREGROUND_PAUSED),
        )

        val result = reconstructor.reconstruct(events, windowStartMs = t0, windowEndMs = t0 + 400_000L)
        assertEquals(1, result.sessions.size)
        assertEquals(290_000L, result.sessions[0].durationMs)
    }

    @Test
    fun otherPackageResumeClosesPreviousAppWhenPauseWasDropped() {
        val t0 = 1_000_000L
        val events = listOf(
            UsageEventRecord("com.instagram.android", "Main", t0 + 10_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.android.launcher", "Home", t0 + 190_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.android.launcher", "Home", t0 + 210_000L, UsageTransitionType.FOREGROUND_PAUSED),
        )

        val result = reconstructor.reconstruct(events, windowStartMs = t0, windowEndMs = t0 + 300_000L)
        assertEquals(2, result.sessions.size)
        assertEquals("com.instagram.android", result.sessions[0].packageName)
        assertEquals(180_000L, result.sessions[0].durationMs)
        assertEquals("com.android.launcher", result.sessions[1].packageName)
    }

    @Test
    fun screenOffAndKeyguardCloseOpenSession() {
        val t0 = 1_000_000L
        val events = listOf(
            UsageEventRecord("com.zhiliaoapp.musically", "Main", t0 + 10_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("android", null, t0 + 70_000L, UsageTransitionType.SCREEN_NON_INTERACTIVE),
        )

        val result = reconstructor.reconstruct(events, windowStartMs = t0, windowEndMs = t0 + 600_000L)
        assertEquals(1, result.sessions.size)
        assertEquals(60_000L, result.sessions[0].durationMs)
        assertNull(result.endingActivePackage)
    }

    @Test
    fun deviceStartupWithoutShutdownDoesNotStretchSessionAcrossReboot() {
        val t0 = 1_000_000L
        val events = listOf(
            UsageEventRecord("com.instagram.android", "Main", t0 + 10_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("android", null, t0 + 3_600_000L, UsageTransitionType.DEVICE_STARTUP),
        )

        val result = reconstructor.reconstruct(
            events = events,
            windowStartMs = t0,
            windowEndMs = t0 + 4_000_000L,
            deviceRestarted = true,
        )
        assertTrue(result.sessions.isEmpty())
    }

    @Test
    fun sessionCrossingCheckpointBoundaryMarksContinuationAndClipsCleanly() {
        val t0 = 1_000_000L
        val windowStart = t0 + 300_000L
        val windowEnd = t0 + 900_000L
        val events = listOf(
            UsageEventRecord("com.google.android.youtube", "Watch", t0 + 60_000L, UsageTransitionType.FOREGROUND_RESUMED),
            UsageEventRecord("com.google.android.youtube", "Watch", t0 + 600_000L, UsageTransitionType.FOREGROUND_PAUSED),
        )

        val result = reconstructor.reconstruct(
            events = events,
            windowStartMs = windowStart,
            windowEndMs = windowEnd,
            priorActivePackage = "com.google.android.youtube",
            priorActiveStartMs = t0 + 60_000L,
        )
        assertEquals(1, result.sessions.size)
        assertTrue(result.sessions[0].isContinuation)
        assertEquals(windowStart, result.sessions[0].startMs)
        assertEquals(300_000L, result.sessions[0].durationMs)
    }

    @Test
    fun unclosedRunawaySessionIsCappedByMaxUnclosedTail() {
        val cappedReconstructor = SessionReconstructor(maxUnclosedTailMs = 1_800_000L) // 30m
        val t0 = 1_000_000L
        val events = listOf(
            UsageEventRecord("com.instagram.android", "Main", t0 + 10_000L, UsageTransitionType.FOREGROUND_RESUMED),
        )

        val result = cappedReconstructor.reconstruct(
            events = events,
            windowStartMs = t0,
            windowEndMs = t0 + 36_000_000L, // 10h later without any PAUSED/SCREEN_OFF event
        )
        assertEquals(1, result.sessions.size)
        assertEquals(1_800_000L, result.sessions[0].durationMs)
        assertNull(result.endingActivePackage)
    }
}
