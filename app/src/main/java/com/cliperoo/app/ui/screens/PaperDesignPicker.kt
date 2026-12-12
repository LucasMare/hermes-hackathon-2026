package com.cliperoo.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.PaperFinish
import com.cliperoo.app.ui.components.ClipperMaterial
import com.cliperoo.app.ui.components.MountedPaper
import com.cliperoo.app.core.paperDesigns
import com.cliperoo.app.ui.components.backgroundColor
import com.cliperoo.app.ui.components.drawPaperPattern
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.paperStyleLabel
import kotlin.math.atan2

@Composable
internal fun PaperDesignPicker(
    paper: Paper, finish: PaperFinish, clipperMaterial: ClipperMaterial, enabled: Boolean,
    onStyle: (String) -> Unit, onColor: (String?) -> Unit
) {
    var colorOpen by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        paperDesigns.chunked(3).forEach { designs ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                designs.forEach { design ->
                    val selected = paper.style == design || (design == "classic" && paper.style == "cream")
                    Surface(
                        Modifier.weight(1f).selectable(selected, enabled, Role.RadioButton) { onStyle(design) },
                        color = if (selected) CliperooColors.SageSoft else CliperooColors.DeskSurface
                    ) {
                        Column(Modifier.padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                            PatternSample(paper.copy(style = design), Modifier.fillMaxWidth().height(40.dp))
                            Text(paperStyleLabel(design), style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(vertical = 5.dp))
                        }
                    }
                }
            }
        }
        Row {
            TextButton({ colorOpen = true }, enabled = enabled) { Text("Custom color") }
            if (paper.baseColor != null) {
                TextButton({ onColor(null) }, enabled = enabled) { Text("Use design color") }
            }
        }
    }
    if (colorOpen) PaperColorDialog(paper, finish, clipperMaterial, { colorOpen = false }) {
        onColor(it)
        colorOpen = false
    }
}

@Composable
private fun PatternSample(paper: Paper, modifier: Modifier) {
    val background = paper.backgroundColor()
    Canvas(modifier) {
        drawRect(background)
        drawPaperPattern(paper, background)
    }
}

@Composable
private fun PaperColorDialog(
    paper: Paper, finish: PaperFinish, clipperMaterial: ClipperMaterial, dismiss: () -> Unit, apply: (String) -> Unit
) {
    val initial = remember(paper) {
        FloatArray(3).also { android.graphics.Color.colorToHSV(
            paper.backgroundColor().toArgb(), it
        ) }
    }
    var hue by remember { mutableFloatStateOf(initial[0]) }
    var saturation by remember { mutableFloatStateOf(initial[1]) }
    var brightness by remember { mutableFloatStateOf(initial[2]) }
    val color = android.graphics.Color.HSVToColor(floatArrayOf(hue, saturation, brightness))
    val hex = String.format(java.util.Locale.ROOT, "#%06X", color and 0xffffff)

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Paper color") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
                MountedPaper(paper.copy(baseColor = hex), "", finish, maxHeight = 100.dp, clipperMaterial = clipperMaterial)
                Canvas(Modifier.padding(vertical = 8.dp).size(124.dp)
                    .semantics { contentDescription = "Color wheel. Hue and saturation sliders are below." }
                    .pointerInput(Unit) {
                        awaitEachGesture {
                            val down = awaitFirstDown()
                            val center = Offset(size.width / 2f, size.height / 2f)
                            fun update(position: Offset) {
                                val offset = position - center
                                hue = (Math.toDegrees(atan2(offset.y, offset.x).toDouble()).toFloat() + 360f) % 360f
                                saturation = (offset.getDistance() / (minOf(size.width, size.height) / 2f)).coerceIn(0f, 1f)
                            }
                            update(down.position)
                            down.consume()
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.pressed) update(change.position)
                                change.consume()
                            } while (change.pressed)
                        }
                    }) {
                    val radius = size.minDimension / 2f
                    val colors = (0..6).map { Color.hsv((it % 6) * 60f, 1f, brightness) }
                    drawCircle(Brush.sweepGradient(colors), radius)
                    val neutral = Color(brightness, brightness, brightness)
                    drawCircle(Brush.radialGradient(listOf(neutral, neutral.copy(alpha = 0f))), radius)
                    val angle = Math.toRadians(hue.toDouble())
                    val marker = center + Offset(kotlin.math.cos(angle).toFloat(), kotlin.math.sin(angle).toFloat()) *
                        (saturation * (radius - 5.dp.toPx()))
                    drawCircle(Color.Black, 5.dp.toPx(), marker)
                    drawCircle(Color.White, 3.dp.toPx(), marker)
                }
                Slider(hue, { hue = it }, Modifier.semantics { contentDescription = "Hue" }, valueRange = 0f..359.99f)
                Slider(saturation, { saturation = it }, Modifier.semantics { contentDescription = "Saturation" })
                Slider(brightness, { brightness = it }, Modifier.semantics { contentDescription = "Brightness" })
            }
        },
        confirmButton = { TextButton({ apply(hex) }) { Text("Apply") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } }
    )
}
