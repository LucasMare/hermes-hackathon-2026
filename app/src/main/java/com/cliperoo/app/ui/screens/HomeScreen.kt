package com.cliperoo.app.ui.screens

import androidx.compose.foundation.background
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
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.PaperFinish
import com.cliperoo.app.ui.components.*
import com.cliperoo.app.ui.theme.*

@Composable
internal fun HomeScreen(
    state: LocalState,
    onOpenPaper: () -> Unit,
    onSettings: () -> Unit,
    onClip: () -> Unit,
    modeLabel: String?,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var material by remember(context) { mutableStateOf(ClipperAppearance.read(context)) }
    var chooseMaterial by remember { mutableStateOf(false) }
    val finish = PaperFinish.from(state.wellbeing)

    BoxWithConstraints(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        val top = if (maxHeight < 360.dp) 42.dp else 54.dp
        val pageHeight = (maxHeight - top - 31.dp).coerceIn(80.dp, 940.dp)
        val pageWidth = minOf(maxWidth * .88f, 550.dp)
        Box(Modifier.padding(top = top).size(pageWidth, pageHeight)) {
            PaperSheet(
                paper = state.profile.paper,
                wellbeing = state.wellbeing,
                ownerName = state.profile.name,
                showClipper = false,
                height = pageHeight,
                notebook = true,
                onStickerTap = { onOpenPaper() }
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
