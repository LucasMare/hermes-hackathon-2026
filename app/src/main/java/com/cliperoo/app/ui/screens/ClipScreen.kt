package com.cliperoo.app.ui.screens

import android.Manifest
import android.view.HapticFeedbackConstants
import android.view.SoundEffectConstants
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.cliperoo.app.core.*
import com.cliperoo.app.data.*
import com.cliperoo.app.nfc.rememberNfcNotice
import com.cliperoo.app.ui.components.*
import com.cliperoo.app.ui.theme.CliperooColors
import kotlinx.coroutines.launch

@Composable
fun ClipScreen(state: LocalState, socialStatus: SocialStatus, controller: AppController,
               hasUnsavedLiveChanges: Boolean, onSaveProfile: () -> Unit, onOpenArchive: () -> Unit,
               modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Let’s CLIP", style = MaterialTheme.typography.headlineLarge)
        if (controller.social.mode == Mode.DEMO) {
            var frozen by remember { mutableStateOf<PaperSnapshot?>(null) }
            var saved by rememberSaveable { mutableStateOf(false) }
            val friend = remember { DemoSocial.friend.snapshot(PaperFinish.FOLDED) }
            when {
                saved -> Filed(friend, onOpenArchive)
                frozen != null -> PeerConsent(frozen!!, friend, false, false, true, {
                    val approved = frozen ?: return@PeerConsent
                    scope.launch { controller.demoClip(approved, friend); saved = true }
                }, { frozen = null })
                else -> {
                    Text("Local demo with a simulated friend.", style = MaterialTheme.typography.labelLarge)
                    SharingNote()
                    Button(onClick = { frozen = state.profile.snapshot(PaperFinish.from(state.wellbeing)) }) {
                        Text("Preview demo CLIP")
                    }
                }
            }
        } else {
            if (socialStatus.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (socialStatus.error != null) Text(socialStatus.error, color = CliperooColors.Terracotta)
            if (!socialStatus.signedIn) {
                Button(enabled = !socialStatus.loading, onClick = {
                    scope.launch { controller.session.signIn(); if (controller.session.state.value.signedIn) controller.session.refreshArchive() }
                }) { Text("Sign in for live CLIP") }
                return@Column
            }
            if (socialStatus.completed) {
                socialStatus.preview?.other?.let { peer ->
                    Filed(peer) { controller.session.leaveCompleted(); onOpenArchive() }
                }
                TextButton(onClick = controller.session::leaveCompleted) { Text("New exchange") }
                return@Column
            }
            val preview = socialStatus.preview
            val enabled = !socialStatus.loading && !socialStatus.syncing
            if (socialStatus.syncing) Text("Reconnecting to your invitation…")
            if (socialStatus.code == null) {
                SharingNote()
                if (hasUnsavedLiveChanges) {
                    Text("Save your Paper edits before starting the exchange.")
                    Button(onClick = onSaveProfile, enabled = enabled) { Text("Save changes") }
                } else InviteRoles(enabled, { scope.launch { controller.session.create() } },
                    { code -> scope.launch { controller.session.join(code) } })
            } else if (preview?.other != null) {
                PeerConsent(preview.own, preview.other, preview.ownConfirmed, preview.otherConfirmed,
                    enabled && preview.invitation.expiresAt > System.currentTimeMillis(),
                    { scope.launch { controller.session.confirm(preview) } },
                    { scope.launch { controller.session.cancel() } })
            } else {
                if (preview != null && !socialStatus.syncing) HostInvitation(preview.invitation)
                else Text("Waiting for the server to verify the invitation…")
                TextButton(enabled = enabled, onClick = { scope.launch { controller.session.cancel() } }) { Text("Cancel invitation") }
                if (socialStatus.error != null) TextButton(onClick = { scope.launch { controller.session.refreshPreview() } }) {
                    Text("Retry preview")
                }
            }
        }
    }
}

@Composable
private fun SharingNote() {
    Text("Your partner can preview your current Paper, including its folds, stickers and seal. You both decide whether to save the exchange.",
        style = MaterialTheme.typography.bodyMedium)
}

@Composable
internal fun InviteRoles(enabled: Boolean, host: () -> Unit, join: (String) -> Unit) {
    var reader by rememberSaveable { mutableStateOf(false) }
    var fallback by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val notice = rememberNfcNotice(null, reader && enabled) { code -> reader = false; join(code) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ClipInkIcon(tint = CliperooColors.SageDeep, size = 58.dp)
        Text(if (reader) "Ready to read" else "Bring two Papers together", style = MaterialTheme.typography.titleLarge)
        Text(if (reader) "Hold the backs of both unlocked phones together. Your friend must host an invitation."
            else "One person hosts. The other joins by tapping phones.", style = MaterialTheme.typography.bodyMedium)
        notice?.let { Text(it, color = CliperooColors.MutedInk) }
        if (!reader) Button(onClick = host, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Host invitation") }
        OutlinedButton(onClick = { reader = !reader }, enabled = enabled && (reader || notice == null),
            modifier = Modifier.fillMaxWidth()) { Text(if (reader) "Stop reading" else "Join by NFC") }
        TextButton(onClick = { fallback = !fallback; reader = false }) { Text("Use QR or invitation code") }
        if (fallback) {
            ScanInvitation(!enabled, join)
            OutlinedTextField(input, { input = it; error = null }, label = { Text("Invitation code") }, singleLine = true)
            TextButton(enabled = enabled && input.isNotBlank(), onClick = {
                val code = runCatching { ClipQrCodec.parseCode(input) }.getOrNull()
                if (code != null) join(code) else error = "Enter the 16 characters from your friend’s invitation."
            }) { Text("Join with code") }
            error?.let { Text(it, color = CliperooColors.Terracotta) }
        }
    }
}

@Composable
private fun HostInvitation(invite: ClipInvitation) {
    val notice = rememberNfcNotice(invite, false) {}
    var fallback by rememberSaveable(invite.code) { mutableStateOf(false) }
    val clipboard = LocalClipboardManager.current
    Text(if (notice == null) "Ready for a tap" else "Invitation ready", style = MaterialTheme.typography.titleLarge)
    Text(notice ?: "Ask your friend to choose Join by NFC. Hold the backs of your unlocked phones together.")
    TextButton(onClick = { fallback = !fallback }) { Text("Show QR and invitation code") }
    if (fallback) {
        val qr = remember(invite.code) { QrMatrixEncoder.encodeToBitmap(ClipQrCodec.encodePayload(invite)).asImageBitmap() }
        Image(qr, "Invitation QR", Modifier.fillMaxWidth().height(192.dp))
        Text(ClipQrCodec.formatManualCode(invite.code), style = MaterialTheme.typography.titleMedium)
        TextButton(onClick = { clipboard.setText(AnnotatedString(invite.code)) }) { Text("Copy code") }
    }
}

@Composable
internal fun PeerConsent(own: PaperSnapshot, peer: PaperSnapshot, ownConfirmed: Boolean, peerConfirmed: Boolean,
                         enabled: Boolean, confirm: () -> Unit, cancel: () -> Unit) {
    var inspectOwn by rememberSaveable { mutableStateOf(false) }
    val reveal = remember(peer.userId) { MutableTransitionState(false).apply { targetState = true } }
    AnimatedVisibility(reveal, enter = fadeIn() + slideInVertically { it / 8 }) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(peer.name.ifBlank { "Your friend" }, style = MaterialTheme.typography.titleLarge)
            FrozenPaper(peer)
        }
    }
    Text("Both of these frozen Papers and their seals will be saved in your private Archives.",
        style = MaterialTheme.typography.bodyMedium)
    TextButton(onClick = { inspectOwn = true }) { Text("Inspect my frozen Paper") }
    if (peerConfirmed) Text("Your friend has confirmed.")
    if (ownConfirmed) Text("Your consent is saved. Waiting for your friend…")
    else Button(onClick = confirm, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Confirm exchange") }
    TextButton(onClick = cancel, enabled = enabled) { Text("Cancel invitation") }
    if (inspectOwn) Dialog(onDismissRequest = { inspectOwn = false }) {
        Surface { Column(Modifier.padding(16.dp)) {
            FrozenPaper(own, 260)
            TextButton(onClick = { inspectOwn = false }) { Text("Close preview") }
        } }
    }
}

@Composable
private fun Filed(peer: PaperSnapshot, open: () -> Unit) {
    val view = LocalView.current
    val position = remember { Animatable(0f) }
    LaunchedEffect(peer.userId) {
        if (view.isSoundEffectsEnabled) view.playSoundEffect(SoundEffectConstants.CLICK)
        if (view.isHapticFeedbackEnabled) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        position.animateTo(1f, tween(550))
    }
    Box(Modifier.fillMaxWidth().height(146.dp), contentAlignment = Alignment.TopCenter) {
        Box(Modifier.width(110.dp).graphicsLayer {
            translationY = position.value * 72.dp.toPx()
            rotationZ = -4f * (1f - position.value)
        }) { FrozenPaper(peer, 72) }
        Canvas(Modifier.align(Alignment.BottomCenter).size(160.dp, 68.dp)) {
            drawRect(Color(0xffc7ba9d), size = Size(size.width * .38f, size.height))
            drawRect(Color(0xffdbd0b8), topLeft = Offset(0f, size.height * .15f), size = Size(size.width, size.height * .85f))
        }
    }
    Text("Filed with ${peer.name.ifBlank { "your friend" }}", style = MaterialTheme.typography.titleLarge)
    Button(onClick = open) { Text("Open Archive") }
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
