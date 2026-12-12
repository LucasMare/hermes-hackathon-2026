package com.cliperoo.app.nfc

import com.cliperoo.app.core.ClipInvitation
import org.junit.Assert.*
import org.junit.Test

class ClipApduTest {
    private val invite = ClipInvitation("ABCDEFGHJKMNPQ23", 12000)
    @Test fun activeSelectionTransfersOnlyVersionAndCode() {
        for (command in listOf(ClipApdu.select, ClipApdu.select.dropLast(1).toByteArray())) {
            val reply = ClipApdu.answer(command, invite, 11999)
            assertEquals(19, reply.size)
            assertEquals(invite.code, ClipApdu.decode(reply))
        }
    }
    @Test fun inactiveOrExpiredHostAndUnrelatedAidDiscloseNothing() {
        assertNull(ClipApdu.decode(ClipApdu.answer(ClipApdu.select, null, 0)))
        assertNull(ClipApdu.decode(ClipApdu.answer(ClipApdu.select, invite, 12000)))
        assertNull(ClipApdu.decode(ClipApdu.answer(byteArrayOf(0), invite, 1)))
    }
    @Test fun readerRejectsTruncationUnknownVersionsInvalidTokensAndErrorStatus() {
        val valid = ClipApdu.answer(ClipApdu.select, invite, 1)
        for (index in listOf(0, 3, 17, 18)) {
            assertNull(ClipApdu.decode(valid.copyOf().apply { set(index, 42) }))
        }
        assertNull(ClipApdu.decode(valid.copyOf(18)))
    }
}
