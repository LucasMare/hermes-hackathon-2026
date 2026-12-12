package com.cliperoo.app.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.cliperoo.app.R
import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.HandwrittenNoteStyle
import kotlin.math.roundToInt

fun clipperDrawableFor(mood: ClipperMood): Int = when (mood) {
    ClipperMood.HAPPY -> R.drawable.clipper_happy
    ClipperMood.RESTLESS -> R.drawable.clipper_restless
    ClipperMood.FRUSTRATED -> R.drawable.clipper_frustrated
    ClipperMood.EXHAUSTED -> R.drawable.clipper_exhausted
}

fun moodConditionLabel(wellbeing: WellbeingState): String {
    if (!wellbeing.available) return "Habit view paused"
    return when (wellbeing.mood) {
        ClipperMood.HAPPY -> "Smooth & unhurried"
        ClipperMood.RESTLESS -> "Slightly creased"
        ClipperMood.FRUSTRATED -> "Frayed at the edges"
        ClipperMood.EXHAUSTED -> "Deeply crumpled"
    }
}

fun clipperDialogue(
    wellbeing: WellbeingState,
    userName: String,
    selectedAppsCount: Int,
    isRecovering: Boolean
): String {
    val namePart = if (userName.isBlank()) "" else ", $userName"
    if (!wellbeing.available) {
        return "I can't check your selected apps without usage access — so I'm keeping your paper untouched."
    }
    if (isRecovering && wellbeing.strain > 0) {
        return when (wellbeing.mood) {
            ClipperMood.HAPPY -> "That breather felt good$namePart. Your paper is smooth again."
            ClipperMood.RESTLESS -> "A little quiet away from the feed already ironed out a corner."
            ClipperMood.FRUSTRATED -> "Hey, it's easing up. A bit more time offline and these creases will fade."
            ClipperMood.EXHAUSTED -> "Slowly smoothing out$namePart. Thank you for giving us both a pause."
        }
    }
    return when (wellbeing.mood) {
        ClipperMood.HAPPY -> if (selectedAppsCount == 0) {
            "Nice and crisp today$namePart. Whenever you're ready, pick a couple apps you tend to get lost in."
        } else {
            "Plenty of breathing room on the page today$namePart. Pocket your phone whenever you like."
        }
        ClipperMood.RESTLESS -> "Another quick scroll? Funny how \"just two minutes\" quietly bends the corners."
        ClipperMood.FRUSTRATED -> "I'm getting a little twisted up here$namePart. Do you remember what you first unlocked your phone for?"
        ClipperMood.EXHAUSTED -> "Quite a rabbit hole. No lecture — put me down for a while and we'll smooth back out on our own."
    }
}

@Composable
fun ClipperMascot(
    mood: ClipperMood,
    available: Boolean = true,
    size: Dp = 128.dp,
    showAura: Boolean = true,
    modifier: Modifier = Modifier
) {
    val effectiveMood = if (available) mood else ClipperMood.HAPPY
    val infinite = rememberInfiniteTransition(label = "clipperIdle")

    val periodMs = when (effectiveMood) {
        ClipperMood.HAPPY -> 2400
        ClipperMood.RESTLESS -> 1350
        ClipperMood.FRUSTRATED -> 1150
        ClipperMood.EXHAUSTED -> 3400
    }
    val bobRange = when (effectiveMood) {
        ClipperMood.HAPPY -> 4.5f
        ClipperMood.RESTLESS -> 2.2f
        ClipperMood.FRUSTRATED -> 1.6f
        ClipperMood.EXHAUSTED -> 3.0f
    }
    val swayRange = when (effectiveMood) {
        ClipperMood.HAPPY -> 2.4f
        ClipperMood.RESTLESS -> 3.4f
        ClipperMood.FRUSTRATED -> 1.8f
        ClipperMood.EXHAUSTED -> 1.2f
    }

    val bob by infinite.animateFloat(
        initialValue = -bobRange,
        targetValue = bobRange,
        animationSpec = infiniteRepeatable(
            animation = tween(periodMs, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "clipperBob"
    )
    val sway by infinite.animateFloat(
        initialValue = -swayRange,
        targetValue = swayRange,
        animationSpec = infiniteRepeatable(
            animation = tween((periodMs * 1.15f).toInt(), easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "clipperSway"
    )

    val auraTarget = when {
        !available -> CliperooColors.SageSoft
        effectiveMood == ClipperMood.HAPPY -> CliperooColors.MoodHappyGlow
        effectiveMood == ClipperMood.RESTLESS -> CliperooColors.MoodRestlessGlow
        effectiveMood == ClipperMood.FRUSTRATED -> CliperooColors.MoodFrustratedGlow
        else -> CliperooColors.MoodExhaustedGlow
    }
    val auraColor by animateColorAsState(
        targetValue = auraTarget,
        animationSpec = tween(600),
        label = "clipperAura"
    )

    val moodDescription = if (available) {
        "Clipper companion looking ${effectiveMood.name.lowercase()}"
    } else {
        "Clipper companion resting while habit observation is paused"
    }

    Box(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = moodDescription },
        contentAlignment = Alignment.Center
    ) {
        if (showAura) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(auraColor.copy(alpha = 0.72f), Color.Transparent)
                    ),
                    radius = this.size.minDimension * 0.48f
                )
            }
        }
        AnimatedContent(
            targetState = effectiveMood,
            transitionSpec = {
                (fadeIn(tween(420)) + scaleIn(initialScale = 0.90f, animationSpec = tween(420)))
                    .togetherWith(fadeOut(tween(300)) + scaleOut(targetScale = 0.94f, animationSpec = tween(300)))
            },
            label = "clipperMoodCrossfade"
        ) { targetMood ->
            Image(
                painter = painterResource(clipperDrawableFor(targetMood)),
                contentDescription = moodDescription,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(0, bob.dp.toPx().roundToInt()) }
                    .rotate(sway)
            )
        }
    }
}

@Composable
fun ClipperDialogueCard(
    wellbeing: WellbeingState,
    dialogue: String,
    modifier: Modifier = Modifier
) {
    val badgeBg by animateColorAsState(
        targetValue = when {
            !wellbeing.available -> CliperooColors.DeskSurface
            wellbeing.mood == ClipperMood.HAPPY -> CliperooColors.SageSoft
            wellbeing.mood == ClipperMood.RESTLESS -> Color(0xFFEAE5F2)
            wellbeing.mood == ClipperMood.FRUSTRATED -> CliperooColors.TerracottaWash
            else -> Color(0xFFE3DFD7)
        },
        animationSpec = tween(500),
        label = "moodBadgeBg"
    )

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = CliperooColors.DeskSurfaceElevated,
        border = BorderStroke(1.dp, CliperooColors.DeskBorder),
        shadowElevation = 2.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = badgeBg,
                    border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                ) {
                    Text(
                        text = moodConditionLabel(wellbeing),
                        style = MaterialTheme.typography.labelSmall,
                        color = CliperooColors.ForestInk,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                if (wellbeing.available && wellbeing.strain > 0) {
                    Text(
                        text = "Condition ${wellbeing.condition}%",
                        style = MaterialTheme.typography.labelSmall,
                        color = CliperooColors.SubtleInk
                    )
                }
            }
            Text(
                text = "“$dialogue”",
                style = HandwrittenNoteStyle,
                color = CliperooColors.ForestInk
            )
        }
    }
}
