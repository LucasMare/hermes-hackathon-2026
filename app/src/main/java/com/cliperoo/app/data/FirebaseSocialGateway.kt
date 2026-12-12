package com.cliperoo.app.data

import com.cliperoo.app.core.ClipStickerOffer
import com.cliperoo.app.core.StickerGift
import com.cliperoo.app.core.exchangeSnapshot
import com.cliperoo.app.core.PaperAppearance
import com.cliperoo.app.core.PaperFinish
import android.content.Context
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.ClipInvitation
import com.cliperoo.app.core.ConsentGateway
import com.cliperoo.app.core.ConsentPreview
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.Profile
import com.cliperoo.app.core.snapshot
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.security.SecureRandom

/**
 * Live [ConsentGateway] backed by Firebase Anonymous Auth and Cloud Firestore.
 *
 * - Keeps live Firebase UID identity strictly separate from local demo UUIDs.
 * - Binds mutual consent to both frozen displayed Paper snapshots via [preview] and [confirm].
 * - Never fabricates mock/demo data or silently falls back to DemoSocial on error.
 * - Never stores or transmits behavioral strain, selected apps, or raw screen time.
 */
interface ObservableConsentGateway : ConsentGateway {
    fun observeInvitation(code: String): Flow<InvitationState?>
    suspend fun updateOffer(preview: ConsentPreview, gift: StickerGift?): InvitationState
    suspend fun cancelInvitation(code: String, profile: Profile, onlyOpen: Boolean = false): InvitationState
}

class FirebaseSocialGateway(
    private val backend: SocialBackend,
    private val random: SecureRandom = SecureRandom(),
    private val inviteTtlSeconds: Int = SocialConstants.INVITE_TTL_SECONDS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val receivedCache: ((String, List<ClipEvent>) -> Unit)? = null
) : ObservableConsentGateway {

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
    override suspend fun createInvitation(profile: Profile, finish: PaperFinish?, offer: ClipStickerOffer?, appearance: PaperAppearance?): ClipInvitation {
        val uid = requireAuthenticatedUid(profile)
        val validated = profile.toValidatedCloudProfile(uid)
        val code = ClipQrCodec.generateInviteCode(random)
        val record = backend.createInvitation(
            code = code,
            creatorUid = uid,
            creatorSnapshot = (offer?.let { validated.exchangeSnapshot(finish, it) } ?: validated.snapshot(finish)).copy(appearance = appearance),
            ttlSeconds = inviteTtlSeconds
        )
        return ClipInvitation(code = record.code, expiresAt = record.expiresAtMillis)
    }

    /**
     * Claims an open invitation as the distinct second participant and freezes the joiner's
     * Paper snapshot for mutual consent preview.
     */
    override suspend fun joinInvitation(code: String, profile: Profile, finish: PaperFinish?, offer: ClipStickerOffer?, appearance: PaperAppearance?) {
        val uid = requireAuthenticatedUid(profile)
        val normalizedCode = ClipQrCodec.parseCode(code)
        val validated = profile.toValidatedCloudProfile(uid)
        backend.joinInvitation(
            code = normalizedCode,
            joinerUid = uid,
            joinerSnapshot = (offer?.let { validated.exchangeSnapshot(finish, it) } ?: validated.snapshot(finish)).copy(appearance = appearance)
        )
    }

    /**
     * Returns the viewer-relative frozen [ConsentPreview] for an invitation that the
     * authenticated user created or joined. Null `other` means waiting for the second user.
     */
    override suspend fun preview(code: String): ConsentPreview {
        val uid = requireSignedInUid()
        val normalizedCode = ClipQrCodec.parseCode(code)
        val record = backend.getInvitation(normalizedCode)
            ?: throw SocialException.InvitationNotFound("Invitation not found.")
        return toConsentPreview(
            record = record,
            viewerUid = uid,
            // Preserve non-URI caller code string so SocialSession.refreshPreview() matches exact code.
            displayedCode = if (code.contains("://")) record.code else code
        )
    }

    /**
     * Atomically verifies both displayed snapshots in [preview], participant identity,
     * and invitation expiry on the server before recording this user's consent (and
     * creating `clipEvents/{code}` when both users have confirmed).
     */
    override suspend fun confirm(preview: ConsentPreview) {
        val uid = requireSignedInUid()
        if (preview.own.userId != uid) {
            throw SocialException.IdentityMismatch(
                "Preview own userId (${preview.own.userId}) does not match signed-in user ($uid)."
            )
        }
        val other = preview.other
            ?: throw SocialException.SyncFailed("Cannot confirm before another participant joins.")
        if (other.userId == uid) {
            throw SocialException.SelfClipNotAllowed("Cannot confirm a self-CLIP preview.")
        }
        if (preview.ownConfirmed) {
            throw SocialException.SyncFailed("You have already confirmed this invitation.")
        }
        if (preview.invitation.expiresAt <= clock()) {
            throw SocialException.InvitationExpired("This invitation has expired.")
        }

        val normalizedCode = ClipQrCodec.parseCode(preview.invitation.code)
        backend.confirmConsent(
            code = normalizedCode,
            actorUid = uid,
            expectedOwn = preview.own,
            expectedOther = other
        )
    }

    /**
     * Rejected in LIVE mode because [confirmInvitation] cannot bind the other participant's
     * displayed snapshot. Use [ConsentGateway.preview] and [ConsentGateway.confirm] instead.
     */
    override suspend fun confirmInvitation(code: String, profile: Profile) {
        throw UnsupportedOperationException(
            "confirmInvitation(code, profile) cannot bind both displayed snapshots. Use ConsentGateway.preview(code) and ConsentGateway.confirm(preview)."
        )
    }

    /**
     * Loads all immutable CLIP memories for the authenticated participant in viewer-relative order
     * (`own` = caller's frozen snapshot, `other` = partner's frozen snapshot), newest first.
     */
    override suspend fun loadArchive(profile: Profile): List<ClipEvent> {
        val uid = requireAuthenticatedUid(profile)
        val events = backend.queryArchiveEvents(uid)
        return events.mapNotNull { record -> toViewerRelativeEvent(record, uid) }.also {
            if (backend.currentUid() != uid) throw SocialException.IdentityMismatch("Session changed while loading the Archive.")
            receivedCache?.invoke(uid, it)
        }
    }

    override suspend fun simulateClip(profile: Profile): ClipEvent {
        throw UnsupportedOperationException(
            "simulateClip is DEMO only. Live social exchanges require two authenticated participants."
        )
    }

    override fun observeInvitation(code: String): Flow<InvitationState?> {
        val normalizedCode = ClipQrCodec.parseCode(code)
        return backend.observeInvitation(normalizedCode).map { it?.toInvitationState() }
    }

    suspend fun getInvitationState(code: String): InvitationState? {
        val normalizedCode = ClipQrCodec.parseCode(code)
        return backend.getInvitation(normalizedCode)?.toInvitationState()
    }

    override suspend fun updateOffer(preview: ConsentPreview, gift: StickerGift?): InvitationState {
        val uid = requireSignedInUid()
        if (preview.own.userId != uid) throw SocialException.IdentityMismatch("Invalid offer identity.")
        return backend.updateOffer(ClipQrCodec.parseCode(preview.invitation.code), uid, preview.own, gift)
            .toInvitationState()
    }

    override suspend fun cancelInvitation(code: String, profile: Profile, onlyOpen: Boolean): InvitationState {
        val uid = requireAuthenticatedUid(profile)
        val normalizedCode = ClipQrCodec.parseCode(code)
        return backend.cancelInvitation(normalizedCode, uid, onlyOpen).toInvitationState()
    }

    suspend fun deleteAccount(profile: Profile) {
        val uid = requireAuthenticatedUid(profile)
        backend.deleteAccountData(uid)
        receivedCache?.invoke(uid, emptyList())
    }

    fun qrPayloadFor(invitation: ClipInvitation): String = ClipQrCodec.encodePayload(invitation)

    fun manualCodeFor(invitation: ClipInvitation): String = ClipQrCodec.formatManualCode(invitation.code)

    private fun toConsentPreview(
        record: InvitationRecord,
        viewerUid: String,
        displayedCode: String
    ): ConsentPreview {
        if (viewerUid != record.creatorUid && viewerUid != record.joinerUid) {
            throw SocialException.PermissionDenied("You are not a participant in this invitation.")
        }
        if (record.status == InvitationStatus.CANCELLED) {
            throw SocialException.InvitationCancelled("This invitation was cancelled.")
        }
        if (record.status != InvitationStatus.COMPLETED && clock() >= record.expiresAtMillis) {
            throw SocialException.InvitationExpired("This invitation has expired.")
        }

        val isCreator = viewerUid == record.creatorUid
        val own = if (isCreator) {
            record.creatorSnapshot.deepCopy()
        } else {
            record.joinerSnapshot?.deepCopy()
                ?: throw SocialException.SyncFailed("Joiner snapshot is missing.")
        }
        val other = if (isCreator) {
            record.joinerSnapshot?.deepCopy()
        } else {
            record.creatorSnapshot.deepCopy()
        }
        val ownConfirmed = if (isCreator) record.creatorConfirmed else record.joinerConfirmed
        val otherConfirmed = if (isCreator) record.joinerConfirmed else record.creatorConfirmed

        return ConsentPreview(
            invitation = ClipInvitation(code = displayedCode, expiresAt = record.expiresAtMillis),
            own = own,
            other = other,
            ownConfirmed = ownConfirmed,
            otherConfirmed = otherConfirmed
        )
    }

    private suspend fun requireSignedInUid(): String =
        backend.currentUid()
            ?: throw SocialException.NotAuthenticated("Sign in anonymously before performing live social actions.")

    private suspend fun requireAuthenticatedUid(profile: Profile): String {
        val uid = requireSignedInUid()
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
        fun create(context: Context): FirebaseSocialGateway {
            val app = context.applicationContext
            return FirebaseSocialGateway(FirebaseClientProvider.createBackend(app), receivedCache = { uid, events ->
                StickerLibrary(app, uid).retainReceived(events, uid)
            })
        }
    }
}
