package com.cliperoo.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import com.cliperoo.app.R
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

internal val DeskInk = Color(0xFF3D2314)
internal val DeskIvory = Color(0xFFFFF4DF)
internal val DeskOrange = Color(0xFFEBA157)
internal val StationeryBrown = Color(0xFF764123)
internal val StationeryLinen = Color(0xFFF8E9D1)

internal fun Modifier.stationeryPanel(): Modifier {
    val shape = RoundedCornerShape(8.dp)
    return shadow(8.dp, shape)
        .background(Brush.verticalGradient(listOf(DeskIvory, StationeryLinen)), shape)
        .border(1.dp, DeskInk.copy(alpha = .24f), shape)
}

@Composable
internal fun Modifier.woodDesk(visibility: Float = .87f): Modifier {
    val material = materialTexture(R.drawable.texture_wood)
    return drawWithCache {
        val gradient = Brush.verticalGradient(listOf(Color(0xFFC3915B), Color(0xFF94663F), Color(0xFF5C3A26)))
        val grain = List(25) { index ->
            val y = size.height * (index + 1) / 26
            val bend = (index % 5 - 2) * size.height * .006f
            Path().apply {
                moveTo(0f, y)
                cubicTo(size.width * .32f, y + bend, size.width * .66f, y - bend, size.width, y + bend)
            }
        }
        onDrawBehind {
            drawRect(gradient)
            if (material != null) {
                drawTexture(material, visibility)
                drawRect(Brush.verticalGradient(listOf(Color(0x26713215), Color(0x6450311C))))
            } else grain.forEachIndexed { index, line ->
                drawPath(line, if (index % 2 == 0) Color.White.copy(alpha = .035f) else DeskInk.copy(alpha = .075f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(1f))
            }
            drawRect(Brush.radialGradient(listOf(Color.Transparent, DeskInk.copy(alpha = .15f)),
                Offset(size.width * .45f, size.height * .35f), size.maxDimension * .68f))
        }
    }
}
