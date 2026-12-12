package com.cliperoo.app.core

import com.cliperoo.app.data.*
import com.cliperoo.app.wellbeing.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class FinalIntegrationTest {
    private class JsonStore(var raw: String = LocalStateJson.encode(LocalState())) : LocalStore {
        override fun load() = LocalStateJson.decode(raw)
        override fun save(state: LocalState) { raw = LocalStateJson.encode(state) }
    }

    @Test fun demoRoundTripRestoresBothPapersAndSelection() = runBlocking {
        val store = JsonStore()
        val app = AppController(store, DemoWellbeing(), DemoSocial())
        app.name("Ana 🌿")
        app.style("rose")
        app.toggleSticker("moon")
        app.signature("book")
        app.toggleApp("selected.package")
        app.simulate(45)
        val before = app.state.value.profile.snapshot(PaperFinish.FOLDED)
        app.demoClip()
        app.toggleSticker("moon")
        app.signature("cat")
        val restored = JsonStore(store.raw).load()
        assertEquals(app.state.value, restored)
        assertEquals(before, restored.archive.single().own)
        assertEquals(DemoSocial.friend.snapshot(), restored.archive.single().other)
        assertEquals(setOf("selected.package"), restored.selectedApps)
        assertEquals(45, restored.wellbeing.strain)
    }

    @Test fun legacyArchiveHasNoVisualDescriptorAndRemainsReadable() {
        val raw = """{"profile":{"id":"a","name":"A","signature":"cat","paper":{"style":"cream","stickers":[]}},
          "apps":[],"archive":[{"id":"old","time":1,
          "own":{"id":"a","name":"A","signature":"cat","paper":{"style":"cream","stickers":[]}},
          "other":{"id":"b","name":"B","signature":"star","paper":{"style":"sage","stickers":[]}}}]}"""
        val memory = LocalStateJson.decode(raw).archive.single()
        assertNull(memory.other.finish)
        assertEquals("sage", memory.other.paper.style)
        assertEquals("b", memory.other.userId)
    }

    @Test fun usageCheckpointRoundTripKeepsCursorAndFractionalRecovery() {
        val before = BehavioralCheckpoint(
            rawStrain = 42.375, lastProcessedAtMs = 501234, lastBootCount = 3,
            awayStreakMinutes = 2.25, lastTrackedSelectedApps = setOf("local.only"),
            recentOpeningTimestampsMs = listOf(305000L),
            lastOpeningByPackageMs = mapOf("local.only" to 305000L)
        )
        assertEquals(before, CheckpointJson.decode(CheckpointJson.encode(before)))
    }

    @Test fun missingFirebaseIsExplicitAndNeverSubstitutesDemo() = runBlocking {
        val store = JsonStore()
        AppController(store, DemoWellbeing(), DemoSocial()).demoClip()
        val before = store.raw
        val app = AppController(store, DemoWellbeing(), FirebaseSocialGateway(UnconfiguredSocialBackend("missing")))
        app.session.signIn()
        assertFalse(app.session.state.value.signedIn)
        assertTrue(app.session.state.value.error.orEmpty().contains("Firebase"))
        app.demoClip()
        assertTrue(app.state.value.archive.isEmpty())
        assertEquals(before, store.raw)
    }

    @Test fun restoredLiveAccountKeepsReceivedSealAndFrozenMemory() = runBlocking {
        val cloud = InMemoryFirebaseStore()
        fun client(uid: String) = AppController(JsonStore(), DemoWellbeing(),
            FirebaseSocialGateway(InMemorySocialBackend(cloud, uid)))
        val host = client("host")
        val guest = client("guest")
        host.session.signIn()
        guest.session.signIn()
        host.signature("flower")
        guest.signature("book")
        host.toggleSticker("cat")
        host.session.saveProfile()
        host.session.create()
        val qr = ClipQrCodec.encodePayload(host.session.state.value.code!!)
        guest.session.join(ClipQrCodec.parseCode(qr))
        host.session.refreshPreview()
        guest.session.refreshPreview()
        host.session.confirm(host.session.state.value.preview!!)
        guest.session.refreshArchive()
        assertTrue(guest.state.value.archive.isEmpty())
        guest.session.confirm(guest.session.state.value.preview!!)
        host.signature("heart")
        host.toggleSticker("cat")
        host.session.saveProfile()
        val restored = client("host")
        restored.session.signIn()
        restored.session.refreshArchive()
        val state = restored.state.value
        assertEquals("heart", state.profile.signature)
        assertTrue(state.profile.paper.stickers.isEmpty())
        assertEquals("flower", state.archive.single().own.signature)
        assertEquals("cat", state.archive.single().own.paper.stickers.single().id)
        assertEquals(setOf("book"), receivedStickersFromArchive(state.archive))
    }
}
