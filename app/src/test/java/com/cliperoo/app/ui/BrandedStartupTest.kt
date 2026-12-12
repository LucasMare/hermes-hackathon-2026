package com.cliperoo.app.ui

import org.junit.Assert.*
import org.junit.Test

class BrandedStartupTest {
    @Test fun timingMapsTheTenValuesToTheRequestedInterval() {
        val durations = (1..10).map(::brandedDurationMs)
        assertEquals(900L, durations.first())
        assertEquals(2000L, durations.last())
        assertTrue(durations.zipWithNext().all { (a, b) -> b - a in 122L..123L })
    }

    @Test fun oneDeadlineCountsFromColdStartAndDoesNotRearmAfterCompletion() {
        val launch = BrandedLaunch(10)
        launch.begin(500L)
        assertEquals(2000L, launch.remaining(500L))
        launch.begin(700L)
        assertEquals(800L, launch.remaining(1700L))
        assertEquals(0L, launch.remaining(3000L))
        launch.finish()
        assertTrue(launch.finished)
        assertEquals(0L, launch.remaining(500L))
    }
}
