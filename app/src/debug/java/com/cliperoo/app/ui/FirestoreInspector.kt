package com.cliperoo.app.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.core.*
import com.cliperoo.app.data.*
import com.google.firebase.Timestamp
import com.google.firebase.firestore.Blob
import com.google.firebase.firestore.Source
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

/** Render Firestore documents without exposing binary payloads or authentication credentials. */
private fun sanitized(value: Any?): Any = when (value) {
    null -> JSONObject.NULL
    is Blob -> JSONObject().put("binaryBytes", value.toBytes().size)
    is Timestamp -> value.toDate().toInstant().toString()
    is Map<*, *> -> JSONObject().also { obj ->
        value.forEach { (key, item) -> obj.put(key.toString(), sanitized(item)) }
    }
    is Iterable<*> -> JSONArray(value.map(::sanitized))
    else -> value
}

private fun estimatedBytes(value: Any?): Int = when (value) {
    is Blob -> value.toBytes().size
    is Map<*, *> -> value.entries.sumOf { estimatedBytes(it.key) + estimatedBytes(it.value) + 2 }
    is Iterable<*> -> value.sumOf(::estimatedBytes)
    else -> value.toString().encodeToByteArray().size
}

@Composable internal fun FirestoreInspector(controller: AppController) {
    val context = LocalContext.current
    val current by controller.state.collectAsStateWithLifecycle()
    val session by controller.session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val clients = remember(context, controller) {
        if (controller.social.mode == Mode.LIVE) FirebaseClientProvider.clients(context) else null
    }
    Text(clients?.label ?: if (controller.social.mode == Mode.DEMO) "Local DEMO" else "Firebase configuration missing",
        style = MaterialTheme.typography.titleLarge)
    if (clients == null || !session.signedIn) return
    val profile = current.profile
    if (profile.id != clients.auth.currentUser?.uid) return
    var json by remember(profile.id) { mutableStateOf("") }
    var sourceLabel by remember(profile.id) { mutableStateOf("") }
    var error by remember(profile.id) { mutableStateOf("") }
    var reading by remember(profile.id) { mutableStateOf(false) }
    var name by remember(profile.id, profile.name) { mutableStateOf(profile.name) }
    var style by remember(profile.id, profile.paper.style) { mutableStateOf(profile.paper.style) }
    var preview by remember(profile.id) { mutableStateOf(false) }
    fun read(source: Source) {
        reading = true
        error = ""
        scope.launch {
            try {
                val doc = clients.firestore.document("users/${profile.id}").get(source).await()
                if (clients.auth.currentUser?.uid != profile.id) return@launch
                val fields = doc.data.orEmpty()
                json = (sanitized(fields) as JSONObject).toString(2)
                sourceLabel = "${if (doc.metadata.isFromCache) "Cache" else "Server"} · approx. ${estimatedBytes(fields)} bytes · ${if (doc.metadata.hasPendingWrites()) "pending writes" else "no pending writes"}"
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = firebaseDiagnostic(e) ?: "Could not read the profile from $source" }
            finally { reading = false }
        }
    }
    Text("users/${profile.id}")
    Text("Current local visual finish · ${PaperFinish.from(current.wellbeing).name}")
    TextButton(enabled = !reading && !session.loading, onClick = { read(Source.SERVER) }) { Text("Refresh profile from server") }
    TextButton(enabled = !reading && !session.loading, onClick = { read(Source.CACHE) }) { Text("Inspect cached profile") }
    if (json.isNotEmpty()) {
        Text(sourceLabel)
        TextButton(onClick = { clipboard.setText(AnnotatedString(json)) }) { Text("Copy sanitized document") }
        Text(json, style = MaterialTheme.typography.bodySmall)
    }
    Text(error.ifBlank { session.error.orEmpty() })
    OutlinedTextField(name, { name = it.take(40); preview = false }, label = { Text("Display name") }, singleLine = true)
    Text("Paper style · $style")
    listOf("cream", "sage", "rose").forEach { value ->
        TextButton(onClick = { style = value; preview = false }) { Text("Select $value") }
    }
    val draft = profile.copy(name = name.trim(), paper = profile.paper.copy(style = style))
    TextButton(onClick = { name = profile.name; style = profile.paper.style; preview = false }) { Text("Revert pending edits") }
    Button(enabled = draft != profile && !session.loading, onClick = { preview = true }) { Text("Preview pending edit") }
    if (preview) {
        Text("Firestore write to your private profile · ${draft.name.ifBlank { "unset" }} · ${draft.paper.style}")
        Button(enabled = !session.loading, onClick = {
            scope.launch {
                controller.session.writeInspectorProfile(draft)
                if (controller.session.state.value.error == null) { preview = false; read(Source.SERVER) }
            }
        }) { Text("Save to Firestore") }
    }
    HorizontalDivider()
    Text("Active invitation", style = MaterialTheme.typography.titleLarge)
    val invitation = session.preview
    Text(session.code?.takeLast(4)?.let { "Invitation ending $it" } ?: "No active invitation")
    Text("State · ${when { session.completed -> "completed"; session.syncing -> "syncing"; invitation?.other != null -> "joined"; invitation != null -> "hosting"; else -> "unknown" }}")
    invitation?.let {
        Text("Expires · ${java.time.Instant.ofEpochMilli(it.invitation.expiresAt)}")
        Text("Frozen pair · ${it.other != null} · Your consent ${it.ownConfirmed} · Peer consent ${it.otherConfirmed}")
    }
    if (session.code != null && !session.completed) {
        TextButton(enabled = !session.loading, onClick = { scope.launch { controller.session.refreshPreview() } }) { Text("Refresh invitation") }
        TextButton(enabled = !session.loading, onClick = { scope.launch { controller.session.cancel() } }) { Text("Cancel backend invitation") }
    }
    HorizontalDivider()
    Text("Participant Archive", style = MaterialTheme.typography.titleLarge)
    TextButton(enabled = !session.loading && !session.archiveLoading,
        onClick = { scope.launch { controller.session.refreshArchive() } }) { Text("Reload Archive from server") }
    session.archiveError?.let { Text(it) }
    current.archive.forEach { event ->
        Text("${event.id} · ${java.time.Instant.ofEpochMilli(event.createdAt)}")
        listOf(event.own, event.other).forEach { snap ->
            Text("${snap.userId} · ${snap.paper.style} · ${snap.signature} · ${snap.finish?.name ?: "legacy"} · " +
                "${snap.paper.stickers.size} stickers · ${snap.paper.photos.size} photos", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable internal fun ResetTools(controller: AppController) {
    val context = LocalContext.current
    val current by controller.state.collectAsStateWithLifecycle()
    val state by controller.session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val gateway = controller.wellbeing as? com.cliperoo.app.wellbeing.AndroidWellbeingGateway
    var pending by remember { mutableStateOf<String?>(null) }
    val operations = mapOf(
        "Reset Paper" to "Firestore write. Restores the sheet and placements. Keeps UID, name, sticker collection and Archive.",
        "Reset profile" to "Firestore write. Restores editable profile defaults. Keeps UID, sticker collection and Archive.",
        "Reset wellbeing" to "Local irreversible reset of Cliperoo’s usage checkpoint. Android system usage history remains.",
        "Reset notification state" to "Local reset of notification settings, cooldown and responses.",
        "Reset local test preferences" to "Local reset of the manual wellbeing override and quiet-hours bypass. Keeps genuine usage history and cloud data.",
        "Reset onboarding" to "Local reset. Privacy explanation opens on the next launch.",
        "Clear stale invitation" to "Local reset. An existing cloud invitation remains until cancelled or expired."
    )
    operations.forEach { (title, description) ->
        val profileWrite = title == "Reset Paper" || title == "Reset profile"
        TextButton(enabled = !state.loading && (!profileWrite || state.signedIn) &&
            (title != "Reset wellbeing" || gateway != null), onClick = { pending = title }) { Text(title) }
        Text(description, style = MaterialTheme.typography.bodySmall)
    }
    TextButton(enabled = state.signedIn && !state.loading, onClick = {
        scope.launch { controller.session.reloadInspectorProfile() }
    }) { Text("Reload cloud profile") }
    TextButton(enabled = state.signedIn && !state.loading && !state.archiveLoading,
        onClick = { scope.launch { controller.session.refreshArchive() } }) {
        Text("Reload cloud Archive")
    }
    (state.error ?: state.archiveError)?.let { Text(it) }
    pending?.let { action ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text(action) },
            text = { Text(operations.getValue(action)) },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
            confirmButton = { TextButton(onClick = {
                pending = null
                scope.launch {
                    when (action) {
                        "Reset Paper" -> controller.session.writeInspectorProfile(current.profile.copy(paper = Paper(), signature = "moon"))
                        "Reset profile" -> controller.session.writeInspectorProfile(Profile(id = current.profile.id))
                        "Reset wellbeing" -> { withContext(Dispatchers.IO) { gateway?.resetBehavioralState() }; controller.refresh() }
                        "Reset notification state" -> {
                            withContext(Dispatchers.IO) { gateway?.resetCooldown() }
                            com.cliperoo.app.wellbeing.NotificationResponses.clear(context)
                            com.cliperoo.app.wellbeing.AlertOptions.setQuietBypass(context, false)
                            com.cliperoo.app.wellbeing.AlertOptions(false, true).save(context)
                        }
                        "Reset local test preferences" -> {
                            withContext(Dispatchers.IO) {
                                if (gateway?.checkpoint()?.manualTestStrain != null) gateway.setManualTest(null)
                            }
                            com.cliperoo.app.wellbeing.AlertOptions.setQuietBypass(context, false)
                            controller.refresh()
                        }
                        "Reset onboarding" -> context.getSharedPreferences("cliperoo_ui", 0).edit().remove("privacy_explained_v2").apply()
                        "Clear stale invitation" -> controller.session.clearStaleInvitation()
                    }
                }
            }) { Text("Confirm reset") } })
    }
}
