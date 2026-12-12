package com.cliperoo.app.ui.screens

import android.view.HapticFeedbackConstants
import android.view.SoundEffectConstants
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.cliperoo.app.core.*
import com.cliperoo.app.data.*
import com.cliperoo.app.nfc.rememberNfcNotice
import com.cliperoo.app.nfc.ProximityDiagnostics
import com.cliperoo.app.ui.components.*
import com.cliperoo.app.ui.theme.CliperooColors
import kotlinx.coroutines.launch

@Composable
fun ClipScreen(state: LocalState, socialStatus: SocialStatus, controller: AppController,
               onOpenArchive: () -> Unit,
               modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    var selectedGift by remember(state.profile.id, state.profile.paper) { mutableStateOf<StickerGift?>(null) }
    val offer = ClipStickerOffer(selectedGift)
    LaunchedEffect(socialStatus.preview?.other != null, socialStatus.completed, socialStatus.syncing) {
        val stage = when {
            socialStatus.completed -> "exchange completed"
            socialStatus.preview?.other != null -> "peer preview received"
            socialStatus.syncing -> "sync reconnecting"
            else -> return@LaunchedEffect
        }
        com.cliperoo.app.nfc.ProximityDiagnostics.record("Firebase $stage")
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Let’s CLIP", style = MaterialTheme.typography.headlineLarge)
        if (controller.social.mode == Mode.DEMO) {
            var frozen by remember { mutableStateOf<PaperSnapshot?>(null) }
            var saved by rememberSaveable { mutableStateOf(false) }
            val friend = remember { DemoSocial.friend.exchangeSnapshot(PaperFinish.FOLDED, ClipStickerOffer()) }
            when {
                saved -> Filed(friend, onOpenArchive)
                frozen != null -> PeerConsent(frozen!!, friend, false, false, true, {
                    val approved = frozen ?: return@PeerConsent
                    scope.launch { controller.demoClip(approved, friend); saved = true }
                }, { frozen = null })
                else -> {
                    Text("Local demo with a simulated friend.", style = MaterialTheme.typography.labelLarge)
                    SharingNote()
                    GiftPicker(state.profile.paper, selectedGift, true) { selectedGift = it }
                    Button(onClick = { frozen = state.profile.exchangeSnapshot(PaperFinish.from(state.wellbeing), offer) }) {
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
                GiftPicker(state.profile.paper, selectedGift, enabled) { selectedGift = it }
                InviteRoles(enabled, { scope.launch {
                    ProximityDiagnostics.record("Firebase create requested")
                    controller.session.create(offer)
                    val result = controller.session.state.value
                    ProximityDiagnostics.firebase("create", result.code != null, result.error)
                } }, { code -> scope.launch {
                    ProximityDiagnostics.record("Firebase join requested")
                    controller.session.join(code, offer)
                    val result = controller.session.state.value
                    ProximityDiagnostics.firebase("join", result.code != null, result.error)
                } })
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
    Text("Your partner can preview your current Paper, including its folds and stickers. You both decide whether to save the exchange.",
        style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun GiftPicker(paper: Paper, selected: StickerGift?, enabled: Boolean, choose: (StickerGift?) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    if (paper.stickers.isEmpty() && paper.photos.isEmpty()) return
    Box {
        OutlinedButton(onClick = { expanded = true }, enabled = enabled) {
            val label = when (selected?.kind) {
                StickerGift.Kind.PHOTO -> "Photo sticker ${selected.index + 1}"
                StickerGift.Kind.STICKER -> paper.stickers.getOrNull(selected.index)?.let {
                    com.cliperoo.app.ui.theme.stickerLabel(it.id)
                } ?: "None"
                null -> "None"
            }
            Text("Sticker to share · $label")
        }
        DropdownMenu(expanded, { expanded = false }) {
            DropdownMenuItem(text = { Text("Share no sticker") }, onClick = { choose(null); expanded = false })
            paper.stickers.forEachIndexed { index, sticker ->
                DropdownMenuItem(text = { Text(com.cliperoo.app.ui.theme.stickerLabel(sticker.id)) },
                    leadingIcon = { Text(stickerCatalog[sticker.id].orEmpty()) },
                    onClick = { choose(StickerGift(StickerGift.Kind.STICKER, index)); expanded = false })
            }
            paper.photos.forEachIndexed { index, photo ->
                DropdownMenuItem(text = { Text("Photo sticker ${index + 1}") },
                    leadingIcon = { PhotoBadge(photo.image, Modifier.size(36.dp)) },
                    onClick = { choose(StickerGift(StickerGift.Kind.PHOTO, index)); expanded = false })
            }
        }
    }
}

@Composable
private fun ClipGiftNote(snapshot: PaperSnapshot, label: String) {
    val photo = snapshot.collectedPhoto()
    val sticker = snapshot.collectedSticker()
    if (photo == null && sticker == null) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.labelLarge)
        if (photo != null) PhotoBadge(photo, Modifier.size(30.dp))
        if (sticker != null) Text(stickerCatalog[sticker].orEmpty())
    }
}

@Composable
internal fun InviteRoles(enabled: Boolean, host: () -> Unit, join: (String) -> Unit) {
    var reader by rememberSaveable { mutableStateOf(false) }
    var ble by remember { mutableStateOf(false) }
    val notice = rememberNfcNotice(null, reader && enabled && !ble) { code -> reader = false; join(code) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ClipInkIcon(tint = CliperooColors.SageDeep, size = 58.dp)
        Text(if (reader) "Ready to read" else "Bring two Papers together", style = MaterialTheme.typography.titleLarge)
        Text(if (reader) "Hold the backs of both unlocked phones together. Your friend must host an invitation."
            else "One person hosts. The other joins by tapping phones.", style = MaterialTheme.typography.bodyMedium)
        notice?.let { Text(it, color = CliperooColors.MutedInk) }
        if (!reader && !ble) Button(onClick = host, enabled = enabled, modifier = Modifier.fillMaxWidth()) { Text("Host invitation") }
        OutlinedButton(onClick = { reader = !reader }, enabled = enabled && !ble && (reader || notice == null),
            modifier = Modifier.fillMaxWidth()) { Text(if (reader) "Stop reading" else "Join by NFC") }
        BleTransport(available = enabled && !reader, activeChanged = { ble = it }, token = join)
    }
}

@Composable
private fun HostInvitation(invite: ClipInvitation) {
    var ble by remember(invite.code) { mutableStateOf(false) }
    val notice = rememberNfcNotice(invite.takeUnless { ble }, false) {}
    Text(when {
        ble -> "Bluetooth host"
        notice == null -> "Ready for a tap"
        else -> "Invitation created"
    }, style = MaterialTheme.typography.titleLarge)
    if (!ble) Text(notice ?: "Ask your friend to choose Join by NFC. Hold the backs of your unlocked phones together.")
    BleTransport(invite, activeChanged = { ble = it }) {}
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
    Text("Both frozen Papers will be saved in your private Archives. Only offered stickers join your sticker collections.",
        style = MaterialTheme.typography.bodyMedium)
    ClipGiftNote(peer, "Your friend is offering")
    ClipGiftNote(own, "You are offering")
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
