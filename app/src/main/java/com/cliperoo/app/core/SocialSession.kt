package com.cliperoo.app.core

import com.cliperoo.app.data.SocialException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

data class SocialStatus(
    val signedIn: Boolean = false,
    val loading: Boolean = false,
    val error: String? = null,
    val code: String? = null,
    val preview: ConsentPreview? = null
)

/** Call from a main-thread coroutine. No live identity or invitation enters LocalStore. */
class SocialSession internal constructor(
    private val gateway: SocialGateway,
    private val local: StateFlow<LocalState>,
    private val publish: (LocalState) -> Unit
) {
    private val status = MutableStateFlow(SocialStatus())
    val state = status.asStateFlow()

    private suspend fun runAction(
        failure: String,
        needsAuth: Boolean = true,
        action: suspend ConsentGateway.() -> Unit
    ) {
        if (status.value.loading) return
        status.value = status.value.copy(loading = true, error = null)
        try {
            check(gateway.mode == Mode.LIVE && gateway is ConsentGateway)
            check(!needsAuth || status.value.signedIn)
            gateway.action()
        } catch (e: CancellationException) {
            throw e
        } catch (_: SocialException.NotConfigured) {
            status.value = status.value.copy(error = "Live social requires Firebase configuration. No demo exchange was made.")
        } catch (_: SocialException.NetworkUnavailable) {
            status.value = status.value.copy(error = "Network unavailable. Reconnect and try again.")
        } catch (_: Exception) {
            status.value = status.value.copy(error = failure)
        } finally {
            status.value = status.value.copy(loading = false)
        }
    }

    suspend fun signIn() {
        if (status.value.signedIn) return
        runAction("Live sign-in failed.", needsAuth = false) {
            val seed = local.value.profile
            val profile = withContext(Dispatchers.IO) { signIn(seed) }
            check(profile.id.isNotBlank() && profile.id != seed.id)
            publish(local.value.copy(profile = profile, archive = emptyList()))
            status.value = status.value.copy(signedIn = true)
        }
    }

    suspend fun saveProfile() = runAction("Profile save failed.") {
        val profile = local.value.profile
        withContext(Dispatchers.IO) { saveProfile(profile) }
    }

    suspend fun create() = runAction("Invitation creation failed.") {
        status.value = status.value.copy(code = null, preview = null)
        val profile = local.value.profile
        val invite = withContext(Dispatchers.IO) { createInvitation(profile) }
        check(invite.code.isNotBlank())
        status.value = status.value.copy(code = invite.code, preview = null)
    }

    suspend fun join(code: String) = runAction("Could not join this invitation.") {
        status.value = status.value.copy(code = null, preview = null)
        require(code.isNotBlank())
        val profile = local.value.profile
        withContext(Dispatchers.IO) { joinInvitation(code, profile) }
        status.value = status.value.copy(code = code, preview = null)
    }

    suspend fun refreshPreview() = runAction("Could not refresh the invitation.") {
        val code = checkNotNull(status.value.code)
        status.value = status.value.copy(preview = null)
        val result = withContext(Dispatchers.IO) { preview(code) }
        check(result.invitation.code == code && result.own.userId == local.value.profile.id)
        check(result.other?.userId != result.own.userId)
        status.value = status.value.copy(preview = result)
    }

    suspend fun confirm(shown: ConsentPreview) = runAction("Confirmation failed. Refresh the invitation.") {
        check(shown == status.value.preview && shown.other != null && !shown.ownConfirmed)
        check(shown.invitation.expiresAt > System.currentTimeMillis())
        status.value = status.value.copy(preview = null)
        withContext(Dispatchers.IO) { confirm(shown) }
    }

    suspend fun refreshArchive() = runAction("Archive refresh failed.") {
        val profile = local.value.profile
        val events = withContext(Dispatchers.IO) { loadArchive(profile) }
        check(events.all { it.own.userId == profile.id && it.other.userId != profile.id })
        check(events.distinctBy { it.id }.size == events.size)
        publish(local.value.copy(archive = events))
    }
}
