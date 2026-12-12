package com.cliperoo.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.cliperoo.app.core.ClipperMaterial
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
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import com.cliperoo.app.R
import com.cliperoo.app.ui.theme.drawTexture
import com.cliperoo.app.ui.theme.materialTexture
import com.cliperoo.app.ui.theme.paperTextureMix
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.PaperGeometry
import kotlin.math.roundToInt
import com.cliperoo.app.core.photoPlacementKey
import com.cliperoo.app.core.stickerPlacementKey
import com.cliperoo.app.core.PaperFinish
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.paperStyleLabel
import com.cliperoo.app.ui.theme.stickerLabel

internal fun notebookTop(height: Dp) = if (height < 360.dp) 42.dp else 54.dp

internal fun notebookGeometry(width: Dp, height: Dp) = PaperGeometry(
    (width.value * .88f).roundToInt().coerceIn(1, 550),
    (height - notebookTop(height) - 31.dp).value.roundToInt().coerceIn(80, 940)
)

private val notebookClipperOverhang = 39.dp

@Composable
internal fun NotebookPaper(
    paper: Paper, geometry: PaperGeometry, wellbeing: WellbeingState, owner: String,
    material: ClipperMaterial, finish: PaperFinish? = null, legacySeal: String? = null,
    showClipper: Boolean = true, onClipperTap: (() -> Unit)? = null, selectedStickerId: String? = null,
    onStickerTap: ((Sticker?) -> Unit)? = null, onStickerTransform: ((Sticker) -> Unit)? = null
) {
    Box(Modifier.size(geometry.width.dp, geometry.height.dp)) {
        PaperSheet(paper, wellbeing, signatureId = legacySeal, ownerName = owner, finish = finish,
            showClipper = false, height = geometry.height.dp, notebook = true,
            selectedStickerId = selectedStickerId, onStickerTap = onStickerTap, onStickerTransform = onStickerTransform)
        if (showClipper) ClipperMascot(
            mood = (finish ?: PaperFinish.from(wellbeing)).expression,
            available = wellbeing.available,
            size = if (geometry.height < 300) 64.dp else 83.dp,
            showAura = false,
            material = material,
            modifier = Modifier.align(Alignment.TopEnd).offset(x = (-7).dp, y = -notebookClipperOverhang)
                .then(if (onClipperTap == null) Modifier else Modifier.clickable(
                    role = Role.Button, onClickLabel = "Choose Clipper material", onClick = onClipperTap))
        )
    }
}

/** Measure in source-sheet coordinates and apply one uniform scale to the entire mount. */
@Composable
internal fun MountedPaper(
    paper: Paper, owner: String, finish: PaperFinish, maxHeight: Dp,
    modifier: Modifier = Modifier, showClipper: Boolean = true, available: Boolean = true, legacySeal: String? = null,
    clipperMaterial: ClipperMaterial = ClipperMaterial.PLASTIC, notebook: Boolean = false,
    geometry: PaperGeometry? = null,
) {
    val templateWidth = (geometry?.width ?: 320).dp
    val sheetHeight = (geometry?.height ?: 360).dp
    val headroom = if (!showClipper) 0.dp else if (geometry == null) 22.dp else notebookClipperOverhang
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Layout(modifier = modifier, content = {
            if (geometry != null) {
                Box(Modifier.padding(top = headroom)) {
                    NotebookPaper(paper, geometry, WellbeingState(available = available), owner, clipperMaterial,
                        finish, legacySeal, showClipper)
                }
            } else {
                PaperSheet(paper, wellbeing = WellbeingState(available = available), signatureId = legacySeal,
                    ownerName = owner, finish = finish, showClipper = showClipper, height = sheetHeight,
                    clipperMaterial = clipperMaterial, notebook = notebook)
            }
        }) { children, constraints ->
            val width = templateWidth.roundToPx().coerceAtLeast(1)
            val height = (sheetHeight + headroom).roundToPx().coerceAtLeast(1)
            val availableHeight = minOf(constraints.maxHeight, maxHeight.roundToPx()).coerceAtLeast(0)
            val scale = minOf(constraints.maxWidth.toFloat() / width, availableHeight.toFloat() / height)
            val sheet = children.single().measure(Constraints.fixed(width, height))
            layout((width * scale).roundToInt(), (height * scale).roundToInt()) {
                sheet.placeWithLayer(0, 0) {
                    transformOrigin = TransformOrigin(0f, 0f)
                    scaleX = scale
                    scaleY = scale
                }
            }
        }
    }
}

@Composable
fun PaperSheet(
    paper: Paper,
    wellbeing: WellbeingState = WellbeingState(),
    signatureId: String? = null,
    ownerName: String? = null,
    showClipper: Boolean = true,
    compact: Boolean = false,
    selectedStickerId: String? = null,
    onStickerTap: ((Sticker?) -> Unit)? = null,
    onStickerTransform: ((Sticker) -> Unit)? = null,
    height: Dp = 300.dp,
    modifier: Modifier = Modifier,
    finish: PaperFinish? = null,
    clipperMaterial: ClipperMaterial = ClipperMaterial.PLASTIC,
    onClipperTap: (() -> Unit)? = null,
    notebook: Boolean = false,
) {
    val targetStrain = finish?.let { it.crease * 100f }
        ?: if (wellbeing.available) wellbeing.strain.toFloat() else 0f
    val lighting = listOf(
        materialTexture(R.drawable.texture_paper_clean), materialTexture(R.drawable.texture_paper_restless),
        materialTexture(R.drawable.texture_paper_frustrated), materialTexture(R.drawable.texture_paper_exhausted)
    )
    val animatedStrain by animateFloatAsState(
        targetValue = targetStrain,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "paperStrain"
    )
    val strainFraction = (animatedStrain / 100f).coerceIn(0f, 1f)

    val baseBgTarget = paper.backgroundColor()
    val customEdge = lerp(baseBgTarget, Color(0xFF525C54), .32f)
    val edgeTarget = if (paper.baseColor != null) customEdge else when (paper.style) {
        "cream", "classic" -> CliperooColors.PaperCreamEdge
        "sage" -> CliperooColors.PaperSageEdge
        "rose" -> CliperooColors.PaperRoseEdge
        else -> customEdge
    }
    val animatedBaseBg by animateColorAsState(baseBgTarget, tween(450), label = "paperBg")
    val animatedEdge by animateColorAsState(edgeTarget, tween(450), label = "paperEdge")

    // Subtle visual aging as strain increases (still readable & warm, subtly weathered)
    val weatheredBg = lerp(animatedBaseBg, Color(0xFFDED6C6), strainFraction * 0.28f)
    val weatheredEdge = lerp(animatedEdge, Color(0xFF9F927C), strainFraction * 0.45f)

    val stickerSize = if (compact) 36.dp else 48.dp
    val stickerEmojiSize = if (compact) 20.sp else 26.sp
    val clipperSize = if (compact) 64.dp else 104.dp

    val accessibilityText = buildString {
        append(paperStyleLabel(paper.style))
        append(" paper")
        if (!ownerName.isNullOrBlank()) append(" belonging to $ownerName")
        val count = paper.stickers.size + paper.photos.size
        if (count > 0) append(", with $count stickers")
        if (signatureId != null) {
            append(", signed with ${stickerLabel(signatureId)}")
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height + if (showClipper && !compact) 22.dp else 0.dp)
            .semantics {
                contentDescription = accessibilityText
                if (notebook && onStickerTap != null) onClick("Edit Paper") { onStickerTap(null); true }
            }
    ) {
        // Subtle desk shadow sheet underneath for stacked tactile feel
        if (!compact && !notebook) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(height)
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 6.dp)
                    .offset(y = 5.dp)
                    .rotate(0.9f),
                shape = RoundedCornerShape(2.dp),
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
                .then(if (notebook) Modifier.notebookBacking(weatheredBg, weatheredEdge) else Modifier),
            shape = RoundedCornerShape(2.dp),
            color = if (notebook) Color.Transparent else weatheredBg,
            border = if (notebook) null else BorderStroke(1.2.dp, weatheredEdge),
            shadowElevation = if (notebook) 0.dp else if (compact) 1.dp else 3.dp
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(if (compact) 10.dp else 14.dp)
                    .paperStickerGestures(
                        paper.stickers.mapIndexedNotNull { index, sticker ->
                            sticker.takeIf { it.id in stickerCatalog }?.copy(id = stickerPlacementKey(index))
                        } + paper.photos.mapIndexed { index, photo ->
                            Sticker(photoPlacementKey(index), photo.x, photo.y, photo.rotation, photo.scale)
                        }, selectedStickerId, stickerSize, onStickerTap, onStickerTransform
                    )
            ) {
                val innerW = maxWidth
                val innerH = maxHeight

                // Paper grain, frame, dog-ear corner, and progressive 3D creases
                Canvas(Modifier.fillMaxSize()) {
                    val texture: DrawScope.() -> Unit = {
                        drawPaperPattern(paper, weatheredBg)
                        val (stage, ratio) = paperTextureMix(strainFraction)
                        val lower = lighting[stage]
                        val upper = lighting[stage + 1]
                        if (lower != null && upper != null) {
                            val strength = .19f + strainFraction * .72f
                            drawTexture(lower, strength * (1f - ratio), BlendMode.Multiply)
                            drawTexture(upper, strength * ratio, BlendMode.Multiply)
                        } else if (strainFraction > .04f) drawPaperCreases(strainFraction)
                        drawPaperTextureAndFrame(weatheredEdge, strainFraction, compact)
                    }
                    if (notebook) {
                        val margin = 14.dp.toPx()
                        val openings = notebookHoles(size.width + margin * 2, size.height + margin * 2, 9.dp.toPx())
                        val holes = Path()
                        openings.forEach { holes.addOval(it.translate(Offset(-margin, -margin))) }
                        clipPath(holes, ClipOp.Difference, block = texture)
                    } else texture()

                }

                // Normalized travel is the space left after accounting for the sticker footprint.
                paper.stickers.forEachIndexed { index, sticker -> androidx.compose.runtime.key(stickerPlacementKey(index)) {
                    val emoji = stickerCatalog[sticker.id].orEmpty()
                    if (emoji.isNotEmpty()) {
                        val edge = (stickerSize * sticker.scale).coerceAtMost(minOf(innerW, innerH) * .65f)
                        val travelW = (innerW - edge).coerceAtLeast(1.dp)
                        val travelH = (innerH - edge).coerceAtLeast(1.dp)
                        DieCutStickerBadge(
                            emoji, stickerLabel(sticker.id), sticker.rotation, edge,
                            stickerEmojiSize.value * sticker.scale, selectedStickerId == stickerPlacementKey(index), 1f,
                            onStickerTap?.let { { it(sticker.copy(id = stickerPlacementKey(index))) } },
                            Modifier.offset(x = travelW * sticker.x, y = travelH * sticker.y)
                        )
                    }
                } }
                paper.photos.forEachIndexed { index, photo -> androidx.compose.runtime.key(photoPlacementKey(index)) {
                    val edge = (stickerSize * photo.scale).coerceAtMost(minOf(innerW, innerH) * .65f)
                    val selected = selectedStickerId == photoPlacementKey(index)
                    val travelW = (innerW - edge).coerceAtLeast(1.dp)
                    val travelH = (innerH - edge).coerceAtLeast(1.dp)
                    val placement = Sticker(photoPlacementKey(index), photo.x, photo.y, photo.rotation, photo.scale)
                    val position = Modifier.offset(x = travelW * photo.x, y = travelH * photo.y).size(edge)
                        .rotate(photo.rotation)
                    PhotoBadge(photo.image, position
                        .then(if (selected) Modifier.border(2.dp, CliperooColors.SageDeep, RoundedCornerShape(6.dp)) else Modifier)
                        .then(if (onStickerTap != null) Modifier.semantics {
                            onClick("Select photo sticker") { onStickerTap(placement); true }
                        } else Modifier))
                } }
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


            }
        }

        // Clipper mascot clipped near top-end of the paper
        if (showClipper) {
            Box(Modifier.align(Alignment.TopEnd).offset(y = if (compact) (-7).dp else (-16).dp)
                .padding(end = if (compact) 10.dp else 19.dp)) {
                ClipperMascot(
                    mood = finish?.expression ?: wellbeing.mood,
                    available = wellbeing.available,
                    size = clipperSize,
                    showAura = false,
                    material = clipperMaterial,
                    modifier = if (onClipperTap == null) Modifier else Modifier.clickable(
                        role = Role.Button,
                        onClickLabel = "Switch to ${clipperMaterial.alternative.title}",
                        onClick = onClipperTap
                    )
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
            .semantics {
                contentDescription = "$label sticker"
                if (onClick != null) onClick(label = "Select sticker") { onClick.invoke(); true }
            },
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
        val diff = end - start
        val length = diff.getDistance().coerceAtLeast(1f)
        val normal = Offset(-diff.y / length, diff.x / length)
        val ridge = normal * (5f + 6f * strength).dp.toPx()
        val face = Path().apply {
            moveTo(start.x, start.y); lineTo(end.x, end.y)
            lineTo(end.x + ridge.x, end.y + ridge.y); lineTo(start.x + ridge.x, start.y + ridge.y)
            close()
        }
        drawPath(face, Brush.linearGradient(
            listOf(CliperooColors.CreaseShadow.copy(alpha = .17f * strength), Color.Transparent),
            start, start + ridge))
        drawLine(Color.White.copy(alpha = strength * .70f), start, end, .85.dp.toPx())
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


private fun notebookHoles(width: Float, height: Float, maxRadius: Float): List<Rect> {
    val radius = minOf(maxRadius, height * .04f, width * .04f)
    val x = width * .073f
    return List(7) { index ->
        val y = height * (.095f + index * .135f)
        Rect(x - radius, y - radius, x + radius, y + radius)
    }
}

private fun Modifier.notebookBacking(background: Color, edge: Color) = drawWithCache {
    val openings = notebookHoles(size.width, size.height, 9.dp.toPx())
    val holes = Path().apply { openings.forEach(::addOval) }
    onDrawBehind {
        clipPath(holes, ClipOp.Difference) {
            drawRect(Color.Black.copy(alpha = .20f), topLeft = Offset(2.dp.toPx(), 4.dp.toPx()))
        }
        clipPath(holes, ClipOp.Difference) {
            drawRect(Brush.verticalGradient(listOf(background, lerp(background, edge, .16f))))
            drawRect(edge, style = Stroke(1.dp.toPx()))
        }
        openings.forEach { hole ->
            drawCircle(Color.Black.copy(alpha = .23f), hole.width / 2f, hole.center, style = Stroke(1.1.dp.toPx()))
        }
    }
}
