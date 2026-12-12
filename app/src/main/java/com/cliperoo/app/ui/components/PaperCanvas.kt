package com.cliperoo.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import com.cliperoo.app.core.photoSeal
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.paperStyleLabel
import com.cliperoo.app.ui.theme.stickerLabel

@Composable
fun PaperSheet(
    paper: Paper,
    wellbeing: WellbeingState = WellbeingState(),
    signatureId: String? = null,
    ownerName: String? = null,
    showClipper: Boolean = true,
    compact: Boolean = false,
    selectedStickerId: String? = null,
    onStickerTap: ((Sticker) -> Unit)? = null,
    height: Dp = 300.dp,
    modifier: Modifier = Modifier
) {
    val targetStrain = if (wellbeing.available) wellbeing.strain.coerceIn(0, 100).toFloat() else 0f
    val animatedStrain by animateFloatAsState(
        targetValue = targetStrain,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "paperStrain"
    )
    val strainFraction = (animatedStrain / 100f).coerceIn(0f, 1f)

    val baseBgTarget = when (paper.style) {
        "sage" -> CliperooColors.PaperSage
        "rose" -> CliperooColors.PaperRose
        else -> CliperooColors.PaperCream
    }
    val edgeTarget = when (paper.style) {
        "sage" -> CliperooColors.PaperSageEdge
        "rose" -> CliperooColors.PaperRoseEdge
        else -> CliperooColors.PaperCreamEdge
    }
    val animatedBaseBg by animateColorAsState(baseBgTarget, tween(450), label = "paperBg")
    val animatedEdge by animateColorAsState(edgeTarget, tween(450), label = "paperEdge")

    // Subtle visual aging as strain increases (still readable & warm, subtly weathered)
    val weatheredBg = lerp(animatedBaseBg, Color(0xFFDED6C6), strainFraction * 0.28f)
    val weatheredEdge = lerp(animatedEdge, Color(0xFF9F927C), strainFraction * 0.45f)

    val stickerSize = if (compact) 36.dp else 48.dp
    val stickerEmojiSize = if (compact) 20.sp else 26.sp
    val clipperSize = if (compact) 64.dp else 104.dp
    val sheetTilt = if (strainFraction > 0.55f && !compact) -0.8f * ((strainFraction - 0.55f) / 0.45f) else 0f

    val accessibilityText = buildString {
        append(paperStyleLabel(paper.style))
        append(" paper")
        if (!ownerName.isNullOrBlank()) append(" belonging to $ownerName")
        if (paper.stickers.isNotEmpty()) {
            append(", with ${paper.stickers.size} stickers")
        }
        if (signatureId != null) {
            append(", signed with ${stickerLabel(signatureId)}")
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height + if (showClipper && !compact) 22.dp else 0.dp)
            .semantics { contentDescription = accessibilityText }
    ) {
        // Subtle desk shadow sheet underneath for stacked tactile feel
        if (!compact) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 6.dp)
                    .offset(y = 5.dp)
                    .rotate(0.9f),
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFFE7DEC9),
                border = BorderStroke(1.dp, CliperooColors.DeskBorder.copy(alpha = 0.7f))
            ) {}
        }

        // Main paper card
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .height(height)
                .align(Alignment.BottomCenter)
                .rotate(sheetTilt),
            shape = RoundedCornerShape(if (compact) 12.dp else 16.dp),
            color = weatheredBg,
            border = BorderStroke(1.2.dp, weatheredEdge),
            shadowElevation = if (compact) 2.dp else 6.dp
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 10.dp else 14.dp)
            ) {
                val innerW = maxWidth
                val innerH = maxHeight

                // Paper grain, frame, dog-ear corner, and progressive 3D creases
                Canvas(Modifier.fillMaxSize()) {
                    drawPaperTextureAndFrame(
                        edgeColor = weatheredEdge,
                        strainFraction = strainFraction,
                        compact = compact
                    )
                    if (strainFraction > 0.04f) {
                        drawPaperCreases(strainFraction = strainFraction)
                    }
                    if (strainFraction > 0.42f) {
                        val vignetteAlpha = ((strainFraction - 0.42f) / 0.58f) * 0.22f
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(Color.Transparent, CliperooColors.VignetteTint.copy(alpha = vignetteAlpha)),
                                center = Offset(size.width * 0.5f, size.height * 0.48f),
                                radius = size.maxDimension * 0.72f
                            )
                        )
                    }
                }

                // Placed stickers using normalized 0..1 coordinates safely bounded inside paper
                val usableW = (innerW - stickerSize).coerceAtLeast(1.dp)
                val usableH = (innerH - stickerSize - if (signatureId != null) 28.dp else 0.dp).coerceAtLeast(1.dp)
                paper.stickers.forEach { sticker ->
                    val emoji = stickerCatalog[sticker.id].orEmpty()
                    if (emoji.isNotEmpty()) {
                        val normX = sticker.x.coerceIn(0.03f, 0.78f)
                        val normY = sticker.y.coerceIn(0.05f, 0.85f)
                        val isSelected = selectedStickerId == sticker.id
                        val stickerAlpha = 1f - (strainFraction * 0.14f)
                        DieCutStickerBadge(
                            emoji = emoji,
                            label = stickerLabel(sticker.id),
                            rotation = sticker.rotation,
                            badgeSize = stickerSize,
                            emojiSizeSp = stickerEmojiSize.value,
                            selected = isSelected,
                            alpha = stickerAlpha,
                            onClick = onStickerTap?.let { handler -> { handler(sticker) } },
                            modifier = Modifier.offset(
                                x = usableW * normX,
                                y = usableH * normY
                            )
                        )
                    }
                }

                paper.photos.forEach { photo ->
                    val edge = (stickerSize * photo.scale).coerceAtMost(minOf(innerW, innerH) * .65f)
                    val selected = selectedStickerId == photo.image.id
                    val position = Modifier.offset(
                        x = (innerW - edge).coerceAtLeast(0.dp) * photo.x,
                        y = (innerH - edge - 32.dp).coerceAtLeast(0.dp) * photo.y
                    ).size(edge).rotate(photo.rotation)
                    PhotoBadge(photo.image, position
                        .then(if (selected) Modifier.border(2.dp, CliperooColors.SageDeep, RoundedCornerShape(6.dp)) else Modifier)
                        .then(if (onStickerTap != null) Modifier.clickable {
                            onStickerTap(Sticker(photo.image.id, photo.x, photo.y, photo.rotation))
                        } else Modifier))
                }

                // Distinct wax-seal signature stamp at bottom-start
                if (signatureId != null) {
                    val sigEmoji = stickerCatalog[signatureId].orEmpty()
                    Surface(
                        modifier = Modifier.align(Alignment.BottomStart),
                        shape = RoundedCornerShape(999.dp),
                        color = CliperooColors.DeskSurfaceElevated.copy(alpha = 0.90f),
                        border = BorderStroke(1.dp, weatheredEdge),
                        shadowElevation = 1.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(
                                horizontal = if (compact) 8.dp else 11.dp,
                                vertical = if (compact) 3.dp else 5.dp
                            ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            val image = paper.photoSeal(signatureId)
                            if (image != null) PhotoBadge(image, Modifier.size(if (compact) 20.dp else 28.dp))
                            else Text(
                                text = sigEmoji,
                                fontSize = if (compact) 13.sp else 16.sp
                            )
                            Text(
                                text = if (!ownerName.isNullOrBlank()) {
                                    "$ownerName's seal"
                                } else {
                                    "${stickerLabel(signatureId)} seal"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = CliperooColors.ForestInk
                            )
                        }
                    }
                }

                // Subtle paper stock tag at bottom-end (non-compact)
                if (!compact) {
                    Text(
                        text = paperStyleLabel(paper.style),
                        style = MaterialTheme.typography.labelSmall,
                        color = CliperooColors.MutedInk.copy(alpha = 0.75f),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 10.dp, bottom = 2.dp)
                    )
                }
            }
        }

        // Clipper mascot clipped near top-end of the paper
        if (showClipper) {
            Box(Modifier.align(Alignment.TopEnd).padding(end = if (compact) 6.dp else 10.dp)) {
                ClipperMascot(
                    mood = wellbeing.mood,
                    available = wellbeing.available,
                    size = clipperSize,
                    showAura = !compact
                )
                signatureId?.let { id ->
                    paper.photoSeal(id)?.let { PhotoBadge(it, Modifier.align(Alignment.BottomEnd).size(28.dp)) }
                    stickerCatalog[id]?.let { emoji ->
                        DieCutStickerBadge(
                            emoji, "Clipper’s ${stickerLabel(id)} seal", -8f,
                            26.dp, 14f, false, 1f, null, Modifier.align(Alignment.BottomEnd)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DieCutStickerBadge(
    emoji: String,
    label: String,
    rotation: Float,
    badgeSize: Dp,
    emojiSizeSp: Float,
    selected: Boolean,
    alpha: Float,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .size(badgeSize)
            .rotate(rotation)
            .alpha(alpha)
            .semantics { contentDescription = "$label sticker" }
            .let { mod -> if (onClick != null) mod.clickable(onClick = onClick) else mod },
        shape = CircleShape,
        color = Color(0xFFFFFDF8),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) CliperooColors.SagePrimary else Color(0xFFE6DCCB)
        ),
        shadowElevation = if (selected) 5.dp else 2.5.dp
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(text = emoji, fontSize = emojiSizeSp.sp)
        }
    }
}

private fun DrawScope.drawPaperTextureAndFrame(
    edgeColor: Color,
    strainFraction: Float,
    compact: Boolean
) {
    // Subtle organic fiber flecks (deterministic grid jitter)
    val cols = if (compact) 5 else 8
    val rows = if (compact) 4 else 6
    val dotRadius = if (compact) 1.dp.toPx() else 1.3.dp.toPx()
    for (r in 0 until rows) {
        for (c in 0 until cols) {
            val seed = (r * 31 + c * 17) % 11
            val x = size.width * ((c + 0.35f + seed * 0.04f) / cols)
            val y = size.height * ((r + 0.30f + ((seed * 7) % 9) * 0.05f) / rows)
            drawCircle(
                color = edgeColor.copy(alpha = 0.32f),
                radius = dotRadius,
                center = Offset(x, y)
            )
        }
    }

    // Inner stationery border frame
    val inset = if (compact) 4.dp.toPx() else 6.dp.toPx()
    drawRoundRect(
        color = edgeColor.copy(alpha = 0.55f),
        topLeft = Offset(inset, inset),
        size = Size(size.width - inset * 2f, size.height - inset * 2f),
        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
        style = Stroke(width = 1.dp.toPx())
    )

    // Subtle dog-ear crease in bottom-right corner that deepens with strain
    val fold = (14.dp.toPx() + strainFraction * 12.dp.toPx()) * if (compact) 0.7f else 1f
    val dogEar = Path().apply {
        moveTo(size.width - fold, size.height)
        lineTo(size.width, size.height - fold)
        lineTo(size.width - fold * 0.85f, size.height - fold * 0.85f)
        close()
    }
    drawPath(dogEar, color = edgeColor.copy(alpha = 0.38f + strainFraction * 0.25f))
}

private fun DrawScope.drawPaperCreases(strainFraction: Float) {
    val w = size.width
    val h = size.height

    fun drawBevelCrease(start: Offset, end: Offset, strength: Float) {
        val alpha = (strength * 0.62f).coerceIn(0f, 0.72f)
        val strokeW = (1.3f + strength * 1.1f).dp.toPx()
        // Shadow valley
        drawLine(
            color = CliperooColors.CreaseShadow.copy(alpha = alpha),
            start = start,
            end = end,
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
        // Adjacent paper highlight ridge
        val offset = 1.4.dp.toPx()
        drawLine(
            color = Color.White.copy(alpha = alpha * 0.65f),
            start = start + Offset(offset, offset),
            end = end + Offset(offset, offset),
            strokeWidth = (strokeW * 0.65f),
            cap = StrokeCap.Round
        )
    }

    // Stage 1: early diagonal fold
    if (strainFraction > 0.04f) {
        val s1 = ((strainFraction - 0.04f) / 0.30f).coerceIn(0f, 1f)
        drawBevelCrease(Offset(0f, h * 0.34f), Offset(w * 0.44f, h * 0.56f), s1)
    }
    // Stage 2: cross crease + upper fold
    if (strainFraction > 0.22f) {
        val s2 = ((strainFraction - 0.22f) / 0.32f).coerceIn(0f, 1f)
        drawBevelCrease(Offset(w * 0.44f, h * 0.56f), Offset(w * 0.96f, h * 0.24f), s2)
        drawBevelCrease(Offset(w * 0.44f, h * 0.56f), Offset(w * 0.33f, h), s2)
    }
    // Stage 3: frustrated branching crumples
    if (strainFraction > 0.48f) {
        val s3 = ((strainFraction - 0.48f) / 0.30f).coerceIn(0f, 1f)
        drawBevelCrease(Offset(w * 0.14f, 0f), Offset(w * 0.38f, h * 0.36f), s3)
        drawBevelCrease(Offset(w * 0.38f, h * 0.36f), Offset(w * 0.72f, h * 0.76f), s3)
        drawBevelCrease(Offset(w * 0.72f, h * 0.76f), Offset(w, h * 0.64f), s3)
    }
    // Stage 4: exhausted heavy crumple web + subtle smudge patina
    if (strainFraction > 0.72f) {
        val s4 = ((strainFraction - 0.72f) / 0.28f).coerceIn(0f, 1f)
        drawBevelCrease(Offset(0f, h * 0.72f), Offset(w * 0.28f, h * 0.61f), s4)
        drawBevelCrease(Offset(w * 0.62f, 0f), Offset(w * 0.52f, h * 0.32f), s4)
        drawCircle(
            color = CliperooColors.CreasePatina.copy(alpha = s4 * 0.22f),
            radius = w * 0.12f,
            center = Offset(w * 0.22f, h * 0.74f),
            style = Stroke(width = 2.dp.toPx())
        )
    }
}
