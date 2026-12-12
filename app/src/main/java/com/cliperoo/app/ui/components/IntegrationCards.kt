package com.cliperoo.app.ui.components

import android.content.Intent
import android.provider.Settings
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.core.AppController
import com.cliperoo.app.wellbeing.AndroidWellbeingGateway
import com.cliperoo.app.wellbeing.MonitoringAvailability
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.SocialStatus
import com.cliperoo.app.ui.theme.CliperooColors

@Composable
fun UsageAccessUnavailableCard(
    controller: AppController,
    modifier: Modifier = Modifier
) {
    val gateway = controller.wellbeing as? AndroidWellbeingGateway
    val snapshot = gateway?.latestSnapshot?.collectAsStateWithLifecycle()?.value
    val needsAccess = snapshot?.availability == MonitoringAvailability.PERMISSION_MISSING
    val context = LocalContext.current
    var showHelpDialog by remember { mutableStateOf(false) }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = CliperooColors.TerracottaWash,
        border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.4f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = "Habit observation is paused",
                style = MaterialTheme.typography.titleMedium,
                color = CliperooColors.Terracotta
            )
            Text(
                text = snapshot?.takeUnless { it.wellbeing.available }?.explanation ?: "Usage history is unavailable. Try checking again.",
                style = MaterialTheme.typography.bodySmall,
                color = CliperooColors.ForestInk
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (needsAccess) OutlinedButton(
                    onClick = {
                        val opened = try {
                            context.startActivity(
                                gateway?.createUsageAccessSettingsIntent() ?: Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)
                            )
                            true
                        } catch (_: Exception) {
                            false
                        }
                        if (!opened) showHelpDialog = true
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.5f))
                ) {
                    Text("Usage settings", color = CliperooColors.Terracotta)
                }
                Button(
                    onClick = controller::refresh,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
                ) {
                    Text("Check again")
                }
            }
            if (needsAccess) TextButton(
                onClick = { showHelpDialog = true },
                modifier = Modifier.align(Alignment.End)
            ) {
                Text("Permission help", color = CliperooColors.MutedInk)
            }
        }
    }

    if (showHelpDialog) {
        AlertDialog(
            onDismissRequest = { showHelpDialog = false },
            containerColor = CliperooColors.DeskSurfaceElevated,
            title = {
                Text(
                    text = "How to enable Usage Access",
                    style = MaterialTheme.typography.titleLarge,
                    color = CliperooColors.ForestInk
                )
            },
            text = {
                Text(
                    text = "1. Open Android Settings.\n2. Go to Apps → Special app access → Usage access.\n3. Allow access for Cliperoo, then return here and tap Check again.\n\nIf Cliperoo does not appear in that list yet, this build does not have live usage permission configured.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = CliperooColors.MutedInk
                )
            },
            confirmButton = {
                TextButton(onClick = { showHelpDialog = false }) {
                    Text("Got it", color = CliperooColors.SagePrimary)
                }
            }
        )
    }
}

@Composable
fun LiveSignInGateCard(
    status: SocialStatus,
    actionLabel: String,
    description: String,
    onSignIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = CliperooColors.DeskSurfaceElevated,
        border = BorderStroke(1.dp, CliperooColors.DeskBorder)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (status.loading) "Connecting live account..." else "Live sign-in required",
                style = MaterialTheme.typography.titleMedium,
                color = CliperooColors.ForestInk
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = CliperooColors.MutedInk
            )
            if (status.error != null) {
                SocialErrorBanner(error = status.error)
            }
            Button(
                onClick = onSignIn,
                enabled = !status.loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = CliperooColors.SagePrimary)
            ) {
                if (status.loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = CliperooColors.DeskSurfaceElevated
                    )
                } else {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
fun SocialErrorBanner(
    error: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = CliperooColors.TerracottaWash,
        border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.4f))
    ) {
        Text(
            text = error,
            style = MaterialTheme.typography.bodySmall,
            color = CliperooColors.Terracotta,
            modifier = Modifier.padding(12.dp)
        )
    }
}
