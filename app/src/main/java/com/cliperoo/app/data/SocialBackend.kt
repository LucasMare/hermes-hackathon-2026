package com.cliperoo.app.data

import com.cliperoo.app.core.PaperSnapshot
import com.cliperoo.app.core.Profile
import kotlinx.coroutines.flow.Flow

data class StoredUserProfile(
    val uid: String,
    val profile: Profile,
    val createdAtMillis: Long,
    val updatedAtMillis: Long
)

data class InvitationRecord(
    val code: String,
    val creatorUid: String,
    val joinerUid: String?,
    val participantUids: List<String>,
    val status: InvitationStatus,
    val createdAtMillis: Long,
    val ttlSeconds: Int,
    val creatorSnapshot: PaperSnapshot,
    val joinerSnapshot: PaperSnapshot?,
    val creatorConfirmed: Boolean,
    val joinerConfirmed: Boolean,
    val completedAtMillis: Long?
) {
    val expiresAtMillis: Long
        get() = createdAtMillis + ttlSeconds * 1000L

    fun toInvitationState(): InvitationState = InvitationState(
        code = code,
        status = status,
        creatorUid = creatorUid,
        joinerUid = joinerUid,
        creatorSnapshot = creatorSnapshot.deepCopy(),
        joinerSnapshot = joinerSnapshot?.deepCopy(),
        creatorConfirmed = creatorConfirmed,
        joinerConfirmed = joinerConfirmed,
        createdAtMillis = createdAtMillis,
        expiresAtMillis = expiresAtMillis,
        completedAtMillis = completedAtMillis
    )
}

data class ClipEventRecord(
    val id: String,
    val invitationId: String,
    val participantUids: List<String>,
    val creatorSnapshot: PaperSnapshot,
    val joinerSnapshot: PaperSnapshot,
    val signatureIds: List<String>,
    val createdAtMillis: Long
)

object FirestorePaths {
    const val USERS = "users"
    const val CLIP_INVITATIONS = "clipInvitations"
    const val CLIP_EVENTS = "clipEvents"
}

object FirestoreFields {
    const val UID = "uid"
    const val NAME = "name"
    const val SIGNATURE = "signature"
    const val PAPER = "paper"
    const val STYLE = "style"
    const val STICKERS = "stickers"
    const val STICKER_ID = "id"
    const val STICKER_X = "x"
    const val STICKER_Y = "y"
    const val STICKER_ROTATION = "rotation"
    const val CREATED_AT = "createdAt"
    const val UPDATED_AT = "updatedAt"

    const val CODE = "code"
    const val CREATOR_UID = "creatorUid"
    const val JOINER_UID = "joinerUid"
    const val PARTICIPANT_UIDS = "participantUids"
    const val STATUS = "status"
    const val TTL_SECONDS = "ttlSeconds"
    const val CREATOR_SNAPSHOT = "creatorSnapshot"
    const val JOINER_SNAPSHOT = "joinerSnapshot"
    const val CREATOR_CONFIRMED = "creatorConfirmed"
    const val JOINER_CONFIRMED = "joinerConfirmed"
    const val COMPLETED_AT = "completedAt"

    const val SNAP_USER_ID = "userId"

    const val ID = "id"
    const val INVITATION_ID = "invitationId"
    const val SIGNATURE_IDS = "signatureIds"
}

/**
 * Abstraction over Firebase Auth + Cloud Firestore operations so that social
 * protocol logic, state transitions, and edge cases can be thoroughly tested
 * on the JVM as well as against real Firestore / Emulator Suite.
 */
interface SocialBackend {
    suspend fun currentUid(): String?
    suspend fun ensureSignedIn(): String
    suspend fun fetchUserProfile(uid: String): StoredUserProfile?
    suspend fun upsertUserProfile(uid: String, profile: Profile): StoredUserProfile
    suspend fun createInvitation(
        code: String,
        creatorUid: String,
        creatorSnapshot: PaperSnapshot,
        ttlSeconds: Int
    ): InvitationRecord

    suspend fun getInvitation(code: String): InvitationRecord?
    fun observeInvitation(code: String): Flow<InvitationRecord?>
    suspend fun joinInvitation(
        code: String,
        joinerUid: String,
        joinerSnapshot: PaperSnapshot
    ): InvitationRecord

    suspend fun confirmConsent(
        code: String,
        actorUid: String,
        expectedOwn: PaperSnapshot,
        expectedOther: PaperSnapshot
    ): InvitationRecord

    suspend fun cancelInvitation(code: String, actorUid: String): InvitationRecord
    suspend fun queryArchiveEvents(uid: String): List<ClipEventRecord>
    suspend fun deleteAccountData(uid: String)
}
