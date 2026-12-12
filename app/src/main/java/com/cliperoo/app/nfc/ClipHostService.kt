package com.cliperoo.app.nfc

import android.app.KeyguardManager
import android.nfc.cardemulation.HostApduService
import android.os.Bundle
import com.cliperoo.app.core.ClipInvitation

class ClipHostService : HostApduService() {
    internal companion object {
        @Volatile var foregroundInvite: ClipInvitation? = null
    }
    override fun processCommandApdu(commandApdu: ByteArray?, extras: Bundle?): ByteArray {
        val unlocked = getSystemService(KeyguardManager::class.java)?.isDeviceLocked == false
        return ClipApdu.answer(commandApdu, foregroundInvite.takeIf { unlocked }, System.currentTimeMillis())
    }
    override fun onDeactivated(reason: Int) = Unit
}
