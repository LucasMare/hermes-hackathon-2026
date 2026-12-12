package com.cliperoo.app.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.appOptions
import com.cliperoo.app.ui.theme.CliperooColors

@Composable
fun AppsScreen(
    state: LocalState,
    controller: AppController,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = "Which apps do you get lost in?",
                style = MaterialTheme.typography.headlineSmall,
                color = CliperooColors.ForestInk
            )
            Text(
                text = "Select the feeds or apps you want Clipper to keep a gentle eye on.",
                style = MaterialTheme.typography.bodySmall,
                color = CliperooColors.MutedInk
            )
        }

        // Explicit no-limits reassurance
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = CliperooColors.SageSoft.copy(alpha = 0.65f),
            border = BorderStroke(1.dp, CliperooColors.SagePrimary.copy(alpha = 0.28f))
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "No timers. No daily limits. No lockouts.",
                    style = MaterialTheme.typography.titleMedium,
                    color = CliperooColors.SageDeep
                )
                Text(
                    text = "Cliperoo never locks your apps or counts down minutes. Prolonged or repeated visits softly crease your paper, and stepping away lets it recover naturally.",
                    style = MaterialTheme.typography.bodySmall,
                    color = CliperooColors.ForestInk
                )
            }
        }

        // Live permission / availability notice (never silently fakes available)
        if (controller.wellbeing.mode == Mode.LIVE && !state.wellbeing.available) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = CliperooColors.TerracottaWash,
                border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.4f))
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Usage access permission is unavailable",
                        style = MaterialTheme.typography.titleMedium,
                        color = CliperooColors.Terracotta
                    )
                    Text(
                        text = "Grant Usage Access for Cliperoo in Android Settings so live monitoring can observe these apps. Unknown access never penalizes your paper.",
                        style = MaterialTheme.typography.bodySmall,
                        color = CliperooColors.ForestInk
                    )
                    OutlinedButton(
                        onClick = { controller.refresh() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, CliperooColors.Terracotta.copy(alpha = 0.5f))
                    ) {
                        Text("Check permission again", color = CliperooColors.Terracotta)
                    }
                }
            }
        } else if (controller.wellbeing.mode == Mode.DEMO) {
            Text(
                text = "DEMO • Selection is saved locally. Use the Home demo controls to test creases and recovery.",
                style = MaterialTheme.typography.labelSmall,
                color = CliperooColors.Terracotta
            )
        }

        Text(
            text = "${state.selectedApps.size} of ${appOptions.size} apps observed",
            style = MaterialTheme.typography.labelLarge,
            color = CliperooColors.MutedInk
        )

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            appOptions.forEach { app ->
                val checked = app.id in state.selectedApps
                val monogramBg = when (app.name) {
                    "Instagram" -> Color(0xFFF3DDD6)
                    "TikTok" -> Color(0xFFE3E7EC)
                    "Facebook" -> Color(0xFFDCE5F2)
                    "YouTube" -> Color(0xFFF4D9D8)
                    else -> Color(0xFFF2E2D0)
                }

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 64.dp)
                        .clickable(role = Role.Checkbox) { controller.toggleApp(app.id) },
                    shape = RoundedCornerShape(16.dp),
                    color = if (checked) CliperooColors.DeskSurfaceElevated else CliperooColors.DeskSurface,
                    border = BorderStroke(
                        width = if (checked) 1.8.dp else 1.dp,
                        color = if (checked) CliperooColors.SagePrimary else CliperooColors.DeskBorder
                    ),
                    shadowElevation = if (checked) 2.dp else 0.dp
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            modifier = Modifier.size(40.dp),
                            shape = CircleShape,
                            color = monogramBg,
                            border = BorderStroke(1.dp, CliperooColors.DeskBorder)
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
                                text = if (checked) "Observed gently • no time cap" else "Not tracked",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (checked) CliperooColors.SagePrimary else CliperooColors.MutedInk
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
}
