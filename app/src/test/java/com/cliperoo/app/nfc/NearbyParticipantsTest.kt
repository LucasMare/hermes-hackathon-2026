package com.cliperoo.app.nfc

import org.junit.Assert.*
import org.junit.Test

class NearbyParticipantsTest {
    private val cache = NearbyParticipants<String>(1)
    private val choice = NearbyChoice()

    @Test fun deduplicatesAndKeepsDiscoveryOrderAcrossNamesAndAdvertisements() {
        cache.observe(NearbyBeacon(3, canHost = true), "old address", null, 100)
        cache.observe(NearbyBeacon(2, canHost = true), "second device", "Same name", 200)
        cache.observe(NearbyBeacon(4, canHost = true), "third device", "Same name", 300)
        cache.observe(NearbyBeacon(3, canHost = true), "new address", "Arrived", 400)
        cache.observe(NearbyBeacon(3, canHost = true), "new address", null, 500)
        cache.observe(NearbyBeacon(3, target = 2, canHost = true), "old address", null, 100)
        val rows = cache.snapshot(500)
        assertEquals(listOf(3L, 2L, 4L), rows.map { it.id })
        assertEquals(listOf("Arrived", "Same name", "Same name"), rows.map { it.displayName })
        assertEquals("new address", rows.first().endpoint)
        assertTrue(rows.first().eligible)
    }

    @Test fun renameUpdatesSameRowAndNamelessPacketsCannotKeepOldNameForever() {
        val peer = NearbyBeacon(2, canHost = true)
        cache.observe(NearbyBeacon(1, canHost = true), "self", "Local name", 0)
        cache.observe(peer, "peer", "Old name", 1)
        cache.observe(peer, "peer", "New name", 100)
        cache.observe(peer, "peer", null, 25_000)
        assertEquals("New name", cache.snapshot(25_000).single().displayName)
        assertNull(cache.snapshot(30_101).single().displayName)
        assertTrue(cache.snapshot(55_001).isEmpty())
    }

    @Test fun changedBeaconOnTheSameEndpointRetiresTheOldRowAndIgnoresDelayedPackets() {
        val old = NearbyBeacon(2, canHost = true)
        val replacement = old.copy(id = 9)
        cache.observe(old, "same endpoint", "Old visit", 100)
        cache.observe(NearbyBeacon(3, canHost = true), "another endpoint", "Friend", 200)
        cache.observe(replacement, "same endpoint", "Friend", 4900)
        cache.observe(old, "same endpoint", "Old visit", 4901)
        cache.observe(replacement, "rotated endpoint", "Friend", 5000)
        val rows = cache.snapshot(5001)
        assertEquals(listOf(9L, 3L), rows.map { it.id })
        assertEquals("rotated endpoint", rows.first().endpoint)
    }

    @Test fun quicklyReopeningBluetoothReusesTheIdentityUntilItsLeaseExpires() {
        var next = 9L
        val ids = NearbyVisitIdentity { next++ }
        val first = ids.acquire("owner", 0, 0)
        ids.depart("owner", first, 40_000)
        assertEquals(first, ids.acquire("owner", 0, 69_000))
        assertNotEquals(first, ids.acquire("owner", 0, 100_000))
        val other = ids.acquire("other owner", 0, 100_001)
        assertNotEquals(other, ids.acquire("other owner", 1, 100_002))
    }

    @Test fun availabilityBoundariesAndRediscoveryKeepTheSameRow() {
        val friend = NearbyBeacon(2, canHost = true)
        cache.observe(friend, "first", null, 0)
        cache.observe(NearbyBeacon(3, canHost = true), "second", null, 2000)
        assertEquals(NearbyAvailability.AVAILABLE, cache.snapshot(5000).first().availability)
        assertEquals(NearbyAvailability.RECONNECTING, cache.snapshot(5001).first().availability)
        assertEquals(NearbyAvailability.RECONNECTING, cache.snapshot(20_000).first().availability)
        val unavailable = cache.snapshot(20_001).first()
        assertEquals(NearbyAvailability.UNAVAILABLE, unavailable.availability)
        assertFalse(unavailable.eligible)
        cache.observe(friend, "rediscovered", null, 25_000)
        assertEquals(listOf(2L, 3L), cache.snapshot(30_000).map { it.id })
        assertTrue(cache.snapshot(30_000).first().eligible)
        assertEquals(listOf(2L), cache.snapshot(32_001).map { it.id })
        assertTrue(cache.snapshot(55_001).isEmpty())
    }

    @Test fun groupRequiresExplicitChoiceAndOnlyReciprocalPeerCanConnect() {
        val a = NearbyBeacon(2, target = 1, canHost = true, ready = true)
        val b = NearbyBeacon(3, canHost = true)
        cache.observe(a, "a", null, 0)
        choice.update(cache.snapshot(1), collecting = false, connecting = false)
        assertEquals(2L, choice.selected)
        cache.observe(b, "b", null, 2)
        choice.update(cache.snapshot(3), collecting = false, connecting = false)
        assertTrue(choice.multiple)
        assertNull(choice.partner(cache.snapshot(3)))
        assertTrue(choice.choose(b.id, cache.snapshot(3)))
        assertFalse(choice.choose(a.id, cache.snapshot(3)))
        assertFalse(choice.allowsLink(cache.snapshot(3).first(), 1, true))
        assertFalse(choice.allowsLink(checkNotNull(choice.partner(cache.snapshot(3))), 1, true))
        cache.observe(b.copy(target = 1), "b", null, 4)
        assertTrue(choice.allowsLink(checkNotNull(choice.partner(cache.snapshot(5))), 1, true))
        assertNull(choice.partner(cache.snapshot(6000)))
        assertEquals(3L, choice.selected)
        choice.release()
        choice.update(cache.snapshot(6000), collecting = false, connecting = false)
        assertNull(choice.selected)
        cache.clear()
        choice.clear()
        assertTrue(cache.snapshot(6000).isEmpty())
        assertFalse(choice.multiple)
    }

    @Test fun scanOnlyDeviceCanUseSoleReadyHostAndNeverSwitchesAnActiveConnection() {
        cache.observe(NearbyBeacon(2, canHost = true, ready = true), "a", null, 0)
        val peers = cache.snapshot(1)
        choice.update(peers, collecting = false, connecting = false)
        assertTrue(choice.allowsLink(peers.single(), 1, localAdvertises = false))
        cache.observe(NearbyBeacon(3, canHost = true), "b", null, 2)
        choice.update(cache.snapshot(3), collecting = false, connecting = true)
        assertEquals(2L, choice.selected)
        assertFalse(choice.allowsLink(cache.snapshot(3).first(), 1, localAdvertises = false))
    }
}
