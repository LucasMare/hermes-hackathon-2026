package com.cliperoo.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics

internal enum class RoomView { DESK, CABINET, MEETING, PANEL }

internal data class RoomPose(
    val x: Float = 0f, val y: Float = 0f, val scale: Float = 1f,
    val tilt: Float = 0f, val turn: Float = 0f
)

internal fun hiddenPose(scene: RoomView, other: RoomView): RoomPose = when {
    scene == RoomView.CABINET -> RoomPose(x = .36f, scale = .87f, turn = -13f)
    other == RoomView.CABINET -> RoomPose(x = -.27f, scale = .82f, turn = 11f)
    scene == RoomView.MEETING -> RoomPose(y = -.33f, scale = 1.06f, tilt = -12f)
    other == RoomView.MEETING -> RoomPose(y = .34f, scale = .83f, tilt = 15f)
    scene == RoomView.PANEL -> RoomPose(y = .08f, scale = .96f)
    else -> RoomPose(scale = .94f)
}

@Composable
internal fun <T> RoomCamera(
    destination: T, view: (T) -> RoomView, content: @Composable (T, Boolean) -> Unit
) {
    if (!android.animation.ValueAnimator.areAnimatorsEnabled()) {
        Box(Modifier.fillMaxSize()) { content(destination, true) }
        return
    }
    val camera = updateTransition(destination, label = "Room camera")
    camera.AnimatedContent(
        modifier = Modifier.fillMaxSize(),
        transitionSpec = { ContentTransform(EnterTransition.None, ExitTransition.None, targetContentZIndex = 1f) }
    ) { scene ->
        val active = scene == destination
        val initial = camera.currentState
        val hidden = hiddenPose(view(scene), view(if (active) initial else destination))
        val visibility = transition.animateFloat(
            transitionSpec = { tween(430, easing = FastOutSlowInEasing) },
            label = "Perspective"
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val origin = remember { TransformOrigin(.5f, .52f) }
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                val progress = visibility.value
                val away = 1f - progress
                transformOrigin = origin
                cameraDistance = 32f * density
                translationX = size.width * hidden.x * away
                translationY = size.height * hidden.y * away
                rotationX = hidden.tilt * away
                rotationY = hidden.turn * away
                scaleX = 1f + (hidden.scale - 1f) * away
                scaleY = scaleX
                alpha = progress
            }.then(if (active) Modifier else Modifier.clearAndSetSemantics {}.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }),
            contentAlignment = Alignment.TopCenter
        ) {
            content(scene, active)
        }
    }
}
