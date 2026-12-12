package com.cliperoo.app.data

import com.cliperoo.app.core.ClipInvitation
import org.junit.Assert.*
import org.junit.Test

class ClipQrCodecTest {

    @Test
    fun generatedCodeMatchesExpectedLengthAndAlphabet() {
        val seen = mutableSetOf<String>()
        repeat(50) {
            val code = ClipQrCodec.generateInviteCode()
            assertEquals(SocialConstants.INVITE_CODE_LENGTH, code.length)
            assertTrue(ClipQrCodec.isValidCode(code))
            assertTrue(code.all { it in SocialConstants.INVITE_ALPHABET })
            seen.add(code)
        }
        assertEquals(50, seen.size)
    }

    @Test
    fun manualCodeAndQrUriRoundTripCleanly() {
        val code = "ABCDEFGHJKMNPQ23"
        val invitation = ClipInvitation(code = code, expiresAt = 1_700_000_300_000L)

        val manual = ClipQrCodec.formatManualCode(code)
        assertEquals("ABCD-EFGH-JKMN-PQ23", manual)
        assertEquals(code, ClipQrCodec.parseCode("  abcd-efgh jkmn pq23 "))

        val uri = ClipQrCodec.encodePayload(invitation)
        assertEquals("cliperoo://clip?v=1&code=ABCDEFGHJKMNPQ23", uri)
        assertEquals(code, ClipQrCodec.parseCode(uri))
    }

    @Test
    fun rejectsMalformedOrForeignQrPayloads() {
        listOf(
            "",
            "   ",
            "SHORT",
            "ABCDEFGHJKMNPQ2O", // ambiguous letter O is disallowed
            "https://example.com/clip?code=ABCDEFGHJKMNPQ23",
            "cliperoo://other?code=ABCDEFGHJKMNPQ23",
            "cliperoo://clip?v=1"
        ).forEach { bad ->
            try {
                ClipQrCodec.parseCode(bad)
                fail("Expected InvalidInvitationCode for '$bad'")
            } catch (_: SocialException.InvalidInvitationCode) {
                // expected
            }
        }
    }

    @Test
    fun zxingMatrixEncoderGeneratesSquareBitMatrix() {
        val uri = ClipQrCodec.encodePayload("ABCDEFGHJKMNPQ23")
        val matrix = QrMatrixEncoder.encode(uri, sizePx = 128)
        assertEquals(128, matrix.width)
        assertEquals(128, matrix.height)
        assertTrue(matrix.bits.any { it })
        assertTrue(matrix.bits.any { !it })
    }
}
