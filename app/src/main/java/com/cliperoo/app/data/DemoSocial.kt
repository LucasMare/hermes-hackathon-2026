package com.cliperoo.app.data
import com.cliperoo.app.core.*
import java.util.UUID
class DemoSocial : SocialGateway {
    companion object {
        val friend = Profile("demo-friend", "Demo friend", "cat", Paper("sage", listOf(
            Sticker("cat", .35f, .45f, -6f), Sticker("star", .70f, .68f, 8f)
        )))
    }

    override val mode = Mode.DEMO
    override suspend fun signIn(local: Profile) = local
    override suspend fun saveProfile(profile: Profile) {}
    override suspend fun createInvitation(profile: Profile, finish: PaperFinish?, offer: ClipStickerOffer?, appearance: PaperAppearance?): ClipInvitation = error("Real invitations are not configured. Use the labeled demo exchange.")
    override suspend fun joinInvitation(code: String, profile: Profile, finish: PaperFinish?, offer: ClipStickerOffer?, appearance: PaperAppearance?): Unit = error("Live social not configured")
    override suspend fun confirmInvitation(code: String, profile: Profile): Unit = error("Live social not configured")
    override suspend fun loadArchive(profile: Profile): List<ClipEvent> = emptyList()
    override suspend fun simulateClip(profile: Profile): ClipEvent {
        return ClipEvent(UUID.randomUUID().toString(), System.currentTimeMillis(), profile.snapshot(), friend.snapshot())
    }
}
