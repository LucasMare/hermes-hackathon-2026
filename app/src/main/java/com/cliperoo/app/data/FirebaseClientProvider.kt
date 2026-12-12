package com.cliperoo.app.data

import android.content.Context
import com.cliperoo.app.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore

/**
 * Safely checks and initializes Firebase without crashing builds that omit
 * `app/google-services.json` (e.g., default demo builds).
 */
object FirebaseClientProvider {

    @Synchronized
    fun status(context: Context, explicitOptions: FirebaseOptions? = null): FirebaseConfigStatus {
        val appContext = context.applicationContext
        val existing = FirebaseApp.getApps(appContext).firstOrNull()
        val app = existing ?: try {
            if (explicitOptions != null) {
                FirebaseApp.initializeApp(appContext, explicitOptions)
            } else {
                FirebaseApp.initializeApp(appContext)
            }
        } catch (_: Exception) {
            null
        }

        return if (app != null) {
            FirebaseConfigStatus.Configured(
                projectId = app.options.projectId,
                usingEmulator = false
            )
        } else {
            FirebaseConfigStatus.MissingConfiguration(
                "Firebase is not configured. Add app/google-services.json or supply FirebaseOptions to use live social."
            )
        }
    }

    fun isConfigured(context: Context, explicitOptions: FirebaseOptions? = null): Boolean =
        status(context, explicitOptions) is FirebaseConfigStatus.Configured

    internal data class Clients(val auth: FirebaseAuth, val firestore: FirebaseFirestore, val label: String)
    private var emulatorClients: Clients? = null

    @Synchronized
    internal fun clients(context: Context): Clients? {
        val host = BuildConfig.FIREBASE_EMULATOR_HOST
        if (host.isEmpty()) {
            val configured = status(context) as? FirebaseConfigStatus.Configured ?: return null
            val app = FirebaseApp.getInstance()
            val label = if (configured.projectId == "hermes-hackathon-3ad7a") "Production Firebase" else "Configured Firebase project"
            return Clients(FirebaseAuth.getInstance(app), FirebaseFirestore.getInstance(app), "$label · ${configured.projectId}")
        }
        emulatorClients?.let { return it }
        val app = FirebaseApp.initializeApp(context.applicationContext, FirebaseOptions.Builder()
            .setApplicationId("1:123456789:android:1234567890abcdef").setApiKey("local-emulator-only")
            .setProjectId("demo-cliperoo-v3").build(), "cliperoo-emulator")
        val auth = FirebaseAuth.getInstance(app).apply { useEmulator(host, 9099) }
        val firestore = FirebaseFirestore.getInstance(app).apply { useEmulator(host, 8080) }
        return Clients(auth, firestore, "Firebase Emulator · demo-cliperoo-v3 at $host").also { emulatorClients = it }
    }

    internal fun signedOut(context: Context): Boolean = BuildConfig.DEBUG && context.getSharedPreferences(
        "debug_identity", Context.MODE_PRIVATE).getBoolean("signed_out", false)

    internal fun setSignedOut(context: Context, value: Boolean) {
        check(BuildConfig.DEBUG)
        check(context.getSharedPreferences("debug_identity", Context.MODE_PRIVATE).edit().putBoolean("signed_out", value).commit())
    }

    fun createBackend(
        context: Context,
        explicitOptions: FirebaseOptions? = null,
        emulatorHost: String? = null,
        authEmulatorPort: Int = 9099,
        firestoreEmulatorPort: Int = 8080
    ): SocialBackend {
        if (explicitOptions == null && emulatorHost == null) {
            val clients = clients(context) ?: return UnconfiguredSocialBackend("Firebase Android configuration is missing.")
            return FirestoreSocialBackend(clients.auth, clients.firestore, allowAnonymousBootstrap = { !signedOut(context) })
        }
        val configStatus = status(context, explicitOptions)
        if (configStatus is FirebaseConfigStatus.MissingConfiguration) {
            return UnconfiguredSocialBackend(configStatus.reason)
        }
        val app = FirebaseApp.getInstance()
        val auth = FirebaseAuth.getInstance(app)
        val firestore = FirebaseFirestore.getInstance(app)
        if (!emulatorHost.isNullOrBlank()) {
            auth.useEmulator(emulatorHost, authEmulatorPort)
            firestore.useEmulator(emulatorHost, firestoreEmulatorPort)
        }
        return FirestoreSocialBackend(auth = auth, firestore = firestore)
    }
}
