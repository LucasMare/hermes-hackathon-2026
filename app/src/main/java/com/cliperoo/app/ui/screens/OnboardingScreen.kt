package com.cliperoo.app.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.cliperoo.app.R
import com.cliperoo.app.ui.theme.stationeryPanel
import com.cliperoo.app.ui.theme.woodDesk
import com.cliperoo.app.wellbeing.AndroidUsageAccessChecker
import com.cliperoo.app.wellbeing.UsageAccessStatus

private val selectedAppsSaver = listSaver<Set<String>, String>(
    save = { it.toList() },
    restore = { it.toSet() },
)

@Composable
internal fun OnboardingScreen(
    live: Boolean,
    initialApps: Set<String>,
    onFinish: (Set<String>, WelcomeActivation) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    val access = remember(context) { AndroidUsageAccessChecker(context) }
    fun readPermissions() = WelcomePermissions(
        access.checkUsageAccess() == UsageAccessStatus.GRANTED,
        Settings.canDrawOverlays(context),
        access.isNotificationPermissionGranted(),
    )
    var progress by rememberSaveable(stateSaver = OnboardingProgress.Saver) { mutableStateOf(OnboardingProgress()) }
    var selected by rememberSaveable(stateSaver = selectedAppsSaver) { mutableStateOf(initialApps) }
    var query by rememberSaveable { mutableStateOf("") }
    var permissions by remember { mutableStateOf(readPermissions()) }
    var agreed by rememberSaveable { mutableStateOf(true) }
    var settingsUnavailable by rememberSaveable { mutableStateOf(false) }
    fun reconcile() {
        permissions = readPermissions()
        if (live) progress = progress.returned(permissions)
    }
    val external = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { reconcile() }
    val notification = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { reconcile() }
    LifecycleResumeEffect(context) {
        reconcile()
        onPauseOrDispose {}
    }

    fun back() {
        focus.clearFocus()
        settingsUnavailable = false
        progress = progress.back(live)
    }
    fun advance(skip: Boolean = false) {
        focus.clearFocus()
        settingsUnavailable = false
        permissions = readPermissions()
        progress = progress.advance(live, permissions, skip)
    }
    fun request(intent: Intent, fallback: Intent? = null) {
        intent.flags = intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK.inv()
        settingsUnavailable = runCatching { external.launch(intent) }.recoverCatching { error ->
            external.launch(fallback ?: throw error)
        }.isFailure
    }
    fun next() {
        permissions = readPermissions()
        val step = progress.step
        if (step == WelcomeStep.READY) {
            onFinish(selected, progress.activation(live, agreed, selected.isNotEmpty(), permissions))
            return
        }
        if (step in listOf(WelcomeStep.MEET, WelcomeStep.APPS) || permissions.grants(step)) {
            advance()
            return
        }
        progress = progress.copy(attempted = true)
        when (step) {
            WelcomeStep.USAGE -> request(access.createUsageAccessSettingsIntent(), Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
            WelcomeStep.OVERLAY -> request(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)),
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION),
            )
            WelcomeStep.NOTIFICATIONS -> if (Build.VERSION.SDK_INT >= 33 &&
                context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !settingsUnavailable
            ) {
                // A denied prompt may no longer be shown by Android. Settings is always available below.
                notification.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else request(access.createNotificationSettingsIntent())
            else -> Unit
        }
    }

    val step = progress.step
    BackHandler(step != WelcomeStep.MEET) { back() }
    Box(modifier.fillMaxSize().woodDesk().imePadding().padding(16.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 480.dp).fillMaxWidth().fillMaxHeight().stationeryPanel().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val steps = if (live) WelcomeStep.entries else listOf(WelcomeStep.MEET, WelcomeStep.APPS, WelcomeStep.READY)
            Text("Step ${steps.indexOf(step) + 1} of ${steps.size}", style = MaterialTheme.typography.labelMedium)
            LinearProgressIndicator(progress = { (steps.indexOf(step) + 1f) / steps.size }, modifier = Modifier.width(72.dp))
            Crossfade(step, modifier = Modifier.weight(1f), label = "Welcome step") { page ->
                if (page == WelcomeStep.APPS) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Which apps are stealing your time?", style = MaterialTheme.typography.headlineSmall)
                        Text("Choose the apps where you sometimes spend more time than you intended. Clipper will help you use them more mindfully.")
                        Text("${selected.size} selected", style = MaterialTheme.typography.labelLarge)
                        if (selected.isEmpty()) Text("Clipper needs selected apps to offer contextual help. You can choose them later in Settings.")
                        InstalledAppSelector(selected, query, { query = it }, Modifier.weight(1f)) { id ->
                            selected = if (id in selected) selected - id else selected + id
                        }
                    }
                } else Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (page == WelcomeStep.MEET || page == WelcomeStep.READY) {
                        Image(painterResource(R.drawable.clipper_wooden_happy), null,
                            Modifier.align(Alignment.CenterHorizontally).height(118.dp))
                    }
                    val (title, copy) = when (page) {
                        WelcomeStep.MEET -> "Meet Clipper" to
                            "Your phone habits shape your Paper. Clipper helps you use your time more intentionally."
                        WelcomeStep.USAGE -> "Usage Access" to
                            "Clipper needs to know when you use your selected apps so he can understand your digital habits. Cliperoo does not read your messages or screen contents."
                        WelcomeStep.OVERLAY -> "Display over other apps" to
                            "Let Clipper occasionally appear above your selected apps to offer a small reminder or ask what brought you there."
                        WelcomeStep.NOTIFICATIONS -> "Notifications" to
                            "Android requires an ongoing notification for faster habit checks. Clipper can also send optional contextual reminders. Interactive questions appear in Living Clipper."
                        else -> "Your Paper is ready" to "${selected.size} apps selected. You can change these choices later in Settings."
                    }
                    Text(title, style = MaterialTheme.typography.headlineMedium)
                    Text(copy)
                    when (page) {
                        WelcomeStep.MEET -> {
                            Text("Cliperoo encourages healthier habits without blocking apps or setting strict screen-time limits.")
                            if (!live) Text("Demo habits are simulated.")
                        }
                        WelcomeStep.USAGE -> Text("If you see a list, tap Cliperoo and turn on Usage Access. Wellbeing monitoring needs this access. Raw usage stays on this device.")
                        WelcomeStep.OVERLAY -> Text("If you see a list, tap Cliperoo and turn on this permission. Living Clipper appearances need it.")
                        WelcomeStep.NOTIFICATIONS -> if (progress.attempted) TextButton({
                            request(access.createNotificationSettingsIntent())
                        }) { Text("Open notification settings") }
                        WelcomeStep.READY -> if (live) {
                            val features = progress.activation(live, agreed, selected.isNotEmpty(), permissions)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(agreed, { agreed = it })
                                Text("Enable habit checks for my selected apps")
                            }
                            Text(if (features.monitor) "Usage Access is ready." else "Habit checks will stay off.")
                            Text(if (features.living) "Living Clipper appearances are enabled." else "Living Clipper appearances are off.")
                            Text(if (features.reminders) "Contextual reminders are enabled." else "Contextual reminders are off.")
                            if (features.monitor) Text(
                                if (permissions.notifications) "Faster habit checks use Android’s ongoing monitoring notification."
                                else "Android shows active habit checks in Active apps while notifications are blocked."
                            )
                        }
                        else -> Unit
                    }
                    if (settingsUnavailable) Text("Android settings could not open. You can skip this step and revisit it later.")
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (step != WelcomeStep.MEET) TextButton(::back) { Text("Back") }
                if (step in listOf(WelcomeStep.USAGE, WelcomeStep.OVERLAY, WelcomeStep.NOTIFICATIONS))
                    TextButton({ advance(skip = true) }) { Text("Skip") }
                Button(::next, Modifier.weight(1f)) {
                    Text(when {
                        step == WelcomeStep.READY -> "Meet your Clipper"
                        progress.attempted -> "Retry"
                        else -> "Continue"
                    })
                }
            }
        }
    }
}
