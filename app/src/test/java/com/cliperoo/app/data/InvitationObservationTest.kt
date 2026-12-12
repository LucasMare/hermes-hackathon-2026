package com.cliperoo.app.data

import com.cliperoo.app.core.*
import com.cliperoo.app.wellbeing.DemoWellbeing
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test

class InvitationObservationTest {
    private val store = InMemoryFirebaseStore()
    private fun client(uid: String, material: () -> ClipperMaterial = { ClipperMaterial.PLASTIC }) = AppController(object : LocalStore {
        override fun load() = LocalState()
        override fun save(state: LocalState) = Unit
    }, DemoWellbeing(), FirebaseSocialGateway(InMemorySocialBackend(store, uid)), clipperMaterial = material)

    @Test fun joinConfirmAndCompleteWithoutManualReads() = runBlocking {
        withTimeout(5000) {
            val a = client("host")
            val b = client("guest")
            val host = a.session
            val guest = b.session
            host.signIn()
            guest.signIn()
            host.create()
            val code = host.state.value.code!!
            val one = launch { host.observe(code) }
            host.state.first { it.preview != null }
            guest.join(ClipQrCodec.formatManualCode(code))
            val two = launch { guest.observe(guest.state.value.code!!) }
            val shown = host.state.first { it.preview?.other != null }.preview!!
            assertEquals("guest", shown.other?.userId)
            assertNull(shown.own.appearance)
            host.confirm(shown)
            val peer = guest.state.first { it.preview?.otherConfirmed == true }.preview!!
            assertTrue(a.state.value.archive.isEmpty())
            guest.confirm(peer)
            one.join()
            two.join()
            assertTrue(host.state.value.completed && guest.state.value.completed)
            assertEquals(a.state.value.archive.single().own, b.state.value.archive.single().other)
            host.observe(code)
            assertEquals(1, store.events.size)
            assertEquals(0, store.flowFor(code).subscriptionCount.value)
        }
    }

    @Test fun bothMaterialsAndMoodsStayFrozenAcrossConsentAndArchiveReload() = runBlocking {
        withTimeout(5000) {
            var material = ClipperMaterial.WOODEN
            val host = client("host") { material }
            val guest = client("guest")
            host.setPaperGeometry(PaperGeometry(317, 575))
            guest.setPaperGeometry(PaperGeometry(380, 745))
            host.session.signIn()
            guest.session.signIn()
            host.simulate(80)
            guest.simulate(40)
            host.session.create(ClipStickerOffer())
            val code = checkNotNull(host.session.state.value.code)
            material = ClipperMaterial.PLASTIC
            host.setPaperGeometry(PaperGeometry(550, 227))
            host.simulate(-80)
            guest.session.join(code, ClipStickerOffer())
            val ownObserver = launch { host.session.observe(code) }
            val peerObserver = launch { guest.session.observe(code) }
            val preview = checkNotNull(host.session.state.first { it.preview?.other != null }.preview)
            val other = checkNotNull(preview.other)
            assertEquals(PaperAppearance(PaperGeometry(317, 575), ClipperMaterial.WOODEN), preview.own.appearance)
            assertEquals(PaperAppearance(PaperGeometry(380, 745), ClipperMaterial.PLASTIC), other.appearance)
            assertEquals(ClipperMood.EXHAUSTED, preview.own.finish?.expression)
            assertEquals(ClipperMood.RESTLESS, other.finish?.expression)

            host.session.confirm(preview.copy(own = preview.own.copy(appearance = host.paperAppearance())))
            assertFalse(checkNotNull(host.session.state.value.preview).ownConfirmed)
            host.session.confirm(preview)
            guest.session.confirm(checkNotNull(guest.session.state.first { it.preview?.otherConfirmed == true }.preview))
            ownObserver.join()
            peerObserver.join()
            val memory = guest.state.value.archive.single()
            assertEquals(preview.own, memory.other)
            assertEquals(other, memory.own)
            assertEquals(memory, LocalStateJson.decode(LocalStateJson.encode(guest.state.value)).archive.single())
            guest.session.refreshArchive()
            assertEquals(memory, guest.state.value.archive.single())
        }
    }

    @Test fun listenerStopsAndReconnectsThenClosesOnCancellation() = runBlocking {
        withTimeout(5000) {
            val a = client("host").session
            val b = client("guest").session
            a.signIn()
            b.signIn()
            a.create()
            val code = a.state.value.code!!
            val first = launch { a.observe(code) }
            a.state.first { it.preview != null }
            first.cancelAndJoin()
            assertEquals(0, store.flowFor(code).subscriptionCount.value)
            b.join(code)
            val resumed = launch { a.observe(code) }
            a.state.first { it.preview?.other != null }
            b.cancel()
            resumed.join()
            assertNull(a.state.value.code)
            assertNull(a.state.value.error)
            assertNull(a.state.value.preview)
            assertEquals(code, a.invitationCancellation.value)
            assertEquals(code, b.invitationCancellation.value)
            assertTrue(a.consumeInvitationCancellation(code))
            a.observe(code)
            assertNull(a.invitationCancellation.value)
            assertFalse(a.consumeInvitationCancellation(code))

            a.create()
            val next = a.state.value.code!!
            assertNotEquals(code, next)
            assertNull(a.invitationCancellation.value)
            val observing = launch { a.observe(next) }
            a.state.first { it.preview != null }
            a.cancel()
            observing.join()
            assertEquals(next, a.invitationCancellation.value)
            assertNull(a.state.value.error)
            assertTrue(a.consumeInvitationCancellation(next))
            assertFalse(a.consumeInvitationCancellation(next))
        }
    }

    @Test fun expiredSnapshotNeverCompletes() = runBlocking {
        val a = client("host").session
        a.signIn()
        a.create()
        val code = a.state.value.code!!
        store.publishInvitation(store.invitations.getValue(code).copy(createdAtMillis = 1L))
        withTimeout(2000) { a.observe(code) }
        assertNull(a.state.value.code)
        assertFalse(a.state.value.completed)
    }
}
