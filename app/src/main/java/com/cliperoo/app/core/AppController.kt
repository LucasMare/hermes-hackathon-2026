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

    private val draft = MutableStateFlow<Profile?>(null)
    val paperDraft = draft.asStateFlow()

    fun beginPaperEdit() {
        val saved = state.value.profile
        if (draft.value?.id != saved.id) draft.value = saved.copy(paper = saved.snapshot().paper)
    }

    fun discardPaperEdit() { draft.value = null }

    suspend fun savePaperEdit(): Boolean {
        val edited = draft.value ?: return false
        if (state.value.profile.id != edited.id) return false
        if (liveSocial) {
            if (!session.saveProfile(edited)) return false
        } else update(state.value.copy(profile = edited))
        if (draft.value != edited) return false
        draft.value = state.value.profile
        return true
    }

    private fun editableProfile() = draft.value?.takeIf { it.id == state.value.profile.id } ?: state.value.profile

    private fun applyProfileEdit(profile: Profile) {
        if (state.value.profile.id != profile.id) return
        if (draft.value != null) {
            if (draft.value?.id == profile.id) draft.value = profile
        } else update(state.value.copy(profile = profile))
    }

    fun name(value: String) = applyProfileEdit(editableProfile().copy(name = value.take(40)))
    fun signature(value: String) {
        if (value in stickerCatalog) applyProfileEdit(editableProfile().copy(signature = value))
    }
    fun style(value: String) {
        val profile = editableProfile()
        applyProfileEdit(profile.copy(paper = profile.paper.copy(style = value)))
    }
    fun paperColor(value: String?) {
        val profile = draft.value ?: return
        applyProfileEdit(profile.copy(paper = profile.paper.copy(baseColor = value.validPaperColor())))
    }
    fun toggleApp(id: String) {
        val s = state.value
        val apps = if (id in s.selectedApps) s.selectedApps - id else s.selectedApps + id
        update(s.copy(selectedApps = apps))
        if (liveUsage) refresh()
    }
    fun toggleSticker(id: String) {
        if(id !in stickerCatalog) return
        val profile = editableProfile(); val p = profile.paper; val n = p.stickers.size
        if (p.full && p.stickers.none { it.id == id }) return
        val next=if(p.stickers.any { it.id==id }) p.stickers.filterNot { it.id==id } else p.stickers+Sticker(id, .12f+(n%3)*.32f, .22f+(n/3)*.24f, if(n%2==0) -8f else 8f)
        applyProfileEdit(profile.copy(paper = p.copy(stickers = next)))
    }
    internal fun placeReceivedSticker(id: String): Boolean {
        val profile = draft.value?.takeIf { it.id == state.value.profile.id } ?: return false
        if (profile.paper.stickers.any { it.id == id }) return true
        if (id !in stickerCatalog || profile.paper.full) return false
        toggleSticker(id)
        return true
    }

    fun movePaperSticker(id: String, x: Float, y: Float, rotation: Float? = null, scale: Float? = null) {
        val profile = draft.value?.takeIf { it.id == state.value.profile.id } ?: return
        val paper = profile.paper
        val nx = x.coerceIn(0f, 1f)
        val ny = y.coerceIn(0f, 1f)
        applyProfileEdit(profile.copy(paper = paper.copy(
            stickers = paper.stickers.map {
                if (it.id == id) it.copy(x = nx, y = ny, rotation = rotation ?: it.rotation, scale = scale ?: it.scale) else it
            },
            photos = paper.photos.map {
                if (it.image.id == id) it.copy(x = nx, y = ny, rotation = rotation ?: it.rotation, scale = scale ?: it.scale) else it
            }
        )))
    }

    fun placePhoto(photo: PhotoSticker, asSeal: Boolean = false): Boolean {
        val profile = editableProfile()
        val current = profile.paper.photos
        val others = current.filterNot { it.image == photo.image }
        if (others.size >= PhotoSticker.MAX_COUNT || others.size + profile.paper.stickers.size >= 8) return false
        val photos = when {
            asSeal -> listOf(photo) + others
            current.size == others.size -> current + photo
            else -> current.map { if (it.image == photo.image) photo else it }
        }
        applyProfileEdit(profile.copy(paper = profile.paper.copy(photos = photos),
            signature = if (asSeal) PhotoSticker.SIGNATURE else profile.signature))
        return true
    }

    fun removePhoto(image: StickerImage) {
        val p = editableProfile()
        val photos = p.paper.photos.filterNot { it.image == image }
        val signature = if (p.paper.photoSeal(p.signature) == image) "moon" else p.signature
        applyProfileEdit(p.copy(signature = signature, paper = p.paper.copy(photos = photos)))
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
                if (current.selectedApps == before.selectedApps && current.profile.id == before.profile.id) {
                    mutable.value = current.copy(wellbeing = result)
                }
            }
        }
    }
    fun simulate(delta: Int) { if(wellbeing.mode==Mode.DEMO) { val s=state.value; update(s.copy(wellbeing=wellbeing.simulate(s.wellbeing,delta))) } }
    suspend fun demoClip(frozen: PaperSnapshot = state.value.profile.snapshot(PaperFinish.from(state.value.wellbeing)),
                         peer: PaperSnapshot? = null) {
        if(social.mode!=Mode.DEMO) return
        val event=social.simulateClip(state.value.profile)
        val s=state.value
        update(s.copy(archive=listOf(event.copy(own = frozen, other = peer ?: event.other))+s.archive))
    }
}
