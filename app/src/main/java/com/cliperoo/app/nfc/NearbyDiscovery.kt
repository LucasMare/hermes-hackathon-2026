package com.cliperoo.app.nfc

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.*
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import java.nio.ByteBuffer
import java.security.SecureRandom

internal data class NearbyBeacon(
    val id: Long,
    val target: Long = 0,
    val canHost: Boolean,
    val ready: Boolean = false,
    val reversed: Boolean = false,
    val canEmulateNfc: Boolean = false,
) {
    val label: String get() = "Clipper " + id.toULong().toString(16).padStart(16, '0').takeLast(6).uppercase()

    fun encode(): ByteArray = ByteBuffer.allocate(20)
        .put(0x43).put(0x4c).put(1)
        .put(((if (canHost) 1 else 0) + (if (ready) 2 else 0) + (if (reversed) 4 else 0) + (if (canEmulateNfc) 8 else 0)).toByte())
        .putLong(id).putLong(target).array()

    companion object {
        private val random = SecureRandom()
        fun sessionId(): Long = random.nextLong().let { if (it == 0L) 1L else it }

        fun decode(bytes: ByteArray?): NearbyBeacon? {
            if (bytes?.size != 20) return null
            val data = ByteBuffer.wrap(bytes)
            if (data.get() != 0x43.toByte() || data.get() != 0x4c.toByte() || data.get() != 1.toByte()) return null
            val flags = data.get().toInt()
            val id = data.long
            val target = data.long
            if (id == 0L || id == target || flags !in 0..15 || flags and 6 != 0 && flags and 1 == 0) return null
            return NearbyBeacon(id, target, flags and 1 != 0, flags and 2 != 0, flags and 4 != 0, flags and 8 != 0)
        }
    }
}

internal fun NearbyBeacon.availableTo(id: Long) = this.id != id && (target == 0L || target == id)

internal fun localHosts(local: NearbyBeacon, peer: NearbyBeacon): Boolean {
    if (local.canHost != peer.canHost) return local.canHost
    if (local.reversed != peer.reversed) return local.reversed
    return local.id.toULong() < peer.id.toULong()
}

private const val DISCOVERY_MARKER = 0xffff
internal fun nearbyAdvertisement(beacon: NearbyBeacon): AdvertiseData = AdvertiseData.Builder()
    .addManufacturerData(DISCOVERY_MARKER, beacon.encode()).build()

private const val DISCOVERY_NAME_MARKER = 0xfffe
// A legacy scan response has 31 bytes. The 128-bit GATT UUID and AD headers leave nine.
private const val MAX_NEARBY_NAME_BYTES = 9

private fun String.visibleNearbyName(): String = filterNot {
    Character.isISOControl(it) || Character.getType(it) == Character.FORMAT.toInt()
}.trim()

internal fun nearbyNameBytes(raw: String): ByteArray? {
    val name = raw.visibleNearbyName()
    val bounded = StringBuilder()
    var bytes = 0
    var index = 0
    while (index < name.length) {
        val point = name.codePointAt(index)
        // Advance by a full code point so a multibyte name stays valid UTF-8.
        val chars = String(Character.toChars(point))
        bytes += chars.encodeToByteArray().size
        if (bytes > MAX_NEARBY_NAME_BYTES) break
        bounded.append(chars)
        index += Character.charCount(point)
    }
    return bounded.toString().trimEnd().takeIf { it.isNotBlank() }?.encodeToByteArray()
}

internal fun readNearbyName(bytes: ByteArray?): String? =
    bytes?.takeIf { it.size in 1..MAX_NEARBY_NAME_BYTES }?.let {
        runCatching { it.decodeToString(throwOnInvalidSequence = true).visibleNearbyName() }
            .getOrNull()?.takeIf(String::isNotBlank)
    }

internal fun AdvertiseData.Builder.addNearbyName(name: ByteArray?) = apply {
    name?.let { addManufacturerData(DISCOVERY_NAME_MARKER, it) }
}

/** A single scan for the whole rendezvous. The selected device goes to the existing GATT client. */
@SuppressLint("MissingPermission")
internal class NearbyDiscovery(
    context: Context, private val name: ByteArray?, private val participants: NearbyParticipants<BluetoothDevice>
) : AutoCloseable {
    private val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val scanner = if (context.hasBlePermissions(false)) runCatching { adapter?.bluetoothLeScanner }.getOrNull() else null
    private val advertiser = if (context.hasBlePermissions(true)) runCatching { adapter?.bluetoothLeAdvertiser }.getOrNull() else null
    private val handler = Handler(Looper.getMainLooper())
    private var closed = false
    private var scan: ScanCallback? = null
    private var advertised: NearbyBeacon? = null
    private var scout: AdvertiseCallback? = null
    private var advertiseFailed = false
    var scanFailed = false
        private set
    val canAdvertise get() = advertiser != null && !advertiseFailed
    val canScan get() = scanner != null && !scanFailed

    private fun scanCallback(startedAt: Long) = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val beacon = NearbyBeacon.decode(result.scanRecord?.getManufacturerSpecificData(DISCOVERY_MARKER)) ?: return
            handler.post {
                if (!closed && scan === this) {
                    val now = SystemClock.elapsedRealtime()
                    val reported = java.util.concurrent.TimeUnit.NANOSECONDS.toMillis(result.timestampNanos)
                    val observed = if (reported > 0) minOf(reported, now) else now
                    if (observed < startedAt || now - observed > NearbyTiming.AVAILABLE_MS) return@post
                    participants.observe(beacon, result.device,
                        readNearbyName(result.scanRecord?.getManufacturerSpecificData(DISCOVERY_NAME_MARKER)), observed)
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            handler.post {
                if (!closed && scan === this) {
                    scanFailed = true
                    stopScan()
                    ProximityDiagnostics.record("Nearby scan callback failed status=$errorCode")
                }
            }
        }
    }

    fun start() {
        if (scanner == null || scan != null || scanFailed || closed) return
        if (!BleInvitation.scanBudget.take(SystemClock.elapsedRealtime())) {
            scanFailed = true
            return
        }
        try {
            val callback = scanCallback(SystemClock.elapsedRealtime())
            scan = callback
            scanner.startScan(listOf(ScanFilter.Builder()
                .setManufacturerData(DISCOVERY_MARKER, byteArrayOf(0x43, 0x4c, 1)).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
            ProximityDiagnostics.record("Nearby scan started")
        } catch (_: RuntimeException) {
            scanFailed = true
            stopScan()
        }
    }

    fun stopScan() {
        val callback = scan ?: return
        scan = null
        runCatching { scanner?.stopScan(callback) }
        ProximityDiagnostics.record("Nearby scan stopped")
    }

    fun beacon(data: NearbyBeacon?) {
        if (advertised == data) return
        scout?.let { runCatching { advertiser?.stopAdvertising(it) } }
        scout = null
        advertised = data
        if (data == null || !canAdvertise || closed) return
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                handler.post {
                    // Android may acknowledge a pending start after it was retired.
                    if (closed || scout !== this) runCatching { advertiser?.stopAdvertising(this) }
                }
            }

            override fun onStartFailure(errorCode: Int) {
                handler.post {
                    if (!closed && scout === this) {
                        advertiseFailed = true
                        ProximityDiagnostics.record("Nearby beacon failed status=$errorCode")
                    }
                }
            }
        }
        scout = callback
        runCatching {
            advertiser?.startAdvertising(
                AdvertiseSettings.Builder().setConnectable(false)
                    .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                    .setTimeout(NearbyTiming.DISCOVERY_MS.toInt()).build(),
                nearbyAdvertisement(data), AdvertiseData.Builder().addNearbyName(name).build(), callback
            )
        }.onFailure { advertiseFailed = true }
    }

    override fun close() {
        if (closed) return
        beacon(null)
        closed = true
        stopScan()
        handler.removeCallbacksAndMessages(null)
    }
}
