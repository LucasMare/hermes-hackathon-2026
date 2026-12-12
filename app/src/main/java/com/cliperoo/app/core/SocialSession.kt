package com.cliperoo.app.core

import com.cliperoo.app.data.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SocialStatus(
    val profileId: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val code: String? = null,
    val preview: ConsentPreview? = null,
    val completed: Boolean = false,
    val syncing: Boolean = false,
    val archiveLoading: Boolean = false,
    val archiveError: String? = null
) {
    val signedIn: Boolean get() = profileId != null
}

/** Call from a main-thread coroutine. No live identity or invitation enters LocalStore. */
class SocialSession internal constructor(
    private val gateway: SocialGateway,
    private val local: StateFlow<LocalState>,
    private val paperAppearance: () -> PaperAppearance?,
    private val publish: (LocalState) -> Unit
) {
    private val status = MutableStateFlow(SocialStatus())
    val state = status.asStateFlow()

    private var archiveRequest: Any? = null

    private val cancellation = MutableStateFlow<String?>(null)
    val invitationCancellation = cancellation.asStateFlow()

    fun consumeInvitationCancellation(code: String): Boolean = cancellation.compareAndSet(code, null)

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
        } catch (error: Exception) {
            status.value = status.value.copy(error = firebaseDiagnostic(error) ?: failure)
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
            status.value = status.value.copy(profileId = profile.id)
        }
    }

    suspend fun saveProfile(edited: Profile? = null): Boolean {
        var saved = false
        runAction("Profile save failed.") {
            val profile = edited?.copy(name = edited.name.trim()) ?: local.value.profile
            check(profile.id == local.value.profile.id)
            withContext(Dispatchers.IO) { saveProfile(profile) }
            if (edited != null) publish(local.value.copy(profile = profile))
            saved = true
        }
        return saved
    }

    /** Serialize credential changes with social writes and detach the old observer before switching. */
    internal suspend fun replaceIdentity(name: String, currentUid: () -> String?, change: suspend () -> String?) =
        runAction("Account change failed.", needsAuth = false) {
            check(com.cliperoo.app.BuildConfig.DEBUG)
            val previous = local.value
            val previousUid = currentUid()
            val old = status.value
            val active = old.code?.takeUnless { old.completed }
            if (active != null) {
                val live = this as ObservableConsentGateway
                withContext(Dispatchers.IO) { live.cancelInvitation(active, previous.profile) }
            }
            cancellation.value = null
            archiveRequest = null
            status.value = SocialStatus(loading = true)
            publish(local.value.copy(profile = Profile(), archive = emptyList(), wellbeing = WellbeingState(available = false)))
            try {
                withContext(kotlinx.coroutines.NonCancellable) {
                    val uid = change()
                    check(uid == currentUid())
                    if (uid != null) {
                        val fresh = withContext(Dispatchers.IO) { signIn(Profile(name = name)) }
                        check(fresh.id == uid)
                        publish(local.value.copy(profile = fresh))
                        status.value = status.value.copy(profileId = fresh.id)
                        publishArchive(fresh, withContext(Dispatchers.IO) { loadArchive(fresh) })
                    }
                }
            } catch (error: Exception) {
                if (previousUid != null && previousUid == currentUid() && previous.profile.id == previousUid) {
                    publish(local.value.copy(profile = previous.profile, archive = previous.archive, wellbeing = previous.wellbeing))
                    status.value = status.value.copy(profileId = previous.profile.id)
                }
                throw error
            }
        }

    internal suspend fun writeInspectorProfile(profile: Profile) = runAction("Profile save failed.") {
        check(com.cliperoo.app.BuildConfig.DEBUG)
        check(profile.id == local.value.profile.id)
        withContext(Dispatchers.IO) { saveProfile(profile) }
        publish(local.value.copy(profile = profile))
    }

    internal suspend fun reloadInspectorProfile() = runAction("Profile refresh failed.") {
        check(com.cliperoo.app.BuildConfig.DEBUG)
        val current = local.value.profile
        val remote = withContext(Dispatchers.IO) { signIn(current) }
        check(remote.id == current.id)
        publish(local.value.copy(profile = remote))
    }

    internal fun clearStaleInvitation() {
        check(com.cliperoo.app.BuildConfig.DEBUG)
        if (!status.value.loading) status.value = status.value.copy(code = null, preview = null, completed = false, syncing = false, error = null)
    }

    suspend fun create(offer: ClipStickerOffer? = null) = runAction("Invitation creation failed.") {
        cancellation.value = null
        status.value = status.value.copy(code = null, preview = null, completed = false, syncing = false)
        val current = local.value
        val appearance = paperAppearance()
        val invite = withContext(Dispatchers.IO) {
            createInvitation(current.profile, PaperFinish.from(current.wellbeing), offer, appearance)
        }
        check(invite.code.isNotBlank())
        status.value = status.value.copy(code = invite.code, preview = null)
    }

    suspend fun join(code: String, offer: ClipStickerOffer? = null) = runAction("Could not join this invitation.") {
        cancellation.value = null
        status.value = status.value.copy(code = null, preview = null, completed = false, syncing = false)
        require(code.isNotBlank())
        val current = local.value
        val appearance = paperAppearance()
        withContext(Dispatchers.IO) {
            joinInvitation(code, current.profile, PaperFinish.from(current.wellbeing), offer, appearance)
        }
        status.value = status.value.copy(code = code, preview = null)
    }

    fun leaveCompleted() {
        if (status.value.completed) status.value = status.value.copy(code = null, preview = null, completed = false, syncing = false, error = null)
    }

    suspend fun cancel(notify: Boolean = true, onlyOpen: Boolean = false) = runAction("Could not cancel this invitation.") {
        val code = checkNotNull(status.value.code)
        val live = this as ObservableConsentGateway
        val profile = local.value.profile
        val result = withContext(Dispatchers.IO) { live.cancelInvitation(code, profile, onlyOpen) }
        if (result.status == InvitationStatus.CANCELLED && state.value.code == code) {
            if (notify) endCancelledInvite(code) else endInvite(null)
        }
    }

    private fun endCancelledInvite(code: String) {
        if (status.value.code != code) return
        endInvite(null)
        cancellation.value = code
    }

    private fun endInvite(reason: String?) {
        status.value = status.value.copy(code = null, preview = null, syncing = false,
            completed = false, error = reason)
    }

    /** One collector owned by the started app shell, independent of the current tab. */
    suspend fun observe(code: String) {
        val live = gateway as? ObservableConsentGateway ?: return
        val uid = local.value.profile.id
        val normalized = ClipQrCodec.parseCode(code)
        var retry = 1000L
        var deadline = state.value.preview?.invitation?.expiresAt
        while (state.value.code == code && !state.value.completed) {
            try {
                var terminal = false
                coroutineScope {
                    val stream = live.observeInvitation(code).distinctUntilChanged().produceIn(this)
                    try {
                        while (!terminal && state.value.code == code) {
                            val remaining = deadline?.minus(System.currentTimeMillis())
                            val result = if (remaining == null) stream.receiveCatching() else
                                withTimeoutOrNull(remaining.coerceAtLeast(1L)) { stream.receiveCatching() }
                            if (state.value.code != code) break
                            if (result == null) {
                                endInvite("Invitation expired.")
                                terminal = true
                                break
                            }
                            if (result.isClosed) {
                                result.exceptionOrNull()?.let { throw it }
                                break
                            }
                            val update = result.getOrThrow()
                            if (update == null) {
                                status.value = status.value.copy(syncing = true)
                                continue
                            }
                            check(update.code == normalized)
                            deadline = update.expiresAtMillis
                            terminal = applyUpdate(code, uid, update)
                            retry = 1000L
                        }
                    } finally {
                        stream.cancel()
                    }
                }
                if (terminal) return
            } catch (e: CancellationException) {
                throw e
            } catch (_: SocialException.PermissionDenied) {
                if (state.value.code == code) endInvite("This invitation is no longer accessible.")
                return
            } catch (_: SocialException.InvitationNotFound) {
                if (state.value.code == code) endInvite("Invitation no longer available.")
                return
            } catch (_: Exception) {
                if (state.value.code != code) return
                status.value = status.value.copy(syncing = true)
            }
            delay(retry)
            retry = (retry * 2).coerceAtMost(30000L)
        }
    }

    private suspend fun applyUpdate(code: String, uid: String, update: InvitationState): Boolean {
        if (state.value.code != code || local.value.profile.id != uid) return true
        val own = checkNotNull(update.ownSnapshot(uid))
        val other = update.otherSnapshot(uid)
        check(other?.userId != uid)
        if (update.status == InvitationStatus.CANCELLED || update.isExpired()) {
            if (update.status == InvitationStatus.CANCELLED) endCancelledInvite(code)
            else endInvite("Invitation expired.")
            return true
        }
        val preview = ConsentPreview(ClipInvitation(code, update.expiresAtMillis),
            own, other, update.hasConfirmed(uid), update.otherConfirmed(uid))
        val done = update.status == InvitationStatus.COMPLETED
        if (done) {
            check(preview.ownConfirmed && preview.otherConfirmed && update.completedAtMillis != null)
            val expected = checkNotNull(update.toClipEventFor(uid))
            val profile = local.value.profile
            val events = withContext(Dispatchers.IO) { gateway.loadArchive(profile) }
            if (state.value.code != code) return true
            check(events.single { it.id == expected.id } == expected)
            archiveRequest = null
            status.value = status.value.copy(archiveLoading = false, archiveError = null)
            publishArchive(profile, events)
        }
        status.value = status.value.copy(preview = preview, completed = done,
            syncing = false, error = null)
        return done
    }

    suspend fun refreshPreview() = runAction("Could not refresh the invitation.") {
        val code = checkNotNull(status.value.code)
        status.value = status.value.copy(preview = null)
        val result = withContext(Dispatchers.IO) { preview(code) }
        check(result.invitation.code == code && result.own.userId == local.value.profile.id)
        check(result.other?.userId != result.own.userId)
        if (state.value.code == code && !state.value.completed) status.value = status.value.copy(preview = result)
    }

    suspend fun updateOffer(shown: ConsentPreview, gift: StickerGift?) = runAction("Could not change the offer.") {
        check(shown == state.value.preview && shown.other != null && !state.value.completed)
        if (shown.own.gift == gift) return@runAction
        val live = this as ObservableConsentGateway
        status.value = status.value.copy(syncing = true)
        try {
            withContext(Dispatchers.IO) { live.updateOffer(shown, gift) }
        } catch (error: Exception) {
            status.value = status.value.copy(syncing = false)
            throw error
        }
        // The server listener supplies the authoritative updated pair and clears syncing.
    }

    suspend fun confirm(shown: ConsentPreview) = runAction("Confirmation failed. Refresh the invitation.") {
        check(shown == status.value.preview && shown.other != null && !shown.ownConfirmed)
        check(shown.invitation.expiresAt > System.currentTimeMillis())
        status.value = status.value.copy(preview = null)
        try {
            withContext(Dispatchers.IO) { confirm(shown) }
        } catch (error: Exception) {
            if (state.value.code == shown.invitation.code && state.value.preview == null)
                status.value = status.value.copy(preview = shown)
            throw error
        }
    }

    suspend fun refreshArchive() {
        val profile = local.value.profile
        if (status.value.profileId != profile.id || archiveRequest != null) return
        val request = Any()
        archiveRequest = request
        status.value = status.value.copy(archiveLoading = true, archiveError = null)
        fun active() = archiveRequest === request && status.value.profileId == profile.id &&
            local.value.profile.id == profile.id
        try {
            val events = withContext(Dispatchers.IO) { gateway.loadArchive(profile) }
            if (active()) publishArchive(profile, events)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (active()) status.value = status.value.copy(archiveError =
                if (error is SocialException.NetworkUnavailable) "Network unavailable. Reconnect and try again."
                else firebaseDiagnostic(error) ?: "Archive refresh failed.")
        } finally {
            if (active()) {
                archiveRequest = null
                status.value = status.value.copy(archiveLoading = false)
            }
        }
    }

    private fun publishArchive(profile: Profile, events: List<ClipEvent>) {
        check(events.all { it.own.userId == profile.id && it.other.userId != profile.id })
        check(events.distinctBy { it.id }.size == events.size)
        publish(local.value.copy(archive = events))
    }
}
