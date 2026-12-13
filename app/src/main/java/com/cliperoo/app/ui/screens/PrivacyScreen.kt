package com.cliperoo.app.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

@Composable
fun PrivacyScreen(onFinish: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 600.dp).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("cliperoo.", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(6.dp))
            Text("Your Paper, your privacy", style = MaterialTheme.typography.headlineLarge)
            Text("Choose what to enable as you go. You can revisit these details in Settings.")
            Capability("Usage Access", "If you enable special access in Android Settings, Clipper observes visits to the apps you select. Raw activity stays on this phone. Clipper cannot read messages or know why you opened an app.")
            Capability("Notifications", "Optional reminders let Clipper speak when you’re away. Android 13 and later asks for permission when you turn reminders on.")
            Capability("Living Clipper", "Optional display-over-other-apps access lets Clipper briefly appear over selected apps. He cannot read the screen or app contents. Turn appearances on or off in Settings.")
            Capability("Nearby exchange", "Clip-it passes an invitation over NFC or Bluetooth while both people have it open. Bluetooth needs Nearby Devices on recent Android versions. Older Android versions require Location permission for Bluetooth discovery. Cliperoo does not collect location data. Both people still confirm.")
            Capability("Photos", "Choose individual photos for Sticker Studio with Android’s photo picker.")
            Capability("Internet", "In live mode Firebase signs you in, connects invites and syncs your private Archive. Your peer can preview the frozen Paper, including its visible folds. Android allows network access without a permission prompt.")
            Button(onClick = onFinish, modifier = Modifier.fillMaxWidth()) { Text("Back to Settings") }
        }
    }
}

@Composable
private fun Capability(title: String, detail: String) {
    HorizontalDivider()
    Text(title, style = MaterialTheme.typography.titleMedium)
    Text(detail, style = MaterialTheme.typography.bodyMedium)
}
