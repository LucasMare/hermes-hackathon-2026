package com.cliperoo.app.nfc

import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.data.ClipQrCodec

/** Private AID F0434C495045524F. SELECT returns version, ASCII invite and ISO 7816 status. */
internal object ClipApdu {
    val select get() = byteArrayOf(0, -92, 4, 0, 8, -16, 67, 76, 73, 80, 69, 82, 79, 0)
    private val ok get() = byteArrayOf(0x90.toByte(), 0)
    fun answer(command: ByteArray?, invite: ClipInvitation?, now: Long): ByteArray {
        if (command == null || !(command.contentEquals(select) || command.contentEquals(select.copyOf(select.size - 1))))
            return byteArrayOf(0x6a, 0x82.toByte())
        if (invite == null || now >= invite.expiresAt || !ClipQrCodec.isValidCode(invite.code))
            return byteArrayOf(0x69, 0x85.toByte())
        return byteArrayOf(1) + invite.code.toByteArray(Charsets.US_ASCII) + ok
    }
    fun decode(response: ByteArray): String? {
        if (response.size != 19 || response[0] != 1.toByte() ||
            response[17] != ok[0] || response[18] != ok[1]) return null
        return String(response, 1, 16, Charsets.US_ASCII).takeIf(ClipQrCodec::isValidCode)
    }
}
