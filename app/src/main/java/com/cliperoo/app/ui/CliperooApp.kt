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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.Mode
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
import kotlinx.coroutines.launch

private enum class CliperooTab(val label: String) {
    HOME("Home"),
    PAPER("Paper"),
    CLIP("CLIP"),
    ARCHIVE("Archive"),
    APPS("Apps")
}

@Composable
fun CliperooApp(controller: AppController, openHome: Int = 0) {
    val state by controller.state.collectAsStateWithLifecycle()
    val socialStatus by controller.session.state.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, controller, socialStatus.code) {
        val active = socialStatus.code ?: return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { controller.session.observe(active) }
    }
    val scope = rememberCoroutineScope()
    val isLiveSocial = controller.social.mode == Mode.LIVE

    val isFreshProfile = state.profile.name.isBlank() &&
        state.selectedApps.isEmpty() &&
        state.profile.paper.stickers.isEmpty() &&
        state.archive.isEmpty()

    val context = androidx.compose.ui.platform.LocalContext.current
    val settings = remember { context.getSharedPreferences("cliperoo_ui", android.content.Context.MODE_PRIVATE) }
    val welcomeKey = "welcome_done_${controller.social.mode}"
    var showOnboarding by rememberSaveable {
        mutableStateOf(isFreshProfile && !settings.getBoolean(welcomeKey, false))
    }
    fun finishWelcome() {
        settings.edit().putBoolean(welcomeKey, true).apply()
        showOnboarding = false
    }
    var currentTab by rememberSaveable { mutableStateOf(CliperooTab.HOME.name) }
    LaunchedEffect(openHome) {
        if (openHome > 0) {
            currentTab = CliperooTab.HOME.name
            showOnboarding = false
        }
    }
    var hasUnsavedLiveChanges by rememberSaveable { mutableStateOf(false) }
    var lastLiveSaveConfirmed by remember { mutableStateOf(false) }
    var pendingLeaveTab by remember { mutableStateOf<CliperooTab?>(null) }

    // In live social mode, sign in once per activity session and fetch initial cloud archive
    LaunchedEffect(isLiveSocial) {
        if (isLiveSocial && !controller.session.state.value.signedIn) {
            controller.session.signIn()
            if (controller.session.state.value.signedIn) {
                controller.session.refreshArchive()
            }
        }
    }

    fun signInAndLoadArchive() {
        scope.launch {
            controller.session.signIn()
            if (controller.session.state.value.signedIn) {
                controller.session.refreshArchive()
            }
        }
    }

    fun saveLiveProfile(onSaved: (() -> Unit)? = null) {
        scope.launch {
            if (!controller.session.state.value.signedIn) {
                controller.session.signIn()
            }
            if (controller.session.state.value.signedIn) {
                controller.session.saveProfile()
                if (controller.session.state.value.error == null) {
                    hasUnsavedLiveChanges = false
                    lastLiveSaveConfirmed = true
                    onSaved?.invoke()
                }
            }
        }
    }

    CliperooTheme {
        if (showOnboarding) {
            Scaffold(containerColor = CliperooColors.DeskBackground) { padding ->
                OnboardingScreen(
                    state = state,
                    socialStatus = socialStatus,
                    controller = controller,
                    onSignIn = ::signInAndLoadArchive,
                    onLiveSaveAndFinish = { saveLiveProfile(::finishWelcome) },
                    onFinish = ::finishWelcome,
                    modifier = Modifier.padding(padding)
                )
            }
        } else {
            val activeTab = CliperooTab.entries.firstOrNull { it.name == currentTab } ?: CliperooTab.HOME

            fun requestTabChange(target: CliperooTab) {
                if (activeTab == CliperooTab.PAPER &&
                    target != CliperooTab.PAPER &&
                    isLiveSocial &&
                    socialStatus.signedIn &&
                    hasUnsavedLiveChanges
                ) {
                    pendingLeaveTab = target
                } else {
                    currentTab = target.name
                }
            }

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
                                    onClick = { requestTabChange(tab) },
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
                        wellbeingAvailable = state.wellbeing.available,
                        socialSignedIn = socialStatus.signedIn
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
                                onOpenPaper = { requestTabChange(CliperooTab.PAPER) },
                                onOpenApps = { requestTabChange(CliperooTab.APPS) }
                            )
                            CliperooTab.PAPER -> PaperEditorScreen(
                                state = state,
                                socialStatus = socialStatus,
                                controller = controller,
                                hasUnsavedLiveChanges = hasUnsavedLiveChanges,
                                lastLiveSaveConfirmed = lastLiveSaveConfirmed,
                                onLiveEdited = {
                                    hasUnsavedLiveChanges = true
                                    lastLiveSaveConfirmed = false
                                },
                                onSignIn = ::signInAndLoadArchive,
                                onSaveProfile = { saveLiveProfile() }
                            )
                            CliperooTab.CLIP -> ClipScreen(
                                state = state,
                                socialStatus = socialStatus,
                                controller = controller,
                                hasUnsavedLiveChanges = isLiveSocial && hasUnsavedLiveChanges,
                                onSaveProfile = { saveLiveProfile() },
                                onOpenArchive = { requestTabChange(CliperooTab.ARCHIVE) }
                            )
                            CliperooTab.ARCHIVE -> ArchiveScreen(
                                state = state,
                                socialMode = controller.social.mode,
                                socialStatus = socialStatus,
                                onSignIn = ::signInAndLoadArchive,
                                onRefreshArchive = {
                                    scope.launch {
                                        if (!controller.session.state.value.signedIn) {
                                            controller.session.signIn()
                                        }
                                        if (controller.session.state.value.signedIn) {
                                            controller.session.refreshArchive()
                                        }
                                    }
                                },
                                onOpenClip = { requestTabChange(CliperooTab.CLIP) }
                            )
                            CliperooTab.APPS -> AppsScreen(
                                state = state,
                                controller = controller
                            )
                        }
                    }
                }
            }

            pendingLeaveTab?.let { targetTab ->
                AlertDialog(
                    onDismissRequest = { pendingLeaveTab = null },
                    containerColor = CliperooColors.DeskSurfaceElevated,
                    title = {
                        Text(
                            text = "Save live paper changes?",
                            style = MaterialTheme.typography.titleLarge,
                            color = CliperooColors.ForestInk
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Your live profile changes haven't been saved to the cloud yet. Save before switching to ${targetTab.label}?",
                                style = MaterialTheme.typography.bodyMedium,
                                color = CliperooColors.MutedInk
                            )
                            if (socialStatus.error != null) {
                                Text(
                                    text = socialStatus.error.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = CliperooColors.Terracotta
                                )
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(
                            enabled = !socialStatus.loading,
                            onClick = {
                                saveLiveProfile {
                                    pendingLeaveTab = null
                                    currentTab = targetTab.name
                                }
                            }
                        ) {
                            Text("Save & switch", color = CliperooColors.SagePrimary)
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(
                                enabled = !socialStatus.loading,
                                onClick = {
                                    pendingLeaveTab = null
                                    currentTab = targetTab.name
                                }
                            ) {
                                Text("Switch without saving", color = CliperooColors.Terracotta)
                            }
                            TextButton(onClick = { pendingLeaveTab = null }) {
                                Text("Stay", color = CliperooColors.MutedInk)
                            }
                        }
                    }
                )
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
