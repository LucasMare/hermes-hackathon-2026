package com.cliperoo.app.core

import java.util.UUID

enum class ClipperMood { HAPPY, RESTLESS, FRUSTRATED, EXHAUSTED }
enum class Mode { DEMO, LIVE }
internal val stickerScaleRange = .5f..2.5f
data class Sticker(val id: String, val x: Float, val y: Float, val rotation: Float = 0f, val scale: Float = 1f)
data class Paper(
    val style: String = "cream",
    val stickers: List<Sticker> = emptyList(),
    val photos: List<PhotoSticker> = emptyList(),
    val baseColor: String? = null
)
val paperDesigns = listOf("classic", "notebook", "grid", "dotted", "vintage", "blueprint")
internal fun String?.validPaperColor(): String? = this?.takeIf { it.matches(Regex("#[0-9A-Fa-f]{6}")) }

data class Profile(val id: String = UUID.randomUUID().toString(), val name: String = "", val signature: String = "moon", val paper: Paper = Paper())
data class WellbeingState(val strain: Int = 0, val available: Boolean = true) {
    val condition: Int get() = 100 - strain.coerceIn(0, 100)
    val mood: ClipperMood get() = when (strain.coerceIn(0,100)) {
        in 0..24 -> ClipperMood.HAPPY
        in 25..49 -> ClipperMood.RESTLESS
        in 50..74 -> ClipperMood.FRUSTRATED
        else -> ClipperMood.EXHAUSTED
    }
}
/** Stable visual templates. Only the enum name crosses the social boundary. */
enum class PaperFinish(val crease: Float, val expression: ClipperMood) {
    SMOOTH(0f, ClipperMood.HAPPY),
    FOLDED(.35f, ClipperMood.RESTLESS),
    CREASED(.65f, ClipperMood.FRUSTRATED),
    RUMPLED(.9f, ClipperMood.EXHAUSTED);

    companion object {
        fun from(state: WellbeingState) = if (state.available) entries.first { it.expression == state.mood } else SMOOTH
        fun read(value: String?) = entries.firstOrNull { it.name == value }
    }
}
/** The source notebook's logical dp dimensions, independent of the viewing device. */
data class PaperGeometry(val width: Int, val height: Int) {
    init { require(width in 1..550 && height in 80..940) }
    companion object {
        internal fun read(width: Long?, height: Long?): PaperGeometry? =
            if (width in 1L..550L && height in 80L..940L)
                PaperGeometry(checkNotNull(width).toInt(), checkNotNull(height).toInt())
            else null
    }
}

enum class ClipperMaterial(val wireId: String, val title: String) {
    PLASTIC("plastic", "Plastic Clipper"),
    WOODEN("wood", "Wooden Clipper");

    val alternative get() = if (this == PLASTIC) WOODEN else PLASTIC

    companion object {
        internal fun read(id: String?) = entries.firstOrNull { it.wireId == id }
    }
}

data class PaperAppearance(val geometry: PaperGeometry, val material: ClipperMaterial? = null)

data class PaperSnapshot(
    val userId: String, val name: String, val signature: String, val paper: Paper,
    val finish: PaperFinish? = null, val gift: StickerGift? = null, val appearance: PaperAppearance? = null
)

const val NO_LEGACY_SEAL = "none"

/** One placement in the offered Paper. Null means that this CLIP exchanges no sticker. */
data class StickerGift(val kind: Kind, val index: Int) {
    enum class Kind { PHOTO, STICKER }
    fun belongsTo(paper: Paper) = when (kind) {
        Kind.PHOTO -> index in paper.photos.indices
        Kind.STICKER -> index in paper.stickers.indices
    }
    companion object {
        fun read(kind: String?, index: Int?): StickerGift? {
            val parsedKind = Kind.entries.firstOrNull { it.name == kind } ?: return null
            return index?.takeIf { it in 0 until PaperCapacity.MAX_PLACEMENTS }?.let { StickerGift(parsedKind, it) }
        }
    }
}

/** A present offer opts in to the current protocol, including when no sticker is selected. */
data class ClipStickerOffer(val gift: StickerGift? = null)

fun PaperSnapshot.collectedPhoto(): StickerImage? =
    if (signature == NO_LEGACY_SEAL) gift?.takeIf { it.kind == StickerGift.Kind.PHOTO }
        ?.let { paper.photos.getOrNull(it.index)?.image }
    else paper.photoSeal(signature)

fun PaperSnapshot.collectedSticker(): String? =
    if (signature == NO_LEGACY_SEAL) gift?.takeIf { it.kind == StickerGift.Kind.STICKER }
        ?.let { paper.stickers.getOrNull(it.index)?.id }
    else signature.takeIf { it in stickerCatalog }

fun Profile.exchangeSnapshot(finish: PaperFinish?, offer: ClipStickerOffer): PaperSnapshot {
    require(offer.gift?.belongsTo(paper) != false) { "Choose a sticker currently placed on your Paper." }
    return snapshot(finish).copy(signature = NO_LEGACY_SEAL, gift = offer.gift)
}
data class ClipEvent(val id: String, val createdAt: Long, val own: PaperSnapshot, val other: PaperSnapshot)
data class LocalState(val profile: Profile = Profile(), val selectedApps: Set<String> = emptySet(), val wellbeing: WellbeingState = WellbeingState(), val archive: List<ClipEvent> = emptyList())
data class AppOption(val id: String, val name: String)
val appOptions = listOf(AppOption("com.instagram.android", "Instagram"), AppOption("com.zhiliaoapp.musically", "TikTok"), AppOption("com.facebook.katana", "Facebook"), AppOption("com.google.android.youtube", "YouTube"), AppOption("com.reddit.frontpage", "Reddit"))
val stickerCatalog = linkedMapOf("moon" to "🌙", "star" to "⭐", "coffee" to "☕", "cat" to "🐈", "music" to "🎵", "flower" to "🌻", "heart" to "💚", "book" to "📚")
fun Profile.snapshot(finish: PaperFinish? = null) = PaperSnapshot(id, name, signature, paper.copy(stickers = paper.stickers.toList(), photos = paper.photos.toList()), finish)
