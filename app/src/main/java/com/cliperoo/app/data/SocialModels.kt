package com.cliperoo.app.data

import com.cliperoo.app.core.PaperCapacity
import com.cliperoo.app.core.NO_LEGACY_SEAL
import com.cliperoo.app.core.collectedPhoto
import com.cliperoo.app.core.collectedSticker
import com.cliperoo.app.core.paperDesigns
import com.cliperoo.app.core.validPaperColor
import com.cliperoo.app.core.ClipEvent
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.PaperSnapshot
import com.cliperoo.app.core.Profile
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.core.stickerScaleRange
import com.cliperoo.app.core.photoSeal
import com.cliperoo.app.core.stickerCatalog

object SocialConstants {
    const val INVITE_TTL_SECONDS: Int = 300
    const val MIN_INVITE_TTL_SECONDS: Int = 60
    const val MAX_INVITE_TTL_SECONDS: Int = 900
    const val INVITE_CODE_LENGTH: Int = 16
    const val INVITE_ALPHABET: String = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val MAX_NAME_LENGTH: Int = 40
    const val QR_SCHEME: String = "cliperoo"
    const val QR_HOST: String = "clip"
    const val QR_VERSION: String = "1"
    const val DEFAULT_NETWORK_TIMEOUT_MS: Long = 15_000L

    val VALID_PAPER_STYLES: Set<String> = (paperDesigns + listOf("cream", "sage", "rose")).toSet()
}

enum class InvitationStatus {
    OPEN,
    JOINED,
    COMPLETED,
    CANCELLED;

    companion object {
        fun fromWire(value: String?): InvitationStatus = when (value) {
            "OPEN" -> OPEN
            "JOINED" -> JOINED
            "COMPLETED" -> COMPLETED
            "CANCELLED" -> CANCELLED
            else -> throw SocialException.SyncFailed("Unknown invitation status: $value")
        }
    }
}

data class InvitationState(
    val code: String,
    val status: InvitationStatus,
    val creatorUid: String,
    val joinerUid: String?,
    val creatorSnapshot: PaperSnapshot,
    val joinerSnapshot: PaperSnapshot?,
    val creatorConfirmed: Boolean,
    val joinerConfirmed: Boolean,
    val createdAtMillis: Long,
    val expiresAtMillis: Long,
    val completedAtMillis: Long? = null
) {
    fun isExpired(nowMillis: Long = System.currentTimeMillis()): Boolean =
        status != InvitationStatus.COMPLETED &&
            status != InvitationStatus.CANCELLED &&
            nowMillis >= expiresAtMillis

    fun hasConfirmed(uid: String): Boolean = when (uid) {
        creatorUid -> creatorConfirmed
        joinerUid -> joinerConfirmed
        else -> false
    }

    fun otherConfirmed(uid: String): Boolean = when (uid) {
        creatorUid -> joinerConfirmed
        joinerUid -> creatorConfirmed
        else -> false
    }

    fun ownSnapshot(uid: String): PaperSnapshot? = when (uid) {
        creatorUid -> creatorSnapshot.deepCopy()
        joinerUid -> joinerSnapshot?.deepCopy()
        else -> null
    }

    fun otherSnapshot(uid: String): PaperSnapshot? = when (uid) {
        creatorUid -> joinerSnapshot?.deepCopy()
        joinerUid -> creatorSnapshot.deepCopy()
        else -> null
    }

    fun toClipEventFor(viewerUid: String): ClipEvent? {
        if (status != InvitationStatus.COMPLETED) return null
        val joiner = joinerSnapshot ?: return null
        val timestamp = completedAtMillis ?: createdAtMillis
        return when (viewerUid) {
            creatorUid -> ClipEvent(code, timestamp, creatorSnapshot.deepCopy(), joiner.deepCopy())
            joinerUid -> ClipEvent(code, timestamp, joiner.deepCopy(), creatorSnapshot.deepCopy())
            else -> null
        }
    }
}

sealed interface QrScanOutcome {
    data class Scanned(val code: String) : QrScanOutcome
    data object Cancelled : QrScanOutcome
    data class InvalidPayload(val raw: String, val reason: String) : QrScanOutcome
}

sealed interface FirebaseConfigStatus {
    data class Configured(val projectId: String?, val usingEmulator: Boolean) : FirebaseConfigStatus
    data class MissingConfiguration(val reason: String) : FirebaseConfigStatus
}

sealed class SocialException(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class NotConfigured(message: String, cause: Throwable? = null) : SocialException(message, cause)
    class NotAuthenticated(message: String, cause: Throwable? = null) : SocialException(message, cause)
    class IdentityMismatch(message: String) : SocialException(message)
    class InvalidProfile(message: String) : SocialException(message)
    class InvalidInvitationCode(message: String) : SocialException(message)
    class InvitationNotFound(message: String) : SocialException(message)
    class InvitationExpired(message: String) : SocialException(message)
    class InvitationCancelled(message: String) : SocialException(message)
    class InvitationAlreadyClaimed(message: String) : SocialException(message)
    class InvitationAlreadyCompleted(message: String) : SocialException(message)
    class SelfClipNotAllowed(message: String) : SocialException(message)
    class SnapshotMismatch(message: String) : SocialException(message)
    class PermissionDenied(message: String, cause: Throwable? = null) : SocialException(message, cause)
    class NetworkUnavailable(message: String, cause: Throwable? = null) : SocialException(message, cause)
    class SyncFailed(message: String, cause: Throwable? = null) : SocialException(message, cause)
}

/**
 * Derives signature sticker IDs received from completed CLIP events without removing
 * or altering the original owner's sticker.
 */
fun receivedStickersFromArchive(archive: List<ClipEvent>): Set<String> =
    archive.mapNotNull { event ->
        event.other.collectedPhoto()?.id ?: event.other.collectedSticker()
    }.toSet()

internal fun Paper.deepCopy(): Paper = copy(
    photos = photos.toList(),
    stickers = stickers.map { it.copy() }
)

internal fun PaperSnapshot.deepCopy(): PaperSnapshot = copy(
    paper = paper.deepCopy()
)

internal fun Profile.toValidatedCloudProfile(uid: String): Profile {
    val cleanName = name.trim().take(SocialConstants.MAX_NAME_LENGTH)
    val cleanSignature = signature.takeIf { it == NO_LEGACY_SEAL || it in stickerCatalog || paper.photoSeal(it) != null }
        ?: throw SocialException.InvalidProfile("Unsupported signature sticker: $signature")
    val cleanStyle = paper.style.takeIf { it in SocialConstants.VALID_PAPER_STYLES }
        ?: throw SocialException.InvalidProfile("Unsupported paper style: ${paper.style}")
    if (!PaperCapacity.fits(paper)) throw SocialException.InvalidProfile(PaperCapacity.MESSAGE)
    val cleanStickers = paper.stickers.map { sticker ->
        if (sticker.id !in stickerCatalog) {
            throw SocialException.InvalidProfile("Unsupported sticker id: ${sticker.id}")
        }
        Sticker(
            id = sticker.id,
            x = sticker.x.coerceIn(0f, 1f),
            y = sticker.y.coerceIn(0f, 1f),
            rotation = sticker.rotation.coerceIn(-360f, 360f), scale = sticker.scale.coerceIn(stickerScaleRange)
        )
    }
    return Profile(
        id = uid,
        name = cleanName,
        signature = cleanSignature,
        paper = Paper(style = cleanStyle, stickers = cleanStickers, photos = paper.photos.toList(), baseColor = paper.baseColor.validPaperColor()).canonicalForCloud()
    )
}

internal fun Profile.toSanitizedInitialProfile(uid: String): Profile {
    val safeSignature = if (signature == NO_LEGACY_SEAL || signature in stickerCatalog || paper.photoSeal(signature) != null) signature else "moon"
    val safeStyle = if (paper.style in SocialConstants.VALID_PAPER_STYLES) paper.style else "cream"
    val safeStickers = paper.stickers
        .filter { it.id in stickerCatalog }
            .map { it.copy(x = it.x.coerceIn(0f, 1f), y = it.y.coerceIn(0f, 1f), rotation = it.rotation.coerceIn(-360f, 360f), scale = it.scale.coerceIn(stickerScaleRange)) }
    return Profile(
        id = uid,
        name = name.trim().take(SocialConstants.MAX_NAME_LENGTH),
        signature = safeSignature,
        paper = Paper(style = safeStyle, stickers = safeStickers, photos = paper.photos.toList(), baseColor = paper.baseColor.validPaperColor()).canonicalForCloud()
    )
}

internal fun PaperSnapshot.normalizedForComparison(): PaperSnapshot = PaperSnapshot(
    userId = userId,
    finish = finish,
    name = name.trim().take(SocialConstants.MAX_NAME_LENGTH),
    signature = signature,
    gift = gift,
    appearance = appearance,
    paper = paper.copy(
        photos = paper.photos.toList(),
        stickers = paper.stickers.map {
            Sticker(
                id = it.id,
                x = it.x.coerceIn(0f, 1f),
                y = it.y.coerceIn(0f, 1f),
                rotation = it.rotation.coerceIn(-360f, 360f), scale = it.scale.coerceIn(stickerScaleRange)
            )
        }
    ).canonicalForCloud()
)
