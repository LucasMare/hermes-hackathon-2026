package com.cliperoo.app.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.rememberTransformableState
import androidx.compose.foundation.gestures.transformable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.cliperoo.app.core.*
import com.cliperoo.app.data.*
import com.cliperoo.app.ui.theme.CliperooColors
import kotlinx.coroutines.*

@Composable
internal fun StickerStudio(
    controller: AppController, profileId: String, enabled: Boolean, modifier: Modifier = Modifier, select: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val canEdit by rememberUpdatedState(enabled)
    val choose by rememberUpdatedState(select)
    val paper = controller.paperDraft.collectAsState().value?.paper
    val full = paper?.let { it.stickers.size + it.photos.size >= PaperCapacity.MAX_PLACEMENTS } == true
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var feedback by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    fun task(block: suspend () -> Unit) {
        busy = true
        feedback = ""
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { feedback = "Could not read this image. Try a smaller still photo." }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null && canEdit) task { source = withContext(Dispatchers.IO) { loadPickedImage(context, uri) } }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        TrayTool(
            label = "Add photo",
            icon = TrayIcon.PHOTO,
            click = {
                runCatching { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                    .onFailure { feedback = "Photo picker unavailable on this device." }
            },
            enabled = enabled && !busy && !full,
        )
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (full) Text(PaperCapacity.MESSAGE)
        if (feedback.isNotBlank()) Text(feedback, color = CliperooColors.Terracotta)
    }
    source?.let { bitmap ->
        CropDialog(bitmap, busy, feedback, { source = null }) { crop ->
            task {
                val image = withContext(Dispatchers.Default) { compressCut(bitmap, crop) }
                val draft = controller.paperDraft.value?.takeIf { it.id == profileId }
                if (!canEdit || draft == null) {
                    source = null
                    return@task
                }
                val index = draft.paper.photos.size
                val photo = PhotoSticker(image, x = .25f + (index % 4) * .16f, y = .23f + ((index / 4) % 5) * .13f)
                if (controller.placePhoto(photo)) {
                    source = null
                    choose(photoPlacementKey(index))
                } else feedback = PaperCapacity.MESSAGE
            }
        }
    }
}

@Composable
private fun Adjust(label: String, value: Float, range: ClosedFloatingPointRange<Float>,
                   enabled: Boolean, change: (Float) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(78.dp), style = MaterialTheme.typography.labelLarge)
        Slider(value, change, enabled = enabled, valueRange = range, modifier = Modifier.weight(1f))
    }
}

@Composable
internal fun CropDialog(bitmap: Bitmap, busy: Boolean, error: String, cancel: () -> Unit, save: (Crop) -> Unit) {
    var crop by remember(bitmap) { mutableStateOf(Crop()) }
    var edge by remember { mutableFloatStateOf(1f) }
    val transform = rememberTransformableState { zoom, pan, _ ->
        val z = (crop.zoom * zoom).coerceIn(1f, 6f)
        fun panLimit(axis: Int) = (z * axis / minOf(bitmap.width, bitmap.height) - 1f) / 2f
        val w = panLimit(bitmap.width)
        val h = panLimit(bitmap.height)
        crop = crop.copy(zoom = z, x = (crop.x + pan.x / edge).coerceIn(-w, w),
            y = (crop.y + pan.y / edge).coerceIn(-h, h))
    }
    Dialog(onDismissRequest = { if (!busy) cancel() }) {
        Surface(shape = RoundedCornerShape(8.dp), color = CliperooColors.DeskSurfaceElevated) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Sticker Studio", style = MaterialTheme.typography.titleLarge)
                Text("Pinch to zoom. Drag to frame your photo.", style = MaterialTheme.typography.bodySmall)
                Canvas(Modifier.align(Alignment.CenterHorizontally).size(230.dp)
                    .background(CliperooColors.SageSoft, RoundedCornerShape(12.dp))
                    .onSizeChanged { edge = it.width.toFloat() }.transformable(transform)) {
                    drawIntoCanvas { drawCut(it.nativeCanvas, bitmap, size.minDimension, crop) }
                }
                Adjust("Zoom", crop.zoom, 1f..6f, !busy) { crop = crop.copy(zoom = it) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Cut.entries.forEach { cut ->
                        FilterChip(crop.cut == cut, { crop = crop.copy(cut = cut) }, { Text(cut.name) })
                    }
                }
                Adjust("Border", crop.border, 0f..0.10f, !busy) { crop = crop.copy(border = it) }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(crop.border == 0f, { crop = crop.copy(border = 0f) }, { Text("None") })
                    listOf("White" to 0xffffffff, "Black" to 0xff191919, "Mint" to 0xffbbe3cd,
                        "Rose" to 0xffffc5ce, "Lilac" to 0xffd5c8fa).forEach { (name, argb) ->
                        FilterChip(crop.color == argb.toInt() && crop.border > 0,
                            { crop = crop.copy(color = argb.toInt(), border = crop.border.takeIf { it > 0 } ?: .04f) },
                            { Text(name) }, leadingIcon = { Box(Modifier.size(14.dp).background(Color(argb))) })
                    }
                }
                if (error.isNotBlank()) Text(error, color = CliperooColors.Terracotta)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    TextButton(onClick = cancel, enabled = !busy) { Text("Cancel") }
                    Button(onClick = { save(crop) }, enabled = !busy) { Text("Place on Paper") }
                }
            }
        }
    }
}
