package com.cliperoo.app.nfc

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.os.SystemClock
import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.data.ClipQrCodec
import java.util.UUID

internal fun blePermissions(host: Boolean): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
    arrayOf(Manifest.permission.BLUETOOTH_CONNECT,
        if (host) Manifest.permission.BLUETOOTH_ADVERTISE else Manifest.permission.BLUETOOTH_SCAN)
} else if (host) emptyArray() else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

internal fun Context.hasBlePermissions(host: Boolean) =
    blePermissions(host).all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

@SuppressLint("MissingPermission")
internal fun Context.bleAdapterState(): Int = runCatching {
    getSystemService(BluetoothManager::class.java)?.adapter?.state ?: BluetoothAdapter.ERROR
}.getOrDefault(BluetoothAdapter.ERROR)

internal fun Context.isBleRadioOn() = bleAdapterState() == BluetoothAdapter.STATE_ON

internal fun decodeBleToken(value: ByteArray): String? =
    value.toString(Charsets.US_ASCII).takeIf(ClipQrCodec::isValidCode)

internal data class BleFailure(val message: String, val retryable: Boolean)

/** One short-lived host or guest attempt. No Android Bluetooth callback touches ownership off main. */
@SuppressLint("MissingPermission")
internal class BleInvitation(
    private val context: Context,
    private val notice: (String) -> Unit,
    private val failed: (BleFailure) -> Unit,
) : AutoCloseable {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val attempt = ownership.open()
    private var stage = ""
    private val hostStartup = BleHostStartup()

    init {
        ProximityDiagnostics.connected = false
        attempt.own("pending callbacks") {
            main.removeCallbacksAndMessages(null)
            ProximityDiagnostics.connected = false
            ProximityDiagnostics.role = "idle"
        }
    }

    private fun record(message: String) = ProximityDiagnostics.record("#${attempt.generation} $message")

    private fun progress(next: String, message: String) {
        stage = next
        ProximityDiagnostics.stage = next
        record(next)
        notice(message)
    }

    private fun enqueue(delayMs: Long = 0, action: () -> Unit) {
        main.postDelayed({
            if (attempt.isCurrent) {
                try {
                    action()
                } catch (error: RuntimeException) {
                    fail("$stage threw ${error.javaClass.simpleName}.", error !is SecurityException)
                }
            }
        }, delayMs)
    }

    private fun fail(message: String, retryable: Boolean = true) {
        if (!attempt.isCurrent) return
        record("failed at $stage | $message")
        ProximityDiagnostics.lastError = message
        close()
        failed(BleFailure(message, retryable))
    }

    fun host(invite: ClipInvitation, beacon: NearbyBeacon? = null, nearbyName: ByteArray? = null, ready: () -> Unit) {
        ProximityDiagnostics.role = "BLE host"
        record(ProximityDiagnostics.environment(context))
        if (System.currentTimeMillis() >= invite.expiresAt) {
            fail("Bluetooth invitation expired. Create a new invitation.", false)
            return
        }
        enqueue {
            progress("Acquire advertiser", "Preparing Bluetooth host…")
            val advertiser = manager?.adapter?.bluetoothLeAdvertiser
            if (advertiser == null) {
                fail("Android did not provide a BLE advertiser. Try joining as guest if this phone cannot host.")
                return@enqueue
            }
            registerHost(invite, advertiser, beacon, nearbyName, ready)
        }
    }

    private fun registerHost(invite: ClipInvitation, advertiser: BluetoothLeAdvertiser, beacon: NearbyBeacon?,
                             nearbyName: ByteArray?, ready: () -> Unit) {
        progress("Open GATT server", "Preparing Bluetooth host…")
        val peers = mutableSetOf<BluetoothDevice>()
        var server: BluetoothGattServer? = null
        val callbacks = object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, added: BluetoothGattService) = enqueue {
                record("onServiceAdded status=$status expectedService=${added.uuid == SERVICE}")
                val registered = status == BluetoothGatt.GATT_SUCCESS && added.uuid == SERVICE
                if (!hostStartup.serviceResult(registered)) return@enqueue
                if (!registered)
                    fail("Bluetooth GATT registration failed (status $status).")
                else startAdvertising(invite, advertiser, beacon, nearbyName, ready)
            }

            override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) = enqueue {
                if (newState == BluetoothProfile.STATE_CONNECTED) peers.add(device)
                if (newState == BluetoothProfile.STATE_DISCONNECTED) peers.remove(device)
                ProximityDiagnostics.connected = peers.isNotEmpty()
                record("host onConnectionStateChange status=$status state=$newState peers=${peers.size}")
                // The legacy advertiser stays registered until explicitly stopped. A disconnect
                // alone is no reason to replace its callback or register another advertiser.
            }

            override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int,
                                                      requested: BluetoothGattCharacteristic) = enqueue {
                val unlocked = context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
                val valid = requested.uuid == CHARACTERISTIC && offset == 0
                val fresh = System.currentTimeMillis() < invite.expiresAt
                val allowed = hostStartup.isReady && unlocked && valid && fresh
                val status = when {
                    allowed -> BluetoothGatt.GATT_SUCCESS
                    offset != 0 -> BluetoothGatt.GATT_INVALID_OFFSET
                    else -> BluetoothGatt.GATT_FAILURE
                }
                val sent = server?.sendResponse(device, requestId, status, offset,
                    if (allowed) invite.code.toByteArray(Charsets.US_ASCII) else null)
                record("host read status=$status returned=$sent offset=$offset unlocked=$unlocked validUuid=${requested.uuid == CHARACTERISTIC} fresh=$fresh")
                if (allowed && sent == true) ProximityDiagnostics.lastHandshake = "BLE token served"
            }
        }
        val opened = manager?.openGattServer(context, callbacks)
        record("openGattServer returned ${if (opened == null) "null" else "server"}")
        if (opened == null) {
            fail("Android could not open a Bluetooth GATT server.")
            return
        }
        server = opened
        attempt.own("GATT server close") { server = null; opened.close() }
        attempt.own("GATT server clear services") { opened.clearServices() }
        attempt.own("GATT server disconnect peers") {
            var failure: RuntimeException? = null
            peers.forEach { peer ->
                try { opened.cancelConnection(peer) } catch (error: RuntimeException) { failure = error }
            }
            peers.clear()
            failure?.let { throw it }
        }
        progress("Register GATT service", "Registering Bluetooth invitation…")
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(BluetoothGattCharacteristic(CHARACTERISTIC,
                BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ))
        }
        val accepted = opened.addService(service)
        record("addService returned $accepted")
        if (!accepted) fail("Android rejected Bluetooth service registration.")
    }

    private fun startAdvertising(invite: ClipInvitation, advertiser: BluetoothLeAdvertiser, beacon: NearbyBeacon?,
                                 nearbyName: ByteArray?, ready: () -> Unit) {
        if (System.currentTimeMillis() >= invite.expiresAt) {
            fail("Bluetooth invitation expired. Create a new invitation.", false)
            return
        }
        progress("Start legacy advertising", "Starting Bluetooth advertising…")
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settings: AdvertiseSettings?) {
                main.post {
                    if (!attempt.isCurrent) {
                        runCatching { advertiser.stopAdvertising(this) }
                        return@post
                    }
                    if (!hostStartup.advertisingResult(true)) return@post
                    record("onStartSuccess mode=${settings?.mode} connectable=${settings?.isConnectable}")
                    progress("Advertising", "Hosting nearby over Bluetooth.")
                    ready()
                }
            }

            override fun onStartFailure(code: Int) = enqueue {
                record("onStartFailure advertiseCode=$code")
                if (!hostStartup.advertisingResult(false)) return@enqueue
                fail("Bluetooth advertising failed (code $code).",
                    code == ADVERTISE_FAILED_TOO_MANY_ADVERTISERS || code == ADVERTISE_FAILED_INTERNAL_ERROR ||
                        code == ADVERTISE_FAILED_ALREADY_STARTED)
            }
        }
        // One 128-bit UUID (18 bytes with AD header), plus 3 bytes for legacy flags.
        val payload = AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE))
            .setIncludeDeviceName(false).setIncludeTxPowerLevel(false).addNearbyName(nearbyName).build()
        attempt.own("advertising callback") { advertiser.stopAdvertising(callback) }
        val settings = AdvertiseSettings.Builder().setConnectable(true)
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTimeout(if (beacon != null) NearbyTiming.DISCOVERY_MS.toInt() else 0).build()
        if (beacon == null) advertiser.startAdvertising(settings, payload, callback)
        else advertiser.startAdvertising(settings, nearbyAdvertisement(beacon), payload, callback)
    }

    fun join(target: BluetoothDevice? = null, deliver: (String) -> Unit) {
        ProximityDiagnostics.role = "BLE guest"
        record(ProximityDiagnostics.environment(context))
        enqueue {
            if (target != null) {
                connect(target, deliver)
                return@enqueue
            }
            progress("Acquire scanner", "Preparing Bluetooth discovery…")
            val scanner = manager?.adapter?.bluetoothLeScanner
            if (scanner == null) {
                fail("Android did not provide a BLE scanner.")
                return@enqueue
            }
            if (!scanBudget.take(SystemClock.elapsedRealtime())) {
                fail("Bluetooth scans started too often. Wait up to 30 seconds before trying again.", false)
                return@enqueue
            }
            val callback = object : ScanCallback() {
                override fun onScanResult(type: Int, result: ScanResult) = enqueue {
                    if (stage != "Scanning") return@enqueue
                    record("scan matched service")
                    attempt.release("scan callback")
                    connect(result.device, deliver)
                }

                override fun onScanFailed(code: Int) = enqueue {
                    if (stage != "Scanning") return@enqueue
                    record("onScanFailed scanCode=$code")
                    fail(if (code == SCAN_FAILED_SCANNING_TOO_FREQUENTLY) "Android throttled Bluetooth scans. Wait 30 seconds and retry."
                        else "Bluetooth discovery failed (code $code).",
                        code == SCAN_FAILED_APPLICATION_REGISTRATION_FAILED || code == SCAN_FAILED_INTERNAL_ERROR)
                }
            }
            progress("Scanning", "Looking for a nearby host…")
            attempt.own("scan callback") { scanner.stopScan(callback) }
            scanner.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
                ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        }
    }

    @Suppress("DEPRECATION")
    private fun connect(device: BluetoothDevice, deliver: (String) -> Unit) {
        progress("Connect GATT client", "Connecting to a nearby host…")
        var client: BluetoothGatt? = null
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(link: BluetoothGatt, status: Int, state: Int) = enqueue {
                if (client !== link) return@enqueue
                record("guest onConnectionStateChange status=$status state=$state")
                if (status != BluetoothGatt.GATT_SUCCESS || state == BluetoothProfile.STATE_DISCONNECTED) {
                    fail("Bluetooth link ended (status $status).")
                } else if (state == BluetoothProfile.STATE_CONNECTED && stage == "Connect GATT client") {
                    ProximityDiagnostics.connected = true
                    progress("Discover GATT services", "Checking the nearby invitation…")
                    // Keep the team's connection settling interval without the hidden cache API.
                    enqueue(200) discover@{
                        if (client !== link || stage != "Discover GATT services") return@discover
                        val accepted = link.discoverServices()
                        record("discoverServices returned $accepted")
                        if (!accepted) fail("Bluetooth service discovery could not start.")
                    }
                }
            }

            override fun onServicesDiscovered(link: BluetoothGatt, status: Int) = enqueue {
                if (client !== link || stage != "Discover GATT services") return@enqueue
                val field = link.getService(SERVICE)?.getCharacteristic(CHARACTERISTIC)
                record("onServicesDiscovered status=$status expectedCharacteristic=${field != null}")
                if (status != BluetoothGatt.GATT_SUCCESS || field == null) {
                    fail("Bluetooth invitation characteristic unavailable (status $status).")
                } else {
                    progress("Read invitation", "Reading the nearby invitation…")
                    enqueue(50) read@{
                        if (client !== link || stage != "Read invitation") return@read
                        val accepted = link.readCharacteristic(field)
                        record("readCharacteristic returned $accepted")
                        if (!accepted) fail("Bluetooth invitation read could not start.")
                    }
                }
            }

            private fun decode(link: BluetoothGatt, field: BluetoothGattCharacteristic, bytes: ByteArray, status: Int) = enqueue {
                if (client !== link || stage != "Read invitation") return@enqueue
                val code = decodeBleToken(bytes)
                record("onCharacteristicRead status=$status bytes=${bytes.size} validToken=${code != null}")
                if (status == BluetoothGatt.GATT_SUCCESS && field.uuid == CHARACTERISTIC && code != null) {
                    ProximityDiagnostics.lastHandshake = "BLE token received"
                    progress("Token received", "Joining the nearby invitation…")
                    attempt.close("token received")
                    deliver(code)
                } else fail("Bluetooth invitation read was invalid or expired (status $status).", false)
            }

            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic,
                                              value: ByteArray, status: Int) = decode(gatt, field, value.copyOf(), status)
            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic, status: Int) =
                decode(gatt, field, field.value?.copyOf() ?: byteArrayOf(), status)
        }
        val opened = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        record("connectGatt returned ${if (opened == null) "null" else "client"}")
        if (opened == null) {
            fail("Bluetooth connection could not start.")
            return
        }
        client = opened
        attempt.own("GATT client close") { client = null; opened.close() }
        attempt.own("GATT client disconnect") { opened.disconnect() }
    }

    override fun close() { attempt.close("attempt ended") }

    companion object {
        internal val SERVICE: UUID = UUID.fromString("cda5276e-aaa9-4c0e-bb4d-6d63ed9bca98")
        private val CHARACTERISTIC: UUID = UUID.fromString("22c02d59-03a5-4715-aecd-9c75c1239e1d")
        private val ownership = BleOwnership(ProximityDiagnostics::record)
        internal val scanBudget = BleScanBudget()

        fun activeResources() = ownership.activeResources()

        fun resetTransport() { ownership.reset() }
    }
}
