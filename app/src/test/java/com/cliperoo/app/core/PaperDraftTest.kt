package com.cliperoo.app.core

import com.cliperoo.app.data.*
import com.cliperoo.app.wellbeing.DemoWellbeing
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PaperDraftTest {
    private val photo = PhotoSticker(StickerImage.fromBytes(Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAwAAAAMCAYAAABWdVznAAAAFklEQVR4nGPoWHXmPymYYVTDqAbsGADhF65gng6+xgAAAABJRU5ErkJggg=="
    )))
    private val original = Profile("u", "Saved", "photo", Paper("rose", listOf(Sticker("star", .2f, .4f)), listOf(photo)))

    private class JsonStore(initial: LocalState) : LocalStore {
        private var encoded = LocalStateJson.encode(initial)
        override fun load() = LocalStateJson.decode(encoded)
        override fun save(state: LocalState) { encoded = LocalStateJson.encode(state) }
    }

    @Test fun normalizedPlacementAndSlidersShareTheDraft() = runBlocking {
        val store = JsonStore(LocalState(original))
        val app = AppController(store, DemoWellbeing(), DemoSocial())
        app.beginPaperEdit()
        app.movePaperSticker(photo.image.id, 1.3f, -.3f)
        assertEquals(1f, app.paperDraft.value!!.paper.photos.single().x, 0f)
        assertEquals(0f, app.paperDraft.value!!.paper.photos.single().y, 0f)
        app.movePaperSticker("star", .4f, .5f, rotation = 30f, scale = 1.5f)
        assertEquals(original, store.load().profile)
        assertTrue(app.savePaperEdit())
        assertEquals(1.5f, store.load().profile.paper.stickers.single().scale, 0f)
    }

    @Test fun discardLeavesExactSavedPaperAndArchiveAcrossRestart() = runBlocking {
        val frozen = ClipEvent("old", 1, original.snapshot(), Profile("peer").snapshot())
        val store = JsonStore(LocalState(original, archive = listOf(frozen)))
        val app = AppController(store, DemoWellbeing(), DemoSocial())
        app.beginPaperEdit()
        app.toggleSticker("star")
        app.toggleSticker("book")
        app.placePhoto(photo.copy(x = .8f, y = .2f, scale = 1.8f, rotation = 55f))
        app.removePhoto(photo.image)
        app.signature("book")
        app.style("grid")
        app.paperColor("#789ABC")
        app.name("Draft")
        app.simulate(50)
        assertEquals(original, app.state.value.profile)
        assertEquals(original, store.load().profile)
        assertEquals("Draft", app.paperDraft.value?.name)
        assertEquals("#789ABC", app.paperDraft.value?.paper?.baseColor)
        app.discardPaperEdit()
        assertNull(app.paperDraft.value)
        val restarted = AppController(store, DemoWellbeing(), DemoSocial()).state.value
        assertEquals(original, restarted.profile)
        assertEquals(listOf(frozen), restarted.archive)
        assertEquals(app.state.value.wellbeing, restarted.wellbeing)
        assertTrue(restarted.wellbeing.strain > 0)
    }

    @Test fun removeAllAffectsOnlyTheOpenDraftUntilExplicitSave() = runBlocking {
        val saved = original.copy(paper = original.paper.copy(baseColor = "#789ABC"))
        val offer = Profile("peer", paper = original.paper).snapshot().copy(signature = NO_LEGACY_SEAL, gift = StickerGift(StickerGift.Kind.PHOTO, 0))
        val frozen = ClipEvent("old", 1, saved.snapshot(), offer)
        val store = JsonStore(LocalState(saved, archive = listOf(frozen)))
        val app = AppController(store, DemoWellbeing(), DemoSocial())
        app.removeAllPaperPlacements()
        assertEquals(saved, app.state.value.profile)
        app.beginPaperEdit()
        app.removeAllPaperPlacements()
        val empty = saved.paper.copy(stickers = emptyList(), photos = emptyList())
        assertEquals(empty, app.paperDraft.value?.paper)
        assertEquals(saved, store.load().profile)
        app.discardPaperEdit()
        app.beginPaperEdit()
        assertEquals(saved.paper, app.paperDraft.value?.paper)
        app.removeAllPaperPlacements()
        app.simulate(45)
        val wellbeing = app.state.value.wellbeing
        assertTrue(app.savePaperEdit())
        assertEquals(empty, store.load().profile.paper)
        assertEquals(wellbeing, store.load().wellbeing)
        assertEquals(listOf(frozen), store.load().archive)
        assertEquals(listOf(photo.image), store.load().archive.receivedBy(saved.id).photos)
    }

    @Test fun saveCommitsLocalChangesAndLiveWritesOnlyOnExplicitSave() = runBlocking {
        val store = JsonStore(LocalState(original))
        val demo = AppController(store, DemoWellbeing(), DemoSocial())
        demo.beginPaperEdit()
        demo.toggleSticker("book")
        assertTrue(demo.savePaperEdit())
        assertEquals(demo.state.value.profile, store.load().profile)
        assertTrue(store.load().profile.paper.stickers.any { it.id == "book" })

        val db = InMemoryFirebaseStore()
        val remote = InMemorySocialBackend(db, original.id)
        remote.upsertUserProfile(original.id, original)
        val live = AppController(store, DemoWellbeing(), FirebaseSocialGateway(remote))
        live.session.signIn()
        live.beginPaperEdit()
        live.style("cream")
        assertEquals(original, remote.fetchUserProfile(original.id)?.profile)
        live.discardPaperEdit()
        assertEquals(original, live.state.value.profile)
        assertEquals(original, remote.fetchUserProfile(original.id)?.profile)

        live.beginPaperEdit()
        val moved = photo.copy(x = .8f, scale = 1.6f, rotation = 45f)
        assertTrue(live.placePhoto(moved, asSeal = true))
        db.offline = true
        assertFalse(live.savePaperEdit())
        assertEquals(original, live.state.value.profile)
        assertEquals(moved, live.paperDraft.value?.paper?.photos?.single())
        db.offline = false
        assertTrue(live.savePaperEdit())
        assertEquals(moved, remote.fetchUserProfile(original.id)?.profile?.paper?.photos?.single())
        assertEquals(moved, live.state.value.profile.paper.photos.single())
    }
}
