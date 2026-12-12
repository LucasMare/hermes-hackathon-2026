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
import android.util.Log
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
    private val mainHandler = Handler(Looper.getMainLooper())
    private val alive = AtomicBoolean(true)
    private val connecting = AtomicBoolean(false)
    private val delivered = AtomicBoolean(false)
    private var discoveryStarted = false
    private var advertiseRestartRunnable: Runnable? = null
    private var server: BluetoothGattServer? = null
    private var gatt: BluetoothGatt? = null
    private var scanner: BluetoothLeScanner? = null
    private var scan: ScanCallback? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var advertise: AdvertiseCallback? = null

    @Synchronized
    fun host(invite: ClipInvitation) {
        resetDiagnostics()
        check(context.isBleRadioOn()) { "Bluetooth is off or unavailable." }
        check(System.currentTimeMillis() < invite.expiresAt) { "Bluetooth invitation expired. Create a new invitation." }
        ProximityDiagnostics.stage = "Registering GATT service"
        advertiser = adapter?.bluetoothLeAdvertiser ?: error("Bluetooth advertising unavailable")
        val characteristic = BluetoothGattCharacteristic(CHARACTERISTIC,
            BluetoothGattCharacteristic.PROPERTY_READ, BluetoothGattCharacteristic.PERMISSION_READ)
        val service = BluetoothGattService(SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(characteristic)
        }
        Log.d(TAG, "host: opening GATT server and adding service")
        server = manager?.openGattServer(context, object : BluetoothGattServerCallback() {
            override fun onServiceAdded(status: Int, added: BluetoothGattService) = synchronized(this@BleInvitation) {
                if (!alive.get()) return@synchronized
                Log.d(TAG, "onServiceAdded: status=$status")
                if (status != BluetoothGatt.GATT_SUCCESS) {
                    fail("Bluetooth service registration failed ($status)")
                    return@synchronized
                }
                postMain { startHostAdvertising(invite) }
            }

            override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
                synchronized(this@BleInvitation) {
                    if (!alive.get()) return
                    val connected = newState == BluetoothProfile.STATE_CONNECTED
                    ProximityDiagnostics.connected = connected
                    Log.d(TAG, "host onConnectionStateChange: status=$status state=$newState connected=$connected")
                    if (connected) {
                        cancelAdvertiseRestart()
                        ProximityDiagnostics.stage = "Guest connected"
                    } else if (newState == BluetoothProfile.STATE_DISCONNECTED || status != BluetoothGatt.GATT_SUCCESS) {
                        if (System.currentTimeMillis() < invite.expiresAt && context.isBleRadioOn()) {
                            Log.d(TAG, "host: remote disconnected; scheduling advertising restart")
                            scheduleAdvertiseRestart(invite)
                        }
                    }
                }
            }

            override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int,
                                                      requested: BluetoothGattCharacteristic) {
                synchronized(this@BleInvitation) {
                    if (!alive.get()) return
                    val unlocked = context.getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
                    val validUuid = requested.uuid == CHARACTERISTIC
                    val validOffset = offset == 0
                    val notExpired = System.currentTimeMillis() < invite.expiresAt
                    val rejectionReason = when {
                        !unlocked -> "locked"
                        !validUuid -> "invalid_uuid"
                        !validOffset -> "invalid_offset($offset)"
                        !notExpired -> "expired"
                        else -> null
                    }
                    val allowed = rejectionReason == null
                    if (allowed) {
                        Log.d(TAG, "onCharacteristicReadRequest: allowed requestId=$requestId")
                    } else {
                        Log.w(TAG, "onCharacteristicReadRequest: rejected reason=$rejectionReason requestId=$requestId")
                    }
                    runCatching {
                        val sent = server?.sendResponse(device, requestId,
                            if (allowed) BluetoothGatt.GATT_SUCCESS else BluetoothGatt.GATT_FAILURE,
                            offset, if (allowed) invite.code.toByteArray(Charsets.US_ASCII) else null)
                        if (allowed && sent == true) {
                            ProximityDiagnostics.stage = "Invitation token served"
                            Log.d(TAG, "onCharacteristicReadRequest: response sent")
                        } else if (allowed) {
                            Log.w(TAG, "onCharacteristicReadRequest: sendResponse returned $sent")
                        }
                    }.onFailure {
                        Log.w(TAG, "onCharacteristicReadRequest: sendResponse failed", it)
                        fail("Bluetooth invitation read failed")
                    }
                }
            }
        }) ?: error("Bluetooth GATT hosting unavailable")
        check(server?.addService(service) == true) { "Bluetooth service registration failed" }
        ProximityDiagnostics.role = "BLE host"
    }

    @Suppress("DEPRECATION")
    @Synchronized
    fun join(deliver: (String) -> Unit) {
        resetDiagnostics()
        check(context.isBleRadioOn()) { "Bluetooth is off or unavailable." }
        scanner = adapter?.bluetoothLeScanner ?: error("Bluetooth scanning unavailable")
        val connection = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(link: BluetoothGatt, status: Int, state: Int) =
                synchronized(this@BleInvitation) {
                    if (!alive.get() || gatt !== link) return@synchronized
                    val connected = state == BluetoothProfile.STATE_CONNECTED
                    ProximityDiagnostics.connected = connected
                    Log.d(TAG, "onConnectionStateChange: status=$status state=$state connected=$connected")
                    if (status != BluetoothGatt.GATT_SUCCESS || !connected) {
                        fail("Bluetooth link ended (status $status). Retry nearby.")
                        return@synchronized
                    }
                    if (discoveryStarted) return@synchronized
                    discoveryStarted = true
                    progress("Discovering services", "Checking the nearby invitation…")
                    postMain {
                        if (gatt !== link) return@postMain
                        val refreshed = refreshGattCache(link)
                        Log.d(TAG, "refreshGattCache: refreshed=$refreshed; scheduling discoverServices in ${DISCOVERY_DELAY_MS}ms")
                        postMain(DISCOVERY_DELAY_MS) {
                            if (gatt !== link) return@postMain
                            Log.d(TAG, "discoverServices: starting")
                            val started = runCatching { link.discoverServices() }.getOrElse {
                                Log.w(TAG, "discoverServices: threw", it)
                                false
                            }
                            if (!started) {
                                Log.w(TAG, "discoverServices: returned false")
                                fail("Bluetooth service discovery could not start.")
                            }
                        }
                    }
                }

            override fun onServicesDiscovered(link: BluetoothGatt, status: Int) =
                synchronized(this@BleInvitation) {
                    if (!alive.get() || gatt !== link) return@synchronized
                    val service = link.getService(SERVICE)
                    val field = service?.getCharacteristic(CHARACTERISTIC)
                    Log.d(TAG, "onServicesDiscovered: status=$status serviceFound=${service != null} charFound=${field != null}")
                    if (status != BluetoothGatt.GATT_SUCCESS || field == null) {
                        fail("Bluetooth invitation characteristic unavailable (status $status).")
                        return@synchronized
                    }
                    progress("Reading invitation", "Reading the nearby invitation…")
                    postMain(READ_DELAY_MS) {
                        if (gatt !== link) return@postMain
                        Log.d(TAG, "readCharacteristic: starting")
                        val started = runCatching { link.readCharacteristic(field) }.getOrElse {
                            Log.w(TAG, "readCharacteristic: threw", it)
                            false
                        }
                        if (!started) {
                            Log.w(TAG, "readCharacteristic: returned false")
                            fail("Bluetooth invitation read could not start.")
                        }
                    }
                }

            private fun decode(link: BluetoothGatt, field: BluetoothGattCharacteristic, bytes: ByteArray, status: Int) =
                synchronized(this@BleInvitation) {
                    if (!alive.get() || gatt !== link) return@synchronized
                    val code = decodeBleToken(bytes)
                    Log.d(TAG, "onCharacteristicRead: status=$status bytes=${bytes.size} validUuid=${field.uuid == CHARACTERISTIC} validCode=${code != null}")
                    if (status == BluetoothGatt.GATT_SUCCESS && field.uuid == CHARACTERISTIC && code != null) {
                        if (!delivered.compareAndSet(false, true)) return@synchronized
                        ProximityDiagnostics.lastHandshake = "BLE token received"
                        ProximityDiagnostics.stage = "Token received"
                        close()
                        deliver(code)
                    } else {
                        fail("Bluetooth invitation read was invalid or expired (status $status).")
                    }
                }

            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic,
                                              value: ByteArray, status: Int) = decode(gatt, field, value, status)

            override fun onCharacteristicRead(gatt: BluetoothGatt, field: BluetoothGattCharacteristic,
                                              status: Int) = decode(gatt, field, field.value ?: byteArrayOf(), status)
        }
        scan = object : ScanCallback() {
            override fun onScanResult(type: Int, result: ScanResult) = synchronized(this@BleInvitation) {
                if (!alive.get() || !connecting.compareAndSet(false, true)) return@synchronized
                Log.d(TAG, "onScanResult: rssi=${result.rssi}")
                runCatching { scanner?.stopScan(this) }
                progress("Connecting to host", "Connecting to a nearby host…")
                val device = result.device
                postMain {
                    if (gatt != null) return@postMain
                    Log.d(TAG, "connectGatt: starting on main thread")
                    try {
                        val client = device.connectGatt(context, false, connection, BluetoothDevice.TRANSPORT_LE)
                        if (client == null) {
                            Log.w(TAG, "connectGatt: returned null")
                            fail("Bluetooth connection could not start.")
                        } else {
                            gatt = client
                        }
                    } catch (e: RuntimeException) {
                        Log.w(TAG, "connectGatt: threw", e)
                        fail("Could not connect over Bluetooth")
                    }
                }
            }

            override fun onScanFailed(code: Int) {
                Log.w(TAG, "onScanFailed: code=$code")
                fail("Bluetooth discovery failed ($code)")
            }
        }
        Log.d(TAG, "join: starting BLE scan")
        scanner?.startScan(listOf(ScanFilter.Builder().setServiceUuid(ParcelUuid(SERVICE)).build()),
            ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), scan)
        ProximityDiagnostics.role = "BLE guest"
        progress("Scanning", "Looking for a nearby host…")
    }

    private fun resetDiagnostics() {
        ProximityDiagnostics.lastHandshake = null
        ProximityDiagnostics.lastError = null
        ProximityDiagnostics.connected = false
    }

    private fun postMain(delayMs: Long = 0L, block: () -> Unit) {
        if (!alive.get()) return
        val runnable = Runnable {
            synchronized(this@BleInvitation) {
                if (!alive.get()) return@synchronized
                block()
            }
        }
        if (delayMs > 0L) mainHandler.postDelayed(runnable, delayMs) else mainHandler.post(runnable)
    }

    private fun cancelAdvertiseRestart() {
        advertiseRestartRunnable?.let { mainHandler.removeCallbacks(it) }
        advertiseRestartRunnable = null
    }

    private fun scheduleAdvertiseRestart(invite: ClipInvitation) {
        cancelAdvertiseRestart()
        val runnable = Runnable {
            synchronized(this@BleInvitation) {
                advertiseRestartRunnable = null
                if (!alive.get()) return@synchronized
                startHostAdvertising(invite)
            }
        }
        advertiseRestartRunnable = runnable
        mainHandler.postDelayed(runnable, RESTART_ADVERTISE_DELAY_MS)
    }

    private fun startHostAdvertising(invite: ClipInvitation) {
        if (!alive.get()) return
        if (System.currentTimeMillis() >= invite.expiresAt) {
            fail("Bluetooth invitation expired. Create a new invitation.")
            return
        }
        if (!context.isBleRadioOn()) {
            fail("Bluetooth is off or unavailable.")
            return
        }
        advertise?.let { runCatching { advertiser?.stopAdvertising(it) } }
        advertise = null
        val callback = object : AdvertiseCallback() {
            override fun onStartSuccess(settings: AdvertiseSettings?) = synchronized(this@BleInvitation) {
                if (!alive.get() || advertise !== this) return@synchronized
                Log.d(TAG, "onStartSuccess: advertising active")
                progress("Advertising", "Hosting nearby over Bluetooth.")
            }

            override fun onStartFailure(code: Int) = synchronized(this@BleInvitation) {
                if (!alive.get() || advertise !== this) return@synchronized
                Log.w(TAG, "onStartFailure: code=$code")
                fail("Bluetooth advertising failed ($code)")
            }
        }
        advertise = callback
        ProximityDiagnostics.stage = "Starting advertising"
        Log.d(TAG, "host: starting advertising")
        runCatching {
            advertiser?.startAdvertising(AdvertiseSettings.Builder().setConnectable(true)
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY).build(),
                AdvertiseData.Builder().addServiceUuid(ParcelUuid(SERVICE)).build(), callback)
        }.onFailure {
            Log.w(TAG, "host: startAdvertising threw", it)
            fail("Bluetooth advertising unavailable")
        }
    }

    private fun refreshGattCache(link: BluetoothGatt): Boolean = runCatching {
        val method = link.javaClass.getMethod("refresh")
        method.invoke(link) as? Boolean ?: false
    }.onFailure {
        Log.d(TAG, "BluetoothGatt.refresh() unavailable: ${it.javaClass.simpleName}")
    }.getOrDefault(false)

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
        Log.d(TAG, "close: tearing down role=${ProximityDiagnostics.role}")
        cancelAdvertiseRestart()
        mainHandler.removeCallbacksAndMessages(null)
        scan?.let { runCatching { scanner?.stopScan(it) } }
        advertise?.let { runCatching { advertiser?.stopAdvertising(it) } }
        val currentGatt = gatt
        gatt = null
        runCatching { currentGatt?.disconnect() }
        runCatching { currentGatt?.close() }
        val currentServer = server
        server = null
        runCatching { currentServer?.close() }
        ProximityDiagnostics.connected = false
        ProximityDiagnostics.role = "idle"
    }

    private companion object {
        const val TAG = "BleInvitation"
        const val DISCOVERY_DELAY_MS = 200L
        const val READ_DELAY_MS = 50L
        const val RESTART_ADVERTISE_DELAY_MS = 150L
        val SERVICE: UUID = UUID.fromString("cda5276e-aaa9-4c0e-bb4d-6d63ed9bca98")
        val CHARACTERISTIC: UUID = UUID.fromString("22c02d59-03a5-4715-aecd-9c75c1239e1d")
    }
}
