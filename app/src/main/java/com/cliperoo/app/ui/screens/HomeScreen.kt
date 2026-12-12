package com.cliperoo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.*
import com.cliperoo.app.data.ReceivedStickers
import com.cliperoo.app.data.StickerLibrary
import com.cliperoo.app.data.receivedBy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.cliperoo.app.ui.components.*
import com.cliperoo.app.ui.theme.*

@Composable
internal fun HomeScreen(
    state: LocalState,
    draft: Profile?,
    socialStatus: SocialStatus,
    controller: AppController,
    onSignIn: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onSettings: () -> Unit,
    onClip: () -> Unit,
    modeLabel: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var material by remember(context) { mutableStateOf(ClipperAppearance.read(context)) }
    var chooseMaterial by remember { mutableStateOf(false) }
    val finish = PaperFinish.from(state.wellbeing)
    val profile = draft ?: state.profile
    val editing = draft != null
    val live = controller.social.mode == Mode.LIVE
    val ready = !live || socialStatus.signedIn
    val canEdit = ready && !socialStatus.loading
    var expanded by rememberSaveable(profile.id) { mutableStateOf(false) }
    var selected by rememberSaveable(profile.id) { mutableStateOf<String?>(null) }
    var editorDialog by rememberSaveable(profile.id) { mutableStateOf<String?>(null) }
    var placementError by remember(profile.id) { mutableStateOf(false) }
    var signIn by remember { mutableStateOf(false) }
    fun select(sticker: Sticker?) {
        if (!canEdit) {
            if (!ready) signIn = true
            return
        }
        if (controller.paperDraft.value?.id != profile.id) {
            controller.beginPaperEdit()
            expanded = true
        }
        selected = sticker?.id
    }
    fun removeSelected() {
        val photo = profile.paper.photos.firstOrNull { it.image.id == selected }
        val sticker = profile.paper.stickers.firstOrNull { it.id == selected }
        if (photo != null) controller.removePhoto(photo.image)
        if (sticker != null) controller.toggleSticker(sticker.id)
        selected = null
    }

    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val top = if (maxHeight < 360.dp) 42.dp else 54.dp
        val pageHeight = (maxHeight - top - 31.dp).coerceIn(80.dp, 940.dp)
        val pageWidth = minOf(maxWidth * .88f, 550.dp)
        Box(Modifier.padding(top = top).size(pageWidth, pageHeight)) {
            PaperSheet(
                paper = profile.paper,
                wellbeing = state.wellbeing,
                ownerName = profile.name,
                showClipper = false,
                height = pageHeight,
                notebook = true,
                selectedStickerId = selected.takeIf { editing },
                onStickerTap = ::select,
                onStickerTransform = if (canEdit) { sticker ->
                    expanded = false
                    controller.movePaperSticker(sticker.id, sticker.x, sticker.y, sticker.rotation, sticker.scale)
                } else null
            )
            ClipperMascot(
                mood = finish.expression,
                available = state.wellbeing.available,
                size = if (pageHeight < 300.dp) 64.dp else 83.dp,
                showAura = false,
                material = material,
                modifier = Modifier.align(Alignment.TopEnd).offset(x = (-7).dp, y = (-39).dp)
                    .clickable(role = Role.Button, onClickLabel = "Choose Clipper material") { chooseMaterial = true }
            )
            Column(
                Modifier.align(Alignment.BottomCenter).offset(y = 22.dp).size(82.dp)
                    .shadow(7.dp, CircleShape).clip(CircleShape).background(DeskIvory)
                    .border(1.dp, DeskInk.copy(alpha = .22f), CircleShape)
                    .clickable(role = Role.Button, onClick = onClip),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                ClipInkIcon(tint = DeskInk, size = 25.dp)
                Text("Clip-it", color = DeskInk, style = MaterialTheme.typography.labelLarge)
            }
        }
        TextButton(onClick = onSettings, modifier = Modifier.align(Alignment.TopStart).padding(start = 16.dp),
            colors = ButtonDefaults.textButtonColors(contentColor = DeskInk)) { Text("Settings") }
        modeLabel?.let {
            Text(it, Modifier.align(Alignment.TopCenter).padding(top = 10.dp), color = DeskInk,
                style = MaterialTheme.typography.labelSmall)
        }
        val trayWidth = if (maxWidth < 450.dp) maxWidth - 16.dp else 440.dp
        AnimatedVisibility(
            visible = editing && expanded,
            modifier = Modifier.align(Alignment.BottomCenter).width(trayWidth),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            Surface(color = DeskIvory, shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                shadowElevation = 7.dp) {
                Column(Modifier.heightIn(max = maxHeight * .74f).verticalScroll(rememberScrollState()).padding(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        TextButton({ expanded = false }) { Text("Collapse") }
                        Spacer(Modifier.weight(1f))
                        TextButton(onCancel, enabled = !socialStatus.loading) { Text("Cancel") }
                        TextButton(onSave, enabled = canEdit && draft != state.profile) { Text("Save") }
                    }
                    HorizontalDivider(color = DeskInk.copy(alpha = .2f))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically) {
                        StickerStudio(controller, profile.id, canEdit, Modifier.weight(1f)) {
                            selected = it
                            expanded = false
                        }
                        TextButton({ editorDialog = "design" }, enabled = canEdit) { Text("Paper design") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton({ editorDialog = "color" }, enabled = canEdit) { Text("Custom color") }
                        TextButton({ editorDialog = "received"; placementError = false }, enabled = canEdit) { Text("Received stickers") }
                    }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                        TextButton({ editorDialog = "name" }, enabled = canEdit) { Text("Edit name") }
                        if (selected != null) TextButton(::removeSelected, enabled = canEdit) { Text("Remove selected sticker") }
                    }
                    socialStatus.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                }
            }
        }
        AnimatedVisibility(
            visible = editing && !expanded,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            Surface(color = DeskIvory, shape = RoundedCornerShape(topStart = 10.dp, topEnd = 10.dp),
                shadowElevation = 6.dp) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    if (socialStatus.error != null) Text(socialStatus.error, Modifier.widthIn(max = trayWidth).padding(8.dp),
                        color = MaterialTheme.colorScheme.error)
                    Row {
                        TextButton({ expanded = true }) { Text("Tools") }
                        TextButton(onSave, enabled = canEdit && draft != state.profile) { Text("Save") }
                        TextButton(onCancel, enabled = !socialStatus.loading) { Text("Cancel") }
                    }
                }
            }
        }

    }

    if (signIn && !ready) AlertDialog(
        onDismissRequest = { signIn = false },
        title = { Text("Sign in to edit your Paper") },
        text = { socialStatus.error?.let { Text(it) } },
        confirmButton = { TextButton(onSignIn, enabled = !socialStatus.loading) { Text("Sign in") } },
        dismissButton = { TextButton({ signIn = false }) { Text("Close") } }
    )

    if (editing) when (editorDialog) {
        "design" -> AlertDialog(
            onDismissRequest = { editorDialog = null },
            title = { Text("Paper design") },
            text = { PaperDesignOptions(profile.paper, canEdit, controller::style) },
            confirmButton = { TextButton({ editorDialog = null }) { Text("Done") } }
        )
        "color" -> PaperColorDialog(profile.paper, finish, material, { editorDialog = null }) { color ->
            controller.paperColor(color)
            editorDialog = null
        }
        "received" -> {
            var received by remember(profile.id, state.archive) { mutableStateOf<ReceivedStickers?>(null) }
            LaunchedEffect(profile.id, state.archive) {
                received = withContext(Dispatchers.IO) {
                    if (live && state.archive.isEmpty()) StickerLibrary(context, profile.id).received()
                    else state.archive.receivedBy(profile.id)
                }
            }
            ReceivedStickerPicker(received, placementError, { editorDialog = null }) { photo, symbol ->
                val result = if (photo != null) {
                    profile.paper.photos.any { it.image.id == photo.id } ||
                        controller.placePhoto(PhotoSticker(photo, .49f, .43f))
                } else symbol != null && controller.placeReceivedSticker(symbol)
                if (result) {
                    selected = photo?.id ?: symbol
                    editorDialog = null
                    expanded = false
                } else placementError = true
            }
        }
        "name" -> AlertDialog(
            onDismissRequest = { editorDialog = null },
            title = { Text("Name on your Paper") },
            text = {
                OutlinedTextField(profile.name, controller::name, label = { Text("Your name") }, singleLine = true)
            },
            confirmButton = { TextButton({ editorDialog = null }) { Text("Done") } }
        )
    }

    if (chooseMaterial) AlertDialog(
        onDismissRequest = { chooseMaterial = false },
        title = { Text("Clipper material") },
        text = {
            Column(Modifier.selectableGroup()) {
                listOf(ClipperMaterial.WOODEN, ClipperMaterial.PLASTIC).forEach { option ->
                    Row(
                        Modifier.fillMaxWidth().selectable(material == option, role = Role.RadioButton) {
                            ClipperAppearance.save(context, option)
                            material = option
                            chooseMaterial = false
                        },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ClipperMascot(finish.expression, size = 54.dp, showAura = false, material = option)
                        Text(option.title, Modifier.padding(start = 10.dp).weight(1f))
                        RadioButton(material == option, onClick = null)
                    }
                }
            }
        },
        confirmButton = { TextButton({ chooseMaterial = false }) { Text("Close") } }
    )
}
