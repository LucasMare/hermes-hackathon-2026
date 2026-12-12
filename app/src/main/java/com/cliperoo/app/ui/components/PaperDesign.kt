package com.cliperoo.app.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.validPaperColor
import com.cliperoo.app.ui.theme.CliperooColors

internal fun Paper.backgroundColor(): Color {
    baseColor.validPaperColor()?.let { return Color(android.graphics.Color.parseColor(it)) }
    return when (style) {
        "sage" -> CliperooColors.PaperSage
        "rose" -> CliperooColors.PaperRose
        "vintage" -> Color(0xFFF0DFC1)
        "blueprint" -> Color(0xFF35566E)
        else -> CliperooColors.PaperCream
    }
}

internal fun DrawScope.drawPaperPattern(paper: Paper, background: Color) {
    val ink = if (background.luminance() > .36f) Color(0xFF33434A) else Color(0xFFF9F2DF)
    val faint = ink.copy(alpha = if (paper.style == "blueprint") .22f else .17f)
    val step = if (paper.style == "notebook") 24.dp.toPx() else 15.dp.toPx()
    var y = step
    var row = 1
    while (y < size.height) {
        when (paper.style) {
            "notebook", "grid", "blueprint" -> drawLine(faint, Offset(0f, y), Offset(size.width, y),
                if (paper.style == "blueprint" && row % 5 == 0) 1.4.dp.toPx() else .65.dp.toPx())
            "dotted" -> {
                var x = step
                while (x < size.width) {
                    drawCircle(faint, 1.dp.toPx(), Offset(x, y))
                    x += step
                }
            }
            "vintage" -> drawCircle(faint.copy(alpha = .085f), 1.25.dp.toPx(),
                Offset(size.width * ((row * 37) % 97) / 97f, y))
        }
        row++
        y += step
    }
    if (paper.style in listOf("grid", "blueprint", "notebook")) {
        var x = if (paper.style == "notebook") step * 1.4f else step
        var column = 1
        while (x < size.width) {
            val line = if (paper.style == "notebook" && background.luminance() > .36f) {
                Color(0xFFAA605C).copy(alpha = .32f)
            } else faint
            drawLine(line, Offset(x, 0f), Offset(x, size.height),
                if (paper.style == "blueprint" && column % 5 == 0) 1.4.dp.toPx() else .65.dp.toPx())
            if (paper.style == "notebook") break
            column++
            x += step
        }
    }
}
