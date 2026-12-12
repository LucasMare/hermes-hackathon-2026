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
import com.cliperoo.app.ui.components.PhotoBadge
import com.cliperoo.app.ui.theme.CliperooColors
import kotlinx.coroutines.*

@Composable
internal fun StickerStudio(
    state: LocalState, savedPaper: Paper, controller: AppController, enabled: Boolean,
    selected: String?, select: (String?) -> Unit
) {
    val context = LocalContext.current
    val profile = state.profile
    val paper = profile.paper
    val scope = rememberCoroutineScope()
    val library = remember(profile.id) { StickerLibrary(context, profile.id) }
    var saved by remember(library) { mutableStateOf<List<StickerImage>?>(null) }
    var source by remember(library) { mutableStateOf<Bitmap?>(null) }
    var feedback by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(library) { saved = withContext(Dispatchers.IO) { library.load() } }
    fun task(block: suspend () -> Unit) {
        busy = true
        feedback = ""
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { feedback = "Could not read or save this image. Try a smaller still photo." }
            finally { busy = false }
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) task { source = withContext(Dispatchers.IO) { loadPickedImage(context, uri) } }
    }
    val received = remember(state.archive) {
        state.archive.mapNotNull { it.other.paper.photoSeal(it.other.signature) }.distinct()
    }
    val collection = (saved.orEmpty() + paper.photos.map { it.image } + received).distinct()
    val current = collection.firstOrNull { it.id == selected }
    val usable = enabled && !busy && saved != null
    fun place(photo: PhotoSticker, seal: Boolean = false) {
        if (controller.placePhoto(photo, seal)) {
            feedback = ""
            select(photo.image.id)
        } else feedback = "Remove a sticker first. Each Paper holds eight stickers, including up to four photos."
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(onClick = {
            runCatching { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }
                .onFailure { feedback = "Photo picker unavailable on this device." }
        }, enabled = usable && saved.orEmpty().size < 24, modifier = Modifier.fillMaxWidth()) {
            Text("+ Create sticker")
        }
        if (saved.orEmpty().size >= 24) Text("Collection full. Remove a saved sticker to make room.")
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        if (feedback.isNotBlank()) Text(feedback, color = CliperooColors.Terracotta)
        if (collection.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                collection.forEach { image ->
                    Surface(shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(2.dp, if (current == image) CliperooColors.SageDeep else CliperooColors.DeskBorder),
                        modifier = Modifier.clickable { select(image.id); feedback = "" }) {
                        PhotoBadge(image, Modifier.size(60.dp).padding(5.dp))
                    }
                }
            }
        }
        if (current != null) {
            val placed = paper.photos.find { it.image == current }
            if (current in received) Text("Received seal • preserved in Archive")
            if (placed == null) {
                OutlinedButton(onClick = { place(PhotoSticker(current)) }, enabled = usable) { Text("Place on Paper") }
            } else {
                Text("Position and size", style = MaterialTheme.typography.titleSmall)
                Adjust("Across", placed.x, 0f..1f, usable) { place(placed.copy(x = it)) }
                Adjust("Down", placed.y, 0f..1f, usable) { place(placed.copy(y = it)) }
                Adjust("Size", placed.scale, .5f..2f, usable) { place(placed.copy(scale = it)) }
                Adjust("Angle", placed.rotation, -180f..180f, usable) { place(placed.copy(rotation = it)) }
                val seal = paper.photoSeal(profile.signature) == current
                OutlinedButton(onClick = { place(placed, true) }, enabled = usable && !seal) {
                    Text(if (seal) "Current signature" else "Use as signature")
                }
                TextButton(onClick = { controller.removePhoto(current) }, enabled = usable) {
                    Text(if (seal) "Remove and reset seal to moon" else "Remove from Paper")
                }
            }
            if (current in saved.orEmpty() && placed == null && savedPaper.photos.none { it.image == current }) {
                TextButton(enabled = usable, onClick = {
                    task {
                        val next = saved.orEmpty() - current
                        withContext(Dispatchers.IO) { library.save(next) }
                        saved = next
                        select(null)
                    }
                }) { Text("Delete from local collection") }
            }
        }
    }
    source?.let { bitmap ->
        CropDialog(bitmap, busy, feedback, { source = null }) { crop ->
            task {
                val image = withContext(Dispatchers.Default) { compressCut(bitmap, crop) }
                val next = (listOf(image) + saved.orEmpty()).distinct()
                withContext(Dispatchers.IO) { library.save(next) }
                saved = next
                source = null
                select(image.id)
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
                    Button(onClick = { save(crop) }, enabled = !busy) { Text("Save sticker") }
                }
            }
        }
    }
}
