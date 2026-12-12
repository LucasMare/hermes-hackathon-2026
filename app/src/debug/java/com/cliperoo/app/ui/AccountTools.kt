package com.cliperoo.app.ui

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cliperoo.app.core.*
import com.cliperoo.app.data.*
import com.google.firebase.auth.EmailAuthProvider
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await

@Composable internal fun AccountTools(controller: AppController) {
    val context = LocalContext.current
    val current by controller.state.collectAsStateWithLifecycle()
    val session by controller.session.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val clients = remember(context, controller) {
        if (controller.social.mode == Mode.LIVE) FirebaseClientProvider.clients(context) else null
    }
    if (clients == null) {
        Text(if (controller.social.mode == Mode.DEMO) "Local DEMO · Firebase account actions unavailable" else "Firebase configuration missing")
        return
    }
    val auth = clients.auth
    var user by remember(auth) { mutableStateOf(auth.currentUser) }
    DisposableEffect(auth) {
        val listener = com.google.firebase.auth.FirebaseAuth.AuthStateListener { user = it.currentUser }
        auth.addAuthStateListener(listener)
        onDispose { auth.removeAuthStateListener(listener) }
    }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    var pending by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf("") }
    var linking by remember { mutableStateOf(false) }
    Text(clients.label, style = MaterialTheme.typography.titleLarge)
    Text("Authenticated UID · ${user?.uid ?: "signed out"}")
    Text("Name · ${current.profile.name.ifBlank { "unset" }}")
    Text("Provider · ${if (user?.isAnonymous == true) "Anonymous" else user?.providerData?.map { it.providerId }?.filter { it != "firebase" }?.joinToString().orEmpty()}")
    Text("Profile · ${if (session.loading) "syncing" else if (session.signedIn && current.profile.id == user?.uid) "loaded" else "unavailable"}")
    if (user?.isAnonymous == true) Text("Link your current anonymous account before switching. Without linked credentials you may lose access to this UID.")
    OutlinedTextField(email, { email = it }, label = { Text("Email") }, singleLine = true)
    OutlinedTextField(password, { password = it }, label = { Text("Password") },
        singleLine = true, visualTransformation = PasswordVisualTransformation())
    OutlinedTextField(name, { name = it.take(40) }, label = { Text("New account display name") }, singleLine = true)
    val idle = !session.loading && !linking
    val valid = email.isNotBlank() && password.isNotEmpty()
    Button(enabled = idle && valid && user?.isAnonymous == true, onClick = {
        val old = auth.currentUser ?: return@Button
        val credential = EmailAuthProvider.getCredential(email.trim(), password)
        password = ""
        linking = true
        error = ""
        scope.launch {
            try {
                val linked = old.linkWithCredential(credential).await().user
                check(linked?.uid == old.uid)
                user = linked
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { error = firebaseDiagnostic(e) ?: "Could not link credentials. Current UID retained." }
            finally { linking = false }
        }
    }) { Text("Link current UID to email") }
    TextButton(enabled = idle && valid, onClick = { pending = "Sign in" }) { Text("Sign in") }
    TextButton(enabled = idle && valid, onClick = { pending = "Create email account" }) { Text("Create email account") }
    TextButton(enabled = idle, onClick = { pending = "Create fresh anonymous account" }) { Text("Create fresh anonymous account") }
    TextButton(enabled = idle && user != null, onClick = { pending = "Sign out" }) { Text("Sign out") }
    Text(error.ifBlank { session.error.orEmpty() })
    pending?.let { operation ->
        AlertDialog(onDismissRequest = { pending = null }, title = { Text(operation) },
            text = { Text("Changes the authenticated Firebase account. Active invitations may be cancelled. Cloud profiles and Archives are preserved. An unlinked anonymous account may become inaccessible.") },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Cancel") } },
            confirmButton = { TextButton(onClick = {
                pending = null
                val credentialEmail = email.trim()
                val credentialPassword = password
                password = ""
                scope.launch {
                    controller.session.replaceIdentity(name, { auth.currentUser?.uid }) {
                        withContext(Dispatchers.IO) {
                            withTimeout(12_000) { clients.firestore.waitForPendingWrites().await() }
                            when (operation) {
                                "Sign out" -> {
                                    FirebaseClientProvider.setSignedOut(context, true)
                                    auth.signOut()
                                    null
                                }
                                "Create fresh anonymous account" -> {
                                    FirebaseClientProvider.setSignedOut(context, true)
                                    auth.signOut()
                                    requireNotNull(auth.signInAnonymously().await().user).uid
                                }
                                "Create email account" ->
                                    requireNotNull(auth.createUserWithEmailAndPassword(credentialEmail, credentialPassword).await().user).uid
                                else -> requireNotNull(auth.signInWithEmailAndPassword(credentialEmail, credentialPassword).await().user).uid
                            }?.also { FirebaseClientProvider.setSignedOut(context, false) }
                        }
                    }
                    controller.refresh()
                }
            }) { Text("Confirm $operation") } }
        )
    }
}
