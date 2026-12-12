package com.cliperoo.app.nfc

import org.junit.Assert.*
import org.junit.Test

class BleResourcesTest {
    @Test fun obsoleteCallbacksCannotMutateTheNextAttemptAndResourcesCloseExactlyOnce() {
        val history = mutableListOf<String>()
        val released = mutableListOf<String>()
        val owner = BleOwnership(history::add)
        val host = owner.open()
        host.own("server") { released += "server" }
        host.own("advertiser") { released += "advertiser" }
        val guest = owner.open()
        guest.own("scanner") { released += "scanner" }
        assertFalse(host.isCurrent)
        assertTrue(guest.isCurrent)
        host.close("late callback")
        assertEquals(listOf("scanner"), owner.activeResources())
        guest.release("scanner")
        guest.own("client close") { released += "client close" }
        guest.own("client disconnect") { released += "client disconnect" }
        owner.reset()
        owner.reset()
        assertFalse(guest.isCurrent)
        assertEquals(listOf("advertiser", "server", "scanner", "client disconnect", "client close"), released)
    }

    @Test fun onePlatformCleanupFailureDoesNotLeakRemainingResources() {
        val history = mutableListOf<String>()
        val owner = BleOwnership(history::add)
        val attempt = owner.open()
        var closed = false
        attempt.own("server close") { closed = true }
        attempt.own("clear services") { throw SecurityException("not for diagnostics") }
        attempt.close("permission revoked")
        assertTrue(closed)
        assertTrue(history.any { it.contains("clear services threw SecurityException") })
        assertFalse(history.any { it.contains("not for diagnostics") })
    }

    @Test fun hostWaitsForBothAsynchronousSuccessCallbacksAndIgnoresDuplicates() {
        val startup = BleHostStartup()
        assertFalse(startup.isReady)
        assertFalse(startup.advertisingResult(true))
        assertTrue(startup.serviceResult(true))
        assertFalse(startup.isReady)
        assertFalse(startup.serviceResult(true))
        assertTrue(startup.advertisingResult(true))
        assertTrue(startup.isReady)
        assertFalse(startup.advertisingResult(false))

        val failed = BleHostStartup()
        assertTrue(failed.serviceResult(false))
        assertFalse(failed.advertisingResult(true))
        assertFalse(failed.isReady)
    }

    @Test fun rapidOffOnStillInvalidatesThePreviousRadioAttempt() {
        val original = BleRadioState(true)
        assertEquals(original, original.changed(true))
        val restarted = original.changed(false).changed(true)
        assertTrue(restarted.on)
        assertNotEquals(original, restarted)
    }

    @Test fun retryAndScanRegistrationAreBounded() {
        val retry = BleRecoveryBudget()
        assertFalse(retry.mayRetry(false))
        assertTrue(retry.mayRetry(true))
        assertFalse(retry.mayRetry(true))
        val scans = BleScanBudget()
        repeat(4) { assertTrue(scans.take(100L + it)) }
        assertFalse(scans.take(30_099L))
        assertTrue(scans.take(30_100L))
    }
}
