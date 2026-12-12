package com.cliperoo.app.nfc

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal object ProximityDiagnostics {
    @Volatile var role = "idle"
    @Volatile var stage = "Idle"
    @Volatile var lastHandshake: String? = null
    @Volatile var lastError: String? = null
    @Volatile var connected = false
    @Volatile var nfcRole = "idle"

    private val entries = ArrayDeque<String>()
    private val reset = MutableStateFlow(0)
    val resetEpoch = reset.asStateFlow()

    // Pass only local stage names, capability flags, status codes and exception class names.
    @Synchronized fun record(message: String) {
        if (entries.size == 100) entries.removeFirst()
        entries.addLast("${Instant.now()} $message")
        if (com.cliperoo.app.BuildConfig.DEBUG) android.util.Log.d("CliperooProximity", message)
    }

    @SuppressLint("MissingPermission")
    fun environment(context: Context): String {
        val adapter = context.getSystemService(BluetoothManager::class.java)?.adapter
        fun capability(read: () -> Boolean?) = runCatching { read()?.toString() ?: "unavailable" }
            .getOrElse { it.javaClass.simpleName }
        val permissions = (blePermissions(true).asList() + blePermissions(false).asList()).distinct()
        val grants = permissions.joinToString { permission ->
            "${permission.substringAfterLast('.')}=${context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED}"
        }
        return "${Build.MANUFACTURER} ${Build.MODEL} Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})" +
            " | adapter=${context.bleAdapterState()} LE=${context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)}" +
            " multiAdv=${capability { adapter?.isMultipleAdvertisementSupported }}" +
            " advertiser=${capability { adapter?.let { it.bluetoothLeAdvertiser != null } }}" +
            " scanner=${capability { adapter?.let { it.bluetoothLeScanner != null } }} | $grants"
    }

    @Synchronized fun report(context: Context): String =
        (listOf(environment(context), "Role=$role | stage=$stage | connected=$connected | NFC=$nfcRole",
            "Owned resources · ${BleInvitation.activeResources().joinToString().ifBlank { "none" }}") + entries)
            .joinToString("\n")

    fun resetTransport() {
        record("Local BLE reset requested")
        BleInvitation.resetTransport()
        reset.value++
        stage = "Idle"
        lastError = null
        lastHandshake = null
    }

    fun firebase(operation: String, success: Boolean, error: String?) {
        val allowed = listOf("PERMISSION_DENIED", "UNAUTHENTICATED", "UNAVAILABLE", "FAILED_PRECONDITION",
            "NOT_FOUND", "ABORTED", "INVALID_ARGUMENT", "DEADLINE_EXCEEDED")
        val code = error?.substringBefore(" · ")?.takeIf { it in allowed }
        record("Firebase $operation: ${if (success) "accepted" else code ?: "failed"}")
    }
}
