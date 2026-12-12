package com.cliperoo.app.ui

import android.os.SystemClock
import androidx.compose.foundation.clickable
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier

internal class SettingsTapShortcut {
    private var lastTap: Long? = null
    private var taps = 0

    fun tap(now: Long): Boolean {
        val previous = lastTap
        if (previous == null || now - previous !in 0L..900L) taps = 0
        lastTap = now
        taps++
        if (taps < 5) return false
        taps = 0
        lastTap = null
        return true
    }
}

@Composable
internal fun SettingsTitle(openDeveloperTools: () -> Unit) {
    val shortcut = remember { SettingsTapShortcut() }
    Text("Settings", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.clickable(
        interactionSource = null,
        indication = null,
        onClick = {
            if (shortcut.tap(SystemClock.elapsedRealtime())) openDeveloperTools()
        }
    ))
}
