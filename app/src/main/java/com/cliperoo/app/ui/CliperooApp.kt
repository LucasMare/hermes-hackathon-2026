package com.cliperoo.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.semantics.Role
import com.cliperoo.app.ui.theme.DeskInk
import com.cliperoo.app.ui.theme.DeskIvory
import com.cliperoo.app.ui.theme.DeskOrange
import com.cliperoo.app.ui.theme.woodDesk
import com.cliperoo.app.ui.theme.stationeryPanel
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.SideEffect
import com.cliperoo.app.ui.components.notebookGeometry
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
import com.cliperoo.app.ui.components.ArchiveInkIcon
import com.cliperoo.app.ui.components.PaperInkIcon
import com.cliperoo.app.ui.components.PaperSheet
import com.cliperoo.app.ui.screens.AppsScreen
import com.cliperoo.app.ui.screens.ArchiveScreen
import com.cliperoo.app.ui.screens.ClipScreen
import com.cliperoo.app.ui.screens.HomeScreen
import com.cliperoo.app.ui.screens.OnboardingScreen
import com.cliperoo.app.ui.screens.PrivacyScreen
import com.cliperoo.app.ui.screens.WelcomeActivation
import com.cliperoo.app.wellbeing.AlertOptions
import com.cliperoo.app.wellbeing.HabitMonitorService
import com.cliperoo.app.wellbeing.LivingClipperPreference
import androidx.core.content.ContextCompat
import com.cliperoo.app.ui.theme.CliperooColors
import com.cliperoo.app.ui.theme.CliperooTheme
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first

private enum class CliperooTab(val label: String) {
    HOME("My Paper"),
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
    var showPrivacy by rememberSaveable { mutableStateOf(false) }
    var startFailure by rememberSaveable { mutableStateOf(false) }
    fun finishWelcome(apps: Set<String>, activation: WelcomeActivation) {
        controller.selectApps(apps, refreshUsage = activation.monitor)
        if (controller.wellbeing.mode == Mode.LIVE) {
            LivingClipperPreference.set(context, activation.living)
            AlertOptions.read(context).copy(
                enabled = activation.living || activation.reminders,
                nativeReminders = activation.reminders,
            ).save(context)
            if (activation.monitor && !HabitMonitorService.running) {
                startFailure = runCatching {
                    ContextCompat.startForegroundService(context, android.content.Intent(context, HabitMonitorService::class.java))
                }.isFailure
            }
        }
        settings.edit().putBoolean(welcomeKey, true).putBoolean("habits_enabled", activation.monitor).apply()
        showOnboarding = false
    }
    var clipReturn by rememberSaveable { mutableStateOf(CliperooTab.HOME) }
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
                    live = controller.wellbeing.mode == Mode.LIVE,
                    initialApps = state.selectedApps,
                    onFinish = ::finishWelcome,
                    modifier = Modifier.padding(padding)
                )
            }
        } else if (showPrivacy) {
            androidx.activity.compose.BackHandler { showPrivacy = false }
            Scaffold(containerColor = CliperooColors.DeskBackground) { padding ->
                PrivacyScreen({ showPrivacy = false }, Modifier.padding(padding))
            }
        } else {
            if (startFailure) AlertDialog(
                onDismissRequest = { startFailure = false },
                text = { Text("Android could not start faster habit checks. You can try again in Settings.") },
                confirmButton = { TextButton({ startFailure = false }) { Text("OK") } },
            )
            val activeTab = CliperooTab.entries.firstOrNull { it.name == currentTab } ?: CliperooTab.HOME

            fun moveTo(target: CliperooTab) {
                if (draft != null) controller.discardPaperEdit()
                if (target == CliperooTab.CLIP && activeTab != CliperooTab.CLIP) {
                    clipReturn = if (activeTab == CliperooTab.ARCHIVE) CliperooTab.ARCHIVE else CliperooTab.HOME
                }
                currentTab = target.name
                if (activeTab == CliperooTab.CLIP && target != CliperooTab.CLIP) scope.launch {
                    val current = controller.session.state.first { !it.loading }
                    if (currentTab != CliperooTab.CLIP.name && current.code != null &&
                        !current.completed && current.preview?.other == null)
                        controller.session.cancel(notify = false, onlyOpen = true)
                }
            }

            fun requestTabChange(target: CliperooTab) {
                if (draft != null && hasUnsavedChanges) {
                    pendingLeaveTab = target
                } else moveTo(target)
            }

            LaunchedEffect(state.profile.id) {
                if (paperDraft != null && draft == null) controller.discardPaperEdit()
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

            BackHandler(enabled = activeTab != CliperooTab.HOME || draft != null) {
                requestTabChange(when (activeTab) {
                    CliperooTab.DEVELOPER -> CliperooTab.APPS
                    CliperooTab.CLIP -> clipReturn
                    else -> CliperooTab.HOME
                })
            }
            Scaffold(
                containerColor = CliperooColors.DeskBackground,
                snackbarHost = { if (activeTab == CliperooTab.CLIP) SnackbarHost(clipFeedback) },
                bottomBar = {
                    Column(Modifier.fillMaxWidth().background(DeskInk).navigationBarsPadding()) {
                        HorizontalDivider(color = DeskOrange.copy(alpha = .38f))
                        Row(Modifier.fillMaxWidth().selectableGroup()) {
                            listOf(CliperooTab.HOME, CliperooTab.ARCHIVE).forEach { tab ->
                                val selected = when (tab) {
                                    CliperooTab.HOME -> activeTab != CliperooTab.ARCHIVE && (activeTab != CliperooTab.CLIP || clipReturn == tab)
                                    else -> activeTab == tab || (activeTab == CliperooTab.CLIP && clipReturn == tab)
                                }
                                Column(
                                    Modifier.weight(1f).heightIn(min = 60.dp)
                                        .selectable(selected, role = Role.Tab) { requestTabChange(tab) }
                                        .padding(vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Box(Modifier.size(31.dp).background(
                                        if (selected) DeskOrange else DeskInk, CircleShape),
                                        contentAlignment = Alignment.Center) {
                                        val tint = if (selected) DeskInk else DeskIvory
                                        if (tab == CliperooTab.HOME) PaperInkIcon(tint = tint)
                                        else ArchiveInkIcon(tint = tint)
                                    }
                                    Text(tab.label, color = DeskIvory, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            ) { padding ->
                BoxWithConstraints(Modifier.fillMaxSize().woodDesk().padding(padding),
                    contentAlignment = Alignment.TopCenter) {
                    val geometry = notebookGeometry(maxWidth, maxHeight)
                    SideEffect { controller.setPaperGeometry(geometry) }
                    RoomCamera(activeTab, view = { scene ->
                        when (scene) {
                            CliperooTab.HOME -> RoomView.DESK
                            CliperooTab.ARCHIVE -> RoomView.CABINET
                            CliperooTab.CLIP -> RoomView.MEETING
                            else -> RoomView.PANEL
                        }
                    }) { scene, active ->
                        val notebook = scene == CliperooTab.HOME
                        val cabinet = scene == CliperooTab.ARCHIVE
                        if (notebook) {
                            HomeScreen(state, draft, socialStatus, controller, geometry, onSignIn = ::signInAndLoadArchive,
                                onSave = { savePaper { controller.discardPaperEdit() } },
                                onCancel = { requestTabChange(CliperooTab.HOME) },
                                onSettings = { requestTabChange(CliperooTab.APPS) },
                                onClip = { requestTabChange(CliperooTab.CLIP) },
                                modeLabel = listOfNotNull(
                                    "Demo habits".takeIf { controller.wellbeing.mode == Mode.DEMO },
                                    "Demo CLIP".takeIf { !isLiveSocial }
                                ).joinToString(" · ").ifBlank { null })
                        } else if (cabinet) {
                            ArchiveScreen(
                                state = state,
                                socialMode = controller.social.mode,
                                socialStatus = socialStatus,
                                onSignIn = ::signInAndLoadArchive,
                                onRefreshArchive = {
                                    scope.launch {
                                        if (!controller.session.state.value.signedIn) controller.session.signIn()
                                        if (controller.session.state.value.signedIn) controller.session.refreshArchive()
                                    }
                                },
                                onOpenClip = { requestTabChange(CliperooTab.CLIP) },
                                active = active
                            )
                        } else Column(
                            modifier = Modifier
                                .widthIn(max = 600.dp)
                                .fillMaxSize()
                                .padding(horizontal = 15.dp, vertical = 13.dp)
                                .stationeryPanel()
                                .verticalScroll(key(scene) { rememberScrollState() })
                                .padding(horizontal = 18.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            if (scene == CliperooTab.APPS) Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SettingsTitle { requestTabChange(CliperooTab.DEVELOPER) }
                                TextButton(onClick = { requestTabChange(CliperooTab.HOME) }) { Text("Done") }
                            }

                            if (scene == CliperooTab.APPS || controller.wellbeing.mode == Mode.DEMO || !isLiveSocial) {
                                Text(
                                    listOf(
                                        if (controller.wellbeing.mode == Mode.DEMO) "Demo habits" else "Live habits",
                                        if (!isLiveSocial) "Demo CLIP" else "Live CLIP"
                                    ).joinToString("   ·   "),
                                    style = MaterialTheme.typography.labelMedium, color = CliperooColors.MutedInk
                                )
                            }

                            key(scene) {
                                val tab = scene
                                when (tab) {
                                    CliperooTab.HOME -> Unit
                                    CliperooTab.CLIP -> ClipScreen(
                                        state = state,
                                        socialStatus = socialStatus,
                                        controller = controller,
                                        onOpenArchive = { requestTabChange(CliperooTab.ARCHIVE) },
                                        onClose = { requestTabChange(clipReturn) },
                                        active = active
                                    )
                                    CliperooTab.ARCHIVE -> Unit
                                    CliperooTab.DEVELOPER -> DeveloperTools(controller) { requestTabChange(CliperooTab.APPS) }
                                    CliperooTab.APPS -> AppsScreen(
                                        onDeveloper = { requestTabChange(CliperooTab.DEVELOPER) },
                                        onPrivacy = { showPrivacy = true },
                                        state = state,
                                        controller = controller
                                    )
                                }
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
