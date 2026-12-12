package com.cliperoo.app.data

import com.cliperoo.app.core.PaperSnapshot
import com.cliperoo.app.core.Profile
import com.cliperoo.app.core.StickerGift
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import java.util.UUID

class InMemoryFirebaseStore(var nowMillis: Long = System.currentTimeMillis()) {
    var offline: Boolean = false
    val users = linkedMapOf<String, StoredUserProfile>()
    val invitations = linkedMapOf<String, InvitationRecord>()
    val events = linkedMapOf<String, ClipEventRecord>()
    val invitationFlows = linkedMapOf<String, MutableStateFlow<InvitationRecord?>>()

    fun flowFor(code: String): MutableStateFlow<InvitationRecord?> =
        invitationFlows.getOrPut(code) { MutableStateFlow(invitations[code]) }

    fun publishInvitation(record: InvitationRecord) {
        invitations[record.code] = record
        flowFor(record.code).value = record
    }

    fun requireOnline() {
        if (offline) {
            throw SocialException.NetworkUnavailable("Simulated offline network failure.")
        }
    }
}

class InMemorySocialBackend(
    private val store: InMemoryFirebaseStore,
    private var signedInUid: String? = null
) : SocialBackend {

    fun signOutForTest() {
        signedInUid = null
    }

    fun switchToForTest(uid: String) {
        signedInUid = uid
    }

    override suspend fun currentUid(): String? = signedInUid

    override suspend fun ensureSignedIn(): String {
        signedInUid?.let { return it }
        store.requireOnline()
        val newUid = "anon-${UUID.randomUUID()}"
        signedInUid = newUid
        return newUid
    }

    override suspend fun fetchUserProfile(uid: String): StoredUserProfile? {
        store.requireOnline()
        if (signedInUid != uid) throw SocialException.PermissionDenied("Cannot read another user's profile.")
        return store.users[uid]?.let {
            it.copy(profile = it.profile.copy(paper = it.profile.paper.deepCopy()))
        }
    }

    override suspend fun upsertUserProfile(uid: String, profile: Profile): StoredUserProfile {
        store.requireOnline()
        if (signedInUid != uid) throw SocialException.PermissionDenied("Cannot write another user's profile.")
        val existing = store.users[uid]
        val now = store.nowMillis
        val stored = StoredUserProfile(
            uid = uid,
            profile = profile.copy(id = uid, paper = profile.paper.deepCopy()),
            createdAtMillis = existing?.createdAtMillis ?: now,
            updatedAtMillis = now
        )
        store.users[uid] = stored
        return stored
    }

    override suspend fun createInvitation(
        code: String,
        creatorUid: String,
        creatorSnapshot: PaperSnapshot,
        ttlSeconds: Int
    ): InvitationRecord {
        store.requireOnline()
        if (signedInUid != creatorUid) throw SocialException.PermissionDenied("Creator UID mismatch.")
        if (store.invitations.containsKey(code)) {
            throw SocialException.SyncFailed("Invitation code collision.")
        }
        val record = InvitationRecord(
            code = code,
            creatorUid = creatorUid,
            joinerUid = null,
            participantUids = listOf(creatorUid),
            status = InvitationStatus.OPEN,
            createdAtMillis = store.nowMillis,
            ttlSeconds = ttlSeconds,
            creatorSnapshot = creatorSnapshot.deepCopy(),
            joinerSnapshot = null,
            creatorConfirmed = false,
            joinerConfirmed = false,
            completedAtMillis = null
        )
        store.publishInvitation(record)
        return record
    }

    override suspend fun getInvitation(code: String): InvitationRecord? {
        store.requireOnline()
        val uid = signedInUid ?: throw SocialException.NotAuthenticated("Authentication required.")
        val record = store.invitations[code] ?: return null
        val canRead = (uid in record.participantUids) ||
            (record.status == InvitationStatus.OPEN && store.nowMillis < record.expiresAtMillis)
        if (!canRead) {
            throw SocialException.PermissionDenied("Not authorized to read invitation.")
        }
        return record
    }

    override fun observeInvitation(code: String): Flow<InvitationRecord?> =
        store.flowFor(code).map { record ->
            val uid = signedInUid
            if (record == null || uid == null) return@map null
            val canRead = (uid in record.participantUids) ||
                (record.status == InvitationStatus.OPEN && store.nowMillis < record.expiresAtMillis)
            if (!canRead) throw SocialException.PermissionDenied("Not authorized to observe invitation.")
            record
        }

    override suspend fun joinInvitation(
        code: String,
        joinerUid: String,
        joinerSnapshot: PaperSnapshot
    ): InvitationRecord {
        store.requireOnline()
        if (signedInUid != joinerUid) throw SocialException.PermissionDenied("Joiner UID mismatch.")
        val current = store.invitations[code]
            ?: throw SocialException.InvitationNotFound("Invitation not found.")
        if (current.creatorUid == joinerUid) {
            throw SocialException.SelfClipNotAllowed("Cannot CLIP with yourself.")
        }
        return when (current.status) {
            InvitationStatus.CANCELLED -> throw SocialException.InvitationCancelled("Invitation cancelled.")
            InvitationStatus.COMPLETED -> throw SocialException.InvitationAlreadyCompleted("Invitation completed.")
            InvitationStatus.JOINED -> {
                if (current.joinerUid == joinerUid) current
                else throw SocialException.InvitationAlreadyClaimed("Already claimed by another participant.")
            }
            InvitationStatus.OPEN -> {
                if (store.nowMillis >= current.expiresAtMillis) {
                    throw SocialException.InvitationExpired("Invitation expired.")
                }
                val updated = current.copy(
                    joinerUid = joinerUid,
                    participantUids = listOf(current.creatorUid, joinerUid),
                    joinerSnapshot = joinerSnapshot.deepCopy(),
                    status = InvitationStatus.JOINED
                )
                store.publishInvitation(updated)
                updated
            }
        }
    }

    override suspend fun updateOffer(
        code: String, actorUid: String, expectedOwn: PaperSnapshot, gift: StickerGift?
    ): InvitationRecord {
        store.requireOnline()
        if (signedInUid != actorUid) throw SocialException.PermissionDenied("Actor UID mismatch.")
        val current = store.invitations[code] ?: throw SocialException.InvitationNotFound("Invitation not found.")
        return current.withOffer(actorUid, expectedOwn, gift, store.nowMillis).also(store::publishInvitation)
    }

    override suspend fun confirmConsent(
        code: String,
        actorUid: String,
        expectedOwn: PaperSnapshot,
        expectedOther: PaperSnapshot
    ): InvitationRecord {
        store.requireOnline()
        if (signedInUid != actorUid) throw SocialException.PermissionDenied("Actor UID mismatch.")
        val current = store.invitations[code]
            ?: throw SocialException.InvitationNotFound("Invitation not found.")
        if (actorUid !in current.participantUids) {
            throw SocialException.PermissionDenied("Not a participant.")
        }
        val isCreator = actorUid == current.creatorUid
        return when (current.status) {
            InvitationStatus.CANCELLED -> throw SocialException.InvitationCancelled("Invitation cancelled.")
            InvitationStatus.OPEN -> throw SocialException.SyncFailed("Waiting for partner to join.")
            InvitationStatus.COMPLETED -> {
                val joinerSnap = current.joinerSnapshot ?: error("Missing joiner snapshot")
                val actualOwn = if (isCreator) current.creatorSnapshot else joinerSnap
                val actualOther = if (isCreator) joinerSnap else current.creatorSnapshot
                if (actualOwn.normalizedForComparison() != expectedOwn.normalizedForComparison() ||
                    actualOther.normalizedForComparison() != expectedOther.normalizedForComparison()
                ) {
                    throw SocialException.SnapshotMismatch("Completed snapshots do not match preview.")
                }
                current
            }
            InvitationStatus.JOINED -> {
                if (store.nowMillis >= current.expiresAtMillis) {
                    throw SocialException.InvitationExpired("Invitation expired.")
                }
                val joinerSnap = current.joinerSnapshot ?: error("Missing joiner snapshot")
                val actualOwn = if (isCreator) current.creatorSnapshot else joinerSnap
                val actualOther = if (isCreator) joinerSnap else current.creatorSnapshot
                if (actualOwn.normalizedForComparison() != expectedOwn.normalizedForComparison() ||
                    actualOther.normalizedForComparison() != expectedOther.normalizedForComparison()
                ) {
                    throw SocialException.SnapshotMismatch("Preview snapshots do not match invitation.")
                }

                val alreadyConfirmed = if (isCreator) current.creatorConfirmed else current.joinerConfirmed
                if (alreadyConfirmed) return current

                val otherConfirmed = if (isCreator) current.joinerConfirmed else current.creatorConfirmed
                if (!otherConfirmed) {
                    val updated = current.copy(
                        creatorConfirmed = if (isCreator) true else current.creatorConfirmed,
                        joinerConfirmed = if (!isCreator) true else current.joinerConfirmed
                    )
                    store.publishInvitation(updated)
                    updated
                } else {
                    val now = store.nowMillis
                    val completed = current.copy(
                        creatorConfirmed = true,
                        joinerConfirmed = true,
                        status = InvitationStatus.COMPLETED,
                        completedAtMillis = now
                    )
                    val event = ClipEventRecord(
                        id = code,
                        invitationId = code,
                        participantUids = current.participantUids,
                        creatorSnapshot = current.creatorSnapshot.deepCopy(),
                        joinerSnapshot = joinerSnap.deepCopy(),
                        signatureIds = listOf(current.creatorSnapshot.signature, joinerSnap.signature),
                        createdAtMillis = now
                    )
                    store.events[code] = event
                    store.publishInvitation(completed)
                    completed
                }
            }
        }
    }

    override suspend fun cancelInvitation(code: String, actorUid: String, onlyOpen: Boolean): InvitationRecord {
        store.requireOnline()
        if (signedInUid != actorUid) throw SocialException.PermissionDenied("Actor UID mismatch.")
        val current = store.invitations[code]
            ?: throw SocialException.InvitationNotFound("Invitation not found.")
        if (actorUid !in current.participantUids) {
            throw SocialException.PermissionDenied("Not a participant.")
        }
        if (onlyOpen && current.status != InvitationStatus.OPEN) return current
        return when (current.status) {
            InvitationStatus.COMPLETED -> throw SocialException.InvitationAlreadyCompleted("Cannot cancel completed CLIP.")
            InvitationStatus.CANCELLED -> current
            InvitationStatus.OPEN, InvitationStatus.JOINED -> {
                val cancelled = current.copy(status = InvitationStatus.CANCELLED)
                store.publishInvitation(cancelled)
                cancelled
            }
        }
    }

    override suspend fun queryArchiveEvents(uid: String): List<ClipEventRecord> {
        store.requireOnline()
        if (signedInUid != uid) throw SocialException.PermissionDenied("Cannot query another user's archive.")
        return store.events.values
            .filter { uid in it.participantUids }
            .sortedByDescending { it.createdAtMillis }
    }

    override suspend fun deleteAccountData(uid: String) {
        store.requireOnline()
        if (signedInUid != uid) throw SocialException.PermissionDenied("Cannot delete another user.")
        store.users.remove(uid)
        signedInUid = null
    }
}
