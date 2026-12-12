package com.cliperoo.app.core
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Called on the main thread. Live implementations should move I/O off the main thread. */
class AppController(private val store: LocalStore, val wellbeing: WellbeingGateway, val social: SocialGateway) {
    private val mutable = MutableStateFlow(store.load())
    val state = mutable.asStateFlow()
    private fun update(s: LocalState) { store.save(s); mutable.value = s }
    fun name(value: String) = update(state.value.copy(profile = state.value.profile.copy(name = value.take(40))))
    fun signature(value: String) { if (value in stickerCatalog) update(state.value.copy(profile = state.value.profile.copy(signature = value))) }
    fun style(value: String) = update(state.value.copy(profile=state.value.profile.copy(paper=state.value.profile.paper.copy(style=value))))
    fun toggleApp(id: String) { val s=state.value; update(s.copy(selectedApps=if(id in s.selectedApps) s.selectedApps-id else s.selectedApps+id)) }
    fun toggleSticker(id: String) {
        if(id !in stickerCatalog) return
        val s=state.value; val p=s.profile.paper; val n=p.stickers.size
        val next=if(p.stickers.any { it.id==id }) p.stickers.filterNot { it.id==id } else p.stickers+Sticker(id, .12f+(n%3)*.32f, .22f+(n/3)*.24f, if(n%2==0) -8f else 8f)
        update(s.copy(profile=s.profile.copy(paper=p.copy(stickers=next))))
    }
    fun refresh() { val s=state.value; update(s.copy(wellbeing=wellbeing.read(s.selectedApps,s.wellbeing))) }
    fun simulate(delta: Int) { if(wellbeing.mode==Mode.DEMO) { val s=state.value; update(s.copy(wellbeing=wellbeing.simulate(s.wellbeing,delta))) } }
    suspend fun demoClip() {
        if(social.mode!=Mode.DEMO) return
        val event=social.simulateClip(state.value.profile)
        val s=state.value
        update(s.copy(archive=listOf(event)+s.archive))
    }
}
