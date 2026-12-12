package com.cliperoo.app.core

/** Local demo persistence. Live social data is owned by SocialGateway. */
interface LocalStore {
    fun load(): LocalState
    fun save(state: LocalState)
    fun saveSelectedApps(state: LocalState) = save(state)
}
interface WellbeingGateway {
    val mode: Mode
    fun read(selectedApps: Set<String>, previous: WellbeingState): WellbeingState
    fun simulate(previous: WellbeingState, delta: Int): WellbeingState
}
/** An invitation code is opaque. Live implementations must require both parties' consent. */
data class ClipInvitation(val code: String, val expiresAt: Long)
interface SocialGateway {
    val mode: Mode
    suspend fun signIn(local: Profile): Profile
    suspend fun saveProfile(profile: Profile)
    suspend fun createInvitation(profile: Profile, finish: PaperFinish? = null, offer: ClipStickerOffer? = null, appearance: PaperAppearance? = null): ClipInvitation
    suspend fun joinInvitation(code: String, profile: Profile, finish: PaperFinish? = null, offer: ClipStickerOffer? = null, appearance: PaperAppearance? = null)
    suspend fun confirmInvitation(code: String, profile: Profile)
    suspend fun loadArchive(profile: Profile): List<ClipEvent>
    /** Demo only: never fabricate completed live events. */
    suspend fun simulateClip(profile: Profile): ClipEvent
}

/** Viewer-relative, immutable for this invitation. Null other means waiting for a join. */
data class ConsentPreview(
    val invitation: ClipInvitation,
    val own: PaperSnapshot,
    val other: PaperSnapshot?,
    val ownConfirmed: Boolean,
    val otherConfirmed: Boolean
)

/** Live adapters must atomically match both preview snapshots before recording consent. */
interface ConsentGateway : SocialGateway {
    suspend fun preview(code: String): ConsentPreview
    suspend fun confirm(preview: ConsentPreview)
}
