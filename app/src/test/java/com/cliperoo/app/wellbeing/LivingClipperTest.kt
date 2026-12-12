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
        assertEquals(app, overlayForeground(listOf(open)))
        assertNull(overlayForeground(listOf(pause), app))
        assertEquals(other, overlayForeground(listOf(next, pause), app))
        assertNull(overlayForeground(listOf(screenOff, next), app))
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
