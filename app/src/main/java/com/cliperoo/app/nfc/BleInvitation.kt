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
    @Volatile var lastHandshake: String? = null
    @Volatile var lastError: String? = null
    @Volatile var connected = false
    @Volatile var nfcRole = "idle"
}

@SuppressLint("MissingPermission")
internal class BleInvitation(private val context: Context, private val notice: (String) -> Unit) : AutoCloseable {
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
        advertiser = adapter?.bluetoothLeAdvertiser ?: error("Bluetooth advertising unavailable")
        val characteristic = BluetoothGattCharacteristic(CHARACTERISTIC,
            BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ)
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(characteristic)
        }
        server = manager?.openGattServer(context, object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, added: BluetoothGattService) = synchronized(this@BleInvitation) {
                if (!alive.get()) return@synchronized
                if (status != BluetoothGatt.GATT_SUCCESS) { fail("Bluetooth service registration failed"); return@synchronized }
                advertise = object : AdvertiseCallback() {
                    override fun onStartSuccess(settings: AdvertiseSettings?) = notice("Hosting nearby over Bluetooth.")
                    override fun onStartFailure(code: Int) = fail("Bluetooth advertising failed ($code)")
                }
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
                        server?.sendResponse(device, requestId, if (allowed) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE,
                            offset, if (allowed) invite.code.toByteArray(Charsets.US_ASCII) else null)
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
        scanner = adapter?.bluetoothLeScanner ?: error("Bluetooth scanning unavailable")
        val connection = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(link: BluetoothGatt, status: Int, state: Int) {
                if (!alive.get()) return
                ProximityDiagnostics.connected = state == BluetoothProfile.STATE_CONNECTED
                if (status != BluetoothGatt.GATT_SUCCESS || !ProximityDiagnostics.connected ||
                    runCatching { link.discoverServices() }.getOrDefault(false).not()) fail("Bluetooth connection interrupted. Retry nearby.")
            }
            override fun onServicesDiscovered(link: BluetoothGatt, status: Int) {
                if (!alive.get()) return
                val field = link.getService(SERVICE)?.getCharacteristic(CHARACTERISTIC)
                if (status != BluetoothGatt.GATT_SUCCESS || field == null ||
                    runCatching { link.readCharacteristic(field) }.getOrDefault(false).not()) fail("Bluetooth invitation service unavailable")
            }
            private fun decode(field: BluetoothGattCharacteristic, bytes: ByteArray, status: Int) {
                if (!alive.get()) return
                val code = bytes.toString(Charsets.US_ASCII)
                if (status == BluetoothGatt.GATT_SUCCESS && field.uuid == CHARACTERISTIC && ClipQrCodec.isValidCode(code)) {
                    ProximityDiagnostics.lastHandshake = "BLE token received"
                    deliver(code)
                    close()
                } else fail("Invalid or expired Bluetooth invitation")
            }
            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic,
                                              value: ByteArray, status: Int) = decode(field, value, status)
            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic,
                                              status: Int) = decode(field, field.value ?: byteArrayOf(), status)
        }
        scan = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) = synchronized(this@BleInvitation) {
                if (!alive.get() || !connecting.compareAndSet(false, true)) return@synchronized
                try {
                    scanner?.stopScan(this)
                    gatt = result.device.connectGatt(context, false, connection, BluetoothDevice.TRANSPORT_LE)
                    notice("Connecting to a nearby host…")
                } catch (_: RuntimeException) { fail("Could not connect over Bluetooth") }
            }
            override fun onScanFailed(code: Int) = fail("Bluetooth discovery failed ($code)")
        }
        scanner?.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan)
        ProximityDiagnostics.role = "BLE guest"
        notice("Looking for a nearby host…")
    }

    private fun fail(message: String) {
        if (!alive.get()) return
        ProximityDiagnostics.lastError = message
        notice(message)
        close()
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
