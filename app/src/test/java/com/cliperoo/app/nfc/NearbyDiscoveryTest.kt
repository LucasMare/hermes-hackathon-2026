package com.cliperoo.app.nfc

import org.junit.Assert.*
import org.junit.Test

class NearbyDiscoveryTest {
    @Test fun simultaneousDiscoveryElectsOneHost() {
        val a = NearbyBeacon(10, canHost = true)
        val b = NearbyBeacon(23, canHost = true)
        assertTrue(localHosts(a, b))
        assertFalse(localHosts(b, a))
        assertEquals(a, NearbyBeacon.decode(a.encode()))
    }

    @Test fun prefersCapableDeviceAndAllowsOneReversal() {
        val capable = NearbyBeacon(20, canHost = true)
        val visitor = NearbyBeacon(10, canHost = false)
        assertTrue(localHosts(capable, visitor))
        val failedClient = capable.copy(reversed = true)
        val initialHost = visitor.copy(canHost = true)
        assertTrue(localHosts(failedClient, initialHost))
        assertFalse(localHosts(initialHost, failedClient))
    }

    @Test fun selfAndBusyPeersAreIgnoredAndMultiplePeersRequireSelection() {
        val local = NearbyBeacon(1, canHost = true)
        val a = NearbyBeacon(2, 1, canHost = true, ready = true)
        val b = NearbyBeacon(3, canHost = true)
        assertFalse(local.availableTo(local.id))
        assertTrue(a.availableTo(local.id))
        assertFalse(a.availableTo(b.id))
        assertNull(NearbyBeacon.decode(byteArrayOf(1, 2, 3)))
    }
    @Test fun participantNamesFitTheLegacyScanResponseAndKeepUtf8Intact() {
        assertEquals("Émilia", readNearbyName(nearbyNameBytes("Émilia")))
        assertEquals("長い名", readNearbyName(nearbyNameBytes("長い名前")))
        assertNull(readNearbyName(byteArrayOf(0xc3.toByte(), 0x28)))
        assertNull(nearbyNameBytes("  "))
    }

    @Test fun nfcPrefersTheDeviceThatCanEmulateACard() {
        val reader = NearbyBeacon(1, canHost = false)
        val card = NearbyBeacon(2, canHost = false, canEmulateNfc = true)
        assertFalse(localEmulatesNfc(reader, card))
        assertTrue(localEmulatesNfc(card, reader))
        assertEquals(card, NearbyBeacon.decode(card.encode()))
    }

}
