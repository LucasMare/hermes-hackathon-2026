package com.cliperoo.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.key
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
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
import kotlinx.coroutines.launch

private enum class CliperooTab(val label: String) {
    HOME("My Paper"),
    PAPER("Paper"),
    CLIP("Let’s CLIP"),
    ARCHIVE("Archive"),
    APPS("Settings"),
    DEVELOPER("Developer Tools")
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

    val context = androidx.compose.ui.platform.LocalContext.current
    val completedClip = if (isLiveSocial && socialStatus.completed) {
        state.archive.firstOrNull { it.id == socialStatus.code }
    } else null
    LaunchedEffect(completedClip?.id) {
        completedClip?.let { com.cliperoo.app.wellbeing.NotificationResponses.noteRealClip(context, it.createdAt) }
    }
    val settings = remember { context.getSharedPreferences("cliperoo_ui", android.content.Context.MODE_PRIVATE) }
    val welcomeKey = "privacy_explained_v2"
    var showOnboarding by rememberSaveable {
        mutableStateOf(!settings.getBoolean(welcomeKey, false))
    }
    fun finishWelcome() {
        settings.edit().putBoolean(welcomeKey, true).apply()
        showOnboarding = false
    }
    var currentTab by rememberSaveable { mutableStateOf(CliperooTab.HOME.name) }
    val paperDraft by controller.paperDraft.collectAsStateWithLifecycle()
    val draft = paperDraft?.takeIf { it.id == state.profile.id }
    val hasUnsavedChanges = draft != null && draft != state.profile
    var pendingLeaveTab by rememberSaveable { mutableStateOf<CliperooTab?>(null) }

    // In live social mode, sign in once per activity session and fetch initial cloud archive
    LaunchedEffect(isLiveSocial, showOnboarding) {
        if (!showOnboarding && isLiveSocial && !controller.session.state.value.signedIn) {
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

    fun savePaper(onSaved: (() -> Unit)? = null) {
        scope.launch {
            if (controller.savePaperEdit()) onSaved?.invoke()
        }
    }

    CliperooTheme {
        if (showOnboarding) {
            Scaffold(containerColor = CliperooColors.DeskBackground) { padding ->
                OnboardingScreen(
                    onFinish = ::finishWelcome,
                    modifier = Modifier.padding(padding)
                )
            }
        } else {
            val activeTab = CliperooTab.entries.firstOrNull { it.name == currentTab } ?: CliperooTab.HOME

            fun moveTo(target: CliperooTab) {
                if (activeTab == CliperooTab.PAPER && target != CliperooTab.PAPER) controller.discardPaperEdit()
                if (target == CliperooTab.PAPER) controller.beginPaperEdit()
                currentTab = target.name
            }

            fun requestTabChange(target: CliperooTab) {
                if (activeTab == CliperooTab.PAPER && target != CliperooTab.PAPER && hasUnsavedChanges) {
                    pendingLeaveTab = target
                } else moveTo(target)
            }

            LaunchedEffect(activeTab, state.profile.id) {
                if (activeTab == CliperooTab.PAPER) controller.beginPaperEdit()
            }
            LaunchedEffect(openHome) {
                if (openHome > 0) requestTabChange(CliperooTab.HOME)
            }

            val clipFeedback = remember { SnackbarHostState() }
            LaunchedEffect(activeTab, lifecycle, controller) {
                if (activeTab != CliperooTab.CLIP) return@LaunchedEffect
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    controller.session.invitationCancellation.collect { code ->
                        if (code != null && controller.session.consumeInvitationCancellation(code)) {
                            clipFeedback.showSnackbar("Invitation canceled.")
                        }
                    }
                }
            }

            BackHandler(enabled = activeTab != CliperooTab.HOME) {
                requestTabChange(if (activeTab == CliperooTab.DEVELOPER) CliperooTab.APPS else CliperooTab.HOME)
            }
            Scaffold(
                containerColor = CliperooColors.DeskBackground,
                snackbarHost = { if (activeTab == CliperooTab.CLIP) SnackbarHost(clipFeedback) },
                bottomBar = {
                    Column {
                        HorizontalDivider(color = CliperooColors.DeskBorder, thickness = 1.dp)
                        NavigationBar(
                            containerColor = CliperooColors.DeskSurfaceElevated,
                            tonalElevation = 0.dp
                        ) {
                            listOf(CliperooTab.HOME, CliperooTab.CLIP, CliperooTab.ARCHIVE).forEach { tab ->
                                val selected = activeTab == tab || (tab == CliperooTab.HOME && activeTab in listOf(CliperooTab.PAPER, CliperooTab.APPS))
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
                                            CliperooTab.HOME -> PaperInkIcon(tint = iconTint, filled = selected)
                                            CliperooTab.PAPER -> PaperInkIcon(tint = iconTint, filled = selected)
                                            CliperooTab.CLIP -> ClipInkIcon(tint = CliperooColors.SageDeep, size = 30.dp, filled = true)
                                            CliperooTab.ARCHIVE -> ArchiveInkIcon(tint = iconTint, filled = selected)
                                            CliperooTab.APPS, CliperooTab.DEVELOPER -> AppsInkIcon(tint = iconTint, filled = selected)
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
                Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.TopCenter) {
                    Column(
                        modifier = Modifier
                            .widthIn(max = 600.dp)
                            .fillMaxSize()
                            .verticalScroll(key(activeTab) { rememberScrollState() })
                            .padding(horizontal = 24.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        // Masthead and contextual navigation
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("cliperoo.", style = MaterialTheme.typography.titleLarge)
                            if (activeTab == CliperooTab.HOME) {
                                TextButton(onClick = { requestTabChange(CliperooTab.APPS) }) { Text("Settings") }
                            } else if (activeTab in listOf(CliperooTab.PAPER, CliperooTab.APPS)) {
                                TextButton(onClick = { requestTabChange(CliperooTab.HOME) }) { Text("Done") }
                            }
                        }

                        if (activeTab == CliperooTab.APPS || controller.wellbeing.mode == Mode.DEMO || !isLiveSocial) {
                            Text(
                                listOf(
                                    if (controller.wellbeing.mode == Mode.DEMO) "Demo habits" else "Live habits",
                                    if (!isLiveSocial) "Demo CLIP" else "Live CLIP"
                                ).joinToString("   ·   "),
                                style = MaterialTheme.typography.labelMedium, color = CliperooColors.MutedInk
                            )
                        }

                        key(activeTab) {
                            val tab = activeTab
                            when (tab) {
                                CliperooTab.HOME -> HomeScreen(
                                    state = state,
                                    onOpenPaper = { requestTabChange(CliperooTab.PAPER) }
                                )
                                CliperooTab.PAPER -> PaperEditorScreen(
                                    state = draft?.let { state.copy(profile = it) } ?: state,
                                    savedPaper = state.profile.paper,
                                    socialStatus = socialStatus,
                                    controller = controller,
                                    draftReady = draft != null,
                                    hasUnsavedChanges = hasUnsavedChanges,
                                    onSignIn = ::signInAndLoadArchive,
                                    onSaveProfile = { savePaper() }
                                )
                                CliperooTab.CLIP -> ClipScreen(
                                    state = state,
                                    socialStatus = socialStatus,
                                    controller = controller,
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
                                CliperooTab.DEVELOPER -> DeveloperTools(controller) { requestTabChange(CliperooTab.APPS) }
                                CliperooTab.APPS -> AppsScreen(
                                    onDeveloper = { requestTabChange(CliperooTab.DEVELOPER) },
                                    onPrivacy = { showOnboarding = true },
                                    state = state,
                                    controller = controller
                                )
                            }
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
                            text = "Save Paper changes?",
                            style = MaterialTheme.typography.titleLarge,
                            color = CliperooColors.ForestInk
                        )
                    },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "Save your draft before returning to ${targetTab.label}?",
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
                                savePaper {
                                    pendingLeaveTab = null
                                    moveTo(targetTab)
                                }
                            }
                        ) {
                            Text("Save", color = CliperooColors.SagePrimary)
                        }
                    },
                    dismissButton = {
                        Row {
                            TextButton(
                                enabled = !socialStatus.loading,
                                onClick = {
                                    pendingLeaveTab = null
                                    moveTo(targetTab)
                                }
                            ) {
                                Text("Don’t save", color = CliperooColors.Terracotta)
                            }
                            TextButton(onClick = { pendingLeaveTab = null }) {
                                Text("Cancel", color = CliperooColors.MutedInk)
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
