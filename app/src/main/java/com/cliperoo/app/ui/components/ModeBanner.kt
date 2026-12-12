package com.cliperoo.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.cliperoo.app.core.Mode
import com.cliperoo.app.ui.theme.CliperooColors

@Composable
fun ModeBanner(
    wellbeingMode: Mode,
    socialMode: Mode,
    wellbeingAvailable: Boolean,
    socialSignedIn: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isAnyDemo = wellbeingMode == Mode.DEMO || socialMode == Mode.DEMO
    val usageLabel = when {
        wellbeingMode == Mode.DEMO -> "simulated habits"
        !wellbeingAvailable -> "usage paused"
        else -> "live habits"
    }
    val socialLabel = when {
        socialMode == Mode.DEMO -> "local demo CLIP"
        socialSignedIn -> "live CLIP ready"
        else -> "live sign-in needed"
    }
    val prefix = when {
        wellbeingMode == Mode.DEMO && socialMode == Mode.DEMO -> "DEMO"
        wellbeingMode == Mode.LIVE && socialMode == Mode.LIVE -> "LIVE"
        else -> "HYBRID"
    }
    val container = if (isAnyDemo) CliperooColors.TerracottaWash else CliperooColors.SageSoft
    val border = if (isAnyDemo) CliperooColors.Terracotta.copy(alpha = 0.35f) else CliperooColors.SagePrimary.copy(alpha = 0.35f)
    val textColor = if (isAnyDemo) CliperooColors.Terracotta else CliperooColors.SageDeep

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = container,
        border = BorderStroke(1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Surface(
                modifier = Modifier.size(7.dp),
                shape = CircleShape,
                color = textColor
            ) {}
            Text(
                text = "$prefix • $usageLabel • $socialLabel",
                style = MaterialTheme.typography.labelSmall,
                color = textColor
            )
        }
    }
}
