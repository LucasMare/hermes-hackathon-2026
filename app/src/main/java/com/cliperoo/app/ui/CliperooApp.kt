package com.cliperoo.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.ui.components.AppsInkIcon
import com.cliperoo.app.ui.components.ArchiveInkIcon
import com.cliperoo.app.ui.components.ClipInkIcon
import com.cliperoo.app.ui.components.HomeInkIcon
import com.cliperoo.app.ui.components.ModeBanner
import com.cliperoo.app.ui.components.PaperInkIcon
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.screens.AppsScreen
import com.cliperoo.app.ui.screens.ArchiveScreen
import com.cliperoo.app.ui.screens.ClipScreen
import com.cliperoo.app.ui.screens.HomeScreen
import com.cliperoo.app.ui.screens.OnboardingScreen
import com.cliperoo.app.ui.screens.PaperEditorScreen
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.CliperooTheme
import com.cliperoo.app.ui.theme.HandwrittenNoteStyle

private enum class CliperooTab(val label: String) {
    HOME("Home"),
    PAPER("Paper"),
    CLIP("CLIP"),
    ARCHIVE("Archive"),
    APPS("Apps")
}

@Composable
fun CliperooApp(controller: AppController) {
    val state by controller.state.collectAsStateWithLifecycle()
    val isFreshProfile = state.profile.name.isBlank() &&
        state.selectedApps.isEmpty() &&
        state.profile.paper.stickers.isEmpty() &&
        state.archive.isEmpty()

    var showOnboarding by rememberSaveable { mutableStateOf(isFreshProfile) }
    var currentTab by rememberSaveable { mutableStateOf(CliperooTab.HOME.name) }

    CliperooTheme {
        if (showOnboarding) {
            Scaffold(containerColor = CliperooColors.DeskBackground) { padding ->
                OnboardingScreen(
                    state = state,
                    controller = controller,
                    onFinish = { showOnboarding = false },
                    modifier = Modifier.padding(padding)
                )
            }
        } else {
            val activeTab = CliperooTab.entries.firstOrNull { it.name == currentTab } ?: CliperooTab.HOME
            Scaffold(
                containerColor = CliperooColors.DeskBackground,
                bottomBar = {
                    Column {
                        HorizontalDivider(color = CliperooColors.DeskBorder, thickness = 1.dp)
                        NavigationBar(
                            containerColor = CliperooColors.DeskSurfaceElevated,
                            tonalElevation = 0.dp
                        ) {
                            CliperooTab.entries.forEach { tab ->
                                val selected = activeTab == tab
                                val iconTint = if (selected) CliperooColors.SageDeep else CliperooColors.MutedInk
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab.name },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = CliperooColors.SageDeep,
                                        selectedTextColor = CliperooColors.SageDeep,
                                        indicatorColor = CliperooColors.SageSoft,
                                        unselectedIconColor = CliperooColors.MutedInk,
                                        unselectedTextColor = CliperooColors.MutedInk
                                    ),
                                    icon = {
                                        when (tab) {
                                            CliperooTab.HOME -> HomeInkIcon(tint = iconTint, filled = selected)
                                            CliperooTab.PAPER -> PaperInkIcon(tint = iconTint, filled = selected)
                                            CliperooTab.CLIP -> ClipInkIcon(tint = iconTint, filled = selected)
                                            CliperooTab.ARCHIVE -> ArchiveInkIcon(tint = iconTint, filled = selected)
                                            CliperooTab.APPS -> AppsInkIcon(tint = iconTint, filled = selected)
                                        }
                                    },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1
                                        )
                                    }
                                )
                            }
                        }
                    }
                }
            ) { padding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(padding)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    // Compact brand & mode header
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "cliperoo.",
                                style = MaterialTheme.typography.headlineLarge,
                                color = CliperooColors.ForestInk
                            )
                            Text(
                                text = "Collect memories, not screen time.",
                                style = HandwrittenNoteStyle,
                                color = CliperooColors.SagePrimary
                            )
                        }
                    }

                    ModeBanner(
                        wellbeingMode = controller.wellbeing.mode,
                        socialMode = controller.social.mode,
                        wellbeingAvailable = state.wellbeing.available
                    )

                    AnimatedContent(
                        targetState = activeTab,
                        transitionSpec = {
                            fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                        },
                        label = "tabContent"
                    ) { tab ->
                        when (tab) {
                            CliperooTab.HOME -> HomeScreen(
                                state = state,
                                controller = controller,
                                onOpenWelcome = { showOnboarding = true },
                                onOpenPaper = { currentTab = CliperooTab.PAPER.name },
                                onOpenApps = { currentTab = CliperooTab.APPS.name }
                            )
                            CliperooTab.PAPER -> PaperEditorScreen(
                                state = state,
                                controller = controller
                            )
                            CliperooTab.CLIP -> ClipScreen(
                                state = state,
                                controller = controller,
                                onOpenArchive = { currentTab = CliperooTab.ARCHIVE.name }
                            )
                            CliperooTab.ARCHIVE -> ArchiveScreen(
                                state = state,
                                onOpenClip = { currentTab = CliperooTab.CLIP.name }
                            )
                            CliperooTab.APPS -> AppsScreen(
                                state = state,
                                controller = controller
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PaperView(paper: Paper, wellbeing: WellbeingState, height: Int = 300) {
    PaperSheet(
        paper = paper,
        wellbeing = wellbeing,
        height = height.dp
    )
}
