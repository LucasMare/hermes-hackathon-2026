package com.cliperoo.app.nfc

internal object NearbyTiming {
    const val AVAILABLE_MS = 5_000L
    const val RECONNECTING_MS = 20_000L
    const val RETAIN_MS = 30_000L
    const val COLLECT_MS = 3_000L
    const val DISCOVERY_MS = 48_000L
    const val CONNECT_MS = 9_000L
}

internal enum class NearbyAvailability { AVAILABLE, RECONNECTING, UNAVAILABLE }

internal data class NearbyParticipant<T>(
    val beacon: NearbyBeacon,
    val endpoint: T,
    val displayName: String?,
    val lastSeen: Long,
    val availability: NearbyAvailability = NearbyAvailability.AVAILABLE,
    val eligible: Boolean = false
) {
    val id get() = beacon.id
}

/** Owned by one Clip-it visit. The endpoint is only useful for a fresh local link. */
internal class NearbyParticipants<T>(private val localId: Long) {
    private val peers = linkedMapOf<Long, NearbyParticipant<T>>()

    fun observe(beacon: NearbyBeacon, endpoint: T, name: String?, seenAt: Long) {
        if (beacon.id == localId) return
        expire(seenAt)
        val old = peers[beacon.id]
        if (old != null && seenAt < old.lastSeen) return
        if (old == null && peers.size >= 24) return
        peers[beacon.id] = NearbyParticipant(beacon, endpoint, name ?: old?.displayName, seenAt)
    }

    private fun expire(now: Long) {
        peers.values.removeAll { now - it.lastSeen > NearbyTiming.RETAIN_MS }
    }

    fun snapshot(now: Long): List<NearbyParticipant<T>> {
        expire(now)
        return peers.values.map { peer ->
            val age = now - peer.lastSeen
            val availability = when {
                age <= NearbyTiming.AVAILABLE_MS -> NearbyAvailability.AVAILABLE
                age <= NearbyTiming.RECONNECTING_MS -> NearbyAvailability.RECONNECTING
                else -> NearbyAvailability.UNAVAILABLE
            }
            peer.copy(availability = availability,
                eligible = availability == NearbyAvailability.AVAILABLE && peer.beacon.availableTo(localId))
        }
    }

    fun clear() { peers.clear() }
}

/** A discovered group stays in explicit choice mode even when its advertisements drop out. */
internal class NearbyChoice {
    var selected: Long? = null
        private set
    var multiple = false
        private set
    var explicit = false
        private set

    fun update(peers: List<NearbyParticipant<*>>, collecting: Boolean, connecting: Boolean) {
        if (peers.size > 1 && !multiple) {
            multiple = true
            if (!explicit && !connecting) selected = null
        }
        if (!multiple && !explicit && !connecting && peers.none { it.id == selected }) selected = null
        if (!collecting && !multiple && selected == null)
            selected = peers.singleOrNull { it.eligible }?.id
    }

    fun choose(id: Long, peers: List<NearbyParticipant<*>>): Boolean {
        if ((selected != null && explicit) || peers.none { it.id == id && it.eligible }) return false
        selected = id
        explicit = true
        return true
    }

    fun release() {
        selected = null
        explicit = false
    }

    fun clear() {
        release()
        multiple = false
    }

    fun <T> partner(peers: List<NearbyParticipant<T>>): NearbyParticipant<T>? =
        peers.firstOrNull { it.id == selected && it.eligible }

    fun allowsLink(peer: NearbyParticipant<*>, localId: Long, localAdvertises: Boolean): Boolean {
        if (peer.id != selected || !peer.eligible) return false
        return peer.beacon.target == localId || (!multiple && !localAdvertises && peer.beacon.target == 0L)
    }
}
