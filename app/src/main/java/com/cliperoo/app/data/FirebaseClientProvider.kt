package com.cliperoo.app.data

import android.content.Context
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

    fun createBackend(
        context: Context,
        explicitOptions: FirebaseOptions? = null,
        emulatorHost: String? = null,
        authEmulatorPort: Int = 9099,
        firestoreEmulatorPort: Int = 8080
    ): SocialBackend {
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
