package com.cliperoo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.SocialStatus
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.core.photoSeal
import com.cliperoo.app.ui.components.PhotoBadge
import com.cliperoo.app.ui.components.ArchiveInkIcon
import com.cliperoo.app.ui.components.LiveSignInGateCard
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.components.SocialErrorBanner
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.HandwrittenNoteStyle
import com.cliperoo.app.ui.theme.stickerLabel
import java.text.DateFormat
import java.util.Date

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ArchiveScreen(
    state: LocalState,
    socialMode: Mode,
    socialStatus: SocialStatus,
    onSignIn: () -> Unit,
    onRefreshArchive: () -> Unit,
    onOpenClip: () -> Unit,
    modifier: Modifier = Modifier
) {
    var inspectedEvent by remember { mutableStateOf<ClipEvent?>(null) }

    val receivedSignatures = remember(state.archive) {
        state.archive.map { it.other }.distinctBy { (it.paper.photoSeal(it.signature)?.id ?: it.signature) to it.name }
    }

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
                    text = "Memory Archive",
                    style = MaterialTheme.typography.headlineSmall,
                    color = CliperooColors.ForestInk
                )
                Text(
                    text = "Frozen snapshots — never aged or changed by later edits.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.MutedInk
                )
            }
            Surface(
                shape = CircleShape,
                color = CliperooColors.SageSoft,
                border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.3f))
            ) {
                Text(
                    text = "${state.archive.size} saved",
                    style = MaterialTheme.typography.labelSmall,
                    color = CliperooColors.SageDeep,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }

        if (socialMode == Mode.LIVE) {
            if (!socialStatus.signedIn) {
                LiveSignInGateCard(
                    status = socialStatus,
                    actionLabel = "Sign in to load Archive",
                    description = "Sign in with your live account to fetch your preserved CLIP snapshots.",
                    onSignIn = onSignIn
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (socialStatus.error != null) {
                        SocialErrorBanner(error = socialStatus.error)
                    }
                    OutlinedButton(
                        onClick = onRefreshArchive,
                        enabled = !socialStatus.loading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                    ) {
                        if (socialStatus.loading) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = CliperooColors.SagePrimary
                            )
                        } else {
                            Text("Refresh cloud Archive", color = CliperooColors.ForestInk)
                        }
                    }
                }
            }
        }

        // Distinction between own seal and collected friend signatures
        if (receivedSignatures.isNotEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = CliperooColors.DeskSurfaceElevated,
                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Exchanged signature seals",
                        style = MaterialTheme.typography.titleMedium,
                        color = CliperooColors.ForestInk
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = CliperooColors.SageSoft,
                            border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.35f))
                        ) {
                            Text(
                                text = "Yours: ${(stickerCatalog[state.profile.signature] ?: "Photo")}",
                                style = MaterialTheme.typography.labelMedium,
                                color = CliperooColors.SageDeep,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                        receivedSignatures.forEach { other ->
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = CliperooColors.TerracottaWash,
                                border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.35f))
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    other.paper.photoSeal(other.signature)?.let { PhotoBadge(it, Modifier.size(32.dp)) }
                                    Text(
                                        text = "${other.name.ifBlank { "Friend" }}: ${(stickerCatalog[other.signature] ?: "Photo")}",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = CliperooColors.Terracotta,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (state.archive.isEmpty()) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = CliperooColors.DeskSurfaceElevated,
                border = BorderStroke(1.dp, CliperooColors.DeskBorder)
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ArchiveInkIcon(tint = CliperooColors.MutedInk, size = 36.dp)
                    Text(
                        text = "Your scrapbook is waiting",
                        style = MaterialTheme.typography.titleLarge,
                        color = CliperooColors.ForestInk
                    )
                    Text(
                        text = "Your first CLIP will leave both frozen papers and exchanged signature seals right here.",
                        style = HandwrittenNoteStyle,
                        color = CliperooColors.MutedInk,
                        textAlign = TextAlign.Center
                    )
                    Button(
                        onClick = onOpenClip,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Start a CLIP")
                    }
                }
            }
        } else {
            state.archive.forEach { event ->
                ArchiveEventCard(
                    event = event,
                    onInspect = { inspectedEvent = event }
                )
            }
        }
    }

    inspectedEvent?.let { event ->
        ArchiveDetailDialog(
            event = event,
            onDismiss = { inspectedEvent = null }
        )
    }
}

@Composable
private fun ArchiveEventCard(
    event: ClipEvent,
    onInspect: () -> Unit
) {
    val friendName = event.other.name.ifBlank { "Friend" }
    val ownName = event.own.name.ifBlank { "You" }
    val ownSig = (stickerCatalog[event.own.signature] ?: "Photo")
    val otherSig = (stickerCatalog[event.other.signature] ?: "Photo")
    val formattedDate = remember(event.createdAt) {
        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(event.createdAt))
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onInspect),
        shape = RoundedCornerShape(20.dp),
        color = CliperooColors.DeskSurfaceElevated,
        border = BorderStroke(1.dp, CliperooColors.DeskBorder),
        shadowElevation = 2.dp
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
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "Clipped with $friendName",
                        style = MaterialTheme.typography.titleMedium,
                        color = CliperooColors.ForestInk
                    )
                    Text(
                        text = formattedDate,
                        style = MaterialTheme.typography.bodySmall,
                        color = CliperooColors.MutedInk
                    )
                }
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = CliperooColors.TerracottaWash,
                    border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.3f))
                ) {
                    Text(
                        text = "$ownSig ⇄ $otherSig",
                        fontSize = 14.sp,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Both frozen snapshots side-by-side (clean WellbeingState() -> no deterioration)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = "$ownName (then)",
                        style = MaterialTheme.typography.labelMedium,
                        color = CliperooColors.SageDeep
                    )
                    PaperSheet(
                        paper = event.own.paper,
                        wellbeing = WellbeingState(),
                        signatureId = event.own.signature,
                        showClipper = false,
                        compact = true,
                        height = 172.dp
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = friendName,
                        style = MaterialTheme.typography.labelMedium,
                        color = CliperooColors.Terracotta
                    )
                    PaperSheet(
                        paper = event.other.paper,
                        wellbeing = WellbeingState(),
                        signatureId = event.other.signature,
                        showClipper = false,
                        compact = true,
                        height = 172.dp
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Frozen snapshot • ${stickerLabel(event.other.signature)} received",
                    style = MaterialTheme.typography.labelSmall,
                    color = CliperooColors.SubtleInk
                )
                Text(
                    text = "Tap to inspect",
                    style = MaterialTheme.typography.labelSmall,
                    color = CliperooColors.SagePrimary
                )
            }
        }
    }
}

@Composable
private fun ArchiveDetailDialog(
    event: ClipEvent,
    onDismiss: () -> Unit
) {
    val friendName = event.other.name.ifBlank { "Friend" }
    val ownName = event.own.name.ifBlank { "Your paper" }
    val formattedDate = remember(event.createdAt) {
        DateFormat.getDateTimeInstance(DateFormat.LONG, DateFormat.SHORT).format(Date(event.createdAt))
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = CliperooColors.DeskBackground,
            border = BorderStroke(1.dp, CliperooColors.DeskBorder)
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "With $friendName",
                    style = MaterialTheme.typography.headlineSmall,
                    color = CliperooColors.ForestInk
                )
                Text(
                    text = formattedDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.MutedInk
                )
                Text(
                    text = "$ownName at that moment",
                    style = MaterialTheme.typography.labelLarge,
                    color = CliperooColors.SageDeep
                )
                PaperSheet(
                    paper = event.own.paper,
                    wellbeing = WellbeingState(),
                    signatureId = event.own.signature,
                    ownerName = event.own.name.ifBlank { null },
                    showClipper = false,
                    height = 220.dp
                )
                Text(
                    text = "$friendName's paper at that moment",
                    style = MaterialTheme.typography.labelLarge,
                    color = CliperooColors.Terracotta
                )
                PaperSheet(
                    paper = event.other.paper,
                    wellbeing = WellbeingState(),
                    signatureId = event.other.signature,
                    ownerName = friendName,
                    showClipper = false,
                    height = 220.dp
                )
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                ) {
                    Text("Close keepsake", color = CliperooColors.ForestInk)
                }
            }
        }
    }
}
