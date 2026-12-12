package com.cliperoo.app.ui

import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.BuildConfig
import com.cliperoo.app.core.AppController
import com.cliperoo.app.nfc.ProximityDiagnostics
import com.cliperoo.app.wellbeing.HabitMonitorService
import kotlinx.coroutines.delay

@Composable
internal fun DeveloperToolsEntry(open: () -> Unit) = Unit

@Composable
internal fun DeveloperTools(controller: AppController, back: () -> Unit) {
    val context = LocalContext.current
    val social by controller.session.state.collectAsStateWithLifecycle()
    var refresh by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(750L)
            refresh++
        }
    }
    val report = remember(refresh, context) {
        val lines = ProximityDiagnostics.report(context).lines()
        (lines.take(3) + lines.drop(3).takeLast(10)).joinToString("\n")
    }
    val monitoring = remember(refresh) {
        if (HabitMonitorService.running) "Running" else "Stopped"
    }
    val lastPolicy = remember(refresh) { HabitMonitorService.lastEvaluation?.intervention }
    val overlayResult = remember(refresh) { HabitMonitorService.overlayResult }
    val overlayError = remember(refresh) { HabitMonitorService.overlayWindowError }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        TextButton(onClick = back) { Text("Back to Settings") }
        Text("Developer Tools", style = MaterialTheme.typography.headlineLarge)
        Text("Release diagnostics · ${BuildConfig.VERSION_NAME}")
        Text("Living Clipper", style = MaterialTheme.typography.titleLarge)
        Text("Monitoring · $monitoring")
        Text("Overlay permission · ${if (Settings.canDrawOverlays(context)) "Granted" else "Unavailable"}")
        lastPolicy?.let { Text("Last policy result · $it") }
        overlayResult?.let { Text("Last overlay result · $it") }
        overlayError?.let { Text("Last window error · $it") }
        HorizontalDivider()
        Text("Proximity Diagnostics", style = MaterialTheme.typography.titleLarge)
        Text(if (social.signedIn) "Live account ready" else "Live account unavailable")
        social.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        SelectionContainer { Text(report, style = MaterialTheme.typography.bodySmall) }
    }
}
