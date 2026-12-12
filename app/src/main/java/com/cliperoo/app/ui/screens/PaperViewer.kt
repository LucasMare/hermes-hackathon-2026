package com.cliperoo.app.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.cliperoo.app.core.PaperSnapshot
import com.cliperoo.app.ui.theme.DeskIvory
import com.cliperoo.app.ui.theme.woodDesk
import kotlin.math.min

internal data class PaperViewRequest(
    val snapshot: PaperSnapshot, val title: String, val from: Rect?, val subtitle: String? = null
)

@Composable
internal fun InspectablePaper(snapshot: PaperSnapshot, title: String, open: (PaperViewRequest) -> Unit) {
    var anchor by remember { mutableStateOf<Rect?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Surface(
            onClick = { open(PaperViewRequest(snapshot, title, anchor)) },
            modifier = Modifier.fillMaxWidth(),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                FrozenPaper(snapshot, 184.dp, modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() })
                Text(if (title == "My Paper") "Expand my Paper" else "Expand friend’s Paper",
                    Modifier.padding(8.dp), color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.labelLarge)
            }
        }
        OfferedSticker(snapshot)
    }
}

@Composable
internal fun ExpandedPaperViewer(
    request: PaperViewRequest, historical: Boolean = false, alternateLabel: String? = null,
    alternate: (() -> Unit)? = null, close: () -> Unit
) {
    val reduceMotion = !android.animation.ValueAnimator.areAnimatorsEnabled()
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val onClose by rememberUpdatedState(close)
    var closing by remember { mutableStateOf(false) }
    LaunchedEffect(closing, reduceMotion) {
        val target = if (closing) 0f else 1f
        if (reduceMotion) progress.snapTo(target)
        else progress.animateTo(target, tween(if (closing) 260 else 410, easing = FastOutSlowInEasing))
        if (closing) onClose()
    }

    var scale by remember(request.snapshot.userId) { mutableFloatStateOf(1f) }
    var pan by remember(request.snapshot.userId) { mutableStateOf(Offset.Zero) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    var sheetBounds by remember { mutableStateOf(IntSize.Zero) }
    val gestures = rememberTransformableState { zoom, move, _ ->
        scale = (scale * zoom).coerceIn(1f, 4f)
        val horizontal = ((sheetBounds.width * scale - viewport.width) / 2f).coerceAtLeast(0f)
        val vertical = ((sheetBounds.height * scale - viewport.height) / 2f).coerceAtLeast(0f)
        pan = Offset((pan.x + move.x).coerceIn(-horizontal, horizontal),
            (pan.y + move.y).coerceIn(-vertical, vertical))
    }

    Dialog(
        onDismissRequest = { closing = true },
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(Modifier.fillMaxSize().graphicsLayer { alpha = progress.value }.woodDesk().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(request.title, color = DeskIvory,
                        style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    request.subtitle?.let { Text(it, color = DeskIvory, style = MaterialTheme.typography.labelMedium) }
                }
                TextButton(onClick = { closing = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = DeskIvory)) { Text("Close Paper") }
            }
            if (alternateLabel != null && alternate != null) {
                TextButton(onClick = alternate, modifier = Modifier.align(Alignment.CenterHorizontally),
                    colors = ButtonDefaults.textButtonColors(contentColor = DeskIvory)) { Text(alternateLabel) }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f).clipToBounds()
                .onGloballyPositioned { viewport = it.boundsInWindow() }.transformable(gestures),
                contentAlignment = Alignment.Center) {
                val sheetHeight = (maxHeight - 24.dp).coerceAtLeast(100.dp)
                Box(Modifier.width(minOf(maxWidth * .92f, 640.dp))) {
                    FrozenPaper(request.snapshot, sheetHeight, historical,
                        Modifier.onGloballyPositioned { sheetBounds = it.size }.graphicsLayer {
                            val away = 1f - progress.value
                            val from = request.from
                            val start = if (from != null)
                                min(from.width / size.width.coerceAtLeast(1f),
                                    from.height / size.height.coerceAtLeast(1f)).coerceIn(.18f, .9f)
                                else .82f
                            val delta = if (from != null && viewport.width > 0) from.center - viewport.center else Offset.Zero
                            scaleX = start * away + scale * progress.value
                            scaleY = scaleX
                            translationX = delta.x * away + pan.x * progress.value
                            translationY = delta.y * away + pan.y * progress.value
                        })
                }
            }
        }
    }
}
