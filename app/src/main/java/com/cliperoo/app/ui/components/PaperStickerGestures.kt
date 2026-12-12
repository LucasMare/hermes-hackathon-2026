package com.cliperoo.app.ui.components

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateRotation
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.core.stickerScaleRange
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private fun Offset.rotateBy(degrees: Float): Offset {
    if (degrees == 0f) return this
    val radians = degrees * PI.toFloat() / 180f
    return Offset(x * cos(radians) - y * sin(radians), x * sin(radians) + y * cos(radians))
}

internal class StickerGeometry(private val paper: Size, private val baseEdge: Float) {
    private fun edge(scale: Float) = (baseEdge * scale).coerceAtMost(paper.minDimension * .65f)
    private fun travel(edge: Float) = Offset((paper.width - edge).coerceAtLeast(1f), (paper.height - edge).coerceAtLeast(1f))

    fun center(sticker: Sticker): Offset {
        val edge = edge(sticker.scale)
        val travel = travel(edge)
        return Offset(sticker.x * travel.x + edge / 2f, sticker.y * travel.y + edge / 2f)
    }

    fun contains(sticker: Sticker, point: Offset, padding: Float = 0f): Boolean {
        val local = (point - center(sticker)).rotateBy(-sticker.rotation)
        val half = edge(sticker.scale) / 2f + padding
        return abs(local.x) <= half && abs(local.y) <= half
    }

    fun transform(sticker: Sticker, pivot: Offset, pan: Offset, zoom: Float, turn: Float): Sticker {
        val before = edge(sticker.scale)
        val scale = (sticker.scale * zoom).coerceIn(stickerScaleRange)
        val after = edge(scale)
        val next = pivot + pan + ((center(sticker) - pivot) * (after / before)).rotateBy(turn)
        val travel = travel(after)
        val angle = (sticker.rotation + turn + 180f) % 360f
        return sticker.copy(
            x = ((next.x - after / 2f) / travel.x).coerceIn(0f, 1f),
            y = ((next.y - after / 2f) / travel.y).coerceIn(0f, 1f),
            scale = scale,
            rotation = if (turn == 0f) sticker.rotation else (angle + 360f) % 360f - 180f,
        )
    }
}

/** Gesture deltas are measured against the stationary sheet as the sticker moves underneath. */
@Composable
internal fun Modifier.paperStickerGestures(
    placements: List<Sticker>,
    selected: String?,
    edge: Dp,
    select: ((Sticker?) -> Unit)?,
    transform: ((Sticker) -> Unit)?,
): Modifier {
    if (select == null) return this
    val latestPlacements by rememberUpdatedState(placements)
    val latestSelection by rememberUpdatedState(selected)
    val onSelect by rememberUpdatedState(select)
    val onTransform by rememberUpdatedState(transform)
    return pointerInput(edge) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            if (size.width < 1 || size.height < 1) return@awaitEachGesture
            val geometry = StickerGeometry(Size(size.width.toFloat(), size.height.toFloat()), edge.toPx())
            var sticker = latestPlacements.lastOrNull { geometry.contains(it, down.position) }
            var pointers = setOf(down.id)
            var moving = false
            var canTap = true
            var pan = Offset.Zero
            var zoom = 1f
            var turn = 0f
            val slop = viewConfiguration.touchSlop
            while (true) {
                val event = awaitPointerEvent(PointerEventPass.Initial)
                val pressed = event.changes.filter { it.pressed }
                if (pressed.isEmpty()) {
                    if (!moving && canTap) onSelect(sticker)
                    if (moving) event.changes.forEach { it.consume() }
                    break
                }
                val nextPointers = pressed.map { it.id }.toSet()
                if (nextPointers != pointers) {
                    pointers = nextPointers
                    canTap = false
                    // A change in the pointer set re-anchors the next delta without using the new centroid as motion.
                    pan = Offset.Zero
                    zoom = 1f
                    turn = 0f
                    if (sticker == null && pressed.size >= 2) {
                        val centroid = pressed.fold(Offset.Zero) { sum, change -> sum + change.position } / pressed.size.toFloat()
                        sticker = latestPlacements.lastOrNull {
                            it.id == latestSelection && geometry.contains(it, centroid, padding = edge.toPx())
                        }
                    }
                    if (moving) event.changes.forEach { it.consume() }
                    continue
                }
                val delta = event.calculatePan()
                val factor = if (pressed.size > 1) event.calculateZoom() else 1f
                val rotation = if (pressed.size > 1) event.calculateRotation() else 0f
                val previousPan = pan
                pan += delta
                zoom *= factor
                turn += rotation
                val radius = event.calculateCentroidSize(useCurrent = false)
                val changed = pan.getDistance() > slop || abs(1f - zoom) * radius > slop ||
                    abs(turn) * PI.toFloat() / 180f * radius > slop
                val current = sticker
                if (current != null && onTransform != null && (moving || changed)) {
                    val pivot = event.calculateCentroid(useCurrent = false)
                    if (!moving) onSelect(current)
                    val next = if (moving) geometry.transform(current, pivot, delta, factor, rotation)
                        else geometry.transform(current, pivot - previousPan, pan, zoom, turn)
                    moving = true
                    sticker = next
                    onTransform?.invoke(next)
                    event.changes.forEach { it.consume() }
                } else {
                    if (changed) canTap = false
                    if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                }
            }
        }
    }
}
