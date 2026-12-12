package com.cliperoo.app.nfc

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.data.ClipQrCodec
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

internal fun blePermissions(host: Boolean): Array<String> = if (Build.VERSION.SDK_INT >= 31) {
    arrayOf(Manifest.permission.BLUETOOTH_CONNECT,
        if (host) Manifest.permission.BLUETOOTH_ADVERTISE else Manifest.permission.BLUETOOTH_SCAN)
} else if (host) emptyArray() else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

internal fun Context.hasBlePermissions(host: Boolean) =
    blePermissions(host).all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }

internal object ProximityDiagnostics {
    @Volatile var role = "idle"
    @Volatile var stage = "Idle"
    @Volatile var lastHandshake: String? = null
    @Volatile var lastError: String? = null
    @Volatile var connected = false
    @Volatile var nfcRole = "idle"
}

@SuppressLint("MissingPermission")
internal fun Context.isBleRadioOn(): Boolean =
    runCatching { getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)

internal fun decodeBleToken(value: ByteArray): String? =
    value.toString(Charsets.US_ASCII).takeIf(ClipQrCodec::isValidCode)

@SuppressLint("MissingPermission")
internal class BleInvitation(
    private val context: Context,
    private val notice: (String) -> Unit,
    private val failed: (String) -> Unit,
) : AutoCloseable {
    private val manager = context.getSystemService(BluetoothManager::class.java)
    private val adapter get() = manager?.adapter
    private val alive = AtomicBoolean(true)
    private val connecting = AtomicBoolean(false)
    private var server: BluetoothGattServer? = null
    private var gatt: BluetoothGatt? = null
    private var scanner: BluetoothLeScanner? = null
    private var scan: ScanCallback? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertise: AdvertiseCallback? = null

    @Synchronized
    fun host(invite: ClipInvitation) {
        check(context.isBleRadioOn()) { "Bluetooth is off or unavailable." }
        check(System.currentTimeMillis() < invite.expiresAt) { "Bluetooth invitation expired. Create a new invitation." }
        ProximityDiagnostics.lastError = null
        ProximityDiagnostics.stage = "Registering GATT service"
        advertiser = adapter?.bluetoothLeAdvertiser ?: error("Bluetooth advertising unavailable")
        val characteristic = BluetoothGattCharacteristic(CHARACTERISTIC,
            BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ)
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(characteristic)
        }
        server = manager?.openGattServer(context, object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, added: BluetoothGattService) = synchronized(this@BleInvitation) {
                if (!alive.get()) return@synchronized
                if (status != BluetoothGatt.GATT_SUCCESS) { fail("Bluetooth service registration failed ($status)"); return@synchronized }
                advertise = object : AdvertiseCallback() {
                    override fun onStartSuccess(settings: AdvertiseSettings?) = synchronized(this@BleInvitation) {
                        if (alive.get()) progress("Advertising", "Hosting nearby over Bluetooth.")
                    }
                    override fun onStartFailure(code: Int) = fail("Bluetooth advertising failed ($code)")
                }
                ProximityDiagnostics.stage = "Starting advertising"
                runCatching {
                    advertiser?.startAdvertising(AdvertiseSettings.Builder().setConnectable(true)
                        .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).build(),
                        AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE)).build(), advertise)
                }.onFailure { fail("Bluetooth advertising unavailable") }
                Unit
            }
            override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int,
                                                      requested: BluetoothGattCharacteristic) {
                synchronized(this@BleInvitation) {
                    if (!alive.get()) return
                    val unlocked = context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
                    val allowed = unlocked && offset == 0 && requested.uuid == CHARACTERISTIC &&
                        System.currentTimeMillis() < invite.expiresAt
                    runCatching {
                        val sent = server?.sendResponse(device, requestId, if (allowed) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE,
                            offset, if (allowed) invite.code.toByteArray(Charsets.US_ASCII) else null)
                        if (allowed && sent == true) ProximityDiagnostics.stage = "Invitation token served"
                    }.onFailure { fail("Bluetooth invitation read failed") }
                }
            }
        }) ?: error("Bluetooth GATT hosting unavailable")
        check(server?.addService(service) == true) { "Bluetooth service registration failed" }
        ProximityDiagnostics.role = "BLE host"
    }

    @Suppress("DEPRECATION")
    @Synchronized
    fun join(deliver: (String) -> Unit) {
        check(context.isBleRadioOn()) { "Bluetooth is off or unavailable." }
        ProximityDiagnostics.lastError = null
        scanner = adapter?.bluetoothLeScanner ?: error("Bluetooth scanning unavailable")
        val connection = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(link: BluetoothGatt, status: Int, state: Int) =
                synchronized(this@BleInvitation) {
                    if (!alive.get() || gatt !== link) return@synchronized
                    ProximityDiagnostics.connected = state == BluetoothProfile.STATE_CONNECTED
                    if (status != BluetoothGatt.GATT_SUCCESS || !ProximityDiagnostics.connected) {
                        fail("Bluetooth link ended (status $status). Retry nearby.")
                        return@synchronized
                    }
                    progress("Discovering services", "Checking the nearby invitation…")
                    if (!runCatching { link.discoverServices() }.getOrDefault(false))
                        fail("Bluetooth service discovery could not start.")
                }
            override fun onServicesDiscovered(link: BluetoothGatt, status: Int) =
                synchronized(this@BleInvitation) {
                    if (!alive.get() || gatt !== link) return@synchronized
                    val field = link.getService(SERVICE)?.getCharacteristic(CHARACTERISTIC)
                    if (status != BluetoothGatt.GATT_SUCCESS || field == null) {
                        fail("Bluetooth invitation characteristic unavailable (status $status).")
                        return@synchronized
                    }
                    progress("Reading invitation", "Reading the nearby invitation…")
                    if (!runCatching { link.readCharacteristic(field) }.getOrDefault(false))
                        fail("Bluetooth invitation read could not start.")
                }
            private fun decode(link: BluetoothGatt, field: BluetoothGattCharacteristic, bytes: ByteArray, status: Int) =
                synchronized(this@BleInvitation) {
                    if (!alive.get() || gatt !== link) return@synchronized
                    val code = decodeBleToken(bytes)
                    if (status == BluetoothGatt.GATT_SUCCESS && field.uuid == CHARACTERISTIC && code != null) {
                        ProximityDiagnostics.lastHandshake = "BLE token received"
                        ProximityDiagnostics.stage = "Token received"
                        close()
                        deliver(code)
                    } else fail("Bluetooth invitation read was invalid or expired (status $status).")
                }
            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic,
                                              value: ByteArray, status: Int) = decode(gatt, field, value, status)
            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic,
                                              status: Int) = decode(gatt, field, field.value ?: byteArrayOf(), status)
        }
        scan = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) = synchronized(this@BleInvitation) {
                if (!alive.get() || !connecting.compareAndSet(false, true)) return@synchronized
                try {
                    scanner?.stopScan(this)
                    gatt = result.device.connectGatt(context, false, connection, BluetoothDevice.TRANSPORT_LE)
                    if (gatt == null) fail("Bluetooth connection could not start.")
                    else progress("Connecting to host", "Connecting to a nearby host…")
                } catch (_: RuntimeException) { fail("Could not connect over Bluetooth") }
            }
            override fun onScanFailed(code: Int) = fail("Bluetooth discovery failed ($code)")
        }
        scanner?.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan)
        ProximityDiagnostics.role = "BLE guest"
        progress("Scanning", "Looking for a nearby host…")
    }

    private fun progress(stage: String, message: String) {
        ProximityDiagnostics.stage = stage
        notice(message)
    }

    @Synchronized
    private fun fail(message: String) {
        if (!alive.get()) return
        ProximityDiagnostics.lastError = message
        close()
        failed(message)
    }

    @Synchronized
    override fun close() {
        if (!alive.getAndSet(false)) return
        scan?.let { runCatching { scanner?.stopScan(it) } }
        advertise?.let { runCatching { advertiser?.stopAdvertising(it) } }
        runCatching { gatt?.close() }
        runCatching { server?.close() }
        ProximityDiagnostics.connected = false
        ProximityDiagnostics.role = "idle"
    }

    private companion object {
        val SERVICE: UUID = UUID.fromString("cda5276e-aaa9-4c0e-bb4d-6d63ed9bca98")
        val CHARACTERISTIC: UUID = UUID.fromString("22c02d59-03a5-4715-aecd-9c75c1239e1d")
    }
}
