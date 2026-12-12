package com.cliperoo.app.core

import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64

/** Immutable copy of a bounded, square PNG. Never retains a source URI. */
class StickerImage private constructor(val encoded: String, val id: String, val byteCount: Int) {
    fun bytes(): ByteArray = Base64.getDecoder().decode(encoded)
    override fun equals(other: Any?) = other is StickerImage && encoded == other.encoded
    override fun hashCode() = id.hashCode()

    companion object {
        const val MAX_BYTES = 32 * 1024
        const val MAX_EDGE = 256
        fun restore(encoded: String): StickerImage {
            require(encoded.length <= ((MAX_BYTES + 2) / 3) * 4)
            return fromBytes(Base64.getDecoder().decode(encoded))
        }

        fun fromBytes(bytes: ByteArray): StickerImage {
            require(bytes.size in 45..MAX_BYTES)
            val input = ByteBuffer.wrap(bytes)
            require(input.long == 0x89504e470d0a1a0aUL.toLong() && input.int == 13 && input.int == 0x49484452)
            val width = input.int
            require(width in 1..MAX_EDGE && input.int == width)
            // Bound remote decoding before passing data to Android's PNG decoder.
            require(input.getInt(bytes.size - 8) == 0x49454e44)
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            return StickerImage(Base64.getEncoder().encodeToString(bytes),
                Base64.getUrlEncoder().withoutPadding().encodeToString(digest), bytes.size)
        }
    }
}

data class PhotoSticker(
    val image: StickerImage,
    val x: Float = .5f,
    val y: Float = .5f,
    val scale: Float = 1f,
    val rotation: Float = 0f
) {
    init {
        require(x in 0f..1f && y in 0f..1f && scale in stickerScaleRange && rotation in -180f..180f)
    }
    companion object {
        // A signature references the first photo inside THIS snapshot, never a live collection.
        const val SIGNATURE = "photo"
    }
}

fun Paper.photoSeal(signature: String): StickerImage? =
    if (signature == PhotoSticker.SIGNATURE) photos.firstOrNull()?.image else null
