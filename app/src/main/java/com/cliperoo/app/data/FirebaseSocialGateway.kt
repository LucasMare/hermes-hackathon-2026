package com.cliperoo.app.data

import android.content.Context
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.Profile
import com.cliperoo.app.core.SocialGateway
import com.cliperoo.app.core.snapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

/**
 * Live [SocialGateway] backed by Firebase Anonymous Auth and Cloud Firestore.
 *
 * - Keeps live Firebase UID identity strictly separate from local demo UUIDs.
 * - Never fabricates mock/demo data or silently falls back to DemoSocial on error.
 * - Never stores or transmits behavioral strain, selected apps, or raw screen time.
 */
class FirebaseSocialGateway(
    private val backend: SocialBackend,
    private val random: SecureRandom = SecureRandom(),
    private val inviteTtlSeconds: Int = SocialConstants.INVITE_TTL_SECONDS
) : SocialGateway {

    init {
        require(inviteTtlSeconds in SocialConstants.MIN_INVITE_TTL_SECONDS..SocialConstants.MAX_INVITE_TTL_SECONDS) {
            "inviteTtlSeconds must be within ${SocialConstants.MIN_INVITE_TTL_SECONDS}..${SocialConstants.MAX_INVITE_TTL_SECONDS}"
        }
    }

    override val mode: Mode = Mode.LIVE

    /**
     * Signs into Firebase Anonymous Auth (reusing the persisted signed-in UID if present),
     * then loads the existing cloud `users/{uid}` profile or initializes it once from [local].
     */
    override suspend fun signIn(local: Profile): Profile {
        val uid = backend.ensureSignedIn()
        val existing = backend.fetchUserProfile(uid)
        if (existing != null) {
            return existing.profile.copy(id = uid)
        }
        val initial = local.toSanitizedInitialProfile(uid)
        return backend.upsertUserProfile(uid, initial).profile.copy(id = uid)
    }

    /**
     * Persists live Paper and signature customization to `users/{uid}`.
     * Does not modify any previously archived immutable [ClipEvent] snapshots.
     */
    override suspend fun saveProfile(profile: Profile) {
        val uid = requireAuthenticatedUid(profile)
        val validated = profile.toValidatedCloudProfile(uid)
        backend.upsertUserProfile(uid, validated)
    }

    /**
     * Creates a short-lived non-enumerable Let's CLIP invitation with the creator's
     * frozen Paper snapshot.
     */
    override suspend fun createInvitation(profile: Profile): ClipInvitation {
        val uid = requireAuthenticatedUid(profile)
        val validated = profile.toValidatedCloudProfile(uid)
        val code = ClipQrCodec.generateInviteCode(random)
        val record = backend.createInvitation(
            code = code,
            creatorUid = uid,
            creatorSnapshot = validated.snapshot(),
            ttlSeconds = inviteTtlSeconds
        )
        return ClipInvitation(code = record.code, expiresAt = record.expiresAtMillis)
    }

    /**
     * Claims an open invitation as the distinct second participant and freezes the joiner's
     * Paper snapshot for mutual consent preview.
     */
    override suspend fun joinInvitation(code: String, profile: Profile) {
        val uid = requireAuthenticatedUid(profile)
        val normalizedCode = ClipQrCodec.parseCode(code)
        val validated = profile.toValidatedCloudProfile(uid)
        backend.joinInvitation(
            code = normalizedCode,
            joinerUid = uid,
            joinerSnapshot = validated.snapshot()
        )
    }

    /**
     * Records this participant's explicit consent to the frozen snapshots on [code].
     * When the second participant confirms, atomically completes the invitation and creates
     * the shared immutable `clipEvents/{code}` archive record.
     */
    override suspend fun confirmInvitation(code: String, profile: Profile) {
        val uid = requireAuthenticatedUid(profile)
        val normalizedCode = ClipQrCodec.parseCode(code)
        val validated = profile.toValidatedCloudProfile(uid)
        backend.confirmInvitation(
            code = normalizedCode,
            actorUid = uid,
            expectedSnapshot = validated.snapshot()
        )
    }

    /**
     * Loads all immutable CLIP memories for the authenticated participant in viewer-relative order
     * (`own` = caller's frozen snapshot, `other` = partner's frozen snapshot), newest first.
     */
    override suspend fun loadArchive(profile: Profile): List<ClipEvent> {
        val uid = requireAuthenticatedUid(profile)
        val events = backend.queryArchiveEvents(uid)
        return events.mapNotNull { record -> toViewerRelativeEvent(record, uid) }
    }

    override suspend fun simulateClip(profile: Profile): ClipEvent {
        throw UnsupportedOperationException(
            "simulateClip is DEMO only. Live social exchanges require two authenticated participants."
        )
    }

    /**
     * Observes live invitation state (joined partner preview, both confirmations, completion, cancellation)
     * so UI can present the exact frozen snapshot consent screen in real time.
     */
    fun observeInvitation(code: String): Flow<InvitationState?> {
        val normalizedCode = ClipQrCodec.parseCode(code)
        return backend.observeInvitation(normalizedCode).map { it?.toInvitationState() }
    }

    suspend fun getInvitationState(code: String): InvitationState? {
        val normalizedCode = ClipQrCodec.parseCode(code)
        return backend.getInvitation(normalizedCode)?.toInvitationState()
    }

    suspend fun cancelInvitation(code: String, profile: Profile): InvitationState {
        val uid = requireAuthenticatedUid(profile)
        val normalizedCode = ClipQrCodec.parseCode(code)
        return backend.cancelInvitation(normalizedCode, uid).toInvitationState()
    }

    suspend fun loadReceivedStickers(profile: Profile): Set<String> =
        receivedStickersFromArchive(loadArchive(profile))

    suspend fun deleteAccount(profile: Profile) {
        val uid = requireAuthenticatedUid(profile)
        backend.deleteAccountData(uid)
    }

    fun qrPayloadFor(invitation: ClipInvitation): String = ClipQrCodec.encodePayload(invitation)

    fun manualCodeFor(invitation: ClipInvitation): String = ClipQrCodec.formatManualCode(invitation.code)

    private suspend fun requireAuthenticatedUid(profile: Profile): String {
        val uid = backend.currentUid()
            ?: throw SocialException.NotAuthenticated("Sign in anonymously before performing live social actions.")
        if (profile.id != uid) {
            throw SocialException.IdentityMismatch(
                "Live profile identity (${profile.id}) does not match authenticated user ($uid)."
            )
        }
        return uid
    }

    private fun toViewerRelativeEvent(record: ClipEventRecord, viewerUid: String): ClipEvent? {
        return when (viewerUid) {
            record.creatorSnapshot.userId -> ClipEvent(
                id = record.id,
                createdAt = record.createdAtMillis,
                own = record.creatorSnapshot.deepCopy(),
                other = record.joinerSnapshot.deepCopy()
            )
            record.joinerSnapshot.userId -> ClipEvent(
                id = record.id,
                createdAt = record.createdAtMillis,
                own = record.joinerSnapshot.deepCopy(),
                other = record.creatorSnapshot.deepCopy()
            )
            else -> null
        }
    }

    companion object {
        fun create(context: Context): FirebaseSocialGateway =
            FirebaseSocialGateway(FirebaseClientProvider.createBackend(context))
    }
}
