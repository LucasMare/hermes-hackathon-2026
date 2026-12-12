package com.cliperoo.app.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.ClipperMood
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.SocialStatus
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.core.appOptions
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.ui.components.CheckInkIcon
import com.cliperoo.app.ui.components.ClipperMascot
import com.cliperoo.app.ui.components.LiveSignInGateCard
import com.cliperoo.app.ui.components.ModeBanner
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.components.SocialErrorBanner
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.HandwrittenNoteStyle
import com.cliperoo.app.ui.theme.paperStyleLabel
import com.cliperoo.app.ui.theme.stickerLabel

@Composable
fun OnboardingScreen(
    state: LocalState,
    socialStatus: SocialStatus,
    controller: AppController,
    onSignIn: () -> Unit,
    onLiveSaveAndFinish: () -> Unit,
    onFinish: () -> Unit,
    modifier: Modifier = Modifier
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val isLiveSocial = controller.social.mode == Mode.LIVE
    val canEditProfile = !isLiveSocial || socialStatus.signedIn

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Top bar with progress dots and skip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                repeat(3) { idx ->
                    Surface(
                        modifier = Modifier
                            .size(width = if (idx == step) 26.dp else 10.dp, height = 7.dp),
                        shape = CircleShape,
                        color = if (idx <= step) CliperooColors.SagePrimary else CliperooColors.DeskBorder
                    ) {}
                }
            }
            TextButton(
                onClick = if (isLiveSocial && socialStatus.signedIn) onLiveSaveAndFinish else onFinish,
                enabled = !socialStatus.loading
            ) {
                Text("Skip to desk", color = CliperooColors.MutedInk)
            }
        }

        ModeBanner(
            wellbeingMode = controller.wellbeing.mode,
            socialMode = controller.social.mode,
            wellbeingAvailable = state.wellbeing.available,
            socialSignedIn = socialStatus.signedIn
        )

        if (isLiveSocial && !socialStatus.signedIn && step < 2) {
            LiveSignInGateCard(
                status = socialStatus,
                actionLabel = "Sign in to customize live profile",
                description = "Live social mode requires signing in before editing or saving your cloud profile.",
                onSignIn = onSignIn
            )
        } else if (isLiveSocial && socialStatus.error != null) {
            SocialErrorBanner(error = socialStatus.error)
        }

        AnimatedContent(
            targetState = step,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            label = "onboardingStep"
        ) { currentStep ->
            when (currentStep) {
                0 -> OnboardingWelcomeStep(
                    name = state.profile.name,
                    enabled = canEditProfile && !socialStatus.loading,
                    onNameChange = controller::name
                )
                1 -> OnboardingPaperStep(
                    state = state,
                    enabled = canEditProfile && !socialStatus.loading,
                    onStyleChange = controller::style,
                    onSignatureChange = controller::signature
                )
                else -> OnboardingAppsStep(
                    selectedApps = state.selectedApps,
                    onToggleApp = controller::toggleApp
                )
            }
        }

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (step > 0) {
                OutlinedButton(
                    onClick = { step -= 1 },
                    enabled = !socialStatus.loading,
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                ) {
                    Text("Back", color = CliperooColors.ForestInk)
                }
            }
            Button(
                onClick = {
                    if (step < 2) {
                        step += 1
                    } else if (isLiveSocial && socialStatus.signedIn) {
                        onLiveSaveAndFinish()
                    } else {
                        onFinish()
                    }
                },
                enabled = !socialStatus.loading,
                modifier = Modifier
                    .weight(1.4f)
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
            ) {
                Text(
                    when {
                        step < 2 -> "Continue"
                        isLiveSocial && socialStatus.signedIn -> "Save & open desk"
                        else -> "Open my desk"
                    }
                )
            }
        }
    }
}

@Composable
private fun OnboardingWelcomeStep(
    name: String,
    enabled: Boolean,
    onNameChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "cliperoo.",
            style = MaterialTheme.typography.displaySmall,
            color = CliperooColors.ForestInk
        )
        Text(
            text = "Collect memories, not screen time.",
            style = HandwrittenNoteStyle,
            color = CliperooColors.SagePrimary,
            textAlign = TextAlign.Center
        )

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            color = CliperooColors.DeskSurfaceElevated,
            border = BorderStroke(1.dp, CliperooColors.DeskBorder),
            shadowElevation = 3.dp
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ClipperMascot(
                    mood = ClipperMood.HAPPY,
                    size = 136.dp
                )
                Text(
                    text = "Meet your Clipper",
                    style = MaterialTheme.typography.titleLarge,
                    color = CliperooColors.ForestInk
                )
                Text(
                    text = "A small paperclip companion who notices when you get pulled into distracting apps — never with timers or guilt, only gentle creases that smooth back out when you step away.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CliperooColors.MutedInk,
                    textAlign = TextAlign.Center
                )
            }
        }

        OutlinedTextField(
            value = name,
            onValueChange = onNameChange,
            enabled = enabled,
            label = { Text("What should Clipper call you?") },
            placeholder = { Text("Your name or nickname (optional)") },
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
    }
}

@Composable
private fun OnboardingPaperStep(
    state: LocalState,
    enabled: Boolean,
    onStyleChange: (String) -> Unit,
    onSignatureChange: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Your personal sheet",
            style = MaterialTheme.typography.headlineSmall,
            color = CliperooColors.ForestInk
        )
        Text(
            text = "Choose a paper texture and a signature seal. When you meet a friend and CLIP, you'll swap seals and preserve both papers.",
            style = MaterialTheme.typography.bodyMedium,
            color = CliperooColors.MutedInk
        )

        PaperSheet(
            paper = state.profile.paper,
            wellbeing = WellbeingState(),
            signatureId = state.profile.signature,
            ownerName = state.profile.name.ifBlank { null },
            height = 210.dp
        )

        Text(
            text = "Paper stock",
            style = MaterialTheme.typography.titleMedium,
            color = CliperooColors.ForestInk
        )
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
                        .clickable(enabled = enabled, role = Role.RadioButton) { onStyleChange(style) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) CliperooColors.DeskSurfaceElevated else CliperooColors.DeskSurface,
                    border = BorderStroke(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) CliperooColors.SagePrimary else CliperooColors.DeskBorder
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(28.dp),
                            shape = CircleShape,
                            color = swatch,
                            border = BorderStroke(1.dp, CliperooColors.DeskBorder)
                        ) {
                            if (selected) {
                                Box(contentAlignment = Alignment.Center) {
                                    CheckInkIcon(size = 15.dp)
                                }
                            }
                        }
                        Text(
                            text = paperStyleLabel(style).substringAfter(' '),
                            style = MaterialTheme.typography.labelMedium,
                            color = CliperooColors.ForestInk
                        )
                    }
                }
            }
        }

        Text(
            text = "Your signature seal",
            style = MaterialTheme.typography.titleMedium,
            color = CliperooColors.ForestInk
        )
        stickerCatalog.entries.chunked(4).forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                row.forEach { (id, emoji) ->
                    val selected = state.profile.signature == id
                    Surface(
                        modifier = Modifier
                            .weight(1f)
                            .height(52.dp)
                            .clickable(enabled = enabled, role = Role.RadioButton) { onSignatureChange(id) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) CliperooColors.SageSoft else CliperooColors.DeskSurfaceElevated,
                        border = BorderStroke(
                            width = if (selected) 2.dp else 1.dp,
                            color = if (selected) CliperooColors.SagePrimary else CliperooColors.DeskBorder
                        )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(text = emoji, fontSize = 22.sp)
                        }
                    }
                }
            }
        }
        Text(
            text = "Selected seal: ${stickerCatalog[state.profile.signature].orEmpty()} ${stickerLabel(state.profile.signature)}",
            style = MaterialTheme.typography.labelMedium,
            color = CliperooColors.MutedInk
        )
    }
}

@Composable
private fun OnboardingAppsStep(
    selectedApps: Set<String>,
    onToggleApp: (String) -> Unit
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "Where do you get pulled in?",
            style = MaterialTheme.typography.headlineSmall,
            color = CliperooColors.ForestInk
        )
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = CliperooColors.SageSoft.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.25f))
        ) {
            Text(
                text = "No daily timers. No countdowns. No hard blocks. Clipper simply notices patterns in the apps you choose here.",
                style = MaterialTheme.typography.bodyMedium,
                color = CliperooColors.ForestInk,
                modifier = Modifier.padding(14.dp)
            )
        }

        appOptions.forEach { app ->
            val checked = app.id in selectedApps
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Checkbox) { onToggleApp(app.id) },
                shape = RoundedCornerShape(14.dp),
                color = if (checked) CliperooColors.DeskSurfaceElevated else CliperooColors.DeskSurface,
                border = BorderStroke(
                    width = if (checked) 1.6.dp else 1.dp,
                    color = if (checked) CliperooColors.SagePrimary else CliperooColors.DeskBorder
                )
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        color = if (checked) CliperooColors.SageSoft else Color(0xFFECE4D5)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = app.name.take(1),
                                style = MaterialTheme.typography.titleMedium,
                                color = CliperooColors.ForestInk
                            )
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text(
                            text = app.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = CliperooColors.ForestInk
                        )
                        Text(
                            text = if (checked) "Gently observed" else "Tap to include",
                            style = MaterialTheme.typography.bodySmall,
                            color = CliperooColors.MutedInk
                        )
                    }
                    Checkbox(
                        checked = checked,
                        onCheckedChange = null,
                        colors = CheckboxDefaults.colors(
                            checkedColor = CliperooColors.SagePrimary,
                            uncheckedColor = CliperooColors.MutedInk
                        )
                    )
                }
            }
        }
    }
}
