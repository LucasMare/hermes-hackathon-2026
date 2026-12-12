package com.cliperoo.app

import android.app.Application
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.cliperoo.app.nfc.BleInvitation
import com.cliperoo.app.nfc.NearbyDiscovery
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@LooperMode(LooperMode.Mode.PAUSED)
class BluetoothSmokeTest {
    @Test fun oldScanFailureCannotStopTheReplacementAndResetUnregistersItsCallback() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.BLUETOOTH_CONNECT)
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        val scanner = shadowOf(adapter.bluetoothLeScanner)
        val main = shadowOf(Looper.getMainLooper())
        val first = BleInvitation(app, {}, { error("Old attempt reported a failure") })
        first.join { error("Unexpected token") }
        main.idle()
        val oldCallback = scanner.scanCallbacks.single()

        val second = BleInvitation(app, {}, { error("Replacement reported a failure") })
        second.join { error("Unexpected token") }
        main.idle()
        val next = scanner.scanCallbacks.single()
        assertNotSame(oldCallback, next)
        oldCallback.onScanFailed(3)
        main.idle()
        assertEquals(setOf(next), scanner.scanCallbacks)
        first.close()
        BleInvitation.resetTransport()
        main.idle()
        assertTrue(scanner.scanCallbacks.isEmpty())
        assertTrue(BleInvitation.activeResources().isEmpty())
    }
    @Test fun nearbyScanStopsWhileTheGattClientOwnsTheRadioAndIgnoresOldCallbacks() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        shadowOf(app).grantPermissions(android.Manifest.permission.BLUETOOTH_SCAN,
            android.Manifest.permission.BLUETOOTH_CONNECT)
        val adapter = app.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setState(BluetoothAdapter.STATE_ON)
        val scanner = shadowOf(adapter.bluetoothLeScanner)
        val main = shadowOf(Looper.getMainLooper())
        val discovery = NearbyDiscovery(app, null, com.cliperoo.app.nfc.NearbyParticipants(42))
        discovery.start()
        val previous = scanner.scanCallbacks.single()
        discovery.stopScan()
        assertTrue(scanner.scanCallbacks.isEmpty())
        discovery.start()
        val active = scanner.scanCallbacks.single()
        assertNotSame(previous, active)
        previous.onScanFailed(3)
        main.idle()
        assertFalse(discovery.scanFailed)
        discovery.close()
        assertTrue(scanner.scanCallbacks.isEmpty())
    }

}
