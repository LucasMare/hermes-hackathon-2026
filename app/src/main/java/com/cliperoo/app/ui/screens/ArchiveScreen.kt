package com.cliperoo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.cliperoo.app.core.*
import com.cliperoo.app.ui.components.*
import com.cliperoo.app.ui.theme.CliperooColors
import java.text.DateFormat
import java.util.Date

@Composable
internal fun FrozenPaper(snapshot: PaperSnapshot, height: Int = 330, historical: Boolean = false) {
    MountedPaper(snapshot.paper, snapshot.name, snapshot.finish ?: PaperFinish.SMOOTH,
        maxHeight = height.dp, showClipper = snapshot.finish != null,
        legacySeal = snapshot.signature.takeIf { historical && it != NO_LEGACY_SEAL })
}

@Composable
fun ArchiveScreen(state: LocalState, socialMode: Mode, socialStatus: SocialStatus, onSignIn: () -> Unit,
                  onRefreshArchive: () -> Unit, onOpenClip: () -> Unit, modifier: Modifier = Modifier) {
    var folder by rememberSaveable { mutableStateOf<String?>(null) }
    var search by rememberSaveable(state.profile.id) { mutableStateOf("") }
    var inspected by rememberSaveable { mutableStateOf<String?>(null) }
    var own by rememberSaveable { mutableStateOf(false) }
    val folders = remember(state.archive) { state.archive.sortedByDescending { it.createdAt }.groupBy { it.other.userId } }
    val results = remember(folders, search) { folders.filterValues {
        archiveFolderMatches(it.first().other.name, search)
    } }
    val events = folders[folder].orEmpty()
    BackHandler(folder != null && inspected == null) { folder = null }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Archive", Modifier.weight(1f), style = MaterialTheme.typography.headlineLarge)
            if (folder != null) TextButton(onClick = { folder = null }) { Text("All folders") }
        }
        if (socialMode == Mode.LIVE && !socialStatus.signedIn) {
            Button(onClick = onSignIn, enabled = !socialStatus.loading) { Text("Sign in to load Archive") }
        }
        if (socialMode == Mode.LIVE && socialStatus.error != null) {
            Text(socialStatus.error)
            TextButton(onClick = onRefreshArchive) { Text("Try sync again") }
        }
        AnimatedContent(folder, label = "Open folder") { participant ->
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (participant == null) {
                    if (folders.isNotEmpty()) OutlinedTextField(
                        value = search, onValueChange = { search = it },
                        modifier = Modifier.fillMaxWidth(), singleLine = true,
                        label = { Text("Search folders") },
                        trailingIcon = {
                            if (search.isNotEmpty()) TextButton({ search = "" }) { Text("Clear") }
                        }
                    )
                    if (folders.isEmpty()) {
                        Text(if (socialStatus.loading) "Opening Archive…" else "Your first CLIP will start a folder here.")
                        TextButton(onClick = onOpenClip) { Text("Let’s CLIP together") }
                    }
                    if (folders.isNotEmpty() && results.isEmpty()) Text("No folders match your search.")
                    results.forEach { (id, memories) ->
                        MemoryFolder(memories.first().other, memories.size) { folder = id }
                    }
                } else {
                    val memories = folders[participant].orEmpty()
                    Text(memories.firstOrNull()?.other?.name.orEmpty().ifBlank { "Friend" }, style = MaterialTheme.typography.titleLarge)
                    memories.forEach { event ->
                        Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open historical Paper") {
                            own = false
                            inspected = event.id
                        }) {
                            FrozenPaper(event.other, 220, historical = true)
                            Text(date(event), Modifier.padding(vertical = 8.dp), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }
        }
    }
    events.find { it.id == inspected }?.let { event ->
        Dialog(onDismissRequest = { inspected = null }) {
            Surface(color = CliperooColors.DeskBackground) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
                    Text(date(event), style = MaterialTheme.typography.labelLarge)
                    val sheet = if (own) event.own else event.other
                    Text(sheet.name.ifBlank { if (own) "My Paper" else "Friend" }, style = MaterialTheme.typography.titleLarge)
                    FrozenPaper(sheet, 390, historical = true)
                    TextButton(onClick = { own = !own }) { Text(if (own) "View friend’s Paper" else "View my Paper") }
                    TextButton(onClick = { inspected = null }) { Text("Close Paper") }
                }
            }
        }
    }
}

private fun date(event: ClipEvent): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(event.createdAt))

@Composable
private fun MemoryFolder(peer: PaperSnapshot, count: Int, open: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(144.dp).clickable(onClickLabel = "Open folder", onClick = open)) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawPath(Path().apply {
                moveTo(0f, h); lineTo(0f, 0f); lineTo(w * .32f, 0f); lineTo(w * .37f, h * .12f)
                lineTo(w, h * .12f); lineTo(w, h); close()
            }, Color(0xFFC7BA9D))
            drawRect(Color(0xFFEBE5D6), Offset(w*.04f, h*.16f), Size(w*.92f, h*.6f))
            drawRect(Color(0xFFFFFDF7), Offset(w*.025f, h*.21f), Size(w*.95f, h*.6f))
            drawPath(Path().apply {
                moveTo(0f, h*.32f); lineTo(w, h*.27f); lineTo(w, h); lineTo(0f, h); close()
            }, Color(0xFFDBD0B8))
        }
        Row(Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(peer.name.ifBlank { "Friend" }, style = MaterialTheme.typography.titleLarge)
                Text(if (count == 1) "1 memory" else "$count memories", style = MaterialTheme.typography.labelMedium)
            }
            val image = peer.collectedPhoto()
            if (image != null) PhotoBadge(image, Modifier.size(36.dp))
            else peer.collectedSticker()?.let { Text(stickerCatalog[it].orEmpty()) }
        }
    }
}

internal fun archiveFolderMatches(name: String, query: String) =
    name.ifBlank { "Friend" }.contains(query.trim(), ignoreCase = true)
