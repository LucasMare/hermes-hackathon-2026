package com.cliperoo.app.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import com.cliperoo.app.data.ClipQrCodec
import com.cliperoo.app.data.QrMatrixEncoder
import com.cliperoo.app.data.QrScanOutcome
import com.cliperoo.app.data.QrScannerSupport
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
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.ConsentPreview
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.data.DemoSocial
import com.cliperoo.app.core.SocialStatus
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.ui.components.ClipInkIcon
import com.cliperoo.app.ui.components.LiveSignInGateCard
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.components.SocialErrorBanner
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.HandwrittenNoteStyle
import com.cliperoo.app.ui.theme.stickerLabel
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

private enum class DemoClipStage { READY, CONSENT, COMPLETED }

@Composable
fun ClipScreen(
    state: LocalState,
    socialStatus: SocialStatus,
    controller: AppController,
    hasUnsavedLiveChanges: Boolean,
    onSaveProfile: () -> Unit,
    onOpenArchive: () -> Unit,
    modifier: Modifier = Modifier
) {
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
            DemoClipSection(
                state = state,
                controller = controller,
                onOpenArchive = onOpenArchive
            )
        } else {
            LiveClipSection(
                socialStatus = socialStatus,
                controller = controller,
                hasUnsavedLiveChanges = hasUnsavedLiveChanges,
                onSaveProfile = onSaveProfile,
                onOpenArchive = onOpenArchive
            )
        }
    }
}

@Composable
private fun DemoClipSection(
    state: LocalState,
    controller: AppController,
    onOpenArchive: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var stage by remember { mutableStateOf(DemoClipStage.READY) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var lastEvent by remember { mutableStateOf<ClipEvent?>(null) }

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = CliperooColors.TerracottaWash,
        border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.3f))
    ) {
        Text(
            text = "DEMO EXCHANGE • Simulated local friend. No invitation or memory leaves this device.",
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
                                        paper = DemoSocial.friend.paper,
                                        wellbeing = WellbeingState(),
                                        signatureId = DemoSocial.friend.signature,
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

    if (errorMessage != null) {
        SocialErrorBanner(error = errorMessage.orEmpty())
    }
}

@Composable
private fun LiveClipSection(
    socialStatus: SocialStatus,
    controller: AppController,
    hasUnsavedLiveChanges: Boolean,
    onSaveProfile: () -> Unit,
    onOpenArchive: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    var inviteCodeInput by rememberSaveable { mutableStateOf("") }
    var showSwitchInvite by rememberSaveable { mutableStateOf(false) }
    var copiedNotice by remember { mutableStateOf(false) }

    if (socialStatus.loading) {
        LinearProgressIndicator(
            modifier = Modifier.fillMaxWidth(),
            color = CliperooColors.SagePrimary,
            trackColor = CliperooColors.SageSoft
        )
    }

    if (!socialStatus.signedIn) {
        LiveSignInGateCard(
            status = socialStatus,
            actionLabel = "Sign in for live CLIP",
            description = "Sign in with your live account before creating or joining an invitation.",
            onSignIn = {
                scope.launch {
                    controller.session.signIn()
                    if (controller.session.state.value.signedIn) {
                        controller.session.refreshArchive()
                    }
                }
            }
        )
        return
    }

    if (socialStatus.error != null) {
        SocialErrorBanner(error = socialStatus.error)
    }

    if (hasUnsavedLiveChanges) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(14.dp),
            color = CliperooColors.TerracottaWash,
            border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.35f))
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "You have unsaved live paper edits. Save them before starting an invite if you want them in this snapshot.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.ForestInk
                )
                OutlinedButton(
                    onClick = onSaveProfile,
                    enabled = !socialStatus.loading,
                    modifier = Modifier.heightIn(min = 44.dp),
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.5f))
                ) {
                    Text("Save live profile now", color = CliperooColors.Terracotta)
                }
            }
        }
    }

    val activeCode = socialStatus.code
    if (activeCode == null || showSwitchInvite) {
        LiveCreateOrJoinCards(
            inviteCodeInput = inviteCodeInput,
            onInviteCodeChange = { inviteCodeInput = it },
            loading = socialStatus.loading,
            showCancelSwitch = activeCode != null && showSwitchInvite,
            onCancelSwitch = { showSwitchInvite = false },
            onCreate = {
                copiedNotice = false
                showSwitchInvite = false
                scope.launch {
                    controller.session.create()
                    val current = controller.session.state.value
                    if (current.code != null && current.error == null) {
                        controller.session.refreshPreview()
                    }
                }
            },
            onJoin = {
                val trimmed = inviteCodeInput.trim()
                if (trimmed.isNotEmpty()) {
                    copiedNotice = false
                    showSwitchInvite = false
                    scope.launch {
                        controller.session.join(trimmed)
                        val current = controller.session.state.value
                        if (current.code != null && current.error == null) {
                            controller.session.refreshPreview()
                        }
                    }
                }
            }
        )
    }

    if (activeCode != null && !showSwitchInvite) {
        LiveActiveInvitationPanel(
            code = activeCode,
            preview = socialStatus.preview,
            loading = socialStatus.loading,
            copiedNotice = copiedNotice,
            onCopyCode = {
                clipboard.setText(AnnotatedString(activeCode))
                copiedNotice = true
            },
            onRefreshPreview = {
                scope.launch { controller.session.refreshPreview() }
            },
            onConfirm = { shown ->
                scope.launch {
                    controller.session.confirm(shown)
                    if (controller.session.state.value.error == null) {
                        controller.session.refreshPreview()
                        if (controller.session.state.value.error == null) {
                            controller.session.refreshArchive()
                        }
                    }
                }
            },
            onRefreshStatusAndArchive = {
                scope.launch {
                    controller.session.refreshPreview()
                    if (controller.session.state.value.error == null) {
                        controller.session.refreshArchive()
                    }
                }
            },
            onSwitchInvite = { showSwitchInvite = true },
            onOpenArchive = onOpenArchive
        )
    }
}

@Composable
private fun LiveCreateOrJoinCards(
    inviteCodeInput: String,
    onInviteCodeChange: (String) -> Unit,
    loading: Boolean,
    showCancelSwitch: Boolean,
    onCancelSwitch: () -> Unit,
    onCreate: () -> Unit,
    onJoin: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = CliperooColors.DeskSurfaceElevated,
        border = BorderStroke(1.dp, CliperooColors.DeskBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Start a live CLIP",
                style = MaterialTheme.typography.titleMedium,
                color = CliperooColors.ForestInk
            )
            Text(
                text = "Create a temporary invitation code or enter the code from your friend's screen.",
                style = MaterialTheme.typography.bodySmall,
                color = CliperooColors.MutedInk
            )
            Button(
                onClick = onCreate,
                enabled = !loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
            ) {
                Text("Create invitation")
            }

            ScanInvitation(loading, onInviteCodeChange)
            OutlinedTextField(
                value = inviteCodeInput,
                onValueChange = onInviteCodeChange,
                enabled = !loading,
                label = { Text("Friend's invite code") },
                placeholder = { Text("Paste or type code") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = CliperooColors.SagePrimary,
                    unfocusedBorderColor = CliperooColors.DeskBorder,
                    focusedContainerColor = CliperooColors.DeskSurface,
                    unfocusedContainerColor = CliperooColors.DeskSurface
                )
            )
            OutlinedButton(
                onClick = onJoin,
                enabled = !loading && inviteCodeInput.isNotBlank(),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
            ) {
                Text("Join invitation", color = CliperooColors.ForestInk)
            }
            if (showCancelSwitch) {
                TextButton(
                    onClick = onCancelSwitch,
                    enabled = !loading,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Back to active invite", color = CliperooColors.MutedInk)
                }
            }
        }
    }
}

@Composable
private fun LiveActiveInvitationPanel(
    code: String,
    preview: ConsentPreview?,
    loading: Boolean,
    copiedNotice: Boolean,
    onCopyCode: () -> Unit,
    onRefreshPreview: () -> Unit,
    onConfirm: (ConsentPreview) -> Unit,
    onRefreshStatusAndArchive: () -> Unit,
    onSwitchInvite: () -> Unit,
    onOpenArchive: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = CliperooColors.DeskSurfaceElevated,
        border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Invitation code",
                    style = MaterialTheme.typography.titleMedium,
                    color = CliperooColors.ForestInk
                )
                TextButton(onClick = onSwitchInvite, enabled = !loading) {
                    Text("New / switch", color = CliperooColors.MutedInk)
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = CliperooColors.DeskSurface,
                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = code,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace),
                        color = CliperooColors.ForestInk,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = onCopyCode) {
                        Text(if (copiedNotice) "Copied" else "Copy", color = CliperooColors.SagePrimary)
                    }
                }
            }

            if (preview?.other == null && ClipQrCodec.isValidCode(code)) {
                val qr = remember(code) {
                    QrMatrixEncoder.encodeToBitmap(ClipQrCodec.encodePayload(code)).asImageBitmap()
                }
                Image(qr, "Invitation QR code", Modifier.size(208.dp).align(Alignment.CenterHorizontally))
            }
            if (preview == null) {
                Text(
                    text = "Refresh preview to inspect both frozen papers and invitation expiry.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.MutedInk
                )
                Button(
                    onClick = onRefreshPreview,
                    enabled = !loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                ) {
                    Text("Refresh preview")
                }
            } else {
                val isExpired = preview.invitation.expiresAt <= System.currentTimeMillis()
                val expiryText = remember(preview.invitation.expiresAt) {
                    DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(preview.invitation.expiresAt))
                }

                Text(
                    text = if (isExpired) "Invitation expired at $expiryText. Create or join a new invite." else "Valid until $expiryText",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isExpired) CliperooColors.Terracotta else CliperooColors.MutedInk
                )

                // Both frozen Papers shown side-by-side before consent
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = preview.own.name.ifBlank { "Your paper" },
                            style = MaterialTheme.typography.labelMedium,
                            color = CliperooColors.ForestInk
                        )
                        PaperSheet(
                            paper = preview.own.paper,
                            wellbeing = WellbeingState(),
                            signatureId = preview.own.signature,
                            showClipper = false,
                            compact = true,
                            height = 175.dp
                        )
                        Text(
                            text = if (preview.ownConfirmed) "You confirmed" else "Pending your consent",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (preview.ownConfirmed) CliperooColors.SagePrimary else CliperooColors.MutedInk
                        )
                    }

                    val otherSnapshot = preview.other
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = otherSnapshot?.name?.ifBlank { "Friend" } ?: "Friend",
                            style = MaterialTheme.typography.labelMedium,
                            color = CliperooColors.ForestInk
                        )
                        if (otherSnapshot == null) {
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 175.dp),
                                shape = RoundedCornerShape(12.dp),
                                color = CliperooColors.DeskSurface,
                                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                            ) {
                                Box(
                                    modifier = Modifier.padding(12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "Waiting for your friend to join this code…",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = CliperooColors.MutedInk,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        } else {
                            PaperSheet(
                                paper = otherSnapshot.paper,
                                wellbeing = WellbeingState(),
                                signatureId = otherSnapshot.signature,
                                showClipper = false,
                                compact = true,
                                height = 175.dp
                            )
                            Text(
                                text = if (preview.otherConfirmed) "Friend confirmed" else "Waiting for friend",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (preview.otherConfirmed) CliperooColors.SagePrimary else CliperooColors.MutedInk
                            )
                        }
                    }
                }

                val canConfirm = !loading && !isExpired && preview.other != null && !preview.ownConfirmed
                if (preview.other != null && !preview.ownConfirmed) {
                    Button(
                        onClick = { onConfirm(preview) },
                        enabled = canConfirm,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 50.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                    ) {
                        Text("Confirm & exchange seals")
                    }
                }

                if (preview.ownConfirmed && preview.otherConfirmed) {
                    Text(
                        text = "Both participants confirmed. Refresh Archive to view the completed memory.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CliperooColors.SageDeep
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = onRefreshStatusAndArchive,
                            enabled = !loading,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                        ) {
                            Text("Refresh Archive", color = CliperooColors.ForestInk)
                        }
                        Button(
                            onClick = onOpenArchive,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                        ) {
                            Text("Open Archive")
                        }
                    }
                } else {
                    OutlinedButton(
                        onClick = if (preview.ownConfirmed) onRefreshStatusAndArchive else onRefreshPreview,
                        enabled = !loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                    ) {
                        Text(
                            text = if (preview.ownConfirmed) "Refresh status & Archive" else "Refresh preview",
                            color = CliperooColors.ForestInk
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ScanInvitation(loading: Boolean, onCode: (String) -> Unit) {
    val context = LocalContext.current
    if (!QrScannerSupport.hasCameraFeature(context)) return
    var error by remember { mutableStateOf<String?>(null) }
    val scanner = rememberLauncherForActivityResult(QrScannerSupport.createContract()) { result ->
        when (val parsed = QrScannerSupport.handleScanResult(result)) {
            is QrScanOutcome.Scanned -> onCode(parsed.code)
            is QrScanOutcome.InvalidPayload -> error = "Invalid invitation. Scan again or type the code."
            QrScanOutcome.Cancelled -> Unit
        }
    }
    fun scan() {
        try {
            scanner.launch(QrScannerSupport.buildScanOptions())
        } catch (_: android.content.ActivityNotFoundException) {
            error = "Scanner unavailable. Enter the code manually."
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scan() else error = "Camera permission denied. Enter the code manually."
    }
    OutlinedButton(onClick = {
        error = null
        if (QrScannerSupport.hasCameraPermission(context)) scan() else permission.launch(Manifest.permission.CAMERA)
    }, enabled = !loading, modifier = Modifier.fillMaxWidth()) { Text("Scan invitation QR") }
    error?.let { Text(it, color = CliperooColors.Terracotta) }
}
