package com.cliperoo.app.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import androidx.core.content.ContextCompat
import com.cliperoo.app.core.ClipInvitation
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanIntentResult
import com.journeyapps.barcodescanner.ScanOptions
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.SecureRandom

object ClipQrCodec {
    private val secureRandom = SecureRandom()
    private val validCodeRegex = Regex("^[A-HJ-KM-NP-Z2-9]{${SocialConstants.INVITE_CODE_LENGTH}}$")

    fun generateInviteCode(random: SecureRandom = secureRandom): String {
        val alphabet = SocialConstants.INVITE_ALPHABET
        return buildString(SocialConstants.INVITE_CODE_LENGTH) {
            repeat(SocialConstants.INVITE_CODE_LENGTH) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }

    fun isValidCode(code: String): Boolean = validCodeRegex.matches(code)

    fun formatManualCode(code: String): String {
        val normalized = normalizeRawCode(code)
        return normalized.chunked(4).joinToString("-")
    }

    fun encodePayload(invitation: ClipInvitation): String = encodePayload(invitation.code)

    fun encodePayload(code: String): String {
        val normalized = parseCode(code)
        return "${SocialConstants.QR_SCHEME}://${SocialConstants.QR_HOST}?v=${SocialConstants.QR_VERSION}&code=$normalized"
    }

    /**
     * Parses either a `cliperoo://clip?...code=...` QR URI or a manual invite code
     * (allowing whitespace/hyphens and case normalization).
     */
    fun parseCode(rawInput: String): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) {
            throw SocialException.InvalidInvitationCode("Invitation code cannot be empty.")
        }

        val candidate = if (trimmed.contains("://")) {
            extractCodeFromUri(trimmed)
        } else {
            normalizeRawCode(trimmed)
        }

        if (!isValidCode(candidate)) {
            throw SocialException.InvalidInvitationCode(
                "Invalid invitation code format. Expected a 16-character Cliperoo code."
            )
        }
        return candidate
    }

    private fun extractCodeFromUri(rawUri: String): String {
        val uri = try {
            URI(rawUri)
        } catch (e: Exception) {
            throw SocialException.InvalidInvitationCode("Malformed invitation QR URI.")
        }
        if (!uri.scheme.equals(SocialConstants.QR_SCHEME, ignoreCase = true) ||
            !uri.host.equals(SocialConstants.QR_HOST, ignoreCase = true)
        ) {
            throw SocialException.InvalidInvitationCode("Unrecognized Cliperoo QR code.")
        }
        val query = uri.rawQuery
            ?: throw SocialException.InvalidInvitationCode("QR payload is missing invitation code.")
        val params = query.split("&").mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx <= 0) null
            else {
                val key = URLDecoder.decode(part.substring(0, idx), StandardCharsets.UTF_8.name())
                val value = URLDecoder.decode(part.substring(idx + 1), StandardCharsets.UTF_8.name())
                key to value
            }
        }.toMap()

        val rawCode = params["code"]
            ?: throw SocialException.InvalidInvitationCode("QR payload is missing invitation code.")
        return normalizeRawCode(rawCode)
    }

    private fun normalizeRawCode(raw: String): String =
        raw.trim().replace("-", "").replace(" ", "").uppercase()
}

data class QrBitMatrix(val width: Int, val height: Int, val bits: BooleanArray) {
    fun get(x: Int, y: Int): Boolean = bits[y * width + x]

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is QrBitMatrix) return false
        return width == other.width && height == other.height && bits.contentEquals(other.bits)
    }

    override fun hashCode(): Int = 31 * (31 * width + height) + bits.contentHashCode()
}

object QrMatrixEncoder {
    fun encode(payload: String, sizePx: Int = 512): QrBitMatrix {
        require(payload.isNotBlank()) { "QR payload cannot be blank" }
        require(sizePx > 0) { "QR size must be positive" }
        val hints = mapOf(
            EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M,
            EncodeHintType.MARGIN to 1,
            EncodeHintType.CHARACTER_SET to "UTF-8"
        )
        val matrix = QRCodeWriter().encode(payload, BarcodeFormat.QR_CODE, sizePx, sizePx, hints)
        val width = matrix.width
        val height = matrix.height
        val bits = BooleanArray(width * height)
        for (y in 0 until height) {
            for (x in 0 until width) {
                bits[y * width + x] = matrix[x, y]
            }
        }
        return QrBitMatrix(width, height, bits)
    }

    fun encodeToBitmap(
        payload: String,
        sizePx: Int = 512,
        darkColor: Int = 0xFF293C34.toInt(),
        lightColor: Int = 0xFFFFFBEC.toInt()
    ): Bitmap {
        val qr = encode(payload, sizePx)
        val pixels = IntArray(qr.width * qr.height) { idx ->
            if (qr.bits[idx]) darkColor else lightColor
        }
        return Bitmap.createBitmap(pixels, qr.width, qr.height, Bitmap.Config.ARGB_8888)
    }
}

object QrScannerSupport {
    fun hasCameraFeature(context: Context): Boolean =
        context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)

    fun hasCameraPermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    fun createContract(): ScanContract = ScanContract()

    fun buildScanOptions(
        prompt: String = "Scan a friend's Cliperoo QR (or enter manual code)"
    ): ScanOptions = ScanOptions().apply {
        setDesiredBarcodeFormats(ScanOptions.QR_CODE)
        setPrompt(prompt)
        setBeepEnabled(false)
        setBarcodeImageEnabled(false)
        setOrientationLocked(false)
    }

    fun handleScanResult(result: ScanIntentResult): QrScanOutcome {
        val contents = result.contents ?: return QrScanOutcome.Cancelled
        return try {
            QrScanOutcome.Scanned(ClipQrCodec.parseCode(contents))
        } catch (e: SocialException.InvalidInvitationCode) {
            QrScanOutcome.InvalidPayload(
                raw = contents,
                reason = e.message ?: "Unrecognized QR code"
            )
        }
    }
}
