package com.cliperoo.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.cliperoo.app.ui.theme.CliperooColors

@Composable
fun HomeInkIcon(
    tint: Color = CliperooColors.ForestInk,
    size: Dp = 22.dp,
    filled: Boolean = false
) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val house = Path().apply {
            moveTo(w * 0.14f, h * 0.48f)
            lineTo(w * 0.50f, h * 0.16f)
            lineTo(w * 0.86f, h * 0.48f)
            lineTo(w * 0.86f, h * 0.86f)
            lineTo(w * 0.14f, h * 0.86f)
            close()
        }
        if (filled) {
            drawPath(house, color = tint.copy(alpha = 0.16f))
        }
        drawPath(house, color = tint, style = stroke)
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.41f, h * 0.56f),
            size = Size(w * 0.18f, h * 0.30f),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            style = stroke
        )
    }
}

@Composable
fun PaperInkIcon(
    tint: Color = CliperooColors.ForestInk,
    size: Dp = 22.dp,
    filled: Boolean = false
) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val page = Path().apply {
            moveTo(w * 0.20f, h * 0.14f)
            lineTo(w * 0.64f, h * 0.14f)
            lineTo(w * 0.82f, h * 0.32f)
            lineTo(w * 0.82f, h * 0.86f)
            lineTo(w * 0.20f, h * 0.86f)
            close()
        }
        if (filled) {
            drawPath(page, color = tint.copy(alpha = 0.16f))
        }
        drawPath(page, color = tint, style = stroke)
        val fold = Path().apply {
            moveTo(w * 0.64f, h * 0.14f)
            lineTo(w * 0.64f, h * 0.32f)
            lineTo(w * 0.82f, h * 0.32f)
        }
        drawPath(fold, color = tint, style = stroke)
        drawLine(tint, Offset(w * 0.33f, h * 0.50f), Offset(w * 0.67f, h * 0.50f), 1.6.dp.toPx(), StrokeCap.Round)
        drawLine(tint, Offset(w * 0.33f, h * 0.66f), Offset(w * 0.56f, h * 0.66f), 1.6.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun ClipInkIcon(
    tint: Color = CliperooColors.ForestInk,
    size: Dp = 22.dp,
    filled: Boolean = false
) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 2.0.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (filled) {
            drawRoundRect(
                color = tint.copy(alpha = 0.15f),
                topLeft = Offset(w * 0.24f, h * 0.14f),
                size = Size(w * 0.52f, h * 0.72f),
                cornerRadius = CornerRadius(w * 0.26f, w * 0.26f)
            )
        }
        val clip = Path().apply {
            moveTo(w * 0.36f, h * 0.64f)
            lineTo(w * 0.36f, h * 0.32f)
            cubicTo(w * 0.36f, h * 0.18f, w * 0.66f, h * 0.18f, w * 0.66f, h * 0.34f)
            lineTo(w * 0.66f, h * 0.68f)
            cubicTo(w * 0.66f, h * 0.88f, w * 0.26f, h * 0.88f, w * 0.26f, h * 0.66f)
            lineTo(w * 0.26f, h * 0.34f)
        }
        drawPath(clip, color = tint, style = stroke)
    }
}

@Composable
fun ArchiveInkIcon(
    tint: Color = CliperooColors.ForestInk,
    size: Dp = 22.dp,
    filled: Boolean = false
) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        if (filled) {
            drawRoundRect(
                color = tint.copy(alpha = 0.16f),
                topLeft = Offset(w * 0.18f, h * 0.30f),
                size = Size(w * 0.64f, h * 0.54f),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
            )
        }
        drawRoundRect(
            color = tint,
            topLeft = Offset(w * 0.18f, h * 0.30f),
            size = Size(w * 0.64f, h * 0.54f),
            cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            style = stroke
        )
        drawLine(tint, Offset(w * 0.26f, h * 0.19f), Offset(w * 0.74f, h * 0.19f), 1.8.dp.toPx(), StrokeCap.Round)
        drawLine(tint, Offset(w * 0.38f, h * 0.52f), Offset(w * 0.62f, h * 0.52f), 1.8.dp.toPx(), StrokeCap.Round)
    }
}

@Composable
fun AppsInkIcon(
    tint: Color = CliperooColors.ForestInk,
    size: Dp = 22.dp,
    filled: Boolean = false
) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val stroke = Stroke(width = 1.85.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        val boxSize = Size(w * 0.27f, h * 0.27f)
        val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
        val positions = listOf(
            Offset(w * 0.17f, h * 0.17f),
            Offset(w * 0.56f, h * 0.17f),
            Offset(w * 0.17f, h * 0.56f),
            Offset(w * 0.56f, h * 0.56f)
        )
        positions.forEachIndexed { idx, pos ->
            if (filled && idx == 0) {
                drawRoundRect(tint.copy(alpha = 0.22f), pos, boxSize, radius)
            }
            drawRoundRect(tint, pos, boxSize, radius, style = stroke)
        }
    }
}

@Composable
fun CheckInkIcon(
    tint: Color = CliperooColors.SagePrimary,
    size: Dp = 18.dp
) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.20f, h * 0.54f)
            lineTo(w * 0.42f, h * 0.76f)
            lineTo(w * 0.82f, h * 0.28f)
        }
        drawPath(path, color = tint, style = Stroke(2.2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
