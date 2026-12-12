package com.cliperoo.app.wellbeing

import org.junit.Assert.*
import org.junit.Test

class LivingClipperTest {
    @Test fun changingAndLockingInvalidateForeground() {
        val app = "com.example.social"
        val other = "com.example.reader"
        val open = UsageEventRecord(app, timestampMs = 10, type = UsageTransitionType.FOREGROUND_RESUMED)
        val pause = open.copy(timestampMs = 20, type = UsageTransitionType.FOREGROUND_PAUSED)
        val next = open.copy(packageName = other, timestampMs = 30)
        val screenOff = open.copy(timestampMs = 40, type = UsageTransitionType.SCREEN_NON_INTERACTIVE)
        val foreground = OverlayForeground()
        foreground.sample(UsageQueryResult(listOf(open), true), 10, 10)
        assertEquals(app, foreground.packageName)
        foreground.sample(UsageQueryResult(listOf(open, next, pause), true), 30, 30)
        assertEquals(other, foreground.packageName)
        foreground.sample(UsageQueryResult(listOf(screenOff, next), true), 40, 40)
        assertNull(foreground.packageName)
    }

    @Test fun aLateStopForTheOldActivityDoesNotCancelTheOpeningOrReplayIt() {
        val foreground = OverlayForeground()
        val first = UsageEventRecord("selected", "First", 1_000, UsageTransitionType.FOREGROUND_RESUMED)
        val second = first.copy(className = "Second", timestampMs = 3_000)
        val lateStop = first.copy(timestampMs = 4_000, type = UsageTransitionType.ACTIVITY_STOPPED)
        val result = UsageQueryResult(listOf(first, second, lateStop), true)
        foreground.sample(result, 5_000, 20_000)
        assertEquals("selected", foreground.packageName)
        assertEquals(1_000L, foreground.startedAt)
        foreground.sample(result, 9_000, 24_000)
        assertEquals(1_000L, foreground.startedAt)
        assertEquals(8_000L, foreground.age(24_000))
        foreground.reset(10_000)
        foreground.sample(result, 11_000, 26_000)
        assertNull(foreground.packageName)
    }

    @Test fun onlyAnExplicitlySelectedNonSensitivePackageCanQualify() {
        val own = "com.cliperoo.app"
        val app = "com.example.social"
        val denied = listOf(own, "com.android.settings", "com.android.permissioncontroller",
            "com.example.bank", "com.example.passwordmanager", "com.google.android.apps.walletnfcrel")
        val selected = (denied + app).toSet()
        assertTrue(overlayPackageAllowed(app, selected, own))
        denied.forEach { assertFalse(it, overlayPackageAllowed(it, selected, own)) }
        assertFalse(overlayPackageAllowed(null, selected, own))
        assertFalse(overlayPackageAllowed("com.example.reader", selected, own))
    }

    @Test fun windowOpacityStaysBelowAndroidTouchThroughLimit() {
        assertTrue(overlayWindowAlpha(.8f) < .8f)
        assertTrue(overlayWindowAlpha(.5f) < .5f)
        assertEquals(0f, overlayWindowAlpha(0f), 0f)
    }
}
