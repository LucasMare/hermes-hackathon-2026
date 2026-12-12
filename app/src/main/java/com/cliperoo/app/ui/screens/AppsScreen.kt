package com.cliperoo.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.appOptions
import com.cliperoo.app.core.AppOption
import com.cliperoo.app.wellbeing.AndroidWellbeingGateway
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

@Composable
fun AppsScreen(
    state: LocalState,
    controller: AppController,
    onPrivacy: () -> Unit,
    onDeveloper: () -> Unit,
    modifier: Modifier = Modifier
) {
    val gateway = controller.wellbeing as? AndroidWellbeingGateway
    var options by remember(gateway) { mutableStateOf(if (gateway == null) appOptions else emptyList()) }
    LaunchedEffect(gateway) {
        if (gateway != null) {
            val catalog = gateway.loadSelectableAppsAsync(state.selectedApps)
            options = catalog.apps.filter { it.isInstalled || it.packageName in state.selectedApps }
                .map { AppOption(it.packageName, if (it.isInstalled) it.displayName else "${it.displayName} (unavailable)") }
        }
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    var accessError by remember { mutableStateOf(false) }
    var chooseApps by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        androidx.compose.material3.TextButton(onClick = onPrivacy) { Text("Permissions & privacy") }
        com.cliperoo.app.ui.DeveloperToolsEntry(onDeveloper)
        ClipperAlertSettings(controller.wellbeing.mode == Mode.LIVE)
        androidx.compose.material3.HorizontalDivider()
        Text("Selected applications", style = MaterialTheme.typography.titleLarge)
        Text("Only the apps you choose can crease your Paper.", style = MaterialTheme.typography.bodyMedium)
        if (gateway != null) {
            androidx.compose.material3.TextButton(onClick = {
                accessError = runCatching { context.startActivity(gateway.createUsageAccessSettingsIntent()) }.isFailure
            }) { Text("Manage Usage Access") }
            if (accessError) Text("Open Android Settings and search for Usage Access.")
            if (!state.wellbeing.available) {
                val diagnostics by gateway.latestSnapshot.collectAsStateWithLifecycle()
                Text(diagnostics.explanation, style = MaterialTheme.typography.bodyMedium)
            }
            androidx.compose.material3.TextButton(onClick = controller::refresh) { Text("Check habits now") }
        } else {
            Row {
                androidx.compose.material3.TextButton(onClick = { controller.simulate(30) }) { Text("Simulate use") }
                androidx.compose.material3.TextButton(onClick = { controller.simulate(-25) }) { Text("Simulate recovery") }
            }
        }
        androidx.compose.material3.OutlinedButton(onClick = { chooseApps = !chooseApps }) {
            Text(if (chooseApps) "Close app selection" else "Choose apps (${state.selectedApps.size} selected)")
        }
        if (chooseApps) options.forEach { app ->
            val selected = app.id in state.selectedApps
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(role = Role.Checkbox) { controller.toggleApp(app.id, refreshUsage = context.getSharedPreferences("cliperoo_ui", 0)
                    .getBoolean("habits_enabled", true)) },
                verticalAlignment = Alignment.CenterVertically) {
                Text(app.name, Modifier.weight(1f))
                Checkbox(selected, onCheckedChange = null)
            }
        }
    }
}
