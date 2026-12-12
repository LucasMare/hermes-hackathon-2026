package com.cliperoo.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontFamily
import com.cliperoo.app.ui.theme.DeskInk
import com.cliperoo.app.ui.theme.DeskIvory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.style.TextOverflow
import com.cliperoo.app.core.*
import com.cliperoo.app.ui.components.*
import com.cliperoo.app.ui.theme.CliperooColors
import java.text.DateFormat
import java.util.Date

@Composable
internal fun FrozenPaper(
    snapshot: PaperSnapshot, height: Dp = 330.dp, historical: Boolean = false, modifier: Modifier = Modifier
) {
    MountedPaper(snapshot.paper, snapshot.name, snapshot.finish ?: PaperFinish.SMOOTH,
        maxHeight = height, modifier = modifier, showClipper = snapshot.finish != null,
        geometry = snapshot.appearance?.geometry,
        clipperMaterial = snapshot.appearance?.material ?: ClipperMaterial.PLASTIC,
        legacySeal = snapshot.signature.takeIf { historical && it != NO_LEGACY_SEAL }, notebook = true)
}

@Composable
fun ArchiveScreen(state: LocalState, socialMode: Mode, socialStatus: SocialStatus, onSignIn: () -> Unit,
                  onRefreshArchive: () -> Unit, onOpenClip: () -> Unit, modifier: Modifier = Modifier, active: Boolean = true) {
    var folder by rememberSaveable(state.profile.id) { mutableStateOf<String?>(null) }
    var search by rememberSaveable(state.profile.id) { mutableStateOf("") }
    var inspected by rememberSaveable(state.profile.id) { mutableStateOf<String?>(null) }
    var own by rememberSaveable(state.profile.id) { mutableStateOf(false) }
    var memoryOrigin by remember(state.profile.id) { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val folders = remember(state.archive) { state.archive.sortedByDescending { it.createdAt }.groupBy { it.other.userId } }
    val results = remember(folders, search) { folders.filterValues {
        archiveFolderMatches(it.first().other.name, search)
    }.entries.toList() }
    val events = folders[folder].orEmpty()
    BackHandler(active && folder != null && inspected == null) { folder = null }
    Column(modifier.fillMaxSize().padding(top = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (folder == null) {
            OutlinedTextField(
                value = search, onValueChange = { search = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp),
                singleLine = true,
                label = { Text("Search folders") },
                trailingIcon = {
                    if (search.isNotEmpty()) TextButton({ search = "" }) { Text("Clear") }
                },
                shape = RoundedCornerShape(6.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = DeskIvory, unfocusedContainerColor = DeskIvory,
                    focusedLabelColor = DeskInk, unfocusedLabelColor = DeskInk,
                    focusedBorderColor = DeskInk, unfocusedBorderColor = DeskInk.copy(alpha = .65f)
                )
            )
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(events.firstOrNull()?.other?.name.orEmpty().ifBlank { "Friend" }, Modifier.weight(1f),
                    style = MaterialTheme.typography.titleLarge, color = DeskIvory,
                    maxLines = 2, overflow = TextOverflow.Ellipsis)
                TextButton(onClick = { folder = null },
                    colors = ButtonDefaults.textButtonColors(contentColor = DeskIvory)) { Text("All folders") }
            }
        }
        if (socialMode == Mode.DEMO) {
            Text("Demo CLIP", Modifier.padding(top = 5.dp), color = DeskIvory,
                style = MaterialTheme.typography.labelMedium)
        }
        if (socialMode == Mode.LIVE && !socialStatus.signedIn) {
            Button(onClick = onSignIn, enabled = !socialStatus.loading) { Text("Sign in to load Archive") }
        }
        val archiveError = if (socialStatus.signedIn) socialStatus.archiveError else socialStatus.error
        if (socialMode == Mode.LIVE && archiveError != null) {
            Text(archiveError, Modifier.padding(horizontal = 22.dp), color = DeskIvory)
            TextButton(onClick = onRefreshArchive,
                colors = ButtonDefaults.textButtonColors(contentColor = DeskIvory)) { Text("Try sync again") }
        }
        if (folder == null) {
            LazyColumn(
                Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 13.dp)
                    .background(DeskInk.copy(alpha = .48f)),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (folders.isEmpty()) item {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text(if (socialStatus.loading || socialStatus.archiveLoading) "Opening Archive…" else "Your first CLIP will start a folder here.",
                            color = DeskIvory)
                        TextButton(onClick = onOpenClip,
                            colors = ButtonDefaults.textButtonColors(contentColor = DeskIvory)) { Text("Let’s CLIP together") }
                    }
                } else if (results.isEmpty()) item {
                    Text("No folders match your search.", Modifier.padding(16.dp), color = DeskIvory)
                }
                items(results, key = { it.key }) { (id, memories) ->
                    MemoryFolder(memories.first().other, memories.size) { folder = id }
                }
            }
        } else key(folder) {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                items(events, key = { it.id }) { event ->
                    var anchor by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
                    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Open historical Paper") {
                        memoryOrigin = anchor
                        own = false
                        inspected = event.id
                    }) {
                        FrozenPaper(event.other, 220.dp, historical = true,
                            modifier = Modifier.onGloballyPositioned { anchor = it.boundsInWindow() })
                        Text(date(event), Modifier.align(Alignment.CenterHorizontally).padding(vertical = 8.dp),
                            color = DeskIvory, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
    events.find { active && it.id == inspected }?.let { event ->
        val sheet = if (own) event.own else event.other
        ExpandedPaperViewer(
            PaperViewRequest(sheet, sheet.name.ifBlank { if (own) "My Paper" else "Friend" }, memoryOrigin, date(event)),
            historical = true,
            alternateLabel = if (own) "View friend’s Paper" else "View my Paper",
            alternate = { own = !own },
            close = { inspected = null }
        )
    }
}

private fun date(event: ClipEvent): String =
    DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(event.createdAt))

@Composable
private fun MemoryFolder(peer: PaperSnapshot, count: Int, open: () -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = 132.dp).clickable(onClickLabel = "Open folder", onClick = open)) {
        Canvas(Modifier.matchParentSize()) {
            val w = size.width
            val h = size.height
            drawRect(Brush.verticalGradient(listOf(Color(0xFF3C2415), Color(0xFF815027))))
            drawRect(Color(0x4421140C), size = Size(5.dp.toPx(), h))
            drawRect(Color(0x4421140C), Offset(w - 5.dp.toPx(), 0f), Size(5.dp.toPx(), h))
            val left = w * .052f
            val right = w * .948f
            val top = h * .13f
            val base = h - 10.dp.toPx()
            val tab = Path().apply {
                moveTo(left, base)
                lineTo(left, top + 5.dp.toPx())
                quadraticTo(left, top, left + 6.dp.toPx(), top)
                lineTo(w * .35f, top)
                lineTo(w * .41f, top + 13.dp.toPx())
                lineTo(right, top + 13.dp.toPx())
                lineTo(right, base)
                close()
            }
            drawPath(tab, Color(0xFFD9A957))
            drawRect(Color(0xFFFFECCA), Offset(left + 8.dp.toPx(), top + 16.dp.toPx()),
                Size(right - left - 16.dp.toPx(), base - top - 18.dp.toPx()))
            val lip = top + 26.dp.toPx()
            drawRect(Brush.verticalGradient(listOf(Color(0xFFF9D683), Color(0xFFE2AF5E)), lip, base),
                Offset(left, lip), Size(right - left, base - lip))
            drawLine(Color(0xFFFFE4A5), Offset(left, lip), Offset(right, lip), 1.dp.toPx())
            drawRect(Brush.verticalGradient(listOf(Color(0xFFB97437), Color(0xFF623719)), base, h),
                Offset(0f, base), Size(w, h - base))
        }
        Column(Modifier.fillMaxWidth().padding(start = 36.dp, end = 32.dp, top = 52.dp, bottom = 22.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(peer.name.ifBlank { "Friend" }, style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Serif),
                color = DeskInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (count == 1) "1 memory" else "$count memories", style = MaterialTheme.typography.labelMedium,
                color = DeskInk)
        }
    }
}

internal fun archiveFolderMatches(name: String, query: String) =
    name.ifBlank { "Friend" }.contains(query.trim(), ignoreCase = true)
