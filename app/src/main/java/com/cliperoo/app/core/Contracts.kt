package com.cliperoo.app.core

/** Local demo persistence. Live social data is owned by SocialGateway. */
interface LocalStore { fun load(): LocalState; fun save(state: LocalState) }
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
    suspend fun createInvitation(profile: Profile): ClipInvitation
    suspend fun joinInvitation(code: String, profile: Profile)
    suspend fun confirmInvitation(code: String, profile: Profile)
    suspend fun loadArchive(profile: Profile): List<ClipEvent>
    /** Demo only: never fabricate completed live events. */
    suspend fun simulateClip(profile: Profile): ClipEvent
}
