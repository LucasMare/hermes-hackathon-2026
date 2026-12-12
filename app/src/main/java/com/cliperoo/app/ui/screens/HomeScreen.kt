package com.cliperoo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.ui.components.ClipperDialogueCard
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.components.clipperDialogue
import com.cliperoo.app.ui.theme.CliperooColors

@Composable
fun HomeScreen(
    state: LocalState,
    controller: AppController,
    onOpenWelcome: () -> Unit,
    onOpenPaper: () -> Unit,
    onOpenApps: () -> Unit,
    modifier: Modifier = Modifier
) {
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

    val greeting = if (state.profile.name.isBlank()) {
        "Meet your Clipper"
    } else {
        "Hey, ${state.profile.name}."
    }

    val dialogue = clipperDialogue(
        wellbeing = state.wellbeing,
        userName = state.profile.name,
        selectedAppsCount = state.selectedApps.size,
        isRecovering = isRecovering
    )

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = greeting,
                    style = MaterialTheme.typography.headlineSmall,
                    color = CliperooColors.ForestInk
                )
                Text(
                    text = if (state.selectedApps.isEmpty()) {
                        "No distracting apps selected yet"
                    } else {
                        "Observing ${state.selectedApps.size} app${if (state.selectedApps.size == 1) "" else "s"} quietly"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.MutedInk
                )
            }
            if (state.profile.name.isBlank()) {
                TextButton(onClick = onOpenWelcome) {
                    Text("Welcome setup", color = CliperooColors.SagePrimary)
                }
            }
        }

        // Hero Paper + Clipper Companion
        PaperSheet(
            paper = state.profile.paper,
            wellbeing = state.wellbeing,
            signatureId = state.profile.signature,
            ownerName = state.profile.name.ifBlank { null },
            showClipper = true,
            height = 310.dp
        )

        // Clipper contextual spoken note
        ClipperDialogueCard(
            wellbeing = state.wellbeing,
            dialogue = dialogue
        )

        // Gentle pocket-the-phone reminder when strained
        if (state.wellbeing.available && state.wellbeing.mood != ClipperMood.HAPPY) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CliperooColors.SageSoft.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.2f))
            ) {
                Text(
                    text = "Tip: You don't need to keep Cliperoo open to recover. Put your phone down for a little while — Clipper rests and smooths out automatically.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.ForestInk,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }
        }

        // Quick navigation nudges for new setups
        if (state.selectedApps.isEmpty() || state.profile.paper.stickers.isEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (state.profile.paper.stickers.isEmpty()) {
                    OutlinedButton(
                        onClick = onOpenPaper,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                    ) {
                        Text("Decorate paper", color = CliperooColors.ForestInk)
                    }
                }
                if (state.selectedApps.isEmpty()) {
                    OutlinedButton(
                        onClick = onOpenApps,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                    ) {
                        Text("Choose apps", color = CliperooColors.ForestInk)
                    }
                }
            }
        }

        // Mode-specific controls (explicitly labeled Demo vs Live)
        if (controller.wellbeing.mode == Mode.DEMO) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = CliperooColors.TerracottaWash.copy(alpha = 0.65f),
                border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.25f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "DEMO CONTROLS • SIMULATED HABITS",
                        style = MaterialTheme.typography.labelSmall,
                        color = CliperooColors.Terracotta
                    )
                    Text(
                        text = "Preview how Clipper and your paper respond to prolonged scrolling vs. time away.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CliperooColors.MutedInk
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = { controller.simulate(30) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.45f))
                        ) {
                            Text("Unwanted use", color = CliperooColors.Terracotta)
                        }
                        Button(
                            onClick = { controller.simulate(-25) },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                        ) {
                            Text("Time away")
                        }
                    }
                }
            }
        } else {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = CliperooColors.DeskSurfaceElevated,
                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!state.wellbeing.available) {
                        Text(
                            text = "Usage access permission is currently unavailable. Check Apps or system settings to enable gentle observation.",
                            style = MaterialTheme.typography.bodySmall,
                            color = CliperooColors.Terracotta
                        )
                    }
                    Button(
                        onClick = { controller.refresh() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                    ) {
                        Text("Refresh habits")
                    }
                }
            }
        }
    }
}
