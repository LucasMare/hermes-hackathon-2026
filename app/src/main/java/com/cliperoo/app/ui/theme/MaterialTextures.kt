package com.cliperoo.app.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt

private val bitmaps = mutableMapOf<Int, ImageBitmap?>()

@Composable
internal fun materialTexture(@DrawableRes id: Int): ImageBitmap? {
    val resources = LocalContext.current.resources
    return remember(resources, id) {
        bitmaps.getOrPut(id) {
            runCatching {
                BitmapFactory.decodeResource(resources, id, BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.RGB_565
                    inScaled = false
                })?.asImageBitmap()
            }.getOrNull()
        }
    }
}

/** Center crop without resampling the encoded texture on each frame. */
internal fun DrawScope.drawTexture(image: ImageBitmap, strength: Float, blend: BlendMode = BlendMode.SrcOver) {
    val ratio = size.width / size.height.coerceAtLeast(1f)
    val iw = image.width
    val ih = image.height
    val width = (ih * ratio).roundToInt().coerceIn(1, iw)
    val height = (iw / ratio.coerceAtLeast(.001f)).roundToInt().coerceIn(1, ih)
    drawImage(image, srcOffset = IntOffset((iw - width) / 2, (ih - height) / 2),
        srcSize = IntSize(width, height), dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        alpha = strength, blendMode = blend)
}

internal fun paperTextureMix(strain: Float): Pair<Int, Float> {
    val progress = strain.coerceIn(0f, 1f) * 3f
    val lower = progress.toInt().coerceAtMost(2)
    return lower to (progress - lower)
}
