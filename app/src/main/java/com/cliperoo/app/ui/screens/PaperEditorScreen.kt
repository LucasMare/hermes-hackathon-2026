package com.cliperoo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.SocialStatus
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.ui.components.CheckInkIcon
import com.cliperoo.app.ui.components.LiveSignInGateCard
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.components.SocialErrorBanner
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.paperStyleLabel
import com.cliperoo.app.ui.theme.stickerLabel
import com.cliperoo.app.ui.theme.stickerShortName

@Composable
fun PaperEditorScreen(
    state: LocalState,
    socialStatus: SocialStatus,
    controller: AppController,
    savedPaper: com.cliperoo.app.core.Paper,
    draftReady: Boolean,
    hasUnsavedChanges: Boolean,
    onSignIn: () -> Unit,
    onSaveProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedStickerId by remember { mutableStateOf<String?>(null) }
    val isLiveSocial = controller.social.mode == Mode.LIVE
    val canEdit = draftReady && (!isLiveSocial || (socialStatus.signedIn && !socialStatus.loading))

    // Derive received friend signatures from completed Archive events without altering originals
    val receivedSignatures = remember(state.archive) {
        state.archive.mapNotNull { event ->
            val sig = event.other.signature
            if (sig in stickerCatalog) {
                sig to event.other.name.ifBlank { "Friend" }
            } else {
                null
            }
        }.distinctBy { it.first }
    }
    val receivedSigIds = remember(receivedSignatures) { receivedSignatures.map { it.first }.toSet() }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Craft your paper",
                style = MaterialTheme.typography.headlineSmall,
                color = CliperooColors.ForestInk
            )
            Text(
                text = "Your live sheet stays yours — older snapshots in Archive never change when you edit here.",
                style = MaterialTheme.typography.bodySmall,
                color = CliperooColors.MutedInk
            )
        }

        if (isLiveSocial && !socialStatus.signedIn) {
            LiveSignInGateCard(
                status = socialStatus,
                actionLabel = "Sign in to edit live paper",
                description = "Sign in before customizing or saving your live cloud paper.",
                onSignIn = onSignIn
            )
        }

        // Name field
        OutlinedTextField(
            value = state.profile.name,
            onValueChange = {
                controller.name(it)

            },
            enabled = canEdit,
            label = { Text("Your name") },
            placeholder = { Text("Shown on your CLIP snapshots") },
            supportingText = { Text("${state.profile.name.length}/40 characters") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = CliperooColors.SagePrimary,
                unfocusedBorderColor = CliperooColors.DeskBorder,
                focusedContainerColor = CliperooColors.DeskSurfaceElevated,
                unfocusedContainerColor = CliperooColors.DeskSurfaceElevated
            )
        )

        // Live Paper Preview with tap-to-inspect/remove stickers
        PaperSheet(
            paper = state.profile.paper,
            wellbeing = state.wellbeing,
            onStickerMove = if (canEdit) { id, x, y -> controller.movePaperSticker(id, x, y) } else null,
            ownerName = state.profile.name.ifBlank { null },
            showClipper = true,
            selectedStickerId = selectedStickerId,
            onStickerTap = if (canEdit) {
                { sticker: Sticker ->
                    selectedStickerId = if (selectedStickerId == sticker.id) null else sticker.id
                }
            } else {
                null
            },
            height = 285.dp
        )

        if (!isLiveSocial || socialStatus.signedIn) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = if (hasUnsavedChanges) CliperooColors.TerracottaWash else CliperooColors.SageSoft.copy(alpha = 0.6f),
                border = BorderStroke(
                    1.dp,
                    if (hasUnsavedChanges) CliperooColors.Terracotta.copy(alpha = 0.35f)
                    else CliperooColors.SagePrimary.copy(alpha = 0.3f)
                )
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = when {
                            hasUnsavedChanges -> "Unsaved Paper edits"
                            else -> "Paper saved"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = CliperooColors.ForestInk
                    )
                    Text(
                        text = "Save to apply these edits to My Paper.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CliperooColors.MutedInk
                    )
                    if (socialStatus.error != null) {
                        SocialErrorBanner(error = socialStatus.error)
                    }
                    Button(
                        onClick = onSaveProfile,
                        enabled = canEdit && hasUnsavedChanges,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                    ) {
                        if (socialStatus.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = CliperooColors.DeskSurfaceElevated
                            )
                        } else {
                            Text("Save Paper")
                        }
                    }
                }
            }
        }

        // Selected sticker detail bar (if user tapped a sticker on the sheet)
        val activeSticker = state.profile.paper.stickers.firstOrNull { it.id == selectedStickerId }
        if (activeSticker != null) {
            Adjust("Across", activeSticker.x, 0f..1f, canEdit) {
                controller.movePaperSticker(activeSticker.id, it, activeSticker.y)
            }
            Adjust("Down", activeSticker.y, 0f..1f, canEdit) {
                controller.movePaperSticker(activeSticker.id, activeSticker.x, it)
            }
            Adjust("Size", activeSticker.scale, .5f..2f, canEdit) {
                controller.movePaperSticker(activeSticker.id, activeSticker.x, activeSticker.y, scale = it)
            }
            Adjust("Angle", activeSticker.rotation.coerceIn(-180f, 180f), -180f..180f, canEdit) {
                controller.movePaperSticker(activeSticker.id, activeSticker.x, activeSticker.y, rotation = it)
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp),
                color = CliperooColors.DeskSurfaceElevated,
                border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text((stickerCatalog[activeSticker.id] ?: "Photo"), fontSize = 22.sp)
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = stickerLabel(activeSticker.id),
                            style = MaterialTheme.typography.titleMedium,
                            color = CliperooColors.ForestInk
                        )
                        Text(
                            text = "Position ${(activeSticker.x * 100).toInt()}%, ${(activeSticker.y * 100).toInt()}% • ${activeSticker.rotation.toInt()}°",
                            style = MaterialTheme.typography.bodySmall,
                            color = CliperooColors.MutedInk
                        )
                    }
                    TextButton(
                        enabled = canEdit,
                        onClick = {
                            controller.toggleSticker(activeSticker.id)

                            selectedStickerId = null
                        }
                    ) {
                        Text("Remove", color = CliperooColors.Terracotta)
                    }
                }
            }
        }

        SectionCard("Photo stickers", "Up to four photos and eight stickers total. Only finished stickers on this Paper are shared when you CLIP.") {
            StickerStudio(state, savedPaper, controller, canEdit, selectedStickerId) { selectedStickerId = it }
        }

        // Paper stock selector
        SectionCard(title = "Paper texture", subtitle = "Choose the tone of your sheet") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                listOf("cream", "sage", "rose").forEach { style ->
                    val selected = state.profile.paper.style == style
                    val swatch = when (style) {
                        "sage" -> CliperooColors.PaperSage
                        "rose" -> CliperooColors.PaperRose
                        else -> CliperooColors.PaperCream
                    }
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(enabled = canEdit, role = Role.RadioButton) {
                                controller.style(style)

                            },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) CliperooColors.SageSoft.copy(alpha = 0.45f) else CliperooColors.DeskSurface,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) CliperooColors.SagePrimary else CliperooColors.DeskBorder
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                modifier = Modifier.size(30.dp),
                                shape = CircleShape,
                                color = swatch,
                                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                            ) {
                                if (selected) {
                                    Box(contentAlignment = Alignment.Center) {
                                        CheckInkIcon(size = 16.dp)
                                    }
                                }
                            }
                            Text(
                                text = paperStyleLabel(style),
                                style = MaterialTheme.typography.labelMedium,
                                color = CliperooColors.ForestInk
                            )
                        }
                    }
                }
            }
        }

        // Received friend signatures shelf (if any CLIP events exist)
        if (receivedSignatures.isNotEmpty()) {
            SectionCard(
                title = "Collected stickers",
                subtitle = "Tap a collected sticker to place it on your Paper."
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    receivedSignatures.chunked(4).forEach { row ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            row.forEach { (sigId, friendName) ->
                                val placed = state.profile.paper.stickers.any { it.id == sigId }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable(enabled = canEdit && (placed || !state.profile.paper.full)) {
                                            controller.toggleSticker(sigId)

                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (placed) CliperooColors.TerracottaWash else CliperooColors.DeskSurface,
                                    border = BorderStroke(
                                        1.dp,
                                        if (placed) CliperooColors.Terracotta else CliperooColors.DeskBorder
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier.padding(10.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text((stickerCatalog[sigId] ?: "Photo"), fontSize = 20.sp)
                                        Text(
                                            text = "From $friendName",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = CliperooColors.ForestInk
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }


    }
}

@Composable
private fun SectionCard(
    title: String,
    subtitle: String,
    content: @Composable () -> Unit
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.material3.HorizontalDivider(color = CliperooColors.DeskBorder)
        Text(title, style = MaterialTheme.typography.titleLarge)
        if (subtitle.isNotBlank()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = CliperooColors.MutedInk)
        content()
    }
}
