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
    private val scope: CoroutineScope? = null,
    private val clipperMaterial: () -> ClipperMaterial = { ClipperMaterial.PLASTIC }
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
    private fun update(s: LocalState, save: (LocalState) -> Unit = store::save) {
        save(s.copy(
            profile = if (liveSocial) demo.profile else s.profile,
            archive = if (liveSocial) demo.archive else s.archive,
            wellbeing = if (liveUsage) demo.wellbeing else s.wellbeing
        ))
        mutable.value = s
    }

    private var paperGeometry: PaperGeometry? = null
    internal fun setPaperGeometry(geometry: PaperGeometry) { paperGeometry = geometry }
    internal fun paperAppearance(): PaperAppearance? = paperGeometry?.let { PaperAppearance(it, clipperMaterial()) }

    val session = SocialSession(social, state, ::paperAppearance) { next ->
        mutable.value = if (next.profile.id == state.value.profile.id) next
            else next.copy(selectedApps = store.load().selectedApps)
    }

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
    fun toggleApp(id: String, refreshUsage: Boolean = true) {
        val s = state.value
        val apps = if (id in s.selectedApps) s.selectedApps - id else s.selectedApps + id
        selectApps(apps, refreshUsage)
    }

    internal fun selectApps(apps: Set<String>, refreshUsage: Boolean) {
        update(state.value.copy(selectedApps = apps), store::saveSelectedApps)
        if (liveUsage && refreshUsage) refresh()
    }
    fun toggleSticker(id: String) {
        if(id !in stickerCatalog) return
        val profile = editableProfile(); val p = profile.paper; val n = p.stickers.size
        val next=if(p.stickers.any { it.id==id }) p.stickers.filterNot { it.id==id } else p.stickers+Sticker(id, .12f+(n%3)*.32f, .22f+(n/3)*.24f, if(n%2==0) -8f else 8f)
        val updated = p.copy(stickers = next)
        if (PaperCapacity.fits(updated)) applyProfileEdit(profile.copy(paper = updated))
    }
    internal fun placeReceivedSticker(id: String): Boolean {
        val profile = draft.value?.takeIf { it.id == state.value.profile.id } ?: return false
        if (id !in stickerCatalog) return false
        val paper = profile.paper
        val slot = paper.stickers.size + paper.photos.size
        val sticker = Sticker(id, .26f + (slot % 4) * .16f, .27f + ((slot / 4) % 5) * .13f)
        val updated = paper.copy(stickers = paper.stickers + sticker)
        if (!PaperCapacity.fits(updated)) return false
        applyProfileEdit(profile.copy(paper = updated))
        return true
    }

    fun movePaperSticker(id: String, x: Float, y: Float, rotation: Float? = null, scale: Float? = null) {
        val profile = draft.value?.takeIf { it.id == state.value.profile.id } ?: return
        val paper = profile.paper
        val nextScale = scale?.coerceIn(stickerScaleRange)
        val nx = x.coerceIn(0f, 1f)
        val ny = y.coerceIn(0f, 1f)
        val stickerIndex = if (id.startsWith("sticker:")) id.substringAfter(':').toIntOrNull()
            else paper.stickers.indexOfFirst { it.id == id }
        val photoIndex = if (id.startsWith("photo:")) id.substringAfter(':').toIntOrNull()
            else paper.photos.indexOfFirst { it.image.id == id }
        applyProfileEdit(profile.copy(paper = paper.copy(
            stickers = paper.stickers.mapIndexed { index, sticker ->
                if (index == stickerIndex) sticker.copy(x = nx, y = ny, rotation = rotation ?: sticker.rotation,
                    scale = nextScale ?: sticker.scale) else sticker
            },
            photos = paper.photos.mapIndexed { index, photo ->
                if (index == photoIndex) photo.copy(x = nx, y = ny, rotation = rotation ?: photo.rotation,
                    scale = nextScale ?: photo.scale) else photo
            }
        )))
    }

    fun placePhoto(photo: PhotoSticker, asSeal: Boolean = false): Boolean {
        val profile = editableProfile()
        val current = profile.paper.photos
        val photos = if (asSeal) listOf(photo) + current.filterNot { it.image == photo.image } else current + photo
        val updated = profile.paper.copy(photos = photos)
        if (!PaperCapacity.fits(updated)) return false
        applyProfileEdit(profile.copy(paper = updated, signature = if (asSeal) PhotoSticker.SIGNATURE else profile.signature))
        return true
    }

    fun removePhoto(image: StickerImage) {
        removePaperPlacement(photoPlacementKey(editableProfile().paper.photos.indexOfFirst { it.image == image }))
    }

    internal fun removeAllPaperPlacements() {
        val profile = draft.value?.takeIf { it.id == state.value.profile.id } ?: return
        val signature = if (profile.signature == PhotoSticker.SIGNATURE) "moon" else profile.signature
        applyProfileEdit(profile.copy(
            signature = signature,
            paper = profile.paper.copy(stickers = emptyList(), photos = emptyList())
        ))
    }

    internal fun removePaperPlacement(id: String) {
        val profile = editableProfile()
        val paper = profile.paper
        val index = id.substringAfter(':').toIntOrNull() ?: return
        val updated = when {
            id.startsWith("photo:") && index in paper.photos.indices ->
                paper.copy(photos = paper.photos.filterIndexed { i, _ -> i != index })
            id.startsWith("sticker:") && index in paper.stickers.indices ->
                paper.copy(stickers = paper.stickers.filterIndexed { i, _ -> i != index })
            else -> return
        }
        val signature = if (profile.signature == PhotoSticker.SIGNATURE &&
            (updated.photos.isEmpty() || paper.photos.firstOrNull() != updated.photos.firstOrNull())) "moon" else profile.signature
        applyProfileEdit(profile.copy(signature = signature, paper = updated))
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
