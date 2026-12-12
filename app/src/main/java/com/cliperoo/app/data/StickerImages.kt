package com.cliperoo.app.data

import android.content.Context
import android.graphics.*
import android.net.Uri
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.collectedPhoto
import com.cliperoo.app.core.collectedSticker
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.core.StickerImage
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

/** Account-scoped photo assets and a local cache derived from authorized completed CLIPs. */
class StickerLibrary(context: Context, uid: String) {
    private val prefs = context.getSharedPreferences("cliperoo_studio", Context.MODE_PRIVATE)
    private val key = "images:$uid"
    private val receivedPhotos = "received-photos:$uid"
    private val receivedSymbols = "received-symbols:$uid"
    fun load() = prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull {
        runCatching { StickerImage.restore(it) }.getOrNull()
    }.sortedBy { it.id }

    internal fun received(): ReceivedStickers = ReceivedStickers(
        prefs.getStringSet(receivedPhotos, emptySet()).orEmpty().mapNotNull {
            runCatching { StickerImage.restore(it) }.getOrNull()
        }.sortedBy { it.id },
        prefs.getStringSet(receivedSymbols, emptySet()).orEmpty().filter { it in stickerCatalog }.sorted()
    )

    internal fun retainReceived(events: List<ClipEvent>, uid: String) {
        val grants = events.receivedBy(uid)
        val photos = grants.photos.map { it.encoded }.toSet()
        val symbols = grants.symbols.toSet()
        if (prefs.getStringSet(receivedPhotos, emptySet()) != photos ||
            prefs.getStringSet(receivedSymbols, emptySet()) != symbols) {
            prefs.edit().putStringSet(receivedPhotos, photos).putStringSet(receivedSymbols, symbols).apply()
        }
    }

    fun save(images: List<StickerImage>) {
        require(images.size <= 24)
        check(prefs.edit().putStringSet(key, images.map { it.encoded }.toSet()).commit())
    }
}


internal data class ReceivedStickers(val photos: List<StickerImage> = emptyList(), val symbols: List<String> = emptyList())

internal fun List<ClipEvent>.receivedBy(uid: String): ReceivedStickers {
    val offers = asSequence().filter { it.own.userId == uid && it.other.userId != uid && it.other.gift != null }
        .distinctBy { it.id }.map { it.other }.toList()
    return ReceivedStickers(
        offers.mapNotNull { it.collectedPhoto() }.distinctBy { it.id }.sortedBy { it.id },
        offers.mapNotNull { it.collectedSticker() }.filter { it in stickerCatalog }.distinct().sorted()
    )
}
