package com.cliperoo.app.core
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** UI actions run on main. Only gateway work runs on IO. */
class AppController(
    private val store: LocalStore,
    val wellbeing: WellbeingGateway,
    val social: SocialGateway,
    private val scope: CoroutineScope? = null
) {
    private val demo = store.load()
    private val liveSocial = social.mode == Mode.LIVE
    private val liveUsage = wellbeing.mode == Mode.LIVE
    private val mutable = MutableStateFlow(demo.copy(
        profile = if (liveSocial) Profile() else demo.profile,
        archive = if (liveSocial) emptyList() else demo.archive,
        wellbeing = if (liveUsage) WellbeingState(available = false) else demo.wellbeing
    ))
    val state = mutable.asStateFlow()
    private fun update(s: LocalState) {
        store.save(s.copy(
            profile = if (liveSocial) demo.profile else s.profile,
            archive = if (liveSocial) demo.archive else s.archive,
            wellbeing = if (liveUsage) demo.wellbeing else s.wellbeing
        ))
        mutable.value = s
    }

    val session = SocialSession(social, state) { mutable.value = it }

    fun name(value: String) = update(state.value.copy(profile = state.value.profile.copy(name = value.take(40))))
    fun signature(value: String) { if (value in stickerCatalog) update(state.value.copy(profile = state.value.profile.copy(signature = value))) }
    fun style(value: String) = update(state.value.copy(profile=state.value.profile.copy(paper=state.value.profile.paper.copy(style=value))))
    fun toggleApp(id: String) {
        val s = state.value
        val apps = if (id in s.selectedApps) s.selectedApps - id else s.selectedApps + id
        update(s.copy(selectedApps = apps))
        if (liveUsage) refresh()
    }
    fun toggleSticker(id: String) {
        if(id !in stickerCatalog) return
        val s=state.value; val p=s.profile.paper; val n=p.stickers.size
        val next=if(p.stickers.any { it.id==id }) p.stickers.filterNot { it.id==id } else p.stickers+Sticker(id, .12f+(n%3)*.32f, .22f+(n/3)*.24f, if(n%2==0) -8f else 8f)
        update(s.copy(profile=s.profile.copy(paper=p.copy(stickers=next))))
    }
    private val reads = Mutex()
    fun refresh() {
        if (!liveUsage) {
            val s = state.value
            update(s.copy(wellbeing = wellbeing.read(s.selectedApps, s.wellbeing)))
            return
        }
        checkNotNull(scope) { "Live monitoring needs a lifecycle scope" }.launch {
            reads.withLock {
                val before = state.value
                val result = try {
                    withContext(Dispatchers.IO) { wellbeing.read(before.selectedApps, before.wellbeing) }
                } catch (e: CancellationException) {
                    throw e
                } catch (_: Exception) {
                    before.wellbeing.copy(available = false)
                }
                val current = state.value
                if (current.selectedApps == before.selectedApps) {
                    mutable.value = current.copy(wellbeing = result)
                }
            }
        }
    }
    fun simulate(delta: Int) { if(wellbeing.mode==Mode.DEMO) { val s=state.value; update(s.copy(wellbeing=wellbeing.simulate(s.wellbeing,delta))) } }
    suspend fun demoClip() {
        if(social.mode!=Mode.DEMO) return
        val event=social.simulateClip(state.value.profile)
        val s=state.value
        update(s.copy(archive=listOf(event)+s.archive))
    }
}
