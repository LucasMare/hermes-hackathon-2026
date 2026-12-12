package com.cliperoo.app.core

import com.cliperoo.app.data.DemoSocial
import com.cliperoo.app.wellbeing.DemoWellbeing
import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class IntegrationTest {
    private class Store(var saved: LocalState = LocalState()) : LocalStore {
        override fun load() = saved
        override fun save(state: LocalState) { saved = state }
    }

    @Test fun demoRestartPreservesChoicesAndFrozenMemory() = runBlocking {
        val store = Store()
        val app = AppController(store, DemoWellbeing(), DemoSocial())
        app.name("Alex")
        app.toggleSticker("moon")
        app.signature("book")
        app.toggleApp(appOptions.first().id)
        app.simulate(30)
        app.demoClip()
        app.toggleSticker("moon")
        app.signature("star")
        app.simulate(-25)
        val restored = AppController(store, DemoWellbeing(), DemoSocial())
        restored.refresh()
        val s = restored.state.value
        assertEquals(app.state.value, s)
        assertEquals(5, s.wellbeing.strain)
        assertEquals(setOf(appOptions.first().id), s.selectedApps)
        assertTrue(s.profile.paper.stickers.isEmpty())
        val event = s.archive.single()
        assertEquals("book", event.own.signature)
        assertEquals("moon", event.own.paper.stickers.single().id)
        assertEquals("demo-friend", event.other.userId)
    }

    @Test fun liveUsageRunsOffMainAndNeverPersistsOverDemo() = runBlocking {
        val caller = Thread.currentThread()
        val store = Store(LocalState(wellbeing = WellbeingState(32)))
        val usage = object : WellbeingGateway by DemoWellbeing() {
            override val mode = Mode.LIVE
            override fun read(selectedApps: Set<String>, previous: WellbeingState): WellbeingState {
                assertNotSame(caller, Thread.currentThread())
                if (previous.available) error("permission revoked")
                return WellbeingState(17)
            }
        }
        val app = AppController(store, usage, DemoSocial(), this)
        app.refresh()
        app.refresh()
        app.name("During read")
        coroutineContext.job.children.toList().joinAll()
        app.simulate(50)
        app.demoClip()
        assertEquals(WellbeingState(17, false), app.state.value.wellbeing)
        assertEquals("During read", app.state.value.archive.single().own.name)
        assertEquals(32, store.saved.wellbeing.strain)
    }

    private class Backend : ConsentGateway, SocialGateway by DemoSocial() {
        override val mode = Mode.LIVE
        val user = Profile("uid")
        var result = ConsentPreview(ClipInvitation("opaque", Long.MAX_VALUE),
            user.snapshot(), Profile("peer").snapshot(), false, false)
        val confirmations = mutableListOf<ConsentPreview>()
        override suspend fun signIn(local: Profile) = user
        override suspend fun createInvitation(profile: Profile, finish: PaperFinish?, offer: ClipStickerOffer?, appearance: PaperAppearance?) = result.invitation
        override suspend fun joinInvitation(code: String, profile: Profile, finish: PaperFinish?, offer: ClipStickerOffer?, appearance: PaperAppearance?) {
            if (code != result.invitation.code) error("Offline")
        }
        override suspend fun preview(code: String) = result
        override suspend fun confirm(preview: ConsentPreview) { confirmations.add(preview) }
        override suspend fun loadArchive(profile: Profile) =
            listOf(ClipEvent("id", 1, result.own, result.other!!))
    }

    @Test fun liveConsentUsesShownPairAndKeepsDemoSeparate() = runBlocking {
        val store = Store()
        AppController(store, DemoWellbeing(), DemoSocial()).demoClip()
        val demo = store.saved
        val backend = Backend()
        val app = AppController(store, DemoWellbeing(), backend)
        val session = app.session
        app.demoClip()
        assertTrue(app.state.value.archive.isEmpty())
        session.create()
        assertNotNull(session.state.value.error)
        session.signIn()
        session.create()
        session.refreshPreview()
        val shown = session.state.value.preview!!
        app.name("Later edit")
        session.confirm(shown.copy(other = Profile("different").snapshot()))
        assertTrue(backend.confirmations.isEmpty())
        session.confirm(shown)
        session.confirm(shown)
        assertEquals(listOf(shown), backend.confirmations)
        assertTrue(app.state.value.archive.isEmpty())
        session.refreshArchive()
        assertEquals(shown.own, app.state.value.archive.single().own)
        assertEquals(demo, store.saved)
    }

    @Test fun expiredOrIncompletePreviewCannotConfirm() = runBlocking {
        val backend = Backend()
        val session = AppController(Store(), DemoWellbeing(), backend).session
        session.signIn()
        session.join("opaque")
        for (invalid in listOf(backend.result.copy(other = null),
            backend.result.copy(invitation = ClipInvitation("opaque", 0)))) {
            backend.result = invalid
            session.refreshPreview()
            session.confirm(invalid)
            assertNotNull(session.state.value.error)
            assertFalse(session.state.value.loading)
        }
        assertTrue(backend.confirmations.isEmpty())
    }

    @Test fun failedJoinClearsOldConsentAndDoesNotFabricateSuccess() = runBlocking {
        val backend = Backend()
        val app = AppController(Store(), DemoWellbeing(), backend)
        val session = app.session
        session.signIn()
        session.create()
        session.refreshPreview()
        val old = session.state.value.preview!!
        session.join("unreachable")
        assertNotNull(session.state.value.error)
        assertNull(session.state.value.preview)
        assertNull(session.state.value.code)
        session.confirm(old)
        assertTrue(backend.confirmations.isEmpty())
        assertTrue(app.state.value.archive.isEmpty())
    }
}
