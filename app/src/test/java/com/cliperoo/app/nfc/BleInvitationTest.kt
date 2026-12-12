package com.cliperoo.app.nfc

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BleInvitationTest {
    @Test fun gattTokenMustMatchTheExistingInvitationAlphabetAndLength() {
        val token = "ABCDEFGHJKMNPQRS"
        assertEquals(token, decodeBleToken(token.toByteArray(Charsets.US_ASCII)))
        assertNull(decodeBleToken(token.lowercase().toByteArray()))
        assertNull(decodeBleToken((token + "\u0000").toByteArray()))
        assertNull(decodeBleToken(token.dropLast(1).toByteArray()))
        assertNull(decodeBleToken(byteArrayOf(0xff.toByte()) + token.drop(1).toByteArray()))
    }
}
