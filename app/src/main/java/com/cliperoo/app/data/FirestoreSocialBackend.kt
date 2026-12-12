package com.cliperoo.app.data

import com.cliperoo.app.core.StickerGift
import com.cliperoo.app.core.PaperCapacity
import com.cliperoo.app.core.validPaperColor
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.PhotoSticker
import com.cliperoo.app.core.StickerImage
import com.google.firebase.firestore.Blob
import com.cliperoo.app.core.ClipperMaterial
import com.cliperoo.app.core.PaperAppearance
import com.cliperoo.app.core.PaperGeometry
import com.cliperoo.app.core.PaperFinish
import com.cliperoo.app.core.PaperSnapshot
import com.cliperoo.app.core.Profile
import com.cliperoo.app.core.Sticker
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.MetadataChanges
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout

internal class UnconfiguredSocialBackend(private val reason: String) : SocialBackend {
    override suspend fun currentUid(): String? = null
    override suspend fun ensureSignedIn(): String = throw SocialException.NotConfigured(reason)
    override suspend fun fetchUserProfile(uid: String): StoredUserProfile? =
        throw SocialException.NotConfigured(reason)
    override suspend fun upsertUserProfile(uid: String, profile: Profile): StoredUserProfile =
        throw SocialException.NotConfigured(reason)
    override suspend fun createInvitation(
        code: String,
        creatorUid: String,
        creatorSnapshot: PaperSnapshot,
        ttlSeconds: Int
    ): InvitationRecord = throw SocialException.NotConfigured(reason)
    override suspend fun getInvitation(code: String): InvitationRecord? =
        throw SocialException.NotConfigured(reason)
    override fun observeInvitation(code: String): Flow<InvitationRecord?> =
        throw SocialException.NotConfigured(reason)
    override suspend fun joinInvitation(
        code: String,
        joinerUid: String,
        joinerSnapshot: PaperSnapshot
    ): InvitationRecord = throw SocialException.NotConfigured(reason)
    override suspend fun updateOffer(code: String, actorUid: String, expectedOwn: PaperSnapshot, gift: StickerGift?):
        InvitationRecord = throw SocialException.NotConfigured(reason)
    override suspend fun confirmConsent(
        code: String,
        actorUid: String,
        expectedOwn: PaperSnapshot,
        expectedOther: PaperSnapshot
    ): InvitationRecord = throw SocialException.NotConfigured(reason)
    override suspend fun cancelInvitation(code: String, actorUid: String, onlyOpen: Boolean): InvitationRecord =
        throw SocialException.NotConfigured(reason)
    override suspend fun queryArchiveEvents(uid: String): List<ClipEventRecord> =
        throw SocialException.NotConfigured(reason)
    override suspend fun deleteAccountData(uid: String): Unit =
        throw SocialException.NotConfigured(reason)
}

class FirestoreSocialBackend(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore,
    private val networkTimeoutMs: Long = SocialConstants.DEFAULT_NETWORK_TIMEOUT_MS,
    private val clock: () -> Long = System::currentTimeMillis,
    private val allowAnonymousBootstrap: () -> Boolean = { true }
) : SocialBackend {

    override suspend fun currentUid(): String? = auth.currentUser?.uid

    override suspend fun ensureSignedIn(): String {
        val existing = auth.currentUser
        if (existing != null) {
            return existing.uid
        }
        if (!allowAnonymousBootstrap()) throw SocialException.NotAuthenticated("Signed out. Use the Account Manager.")
        return runFirebaseCall("Anonymous sign-in failed") {
            val result = auth.signInAnonymously().await()
            result.user?.uid ?: throw SocialException.NotAuthenticated("Anonymous sign-in returned no user.")
        }
    }

    override suspend fun fetchUserProfile(uid: String): StoredUserProfile? =
        runFirebaseCall("Failed to load cloud profile") {
            val doc = firestore.collection(FirestorePaths.USERS)
                .document(uid)
                .get(Source.SERVER)
                .await()
            if (!doc.exists()) null else parseUserProfile(doc, uid)
        }

    override suspend fun upsertUserProfile(uid: String, profile: Profile): StoredUserProfile =
        runFirebaseCall("Failed to save cloud profile") {
            val userRef = firestore.collection(FirestorePaths.USERS).document(uid)
            firestore.runTransaction<Unit> { tx ->
                val existing = tx.get(userRef)
                val createdAtValue: Any = if (existing.exists()) {
                    existing.getTimestamp(FirestoreFields.CREATED_AT) ?: FieldValue.serverTimestamp()
                } else {
                    FieldValue.serverTimestamp()
                }
                val payload = hashMapOf<String, Any>(
                    FirestoreFields.UID to uid,
                    FirestoreFields.NAME to profile.name,
                    FirestoreFields.SIGNATURE to profile.signature,
                    FirestoreFields.PAPER to paperToMap(profile.paper),
                    FirestoreFields.CREATED_AT to createdAtValue,
                    FirestoreFields.UPDATED_AT to FieldValue.serverTimestamp()
                )
                tx.set(userRef, payload)
                Unit
            }.await()

            val refreshed = userRef.get(Source.SERVER).await()
            if (refreshed.exists()) {
                parseUserProfile(refreshed, uid)
            } else {
                val now = clock()
                StoredUserProfile(uid = uid, profile = profile, createdAtMillis = now, updatedAtMillis = now)
            }
        }

    override suspend fun createInvitation(
        code: String,
        creatorUid: String,
        creatorSnapshot: PaperSnapshot,
        ttlSeconds: Int
    ): InvitationRecord = runFirebaseCall("Failed to create CLIP invitation") {
        val inviteRef = firestore.collection(FirestorePaths.CLIP_INVITATIONS).document(code)
        firestore.runTransaction<Unit> { tx ->
            // Rules reject overwrites. Reading a nonexistent invitation is intentionally denied.
            val payload = hashMapOf<String, Any?>(
                FirestoreFields.CODE to code,
                FirestoreFields.CREATOR_UID to creatorUid,
                FirestoreFields.JOINER_UID to null,
                FirestoreFields.PARTICIPANT_UIDS to listOf(creatorUid),
                FirestoreFields.STATUS to InvitationStatus.OPEN.name,
                FirestoreFields.CREATED_AT to FieldValue.serverTimestamp(),
                FirestoreFields.TTL_SECONDS to ttlSeconds,
                FirestoreFields.CREATOR_SNAPSHOT to snapshotToMap(creatorSnapshot),
                FirestoreFields.JOINER_SNAPSHOT to null,
                FirestoreFields.CREATOR_CONFIRMED to false,
                FirestoreFields.JOINER_CONFIRMED to false,
                FirestoreFields.COMPLETED_AT to null
            )
            tx.set(inviteRef, payload)
            Unit
        }.await()

        val created = inviteRef.get(Source.SERVER).await()
        if (!created.exists()) {
            throw SocialException.SyncFailed("Created invitation could not be confirmed by server.")
        }
        parseInvitationRecord(created)
    }

    override suspend fun getInvitation(code: String): InvitationRecord? =
        runFirebaseCall("Failed to load CLIP invitation") {
            val doc = firestore.collection(FirestorePaths.CLIP_INVITATIONS)
                .document(code)
                .get(Source.SERVER)
                .await()
            if (!doc.exists()) null else parseInvitationRecord(doc)
        }

    override fun observeInvitation(code: String): Flow<InvitationRecord?> = callbackFlow {
        val inviteRef = firestore.collection(FirestorePaths.CLIP_INVITATIONS).document(code)
        val registration = inviteRef.addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
            if (error != null) {
                close(mapException(error, "Failed while observing CLIP invitation"))
                return@addSnapshotListener
            }
            // Local estimates must never count as a second consent. Include metadata so
            // the server acknowledgement arrives even if no field value changes.
            if (snapshot?.metadata?.hasPendingWrites() == true) return@addSnapshotListener
            if (snapshot == null || snapshot.metadata.isFromCache) {
                trySend(null)
            } else if (!snapshot.exists()) {
                close(SocialException.InvitationNotFound("Invitation is no longer available."))
                return@addSnapshotListener
            } else {
                try {
                    trySend(parseInvitationRecord(snapshot))
                } catch (e: Exception) {
                    close(mapException(e, "Invalid invitation payload"))
                }
            }
        }
        awaitClose { registration.remove() }
    }

    override suspend fun joinInvitation(
        code: String,
        joinerUid: String,
        joinerSnapshot: PaperSnapshot
    ): InvitationRecord = runFirebaseCall("Failed to join CLIP invitation") {
        val inviteRef = firestore.collection(FirestorePaths.CLIP_INVITATIONS).document(code)
        // A guest cannot read the host's Paper until the server accepts the claim.
        // arrayUnion preserves the unknown creator UID. Rules check the exact pair and expiry.
        try {
            firestore.runTransaction<Unit> { tx ->
                tx.update(inviteRef, mapOf(
                    FirestoreFields.JOINER_UID to joinerUid,
                    FirestoreFields.PARTICIPANT_UIDS to FieldValue.arrayUnion(joinerUid),
                    FirestoreFields.JOINER_SNAPSHOT to snapshotToMap(joinerSnapshot),
                    FirestoreFields.STATUS to InvitationStatus.JOINED.name
                ))
                Unit
            }.await()
        } catch (e: FirebaseFirestoreException) {
            // A retry after a lost acknowledgement may already own the claim.
            if (e.code != FirebaseFirestoreException.Code.PERMISSION_DENIED) throw e
        }
        val joined = parseInvitationRecord(inviteRef.get(Source.SERVER).await())
        if (joined.joinerUid != joinerUid || joined.status != InvitationStatus.JOINED ||
            joined.joinerSnapshot != joinerSnapshot || clock() >= joined.expiresAtMillis
        ) throw SocialException.SyncFailed("This invitation cannot be joined.")
        joined
    }

    override suspend fun updateOffer(code: String, actorUid: String, expectedOwn: PaperSnapshot, gift: StickerGift?):
        InvitationRecord = runFirebaseCall("Could not update the sticker offer") {
        val invite = firestore.collection(FirestorePaths.CLIP_INVITATIONS).document(code)
        firestore.runTransaction { transaction ->
            val current = parseInvitationRecord(transaction.get(invite))
            val updated = current.withOffer(actorUid, expectedOwn, gift, clock())
            if (updated != current) {
                val field = if (actorUid == current.creatorUid) FirestoreFields.CREATOR_SNAPSHOT
                    else FirestoreFields.JOINER_SNAPSHOT
                val value = gift?.let { mapOf("kind" to it.kind.name, "index" to it.index) } ?: FieldValue.delete()
                transaction.update(invite, mapOf(
                    "$field.gift" to value,
                    FirestoreFields.CREATOR_CONFIRMED to false,
                    FirestoreFields.JOINER_CONFIRMED to false
                ))
            }
            updated
        }.await()
    }

    override suspend fun confirmConsent(
        code: String,
        actorUid: String,
        expectedOwn: PaperSnapshot,
        expectedOther: PaperSnapshot
    ): InvitationRecord = runFirebaseCall("Failed to confirm CLIP invitation") {
        val inviteRef = firestore.collection(FirestorePaths.CLIP_INVITATIONS).document(code)
        val eventRef = firestore.collection(FirestorePaths.CLIP_EVENTS).document(code)

        var completedNow = false
        val result = firestore.runTransaction<InvitationRecord> { tx ->
            val doc = tx.get(inviteRef)
            if (!doc.exists()) {
                throw SocialException.InvitationNotFound("Invitation not found.")
            }
            val current = parseInvitationRecord(doc)
            val isCreator = current.creatorUid == actorUid
            val isJoiner = current.joinerUid == actorUid
            if (!isCreator && !isJoiner) {
                throw SocialException.PermissionDenied("You are not a participant in this invitation.")
            }

            when (current.status) {
                InvitationStatus.CANCELLED ->
                    throw SocialException.InvitationCancelled("This invitation was cancelled.")
                InvitationStatus.OPEN ->
                    throw SocialException.SyncFailed("Waiting for a second participant to join before confirming.")
                InvitationStatus.COMPLETED -> {
                    val joinerSnap = current.joinerSnapshot
                        ?: throw SocialException.SyncFailed("Completed invitation is missing joiner snapshot.")
                    val actualOwn = if (isCreator) current.creatorSnapshot else joinerSnap
                    val actualOther = if (isCreator) joinerSnap else current.creatorSnapshot
                    if (actualOwn.normalizedForComparison() != expectedOwn.normalizedForComparison() ||
                        actualOther.normalizedForComparison() != expectedOther.normalizedForComparison()
                    ) {
                        throw SocialException.SnapshotMismatch("Completed snapshots do not match the preview.")
                    }
                    val eventDoc = tx.get(eventRef)
                    if (!eventDoc.exists()) {
                        throw SocialException.SyncFailed("Invitation is marked completed but archive event is missing.")
                    }
                    return@runTransaction current
                }
                InvitationStatus.JOINED -> {
                    if (clock() >= current.expiresAtMillis) {
                        throw SocialException.InvitationExpired("This invitation expired before both parties confirmed.")
                    }

                    val joinerSnap = current.joinerSnapshot
                        ?: throw SocialException.SyncFailed("Joiner snapshot is missing.")
                    val actualOwn = if (isCreator) current.creatorSnapshot else joinerSnap
                    val actualOther = if (isCreator) joinerSnap else current.creatorSnapshot
                    if (actualOwn.normalizedForComparison() != expectedOwn.normalizedForComparison() ||
                        actualOther.normalizedForComparison() != expectedOther.normalizedForComparison()
                    ) {
                        throw SocialException.SnapshotMismatch(
                            "Preview snapshots do not match the server invitation. Refresh and review again."
                        )
                    }

                    val alreadyConfirmed = if (isCreator) current.creatorConfirmed else current.joinerConfirmed
                    if (alreadyConfirmed) {
                        return@runTransaction current
                    }

                    val otherConfirmed = if (isCreator) current.joinerConfirmed else current.creatorConfirmed
                    if (!otherConfirmed) {
                        val confirmField = if (isCreator) {
                            FirestoreFields.CREATOR_CONFIRMED
                        } else {
                            FirestoreFields.JOINER_CONFIRMED
                        }
                        tx.update(inviteRef, confirmField, true)
                        current.copy(
                            creatorConfirmed = if (isCreator) true else current.creatorConfirmed,
                            joinerConfirmed = if (isJoiner) true else current.joinerConfirmed
                        )
                    } else {
                        val updates = mutableMapOf<String, Any>(
                            FirestoreFields.STATUS to InvitationStatus.COMPLETED.name,
                            FirestoreFields.COMPLETED_AT to FieldValue.serverTimestamp(),
                            (if (isCreator) FirestoreFields.CREATOR_CONFIRMED else FirestoreFields.JOINER_CONFIRMED) to true
                        )
                        tx.update(inviteRef, updates)

                        val eventPayload = hashMapOf<String, Any>(
                            FirestoreFields.ID to code,
                            FirestoreFields.INVITATION_ID to code,
                            FirestoreFields.PARTICIPANT_UIDS to current.participantUids,
                            FirestoreFields.CREATOR_SNAPSHOT to checkNotNull(doc.get(FirestoreFields.CREATOR_SNAPSHOT)),
                            FirestoreFields.JOINER_SNAPSHOT to checkNotNull(doc.get(FirestoreFields.JOINER_SNAPSHOT)),
                            FirestoreFields.SIGNATURE_IDS to listOf(
                                current.creatorSnapshot.signature,
                                joinerSnap.signature
                            ),
                            FirestoreFields.CREATED_AT to FieldValue.serverTimestamp()
                        )
                        tx.set(eventRef, eventPayload)
                        completedNow = true
                        current.copy(
                            creatorConfirmed = true,
                            joinerConfirmed = true,
                            status = InvitationStatus.COMPLETED,
                            completedAtMillis = clock()
                        )
                    }
                }
            }
        }.await()

        if (completedNow) {
            val refreshed = inviteRef.get(Source.SERVER).await()
            if (refreshed.exists()) parseInvitationRecord(refreshed) else result
        } else {
            result
        }
    }

    override suspend fun cancelInvitation(code: String, actorUid: String, onlyOpen: Boolean): InvitationRecord =
        runFirebaseCall("Failed to cancel CLIP invitation") {
            val inviteRef = firestore.collection(FirestorePaths.CLIP_INVITATIONS).document(code)
            firestore.runTransaction<InvitationRecord> { tx ->
                val doc = tx.get(inviteRef)
                if (!doc.exists()) {
                    throw SocialException.InvitationNotFound("Invitation not found.")
                }
                val current = parseInvitationRecord(doc)
                if (actorUid !in current.participantUids) {
                    throw SocialException.PermissionDenied("You are not a participant in this invitation.")
                }
                if (onlyOpen && current.status != InvitationStatus.OPEN) return@runTransaction current
                when (current.status) {
                    InvitationStatus.COMPLETED ->
                        throw SocialException.InvitationAlreadyCompleted("Completed CLIP invitations cannot be cancelled.")
                    InvitationStatus.CANCELLED -> current
                    InvitationStatus.OPEN, InvitationStatus.JOINED -> {
                        tx.update(inviteRef, FirestoreFields.STATUS, InvitationStatus.CANCELLED.name)
                        current.copy(status = InvitationStatus.CANCELLED)
                    }
                }
            }.await()
        }

    override suspend fun queryArchiveEvents(uid: String): List<ClipEventRecord> =
        runFirebaseCall("Failed to load cloud archive") {
            // Query uses Firestore's automatic single-field array-contains index and sorts in Kotlin
            // so live archives work even before custom composite indexes are deployed.
            val snapshot = firestore.collection(FirestorePaths.CLIP_EVENTS)
                .whereArrayContains(FirestoreFields.PARTICIPANT_UIDS, uid)
                .get(Source.SERVER)
                .await()
            snapshot.documents
                .map { parseClipEventRecord(it) }
                .sortedByDescending { it.createdAtMillis }
        }

    override suspend fun deleteAccountData(uid: String) {
        runFirebaseCall("Failed to delete account data") {
            firestore.collection(FirestorePaths.USERS).document(uid).delete().await()
            val user = auth.currentUser
            if (user != null && user.uid == uid) {
                user.delete().await()
            }
        }
    }

    private suspend fun <T> runFirebaseCall(fallbackMessage: String, block: suspend () -> T): T {
        return try {
            withTimeout(networkTimeoutMs) { block() }
        } catch (e: SocialException) {
            throw e
        } catch (e: Exception) {
            throw mapException(e, fallbackMessage)
        }
    }

    private fun mapException(error: Throwable, fallbackMessage: String): SocialException {
        if (error is SocialException) return error
        return when (error) {
            is TimeoutCancellationException ->
                SocialException.NetworkUnavailable("Network request timed out. Check your connection and try again.", error)
            is FirebaseNetworkException ->
                SocialException.NetworkUnavailable("No internet connection. Live social actions require network access.", error)
            is FirebaseAuthException ->
                SocialException.NotAuthenticated(error.localizedMessage ?: "Firebase authentication failed.", error)
            is FirebaseFirestoreException -> when (error.code) {
                FirebaseFirestoreException.Code.UNAVAILABLE,
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED ->
                    SocialException.NetworkUnavailable("Cloud Firestore is unreachable right now. Check your connection and retry.", error)
                FirebaseFirestoreException.Code.UNAUTHENTICATED ->
                    SocialException.NotAuthenticated("Anonymous authentication is required.", error)
                FirebaseFirestoreException.Code.PERMISSION_DENIED ->
                    SocialException.PermissionDenied("Action rejected by security rules (expired, unauthorized, or invalid state).", error)
                FirebaseFirestoreException.Code.NOT_FOUND ->
                    SocialException.InvitationNotFound("Requested invitation or record was not found.")
                FirebaseFirestoreException.Code.ABORTED ->
                    SocialException.SyncFailed("Concurrent update conflict. Please retry.", error)
                else ->
                    SocialException.SyncFailed(error.localizedMessage ?: fallbackMessage, error)
            }
            else -> SocialException.SyncFailed(error.localizedMessage ?: fallbackMessage, error)
        }
    }

    private fun parseUserProfile(doc: DocumentSnapshot, uid: String): StoredUserProfile {
        val rawName = doc.getString(FirestoreFields.NAME).orEmpty()
        val rawSignature = doc.getString(FirestoreFields.SIGNATURE) ?: "moon"
        @Suppress("UNCHECKED_CAST")
        val paperMap = doc.get(FirestoreFields.PAPER) as? Map<String, Any?> ?: emptyMap()
        val paper = parsePaper(paperMap)
        val createdAt = doc.getTimestamp(FirestoreFields.CREATED_AT)?.toDate()?.time ?: clock()
        val updatedAt = doc.getTimestamp(FirestoreFields.UPDATED_AT)?.toDate()?.time ?: createdAt
        val sanitized = Profile(uid, rawName, rawSignature, paper).toSanitizedInitialProfile(uid)
        return StoredUserProfile(uid, sanitized, createdAt, updatedAt)
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseInvitationRecord(doc: DocumentSnapshot): InvitationRecord {
        val code = doc.getString(FirestoreFields.CODE) ?: doc.id
        val creatorUid = doc.getString(FirestoreFields.CREATOR_UID)
            ?: throw SocialException.SyncFailed("Invitation is missing creatorUid.")
        val joinerUid = doc.getString(FirestoreFields.JOINER_UID)
        val participants = (doc.get(FirestoreFields.PARTICIPANT_UIDS) as? List<*>)
            ?.mapNotNull { it as? String }
            ?: listOfNotNull(creatorUid, joinerUid)
        val status = InvitationStatus.fromWire(doc.getString(FirestoreFields.STATUS))
        val createdAtMillis = (doc.get(FirestoreFields.CREATED_AT) as? Timestamp)?.toDate()?.time ?: clock()
        val ttlSeconds = (doc.getLong(FirestoreFields.TTL_SECONDS) ?: SocialConstants.INVITE_TTL_SECONDS.toLong()).toInt()
        val creatorSnapMap = doc.get(FirestoreFields.CREATOR_SNAPSHOT) as? Map<String, Any?>
            ?: throw SocialException.SyncFailed("Invitation is missing creatorSnapshot.")
        val joinerSnapMap = doc.get(FirestoreFields.JOINER_SNAPSHOT) as? Map<String, Any?>
        val creatorConfirmed = doc.getBoolean(FirestoreFields.CREATOR_CONFIRMED) ?: false
        val joinerConfirmed = doc.getBoolean(FirestoreFields.JOINER_CONFIRMED) ?: false
        val completedAtMillis = (doc.get(FirestoreFields.COMPLETED_AT) as? Timestamp)?.toDate()?.time

        return InvitationRecord(
            code = code,
            creatorUid = creatorUid,
            joinerUid = joinerUid,
            participantUids = participants,
            status = status,
            createdAtMillis = createdAtMillis,
            ttlSeconds = ttlSeconds,
            creatorSnapshot = parseSnapshot(creatorSnapMap),
            joinerSnapshot = joinerSnapMap?.let(::parseSnapshot),
            creatorConfirmed = creatorConfirmed,
            joinerConfirmed = joinerConfirmed,
            completedAtMillis = completedAtMillis
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseClipEventRecord(doc: DocumentSnapshot): ClipEventRecord {
        val id = doc.getString(FirestoreFields.ID) ?: doc.id
        val invitationId = doc.getString(FirestoreFields.INVITATION_ID) ?: doc.id
        val participants = (doc.get(FirestoreFields.PARTICIPANT_UIDS) as? List<*>)
            ?.mapNotNull { it as? String }
            ?: throw SocialException.SyncFailed("Event is missing participantUids.")
        val creatorMap = doc.get(FirestoreFields.CREATOR_SNAPSHOT) as? Map<String, Any?>
            ?: throw SocialException.SyncFailed("Event is missing creatorSnapshot.")
        val joinerMap = doc.get(FirestoreFields.JOINER_SNAPSHOT) as? Map<String, Any?>
            ?: throw SocialException.SyncFailed("Event is missing joinerSnapshot.")
        val signatures = (doc.get(FirestoreFields.SIGNATURE_IDS) as? List<*>)
            ?.mapNotNull { it as? String }
            ?: emptyList()
        val createdAtMillis = (doc.get(FirestoreFields.CREATED_AT) as? Timestamp)?.toDate()?.time ?: clock()

        return ClipEventRecord(
            id = id,
            invitationId = invitationId,
            participantUids = participants,
            creatorSnapshot = parseSnapshot(creatorMap),
            joinerSnapshot = parseSnapshot(joinerMap),
            signatureIds = signatures,
            createdAtMillis = createdAtMillis
        )
    }

    @Suppress("UNCHECKED_CAST")
    private fun parseSnapshot(map: Map<String, Any?>): PaperSnapshot {
        val userId = map[FirestoreFields.SNAP_USER_ID] as? String
            ?: throw SocialException.SyncFailed("Snapshot missing userId.")
        val name = (map[FirestoreFields.NAME] as? String).orEmpty()
        val signature = (map[FirestoreFields.SIGNATURE] as? String) ?: "moon"
        val paperMap = map[FirestoreFields.PAPER] as? Map<String, Any?> ?: emptyMap()
        val giftMap = map["gift"] as? Map<*, *>
        val gift = StickerGift.read(giftMap?.get("kind") as? String, (giftMap?.get("index") as? Number)?.toInt())
        return PaperSnapshot(userId = userId, name = name, signature = signature, paper = parsePaper(paperMap),
            finish = PaperFinish.read(map["finish"] as? String), gift = gift,
            appearance = (map["appearance"] as? Map<*, *>)?.let { appearance ->
                PaperGeometry.read(appearance["width"] as? Long, appearance["height"] as? Long)?.let { geometry ->
                    PaperAppearance(geometry, ClipperMaterial.read(appearance["material"] as? String))
                }
            })
    }

    private fun snapshotToMap(snapshot: PaperSnapshot): Map<String, Any> = hashMapOf(
        FirestoreFields.SNAP_USER_ID to snapshot.userId,
        FirestoreFields.NAME to snapshot.name,
        FirestoreFields.SIGNATURE to snapshot.signature,
        FirestoreFields.PAPER to paperToMap(snapshot.paper)
    ).apply {
        snapshot.finish?.let { put("finish", it.name) }
        snapshot.appearance?.let { appearance ->
            put("appearance", buildMap {
                put("width", appearance.geometry.width)
                put("height", appearance.geometry.height)
                appearance.material?.let { put("material", it.wireId) }
            })
        }
        snapshot.gift?.let { put("gift", mapOf("kind" to it.kind.name, "index" to it.index)) }
    }
}

@Suppress("UNCHECKED_CAST")
internal fun parsePaper(map: Map<String, Any?>): Paper {
    val style = (map[FirestoreFields.STYLE] as? String)
        ?.takeIf { it in SocialConstants.VALID_PAPER_STYLES }
        ?: "cream"
    val baseColor = (map["baseColor"] as? String).validPaperColor()
    val packed = map["packed"] as? Map<*, *>
    if (packed != null) {
        fun refs(field: String) = (packed.getValueFor(field) as List<*>).map { it as String }
        val assets = unpackWireAssets(refs("assetKeys"), packed.getValueFor("assetLengths") as String,
            (packed.getValueFor("assetBytes") as Blob).toBytes())
        return PackedPaper(assets, refs("photoRefs"), packed.getValueFor("photoPos") as String,
            refs("stickerRefs"), packed.getValueFor("stickerPos") as String).unpack(style, baseColor)
    }
    val rawStickers = map[FirestoreFields.STICKERS] as? List<*> ?: emptyList<Any?>()
    require(rawStickers.size <= PaperCapacity.LEGACY_PLACEMENTS)
    val stickers = rawStickers.mapNotNull { item ->
        val stickerMap = item as? Map<String, Any?> ?: return@mapNotNull null
        val id = stickerMap[FirestoreFields.STICKER_ID] as? String ?: return@mapNotNull null
        val x = (stickerMap[FirestoreFields.STICKER_X] as? Number)?.toFloat() ?: 0f
        val y = (stickerMap[FirestoreFields.STICKER_Y] as? Number)?.toFloat() ?: 0f
        val rotation = (stickerMap[FirestoreFields.STICKER_ROTATION] as? Number)?.toFloat() ?: 0f
        Sticker(id = id, x = x, y = y, rotation = rotation, scale = (stickerMap["scale"] as? Number)?.toFloat() ?: 1f)
    }
    val rawPhotos = map["photos"] as? List<*> ?: emptyList<Any>()
    require(rawPhotos.size <= PaperCapacity.LEGACY_PHOTOS &&
        rawPhotos.size + rawStickers.size <= PaperCapacity.LEGACY_PLACEMENTS)
    val photos = rawPhotos.map { entry ->
        val photo = entry as Map<*, *>
        fun number(key: String) = (photo[key] as Number).toFloat()
        val image = StickerImage.fromBytes((photo["image"] as Blob).toBytes())
        PhotoSticker(image, number("x"), number("y"), number("scale"), number("rotation"))
    }
    return Paper(style, stickers, photos, baseColor)
}

private fun Map<*, *>.getValueFor(key: String) = requireNotNull(get(key))

internal fun paperToMap(paper: Paper): Map<String, Any> {
    require(PaperCapacity.fits(paper)) { PaperCapacity.MESSAGE }
    if (PaperCapacity.packed(paper)) {
        val packed = PackedPaper.pack(paper)
        return mutableMapOf<String, Any>(
            "style" to paper.style,
            "stickers" to emptyList<Any>(),
            "packed" to mapOf(
                "assetKeys" to packed.assets.keys.toList(),
                "assetLengths" to packed.assets.values.joinToString("") { it.byteCount.toString().padStart(5, '0') },
                "assetBytes" to Blob.fromBytes(packWireAssets(packed.assets.values)),
                "photoRefs" to packed.photoRefs, "photoPos" to packed.photoPos,
                "stickerRefs" to packed.stickerRefs, "stickerPos" to packed.stickerPos
            )
        ).apply { paper.baseColor?.let { put("baseColor", it) } }
    }
    return legacyPaperToMap(paper)
}

private fun legacyPaperToMap(paper: Paper): Map<String, Any> = hashMapOf<String, Any>(
    FirestoreFields.STYLE to paper.style,
    FirestoreFields.STICKERS to paper.stickers.map { sticker ->
        hashMapOf<String, Any>(
            FirestoreFields.STICKER_ID to sticker.id,
            FirestoreFields.STICKER_X to sticker.x.toDouble(),
            FirestoreFields.STICKER_Y to sticker.y.toDouble(),
            FirestoreFields.STICKER_ROTATION to sticker.rotation.toDouble()
        ).apply { if (sticker.scale != 1f) put("scale", sticker.scale.toDouble()) }
    }
).apply {
    paper.baseColor?.let { put("baseColor", it) }
    if (paper.photos.isNotEmpty()) put("photos", paper.photos.map {
        mapOf("image" to Blob.fromBytes(it.image.bytes()), "x" to it.x.toDouble(),
            "y" to it.y.toDouble(), "rotation" to it.rotation.toDouble(), "scale" to it.scale.toDouble())
    })
}
