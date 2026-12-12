package com.cliperoo.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cliperoo.app.ui.theme.DeskInk
import com.cliperoo.app.ui.theme.DeskIvory

internal enum class TrayIcon { PHOTO, STICKERS, PAPER, COLOR, TRASH, COLLAPSE, TOOLS }

private val Kraft = Color(0xFFE9CCA2)
private val Cream = Color(0xFFFFF3DB)
private val Rust = Color(0xFF853D2B)

internal fun Modifier.paperTray(): Modifier {
    val lip = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    return shadow(10.dp, lip).clip(lip)
        .background(Brush.verticalGradient(listOf(Cream, Kraft)))
        .border(1.dp, Color(0xFF936B45).copy(alpha = .46f), lip)
}

@Composable
internal fun TrayTool(label: String, icon: TrayIcon, enabled: Boolean, click: () -> Unit, modifier: Modifier = Modifier) {
    val tile = RoundedCornerShape(6.dp)
    val ink = DeskInk.copy(alpha = if (enabled) 1f else .54f)
    Column(
        modifier.fillMaxWidth().heightIn(min = 70.dp)
            .clip(tile).background(DeskIvory.copy(alpha = .72f))
            .border(1.dp, Color(0xFF9A784F).copy(alpha = .30f), tile)
            .clickable(enabled = enabled, role = Role.Button, onClick = click)
            .padding(horizontal = 3.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
    ) {
        TrayGlyph(icon, ink, 25)
        Text(label, color = ink, style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center)
    }
}

@Composable
internal fun TrayAction(
    label: String, click: () -> Unit, modifier: Modifier = Modifier,
    enabled: Boolean = true, primary: Boolean = false, destructive: Boolean = false, icon: TrayIcon? = null
) {
    val ink = (if (primary) Cream else if (destructive) Rust else DeskInk)
        .copy(alpha = if (enabled) 1f else .53f)
    val shape = RoundedCornerShape(5.dp)
    Row(
        modifier.heightIn(min = 48.dp).clip(shape).then(
            if (primary) Modifier.background(if (enabled) DeskInk else Color(0xFF8A7460))
            else Modifier
        ).clickable(enabled = enabled, role = Role.Button, onClick = click).padding(horizontal = 9.dp, vertical = 5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon?.let { TrayGlyph(it, ink, 17) }
        Text(label, style = MaterialTheme.typography.labelLarge, color = ink, textAlign = TextAlign.Center)
    }
}

@Composable
private fun TrayGlyph(icon: TrayIcon, ink: Color, edge: Int) {
    Canvas(Modifier.size(edge.dp)) {
        scale(size.width / 24f, size.height / 24f, pivot = Offset.Zero) {
            fun line(x: Float, y: Float, endX: Float, endY: Float) =
                drawLine(ink, Offset(x, y), Offset(endX, endY), 1.55f, cap = StrokeCap.Round)
            fun frame(x: Float, y: Float, width: Float, height: Float, fill: Color) {
                val corner = CornerRadius(1.5f)
                drawRoundRect(fill, Offset(x, y), Size(width, height), corner)
                drawRoundRect(ink, Offset(x, y), Size(width, height), corner, style = Stroke(1.4f))
            }
            when (icon) {
                TrayIcon.PHOTO -> {
                    frame(2f, 4f, 20f, 16f, Color(0xFFDCE4BE))
                    drawCircle(Color(0xFFBA7830), 2f, Offset(16f, 9f))
                    line(3f, 17f, 9f, 10f)
                    line(9f, 10f, 15f, 17f)
                    line(14f, 15f, 17f, 13f)
                    line(17f, 13f, 21f, 17f)
                }
                TrayIcon.STICKERS -> {
                    frame(2f, 6f, 15f, 15f, Color(0xFFC9D2A9))
                    val star = Path().apply {
                        moveTo(15f, 2f); lineTo(17.5f, 7.5f); lineTo(23f, 8.5f); lineTo(19f, 12.5f)
                        lineTo(20f, 18f); lineTo(15f, 15.5f); lineTo(10f, 18f); lineTo(11f, 12.5f)
                        lineTo(7f, 8.5f); lineTo(12.5f, 7.5f); close()
                    }
                    drawPath(star, Color(0xFFE5AB59))
                    drawPath(star, ink, style = Stroke(1.35f))
                }
                TrayIcon.PAPER -> {
                    frame(5f, 2f, 14f, 20f, Cream)
                    drawCircle(ink, .9f, Offset(7f, 7f))
                    drawCircle(ink, .9f, Offset(7f, 12f))
                    drawCircle(ink, .9f, Offset(7f, 17f))
                    for (y in listOf(7f, 12f, 17f)) line(10f, y, 16f, y)
                }
                TrayIcon.COLOR -> {
                    val swatches = listOf(Color(0xFFBA6E4E), Color(0xFFE0AE58), Color(0xFF829B71))
                    swatches.forEachIndexed { index, color -> frame(2f + index * 6f, 4f + index * 2f, 8f, 15f, color) }
                    drawCircle(ink, 1f, Offset(18f, 19.5f))
                }
                TrayIcon.TRASH -> {
                    frame(6f, 7f, 12f, 14f, Color.Transparent)
                    line(4f, 6f, 20f, 6f)
                    line(9f, 3f, 15f, 3f)
                    line(10f, 10f, 10f, 17f)
                    line(14f, 10f, 14f, 17f)
                }
                TrayIcon.COLLAPSE -> {
                    line(5f, 9f, 12f, 16f)
                    line(12f, 16f, 19f, 9f)
                }
                TrayIcon.TOOLS -> {
                    line(5f, 14f, 12f, 7f)
                    line(12f, 7f, 19f, 14f)
                }
            }
        }
    }
}
