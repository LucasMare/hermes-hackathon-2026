package com.cliperoo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.ui.components.ClipperAppearance
import com.cliperoo.app.ui.components.MountedPaper
import com.cliperoo.app.core.PaperFinish
import com.cliperoo.app.ui.components.clipperDialogue
import com.cliperoo.app.ui.theme.HandwrittenNoteStyle

@Composable
fun HomeScreen(state: LocalState, onOpenPaper: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var material by remember(context) { mutableStateOf(ClipperAppearance.read(context)) }
    var previousStrain by remember { mutableIntStateOf(state.wellbeing.strain) }
    var isRecovering by remember { mutableStateOf(false) }

    LaunchedEffect(state.wellbeing.strain) {
        if (state.wellbeing.strain < previousStrain) {
            isRecovering = true
        } else if (state.wellbeing.strain > previousStrain) {
            isRecovering = false
        }
        previousStrain = state.wellbeing.strain
    }

    val dialogue = clipperDialogue(
        wellbeing = state.wellbeing,
        userName = state.profile.name,
        selectedAppsCount = state.selectedApps.size,
        isRecovering = isRecovering
    )

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("My Paper", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = onOpenPaper) { Text("Edit Paper") }
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            MountedPaper(state.profile.paper, state.profile.name,
                PaperFinish.from(state.wellbeing), maxHeight = (maxWidth * 1.2f).coerceIn(260.dp, 490.dp),
                available = state.wellbeing.available,
                modifier = Modifier.clickable(onClickLabel = "Edit Paper", onClick = onOpenPaper),
                clipperMaterial = material,
                onClipperTap = {
                    material = material.alternative
                    ClipperAppearance.save(context, material)
                })
        }
        Text(dialogue, Modifier.padding(horizontal = 6.dp, vertical = 8.dp), style = HandwrittenNoteStyle)
    }
}
