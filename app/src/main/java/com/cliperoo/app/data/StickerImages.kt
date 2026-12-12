package com.cliperoo.app.data

import android.content.Context
import android.graphics.*
import android.net.Uri
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.StickerImage
import com.cliperoo.app.core.stickerCatalog
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import kotlin.math.*

enum class Cut { Circle, Rounded, Square, Heart, Star }

data class Crop(
    val zoom: Float = 1f,
    val x: Float = 0f,
    val y: Float = 0f,
    val cut: Cut = Cut.Circle,
    val border: Float = .04f,
    val color: Int = Color.WHITE
)

/** API 28+ ImageDecoder applies EXIF orientation. Read no more than 20 MiB from the picker. */
fun loadPickedImage(context: Context, uri: Uri): Bitmap {
    val source = requireNotNull(context.contentResolver.openInputStream(uri)).use { input ->
        val out = ByteArrayOutputStream()
        val block = ByteArray(16384)
        while (true) {
            val count = input.read(block)
            if (count < 0) break
            require(out.size() + count <= 20 * 1024 * 1024)
            out.write(block, 0, count)
        }
        ImageDecoder.createSource(ByteBuffer.wrap(out.toByteArray()))
    }
    return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
        val w = info.size.width
        val h = info.size.height
        require(!info.isAnimated && w.toLong() * h in 1..100_000_000L)
        val factor = min(1.0, 1536.0 / max(w, h))
        decoder.setTargetSize(max(1, (w * factor).roundToInt()), max(1, (h * factor).roundToInt()))
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetColorSpace(ColorSpace.get(ColorSpace.Named.SRGB))
    }
}

/** Preview and export share a normalized crop and path. Pixels outside the cut remain clear. */
fun drawCut(canvas: Canvas, source: Bitmap, edge: Float, crop: Crop) {
    val stroke = crop.border * edge
    val inset = stroke / 2f
    val r = edge / 2f
    val path = Path().apply {
        val box = RectF(inset, inset, edge - inset, edge - inset)
        when (crop.cut) {
            Cut.Circle -> addOval(box, Path.Direction.CW)
            Cut.Rounded -> addRoundRect(box, r * .38f, r * .38f, Path.Direction.CW)
            Cut.Square -> addRect(box, Path.Direction.CW)
            Cut.Heart -> {
                moveTo(r, edge - inset)
                cubicTo(-.65f*r, .72f*r, .25f*r, -.42f*r, r, .52f*r)
                cubicTo(1.75f*r, -.42f*r, 2.65f*r, .72f*r, r, edge - inset)
                close()
            }
            Cut.Star -> {
                repeat(10) { i ->
                    val angle = i * PI / 5 - PI / 2
                    val radius = (r - inset) * if (i % 2 == 0) 1f else .56f
                    val x = r + radius * cos(angle).toFloat()
                    val y = r + radius * sin(angle).toFloat()
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
        }
    }
    val scale = edge / min(source.width, source.height) * crop.zoom
    val matrix = Matrix().apply {
        setScale(scale, scale)
        postTranslate(((edge - source.width * scale) / 2 + crop.x * edge)
            .coerceIn(min(0f, edge - source.width * scale), 0f),
            ((edge - source.height * scale) / 2 + crop.y * edge)
                .coerceIn(min(0f, edge - source.height * scale), 0f))
    }
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        shader = BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply { setLocalMatrix(matrix) }
    }
    canvas.drawPath(path, paint)
    if (stroke > 0) {
        paint.shader = null
        paint.color = crop.color
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = stroke
        paint.strokeJoin = Paint.Join.ROUND
        canvas.drawPath(path, paint)
    }
}

fun compressCut(source: Bitmap, crop: Crop): StickerImage {
    for (edge in listOf(256, 192, 144, 112, 88, 72)) {
        val bitmap = Bitmap.createBitmap(edge, edge, Bitmap.Config.ARGB_8888)
        val output = ByteArrayOutputStream()
        try {
            drawCut(Canvas(bitmap), source, edge.toFloat(), crop)
            check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, output))
        } finally {
            bitmap.recycle()
        }
        if (output.size() <= StickerImage.MAX_BYTES) return StickerImage.fromBytes(output.toByteArray())
    }
    error("Could not compress sticker.")
}

/** Only finished images live here. The selected Paper carries its own immutable image copies. */
class StickerLibrary(context: Context, uid: String) {
    private val prefs = context.getSharedPreferences("cliperoo_studio", Context.MODE_PRIVATE)
    private val key = "images:$uid"
    private val paperImagesKey = "paper-images:$uid"
    private val paperStickersKey = "paper-stickers:$uid"

    fun retainSavedPlacements(paper: Paper) {
        val knownPhotos = prefs.getStringSet(paperImagesKey, emptySet()).orEmpty()
        val knownStickers = prefs.getStringSet(paperStickersKey, emptySet()).orEmpty()
        val photos = knownPhotos + paper.photos.map { it.image.encoded }
        val stickers = knownStickers + paper.stickers.map { it.id }.filter { it in stickerCatalog }
        if (photos != knownPhotos || stickers != knownStickers) {
            prefs.edit().putStringSet(paperImagesKey, photos).putStringSet(paperStickersKey, stickers).apply()
        }
    }

    fun retainedStickerIds() = prefs.getStringSet(paperStickersKey, emptySet()).orEmpty().toSet()
    fun retainedImages() = readImages(paperImagesKey)
    private fun readImages(prefsKey: String) = prefs.getStringSet(prefsKey, emptySet()).orEmpty().mapNotNull {
        runCatching { StickerImage.restore(it) }.getOrNull()
    }.sortedBy { it.id }

    fun deleteRetainedImage(image: StickerImage) {
        val items = prefs.getStringSet(paperImagesKey, emptySet()).orEmpty()
        prefs.edit().putStringSet(paperImagesKey, items - image.encoded).apply()
    }
    fun load() = readImages(key)

    fun save(images: List<StickerImage>) {
        require(images.size <= 24)
        check(prefs.edit().putStringSet(key, images.map { it.encoded }.toSet()).commit())
    }
}
