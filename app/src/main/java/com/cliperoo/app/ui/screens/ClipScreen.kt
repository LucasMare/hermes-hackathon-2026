package com.cliperoo.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.ui.components.ClipInkIcon
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.HandwrittenNoteStyle
import com.cliperoo.app.ui.theme.stickerLabel
import kotlinx.coroutines.launch

private enum class DemoClipStage { READY, CONSENT, COMPLETED }

@Composable
fun ClipScreen(
    state: LocalState,
    controller: AppController,
    onOpenArchive: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(DemoClipStage.READY) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastEvent by remember { mutableStateOf<ClipEvent?>(null) }

    val demoFriendPaper = remember {
        Paper(
            style = "sage",
            stickers = listOf(
                Sticker("cat", 0.35f, 0.45f, -6f),
                Sticker("star", 0.70f, 0.68f, 8f)
            )
        )
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Let's CLIP",
                style = MaterialTheme.typography.headlineSmall,
                color = CliperooColors.ForestInk
            )
            Text(
                text = "Two people, one shared moment. Exchange a copy of your signature seals and preserve both papers as frozen snapshots.",
                style = MaterialTheme.typography.bodySmall,
                color = CliperooColors.MutedInk
            )
        }

        // Privacy guarantee card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = CliperooColors.DeskSurfaceElevated,
            border = BorderStroke(1.dp, CliperooColors.DeskBorder)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    modifier = Modifier.size(34.dp),
                    shape = CircleShape,
                    color = CliperooColors.SageSoft
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        ClipInkIcon(tint = CliperooColors.SageDeep, size = 18.dp)
                    }
                }
                Text(
                    text = "Only your paper design, name, and signature seal (${stickerCatalog[state.profile.signature].orEmpty()}) are shared. Creases, strain, and app habits stay private.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.MutedInk
                )
            }
        }

        if (controller.social.mode == Mode.DEMO) {
            // Clearly labeled DEMO ritual flow
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CliperooColors.TerracottaWash,
                border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.3f))
            ) {
                Text(
                    text = "DEMO EXCHANGE • Simulated local friend. Live QR & two-phone exchange will appear here once Firebase social is enabled.",
                    style = MaterialTheme.typography.labelSmall,
                    color = CliperooColors.Terracotta,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                )
            }

            AnimatedContent(
                targetState = stage,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "clipRitualStage"
            ) { currentStage ->
                when (currentStage) {
                    DemoClipStage.READY -> {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Text(
                                text = "Your sheet ready to share",
                                style = MaterialTheme.typography.titleMedium,
                                color = CliperooColors.ForestInk
                            )
                            PaperSheet(
                                paper = state.profile.paper,
                                wellbeing = WellbeingState(),
                                signatureId = state.profile.signature,
                                ownerName = state.profile.name.ifBlank { "You" },
                                showClipper = true,
                                height = 250.dp
                            )
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = CliperooColors.DeskSurface,
                                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = "Offering your ${stickerLabel(state.profile.signature)} seal ${stickerCatalog[state.profile.signature].orEmpty()}",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CliperooColors.ForestInk
                                    )
                                    Text(
                                        text = "Start a demo CLIP to preview both papers side-by-side before confirming.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CliperooColors.MutedInk,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                            Button(
                                onClick = {
                                    errorMessage = null
                                    stage = DemoClipStage.CONSENT
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 52.dp),
                                shape = RoundedCornerShape(14.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                            ) {
                                Text("Preview demo CLIP with a friend")
                            }
                        }
                    }

                    DemoClipStage.CONSENT -> {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(16.dp),
                                color = CliperooColors.DeskSurfaceElevated,
                                border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.4f))
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "Two-paper consent preview (Demo)",
                                        style = MaterialTheme.typography.titleMedium,
                                        color = CliperooColors.ForestInk
                                    )
                                    Text(
                                        text = "Both participants inspect the exact frozen sheets before exchanging seals:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CliperooColors.MutedInk
                                    )
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = state.profile.name.ifBlank { "Your paper" },
                                                style = MaterialTheme.typography.labelMedium,
                                                color = CliperooColors.ForestInk
                                            )
                                            PaperSheet(
                                                paper = state.profile.paper,
                                                wellbeing = WellbeingState(),
                                                signatureId = state.profile.signature,
                                                showClipper = false,
                                                compact = true,
                                                height = 175.dp
                                            )
                                        }
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Text(
                                                text = "Demo friend",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = CliperooColors.ForestInk
                                            )
                                            PaperSheet(
                                                paper = demoFriendPaper,
                                                wellbeing = WellbeingState(),
                                                signatureId = "cat",
                                                showClipper = false,
                                                compact = true,
                                                height = 175.dp
                                            )
                                        }
                                    }
                                    Text(
                                        text = "Exchange: ${stickerCatalog[state.profile.signature].orEmpty()} ⇄ 🐈",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = CliperooColors.SageDeep,
                                        modifier = Modifier.align(Alignment.CenterHorizontally)
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { if (!isLoading) stage = DemoClipStage.READY },
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                                ) {
                                    Text("Cancel", color = CliperooColors.ForestInk)
                                }
                                Button(
                                    onClick = {
                                        if (isLoading) return@Button
                                        isLoading = true
                                        errorMessage = null
                                        scope.launch {
                                            try {
                                                val beforeCount = controller.state.value.archive.size
                                                controller.demoClip()
                                                val updated = controller.state.value.archive
                                                lastEvent = if (updated.size > beforeCount) updated.firstOrNull() else null
                                                stage = DemoClipStage.COMPLETED
                                            } catch (e: Exception) {
                                                errorMessage = e.message ?: "Demo exchange could not be completed."
                                            } finally {
                                                isLoading = false
                                            }
                                        }
                                    },
                                    enabled = !isLoading,
                                    modifier = Modifier
                                        .weight(1.5f)
                                        .heightIn(min = 50.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                                ) {
                                    if (isLoading) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                            color = CliperooColors.DeskSurfaceElevated
                                        )
                                    } else {
                                        Text("Confirm & CLIP")
                                    }
                                }
                            }
                        }
                    }

                    DemoClipStage.COMPLETED -> {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(20.dp),
                            color = CliperooColors.DeskSurfaceElevated,
                            border = BorderStroke(1.5.dp, CliperooColors.SagePrimary.copy(alpha = 0.5f)),
                            shadowElevation = 3.dp
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                val otherSig = lastEvent?.other?.signature ?: "cat"
                                Text(
                                    text = "${stickerCatalog[state.profile.signature].orEmpty()}  ⇄  ${stickerCatalog[otherSig].orEmpty()}",
                                    fontSize = 30.sp
                                )
                                Text(
                                    text = "Demo memory preserved!",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = CliperooColors.ForestInk
                                )
                                Text(
                                    text = "Both papers are now frozen in your Archive. You can keep editing your live sheet anytime without touching this snapshot.",
                                    style = HandwrittenNoteStyle,
                                    color = CliperooColors.MutedInk,
                                    textAlign = TextAlign.Center
                                )
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { stage = DemoClipStage.READY },
                                        modifier = Modifier
                                            .weight(1f)
                                            .heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                                    ) {
                                        Text("Done", color = CliperooColors.ForestInk)
                                    }
                                    Button(
                                        onClick = onOpenArchive,
                                        modifier = Modifier
                                            .weight(1.4f)
                                            .heightIn(min = 48.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                                    ) {
                                        Text("View Archive")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // LIVE mode: honest disabled state until Lead wires live invitation controller contract
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = CliperooColors.DeskSurfaceElevated,
                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Live CLIP exchange unavailable in this build",
                        style = MaterialTheme.typography.titleMedium,
                        color = CliperooColors.ForestInk
                    )
                    Text(
                        text = "Live social mode is enabled, but QR / manual invitation controls require integration lead's live AppController operations. No simulated exchange will be substituted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CliperooColors.MutedInk
                    )
                    OutlinedButton(
                        onClick = {},
                        enabled = false,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Create live invite (awaiting controller)")
                    }
                }
            }
        }

        if (errorMessage != null) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = CliperooColors.TerracottaWash,
                border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.4f))
            ) {
                Text(
                    text = errorMessage.orEmpty(),
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.Terracotta,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    }
}
