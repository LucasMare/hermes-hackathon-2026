package com.cliperoo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.PaperFinish
import com.cliperoo.app.core.SocialStatus
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.ui.components.ClipperAppearance
import com.cliperoo.app.ui.components.LiveSignInGateCard
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.components.SocialErrorBanner
import com.cliperoo.app.ui.theme.CliperooColors

@Composable
fun PaperEditorScreen(
    state: LocalState,
    socialStatus: SocialStatus,
    controller: AppController,
    draftReady: Boolean,
    hasUnsavedChanges: Boolean,
    onSignIn: () -> Unit,
    onSaveProfile: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clipperMaterial = remember(context) { ClipperAppearance.read(context) }
    var selectedStickerId by remember(state.profile.id) { mutableStateOf<String?>(null) }
    var showGestures by rememberSaveable { mutableStateOf(true) }
    val isLiveSocial = controller.social.mode == Mode.LIVE
    val canEdit = draftReady && (!isLiveSocial || (socialStatus.signedIn && !socialStatus.loading))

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
            onStickerTransform = if (canEdit) { sticker ->
                controller.movePaperSticker(sticker.id, sticker.x, sticker.y, sticker.rotation, sticker.scale)
            } else null,
            ownerName = state.profile.name.ifBlank { null },
            showClipper = true,
            clipperMaterial = clipperMaterial,
            selectedStickerId = selectedStickerId,
            onStickerTap = if (canEdit) { sticker: Sticker? -> selectedStickerId = sticker?.id } else null,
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

        if (canEdit && showGestures) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Drag to move. Pinch to resize. Twist to rotate.",
                    Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = CliperooColors.MutedInk)
                TextButton({ showGestures = false }) { Text("Dismiss") }
            }
        }
        val activePhoto = state.profile.paper.photos.firstOrNull { it.image.id == selectedStickerId }
        val activeSticker = state.profile.paper.stickers.firstOrNull { it.id == selectedStickerId }
        if (activePhoto != null || activeSticker != null) TextButton(
            enabled = canEdit,
            onClick = {
                activePhoto?.let { controller.removePhoto(it.image) }
                activeSticker?.let { controller.toggleSticker(it.id) }
                selectedStickerId = null
            }
        ) { Text("Remove selected sticker") }

        key(state.profile.id) {
            StickerStudio(controller, state.profile.id, canEdit) { selectedStickerId = it }
        }

        SectionCard("Paper design", "Choose a pattern and add your own color.") {
            PaperDesignPicker(state.profile.paper, PaperFinish.from(state.wellbeing), clipperMaterial,
                canEdit, controller::style, controller::paperColor)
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
