package com.cliperoo.app.core

/** A half-event budget with headroom for two snapshots and Firestore document metadata. */
object PaperCapacity {
    const val MAX_PLACEMENTS = 64
    internal const val ASSET_SLOTS = "abcdefghijklmnopqrstuvwx"
    internal const val MAX_IMAGE_BYTES = 440 * 1024
    internal const val MAX_WIRE_BYTES = 448 * 1024
    internal const val LEGACY_PHOTOS = 4
    internal const val LEGACY_PLACEMENTS = 8
    const val MESSAGE = "Your Paper is getting full. Remove a sticker or use a smaller photo."

    fun fits(paper: Paper): Boolean {
        val placements = paper.stickers.size + paper.photos.size
        if (placements > MAX_PLACEMENTS) return false
        val assets = paper.photos.distinctBy { it.image.id }
        if (assets.size > ASSET_SLOTS.length) return false
        val bytes = assets.sumOf { it.image.byteCount }
        // Each placement needs 21 coordinate bytes, a short reference and length/field overhead.
        // The fixed reserve includes top-level fields, map entries and the visual metadata.
        return bytes <= MAX_IMAGE_BYTES && bytes + placements * 64 + assets.size * 16 + 1024 <= MAX_WIRE_BYTES
    }

    internal fun packed(paper: Paper) = paper.photos.size > LEGACY_PHOTOS ||
        paper.photos.size + paper.stickers.size > LEGACY_PLACEMENTS ||
        paper.photos.distinctBy { it.image.id }.size < paper.photos.size
}

internal fun photoPlacementKey(index: Int) = "photo:$index"
internal fun stickerPlacementKey(index: Int) = "sticker:$index"
