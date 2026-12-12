package com.cliperoo.app.nfc

internal object NearbyTiming {
    const val AVAILABLE_MS = 5_000L
    const val RECONNECTING_MS = 20_000L
    const val RETAIN_MS = 30_000L
    const val COLLECT_MS = 3_000L
    const val DISCOVERY_MS = 48_000L
    const val CONNECT_MS = 9_000L
}

/** A short-lived local lease keeps a quick Bluetooth exit/re-entry on the same beacon ID. */
internal class NearbyVisitIdentity(private val newId: () -> Long) {
    private data class Visit(val owner: String, val epoch: Int, val id: Long, val at: Long)
    private var recent: Visit? = null

    fun acquire(owner: String, epoch: Int, now: Long): Long {
        val id = recent?.takeIf {
            it.owner == owner && it.epoch == epoch && now - it.at in 0..NearbyTiming.RETAIN_MS
        }?.id ?: newId()
        recent = Visit(owner, epoch, id, now)
        return id
    }

    fun depart(owner: String, id: Long, now: Long) {
        val visit = recent ?: return
        if (visit.owner == owner && visit.id == id) recent = visit.copy(at = now)
    }
}

internal val BluetoothVisitIdentity = NearbyVisitIdentity(NearbyBeacon::sessionId)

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
    private data class Entry<T>(val peer: NearbyParticipant<T>, val position: Long, val namedAt: Long?)
    private val peers = mutableMapOf<Long, Entry<T>>()
    private val retired = linkedMapOf<Long, Long>()
    private var nextPosition = 0L

    fun observe(beacon: NearbyBeacon, endpoint: T, name: String?, seenAt: Long) {
        if (beacon.id == localId) return
        expire(seenAt)
        if (beacon.id in retired) return
        val old = peers[beacon.id]
        if (old != null && seenAt < old.peer.lastSeen) return
        // Use the scanner's endpoint only to replace an older beacon seen on that same endpoint.
        // Profiles with identical names still appear separately.
        val replaced = peers.values.firstOrNull { it.peer.id != beacon.id && it.peer.endpoint == endpoint }
        if (replaced != null) {
            if (seenAt <= replaced.peer.lastSeen) return
            peers.remove(replaced.peer.id)
            if (retired.size >= 48) retired.remove(retired.keys.first())
            retired[replaced.peer.id] = seenAt
        }
        if (old == null && peers.size >= 24) return
        val sameEndpoint = old?.takeIf { it.peer.endpoint == endpoint }
        val peer = NearbyParticipant(beacon, endpoint, name ?: sameEndpoint?.peer?.displayName, seenAt)
        peers[beacon.id] = Entry(peer, old?.position ?: replaced?.position ?: nextPosition++,
            if (name != null) seenAt else sameEndpoint?.namedAt)
    }

    private fun expire(now: Long) {
        peers.values.removeAll { now - it.peer.lastSeen > NearbyTiming.RETAIN_MS }
        retired.values.removeAll { now - it > NearbyTiming.RETAIN_MS }
    }

    fun snapshot(now: Long): List<NearbyParticipant<T>> {
        expire(now)
        return peers.values.sortedBy { it.position }.map { (peer, _, namedAt) ->
            val age = now - peer.lastSeen
            val availability = when {
                age <= NearbyTiming.AVAILABLE_MS -> NearbyAvailability.AVAILABLE
                age <= NearbyTiming.RECONNECTING_MS -> NearbyAvailability.RECONNECTING
                else -> NearbyAvailability.UNAVAILABLE
            }
            peer.copy(displayName = peer.displayName.takeIf { namedAt != null && now - namedAt <= NearbyTiming.RETAIN_MS },
                availability = availability,
                eligible = availability == NearbyAvailability.AVAILABLE && peer.beacon.availableTo(localId))
        }
    }

    fun clear() {
        peers.clear()
        retired.clear()
        nextPosition = 0
    }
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
