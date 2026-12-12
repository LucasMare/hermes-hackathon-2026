package com.cliperoo.app.ui

import android.animation.ValueAnimator
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import com.cliperoo.app.R
import com.cliperoo.app.core.AppController
import kotlinx.coroutines.delay
import kotlin.random.Random

internal sealed interface AppStartup {
    data object Loading : AppStartup
    data class Ready(val controller: AppController) : AppStartup
    data object Failed : AppStartup
}

internal fun brandedDurationMs(value: Int): Long {
    require(value in 1..10)
    return 900L + (value - 1) * 1100L / 9L
}

/** One deadline for this Android process, retained across Activity recreation. */
internal class BrandedLaunch(value: Int) {
    private val minimum = brandedDurationMs(value)
    private var readyAt: Long? = null
    var finished = false
        private set

    fun begin(now: Long) {
        if (readyAt == null) readyAt = now + minimum
    }

    fun remaining(now: Long): Long = if (finished) 0 else readyAt?.let { (it - now).coerceAtLeast(0) } ?: minimum
    fun finish() { finished = true }
}

private val processLaunch by lazy { BrandedLaunch(Random.nextInt(1, 11)) }
internal fun startupLaunch(): BrandedLaunch = processLaunch

@Composable
internal fun BrandedStartup(
    startup: AppStartup, launch: BrandedLaunch, retry: () -> Unit,
    content: @Composable (AppController) -> Unit
) {
    var minimumElapsed by remember(launch) { mutableStateOf(launch.remaining(SystemClock.elapsedRealtime()) == 0L) }
    val branded = !launch.finished && (!minimumElapsed || startup == AppStartup.Loading)
    val motion = ValueAnimator.areAnimatorsEnabled()
    LaunchedEffect(launch) {
        if (!launch.finished) withFrameNanos { launch.begin(SystemClock.elapsedRealtime()) }
        delay(launch.remaining(SystemClock.elapsedRealtime()))
        minimumElapsed = true
    }
    SideEffect { if (!branded && startup != AppStartup.Loading) launch.finish() }
    val background = colorResource(R.color.cliperoo_startup_background)

    Box(Modifier.fillMaxSize().background(background)) {
        if (startup is AppStartup.Ready) {
            Box(if (branded) Modifier.fillMaxSize().clearAndSetSemantics {} else Modifier.fillMaxSize()) {
                content(startup.controller)
            }
        }
        if (!branded && startup == AppStartup.Failed) {
            Column(Modifier.align(Alignment.Center).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Couldn’t open Cliperoo", style = MaterialTheme.typography.titleLarge)
                TextButton(retry) { Text("Try again") }
            }
        }
        AnimatedVisibility(branded, exit = fadeOut(tween(if (motion) 190 else 0))) {
            val reveal = remember { Animatable(if (motion) .88f else 1f) }
            LaunchedEffect(motion) {
                if (motion) reveal.animateTo(1f, tween(300)) else reveal.snapTo(1f)
            }
            val startupInput = if (!branded) Modifier else Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                }
            }
            Box(Modifier.fillMaxSize().background(background).then(startupInput), contentAlignment = Alignment.Center) {
                Image(
                    painterResource(R.drawable.cliperoo_startup),
                    contentDescription = "Cliperoo startup logo",
                    modifier = Modifier.sizeIn(maxWidth = 380.dp, maxHeight = 500.dp).fillMaxSize(.86f).graphicsLayer {
                        alpha = reveal.value
                        scaleX = reveal.value
                        scaleY = reveal.value
                    }
                )
            }
        }
    }
}
