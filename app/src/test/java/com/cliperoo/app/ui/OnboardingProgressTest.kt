package com.cliperoo.app.ui

import com.cliperoo.app.ui.screens.*
import org.junit.Assert.*
import org.junit.Test

class OnboardingProgressTest {
    private val none = WelcomePermissions(false, false, false)
    private val all = WelcomePermissions(true, true, true)

    @Test fun startsAtMeetAndSkipsExistingGrants() {
        val fresh = OnboardingProgress()
        assertEquals(WelcomeStep.MEET, fresh.step)
        assertEquals(WelcomeStep.USAGE, fresh.advance(true, none).step)
        assertEquals(WelcomeStep.APPS, fresh.advance(true, all).step)
        assertEquals(WelcomeStep.APPS, fresh.advance(false, none).step)
    }

    @Test fun returningFromAndroidRequiresARealGrantAndDoesNotRequestAgain() {
        val usage = OnboardingProgress(WelcomeStep.USAGE, attempted = true)
        assertEquals(usage, usage.returned(none))
        val overlay = usage.returned(none.copy(usage = true))
        assertEquals(WelcomeStep.OVERLAY, overlay.step)
        assertFalse(overlay.attempted)
        val notifications = overlay.returned(none.copy(overlay = true))
        assertEquals(WelcomeStep.NOTIFICATIONS, notifications.step)
        assertEquals(WelcomeStep.APPS, notifications.returned(all).step)
    }

    @Test fun canSkipAllPermissionsAndRevisitWithBack() {
        val usage = OnboardingProgress().advance(true, none)
        val overlay = usage.advance(true, none, skip = true)
        val notifications = overlay.advance(true, none, skip = true)
        val apps = notifications.advance(true, none, skip = true)
        val ready = apps.advance(true, all)
        assertEquals(WelcomeStep.READY, ready.step)
        assertEquals(WelcomeActivation(false, false, false), ready.activation(true, true, true, all))
        val back = ready.back(true).back(true)
        assertEquals(WelcomeStep.NOTIFICATIONS, back.step)
        assertFalse(back.returned(all).skipped.contains(WelcomeStep.NOTIFICATIONS))
    }

    @Test fun activationRequiresAgreementAndRechecksPermissionsAtFinish() {
        val ready = OnboardingProgress(WelcomeStep.READY)
        assertFalse(ready.activation(true, false, true, all).monitor)
        assertFalse(ready.activation(true, true, false, all).monitor)
        assertFalse(ready.activation(true, true, true, all.copy(usage = false)).monitor)
        assertEquals(WelcomeActivation(true, false, true), ready.activation(true, true, true, all.copy(overlay = false)))
        assertEquals(WelcomeActivation(true, true, false), ready.activation(true, true, true, all.copy(notifications = false)))
    }
}
