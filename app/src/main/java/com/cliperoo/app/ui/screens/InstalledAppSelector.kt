package com.cliperoo.app.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import com.cliperoo.app.wellbeing.AndroidInstalledAppCatalog
import com.cliperoo.app.wellbeing.InstalledAppInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun InstalledAppSelector(
    selected: Set<String>,
    query: String,
    onQuery: (String) -> Unit,
    modifier: Modifier,
    onToggle: (String) -> Unit,
) {
    val context = LocalContext.current
    var catalog by remember(context) { mutableStateOf<List<InstalledAppInfo>?>(null) }
    LaunchedEffect(context) {
        catalog = withContext(Dispatchers.IO) {
            AndroidInstalledAppCatalog(context).loadCatalog().apps
                .filter { it.isLaunchable }.sortedBy { it.displayName.lowercase() }
        }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        OutlinedTextField(query, onQuery, Modifier.fillMaxWidth(), label = { Text("Search apps") }, singleLine = true)
        val apps = catalog
        if (apps == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            val matches = apps.filter { it.displayName.contains(query.trim(), ignoreCase = true) }
            if (matches.isEmpty()) Text(if (apps.isEmpty()) "No launchable apps found." else "No matching apps.")
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                items(matches, key = { it.packageName }) { app ->
                    val checked = app.packageName in selected
                    var icon by remember(app.packageName) { mutableStateOf<ImageBitmap?>(null) }
                    LaunchedEffect(context, app.packageName) {
                        icon = withContext(Dispatchers.IO) {
                            runCatching { context.packageManager.getApplicationIcon(app.packageName)
                                .toBitmap(96, 96).asImageBitmap() }.getOrNull()
                        }
                    }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp)
                            .toggleable(checked, role = Role.Checkbox, onValueChange = { onToggle(app.packageName) }),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.size(32.dp)) {
                            icon?.let { Image(it, null, Modifier.fillMaxSize()) }
                        }
                        Text(app.displayName, Modifier.weight(1f))
                        Checkbox(checked, onCheckedChange = null)
                    }
                }
            }
        }
    }
}
