package com.cliperoo.app.data

import com.cliperoo.app.core.*
import kotlin.math.roundToInt

/**
 * References and fixed-width coordinate records can be validated as separate bounded fields in
 * Firestore rules. Asset bytes are kept once per Paper, even when placed more than once.
 */
internal data class PackedPaper(
    val assets: Map<String, StickerImage>,
    val photoRefs: List<String>,
    val photoPos: String,
    val stickerRefs: List<String>,
    val stickerPos: String,
) {
    fun unpack(style: String, baseColor: String?): Paper {
        require(photoRefs.size + stickerRefs.size <= PaperCapacity.MAX_PLACEMENTS)
        require(assets.keys == photoRefs.toSet() && assets.keys.all { it.length == 1 && it[0] in PaperCapacity.ASSET_SLOTS })
        require(stickerRefs.all { it in stickerCatalog })
        val photos = photoPos.positions(photoRefs.size, 180).mapIndexed { index, position ->
            PhotoSticker(assets.getValue(photoRefs[index]), position.x, position.y, position.scale, position.rotation)
        }
        val stickers = stickerPos.positions(stickerRefs.size, 360).mapIndexed { index, position ->
            position.copy(id = stickerRefs[index])
        }
        return Paper(style, stickers, photos, baseColor).also { require(PaperCapacity.fits(it)) }
    }

    companion object {
        fun pack(paper: Paper): PackedPaper {
            require(PaperCapacity.fits(paper)) { PaperCapacity.MESSAGE }
            val keyed = paper.photos.map { it.image }.distinctBy { it.id }.mapIndexed { index, image ->
                PaperCapacity.ASSET_SLOTS[index].toString() to image
            }
            val keysByImage = keyed.associate { (key, image) -> image.id to key }
            return PackedPaper(
                keyed.toMap(),
                paper.photos.map { keysByImage.getValue(it.image.id) },
                paper.photos.joinToString("") { position(it.x, it.y, it.scale, it.rotation, 180) },
                paper.stickers.map { it.id },
                paper.stickers.joinToString("") { position(it.x, it.y, it.scale, it.rotation, 360) }
            )
        }
    }
}

internal fun Paper.canonicalForCloud(): Paper =
    if (PaperCapacity.packed(this)) PackedPaper.pack(this).unpack(style, baseColor) else this

private const val RECORD = 21

private fun position(x: Float, y: Float, scale: Float, rotation: Float, rotationLimit: Int): String {
    fun field(value: Float, units: Int, digits: Int) = (value * units).roundToInt().toString().padStart(digits, '0')
    return field(x, 10000, 5) + field(y, 10000, 5) + field(scale, 10000, 5) +
        field(rotation + rotationLimit, 1000, 6)
}

private fun String.positions(count: Int, rotationLimit: Int): List<Sticker> {
    require(length == count * RECORD && all { it in '0'..'9' })
    return chunked(RECORD).map { record ->
        val x = record.substring(0, 5).toInt() / 10000f
        val y = record.substring(5, 10).toInt() / 10000f
        val scale = record.substring(10, 15).toInt() / 10000f
        val rotation = (record.substring(15).toInt() - rotationLimit * 1000) / 1000f
        require(x in 0f..1f && y in 0f..1f && scale in stickerScaleRange && rotation in -rotationLimit.toFloat()..rotationLimit.toFloat())
        Sticker("", x, y, rotation, scale)
    }
}


internal fun packWireAssets(assets: Collection<StickerImage>): ByteArray {
    val result = ByteArray(assets.sumOf { it.byteCount })
    var offset = 0
    for (asset in assets) {
        asset.bytes().copyInto(result, destinationOffset = offset)
        offset += asset.byteCount
    }
    return result
}

internal fun unpackWireAssets(keys: List<String>, lengths: String, data: ByteArray): Map<String, StickerImage> {
    require(keys.size <= PaperCapacity.ASSET_SLOTS.length && keys.size == keys.toSet().size)
    require(lengths.length == keys.size * 5 && lengths.all { it in '0'..'9' })
    require(data.size <= PaperCapacity.MAX_IMAGE_BYTES)
    var offset = 0
    val assets = lengths.chunked(5).mapIndexed { index, field ->
        val size = field.toInt()
        require(size in 45..StickerImage.MAX_BYTES && offset + size <= data.size)
        val image = StickerImage.fromBytes(data.copyOfRange(offset, offset + size))
        offset += size
        keys[index] to image
    }.toMap()
    require(offset == data.size)
    return assets
}
