package com.cliperoo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
        selected?.let(controller::removePaperPlacement)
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
        val trayWidth = (maxWidth - 16.dp).coerceIn(0.dp, 444.dp)
        AnimatedVisibility(
            visible = editing && expanded,
            modifier = Modifier.align(Alignment.BottomCenter).width(trayWidth),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            Column(
                Modifier.paperTray().heightIn(max = maxHeight * .74f).verticalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TrayAction("Edit name", { editorDialog = "name" }, enabled = canEdit)
                    Spacer(Modifier.weight(1f))
                    TrayAction("Collapse", { expanded = false }, icon = TrayIcon.COLLAPSE)
                }
                val twoColumns = trayWidth < 330.dp ||
                    androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.25f
                val customization: @Composable RowScope.() -> Unit = {
                    TrayTool("Paper design", TrayIcon.PAPER, canEdit, { editorDialog = "design" }, Modifier.weight(1f))
                    TrayTool("Custom color", TrayIcon.COLOR, canEdit, { editorDialog = "color" }, Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    StickerStudio(controller, profile.id, canEdit, Modifier.weight(1f)) {
                        selected = it
                        expanded = false
                    }
                    TrayTool("Received stickers", TrayIcon.STICKERS, canEdit, {
                        editorDialog = "received"
                        placementError = false
                    }, Modifier.weight(1f))
                    if (!twoColumns) customization()
                }
                if (twoColumns) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp),
                    content = customization)
                if (profile.paper.stickers.isNotEmpty() || profile.paper.photos.isNotEmpty()) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        TrayAction("Remove all stickers", { editorDialog = "removeAll" },
                            modifier = Modifier.weight(1f, fill = selected == null),
                            enabled = canEdit, destructive = true, icon = TrayIcon.TRASH)
                        if (selected != null) TrayAction("Remove selected sticker", ::removeSelected,
                            modifier = Modifier.weight(1f), enabled = canEdit, destructive = true)
                    }
                }
                HorizontalDivider(color = DeskInk.copy(alpha = .19f))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TrayAction("Discard", onCancel, enabled = !socialStatus.loading, destructive = true)
                    Spacer(Modifier.width(6.dp))
                    TrayAction("Save Paper", onSave, enabled = canEdit && draft != state.profile, primary = true)
                }
                socialStatus.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        }
        AnimatedVisibility(
            visible = editing && !expanded,
            modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = trayWidth),
            enter = slideInVertically { it },
            exit = slideOutVertically { it }
        ) {
            Column(Modifier.paperTray().padding(horizontal = 7.dp, vertical = 3.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                socialStatus.error?.let {
                    Text(it, Modifier.padding(5.dp), color = MaterialTheme.colorScheme.error)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TrayAction("Tools", { expanded = true }, Modifier.weight(1f, fill = false), icon = TrayIcon.TOOLS)
                    TrayAction("Discard", onCancel, Modifier.weight(1f, fill = false),
                        enabled = !socialStatus.loading, destructive = true)
                    TrayAction("Save Paper", onSave, Modifier.weight(1.25f, fill = false),
                        enabled = canEdit && draft != state.profile, primary = true)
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
        "removeAll" -> AlertDialog(
            onDismissRequest = { editorDialog = null },
            title = { Text("Remove all stickers from your Paper?") },
            containerColor = DeskIvory,
            dismissButton = { TrayAction("Cancel", { editorDialog = null }) },
            confirmButton = {
                TrayAction("Remove all", {
                    controller.removeAllPaperPlacements()
                    selected = null
                    editorDialog = null
                }, enabled = canEdit, destructive = true, icon = TrayIcon.TRASH)
            }
        )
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
                    controller.placePhoto(PhotoSticker(photo, .49f, .43f))
                } else symbol != null && controller.placeReceivedSticker(symbol)
                if (result) {
                    val placements = checkNotNull(controller.paperDraft.value).paper
                    selected = if (photo != null) photoPlacementKey(placements.photos.lastIndex)
                        else stickerPlacementKey(placements.stickers.lastIndex)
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
