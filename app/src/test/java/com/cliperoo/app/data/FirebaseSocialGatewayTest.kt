package com.cliperoo.app.data

import com.cliperoo.app.core.AppController
import com.cliperoo.app.core.LocalState
import com.cliperoo.app.core.LocalStore
import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.Profile
import com.cliperoo.app.core.ClipStickerOffer
import com.cliperoo.app.core.StickerGift
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.wellbeing.DemoWellbeing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class FirebaseSocialGatewayTest {

    private class MemoryLocalStore(var saved: LocalState = LocalState()) : LocalStore {
        override fun load(): LocalState = saved
        override fun save(state: LocalState) { saved = state }
    }

    private fun gatewayFor(store: InMemoryFirebaseStore): Pair<InMemorySocialBackend, FirebaseSocialGateway> {
        val backend = InMemorySocialBackend(store)
        return backend to FirebaseSocialGateway(backend = backend, clock = store::nowMillis)
    }

    @Test fun changingOffersClearsConsentAndOnlyFinalOffersGrantAssets() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, host) = gatewayFor(store)
        val (_, guest) = gatewayFor(store)
        val (_, stranger) = gatewayFor(store)
        val alice = host.signIn(Profile(name = "Alice", paper = Paper(stickers = listOf(
            Sticker("star", .25f, .3f), Sticker("cat", .5f, .6f)))))
        val bob = guest.signIn(Profile(name = "Bob", paper = Paper(stickers = listOf(Sticker("book", .25f, .3f)))))
        stranger.signIn(Profile(name = "Charlie"))
        val code = host.createInvitation(alice, offer = ClipStickerOffer()).code
        guest.joinInvitation(code, bob, offer = ClipStickerOffer())
        val aliceGift = StickerGift(StickerGift.Kind.STICKER, 1)
        val bobGift = StickerGift(StickerGift.Kind.STICKER, 0)
        val originalHost = host.preview(code)
        try {
            stranger.updateOffer(originalHost, aliceGift)
            fail("A stranger cannot edit the offer.")
        } catch (_: SocialException.IdentityMismatch) {}
        try {
            host.updateOffer(originalHost, bobGift.copy(index = 99))
            fail("An out-of-bounds offer must be rejected.")
        } catch (_: SocialException.InvalidProfile) {}
        host.updateOffer(originalHost, aliceGift)
        val reviewed = guest.preview(code)
        host.confirm(host.preview(code))
        guest.updateOffer(reviewed, bobGift)
        assertFalse(host.preview(code).ownConfirmed)
        assertFalse(guest.preview(code).ownConfirmed)
        try {
            guest.confirm(reviewed)
            fail("Consent for a stale pair must not carry forward.")
        } catch (_: SocialException.SnapshotMismatch) {}
        assertTrue(host.loadArchive(alice).isEmpty())
        val hostReview = host.preview(code)
        val guestReview = guest.preview(code)
        host.confirm(hostReview)
        guest.confirm(guestReview)
        guest.confirm(guestReview)
        assertEquals(1, store.events.size)
        val aliceArchive = host.loadArchive(alice)
        val bobArchive = guest.loadArchive(bob)
        assertEquals(listOf("book"), aliceArchive.receivedBy(alice.id).symbols)
        assertEquals(listOf("cat"), (bobArchive + bobArchive).receivedBy(bob.id).symbols)
        assertTrue(aliceArchive.receivedBy(bob.id).symbols.isEmpty())
        assertEquals(alice.paper, aliceArchive.single().own.paper)
        assertEquals(bob.paper, bobArchive.single().own.paper)
    }

    @Test
    fun anonymousSignInReusesExistingUidAndSeparatesFromDemoUuid() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, gateway) = gatewayFor(store)

        assertEquals(Mode.LIVE, gateway.mode)

        val localDemo = Profile(
            id = "local-demo-uuid",
            name = "Alice",
            signature = "moon",
            paper = Paper("cream", listOf(Sticker("moon", 0.2f, 0.3f, -8f)))
        )
        val signedIn = gateway.signIn(localDemo)
        assertNotEquals("local-demo-uuid", signedIn.id)
        assertTrue(signedIn.id.startsWith("anon-"))
        assertEquals("Alice", signedIn.name)

        val updated = signedIn.copy(name = "Alice Cloud", signature = "star")
        gateway.saveProfile(updated)

        val secondSignIn = gateway.signIn(localDemo.copy(name = "Different Local Name"))
        assertEquals(signedIn.id, secondSignIn.id)
        assertEquals("Alice Cloud", secondSignIn.name)
        assertEquals("star", secondSignIn.signature)
    }

    @Test
    fun twoDeviceConsentGatewayRequiresBothConsentsAndPreservesImmutableSnapshots() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, aliceGateway) = gatewayFor(store)
        val (_, bobGateway) = gatewayFor(store)

        var alice = aliceGateway.signIn(
            Profile(
                name = "Alice",
                signature = "moon",
                paper = Paper("cream", listOf(Sticker("moon", 0.1f, 0.2f, -8f)))
            )
        )
        var bob = bobGateway.signIn(
            Profile(
                name = "Bob",
                signature = "cat",
                paper = Paper("sage", listOf(Sticker("cat", 0.4f, 0.5f, 8f)))
            )
        )
        assertNotEquals(alice.id, bob.id)

        // Alice creates invite + QR payload; before Bob joins, other is null
        val invite = aliceGateway.createInvitation(alice, com.cliperoo.app.core.PaperFinish.RUMPLED)
        val waitingPreview = aliceGateway.preview(invite.code)
        assertNull(waitingPreview.other)
        assertFalse(waitingPreview.ownConfirmed)

        val parsedFromQr = ClipQrCodec.parseCode(aliceGateway.qrPayloadFor(invite))
        val parsedFromManual = ClipQrCodec.parseCode(aliceGateway.manualCodeFor(invite))
        assertEquals(invite.code, parsedFromQr)
        assertEquals(invite.code, parsedFromManual)

        // Bob joins
        bobGateway.joinInvitation(parsedFromQr, bob)

        // Both see exact frozen snapshots via preview() and observeInvitation()
        assertEquals(com.cliperoo.app.core.PaperFinish.RUMPLED, bobGateway.preview(invite.code).other?.finish)
        val alicePreview = aliceGateway.preview(invite.code)
        val bobPreview = bobGateway.preview(invite.code)
        assertEquals("Bob", alicePreview.other?.name)
        assertEquals("Alice", bobPreview.other?.name)
        assertEquals(InvitationStatus.JOINED, aliceGateway.observeInvitation(invite.code).first()?.status)

        // One-party confirmation is NOT enough
        aliceGateway.confirm(alicePreview)
        assertTrue(aliceGateway.loadArchive(alice).isEmpty())
        assertTrue(bobGateway.loadArchive(bob).isEmpty())

        // Second-party confirmation completes atomically
        store.nowMillis += 1_000L
        bobGateway.confirm(bobPreview)

        val aliceArchive = aliceGateway.loadArchive(alice)
        val bobArchive = bobGateway.loadArchive(bob)
        assertEquals(1, aliceArchive.size)
        assertEquals(1, bobArchive.size)

        // Viewer-relative own/other ordering
        assertEquals(alice.id, aliceArchive[0].own.userId)
        assertEquals(bob.id, aliceArchive[0].other.userId)
        assertEquals(bob.id, bobArchive[0].own.userId)
        assertEquals(alice.id, bobArchive[0].other.userId)

        // Signature exchange gives recipient a copy without removing owner's original
        assertEquals(setOf("cat"), receivedStickersFromArchive(aliceGateway.loadArchive(alice)))
        assertEquals(setOf("moon"), receivedStickersFromArchive(bobGateway.loadArchive(bob)))
        assertEquals("moon", alice.signature)
        assertEquals("cat", bob.signature)

        // Editing live Paper later does NOT alter archived snapshots
        alice = alice.copy(
            name = "Alice Later",
            signature = "coffee",
            paper = Paper("rose", emptyList())
        )
        aliceGateway.saveProfile(alice)
        val aliceArchiveAfterEdit = aliceGateway.loadArchive(alice)
        val bobArchiveAfterEdit = bobGateway.loadArchive(bob)
        assertEquals("Alice", aliceArchiveAfterEdit[0].own.name)
        assertEquals("cream", aliceArchiveAfterEdit[0].own.paper.style)
        assertEquals(1, aliceArchiveAfterEdit[0].own.paper.stickers.size)
        assertEquals("Alice", bobArchiveAfterEdit[0].other.name)
    }

    @Test
    fun socialSessionEndToEndWorksWithLiveSocialAndDemoWellbeingIndependently() = runTest {
        val store = InMemoryFirebaseStore(nowMillis = System.currentTimeMillis())
        val (_, aliceGateway) = gatewayFor(store)
        val (_, bobGateway) = gatewayFor(store)

        val aliceDemoStore = MemoryLocalStore(
            LocalState(profile = Profile(id = "demo-a", name = "Demo Alice"))
        )
        val bobDemoStore = MemoryLocalStore(
            LocalState(profile = Profile(id = "demo-b", name = "Demo Bob"))
        )

        // Social is LIVE while wellbeing stays DEMO independently
        val aliceApp = AppController(aliceDemoStore, DemoWellbeing(), aliceGateway)
        val bobApp = AppController(bobDemoStore, DemoWellbeing(), bobGateway)

        aliceApp.simulate(30)
        assertEquals(30, aliceApp.state.value.wellbeing.strain)

        aliceApp.session.signIn()
        bobApp.session.signIn()
        assertTrue(aliceApp.session.state.value.signedIn)
        assertTrue(bobApp.session.state.value.signedIn)

        aliceApp.name("Alice Live")
        aliceApp.signature("flower")
        aliceApp.toggleSticker("moon")
        aliceApp.session.saveProfile()

        bobApp.name("Bob Live")
        bobApp.signature("book")
        bobApp.toggleSticker("cat")
        bobApp.session.saveProfile()

        aliceApp.session.create()
        val inviteCode = aliceApp.session.state.value.code!!
        bobApp.session.join(ClipQrCodec.formatManualCode(inviteCode))

        aliceApp.session.refreshPreview()
        bobApp.session.refreshPreview()
        val aliceShown = aliceApp.session.state.value.preview!!
        val bobShown = bobApp.session.state.value.preview!!
        assertEquals("Bob Live", aliceShown.other?.name)
        assertEquals("Alice Live", bobShown.other?.name)

        // Tampered preview cannot be confirmed
        val tampered = aliceShown.copy(other = aliceShown.other!!.copy(signature = "star"))
        aliceApp.session.confirm(tampered)
        assertNotNull(aliceApp.session.state.value.error)

        // Re-refresh preview and confirm exact frozen pair on both phones
        aliceApp.session.refreshPreview()
        bobApp.session.refreshPreview()
        aliceApp.session.confirm(aliceApp.session.state.value.preview!!)
        bobApp.session.confirm(bobApp.session.state.value.preview!!)
        assertNull(aliceApp.session.state.value.error)
        assertNull(bobApp.session.state.value.error)

        // Refresh archive on both phones
        aliceApp.session.refreshArchive()
        bobApp.session.refreshArchive()
        assertEquals(1, aliceApp.state.value.archive.size)
        assertEquals(1, bobApp.state.value.archive.size)
        assertEquals("book", aliceApp.state.value.archive.single().other.signature)
        assertEquals("flower", bobApp.state.value.archive.single().other.signature)

        // Editing live Paper after CLIP does not alter archived snapshots or demo local store
        aliceApp.style("rose")
        aliceApp.signature("heart")
        aliceApp.session.saveProfile()
        aliceApp.session.refreshArchive()
        assertEquals("cream", aliceApp.state.value.archive.single().own.paper.style)
        assertEquals("flower", aliceApp.state.value.archive.single().own.signature)
        assertEquals("demo-a", aliceDemoStore.saved.profile.id)
        assertTrue(aliceDemoStore.saved.archive.isEmpty())
    }

    @Test
    fun legacyConfirmInvitationPathIsRejectedBecauseItCannotBindBothSnapshots() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, aliceGateway) = gatewayFor(store)
        val alice = aliceGateway.signIn(Profile(name = "Alice"))

        try {
            aliceGateway.confirmInvitation("ABCDEFGHJKMNPQ23", alice)
            fail("Expected UnsupportedOperationException")
        } catch (_: UnsupportedOperationException) {
            // expected per docs/CONTRACTS.md
        }
    }

    @Test
    fun confirmRejectsMismatchedOwnOrOtherSnapshots() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, aliceGateway) = gatewayFor(store)
        val (_, bobGateway) = gatewayFor(store)

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "cat"))

        val invite = aliceGateway.createInvitation(alice)
        bobGateway.joinInvitation(invite.code, bob, com.cliperoo.app.core.PaperFinish.FOLDED)
        val alicePreview = aliceGateway.preview(invite.code)

        try {
            aliceGateway.confirm(
                alicePreview.copy(other = alicePreview.other!!.copy(signature = "heart"))
            )
            fail("Expected SnapshotMismatch when other snapshot differs")
        } catch (_: SocialException.SnapshotMismatch) {
            // expected
        }

        try {
            aliceGateway.confirm(
                alicePreview.copy(own = alicePreview.own.copy(name = "Changed"))
            )
            fail("Expected SnapshotMismatch when own snapshot differs")
        } catch (_: SocialException.SnapshotMismatch) {
            // expected
        }
    }

    @Test
    fun joinerCanConfirmFirstAndCompletedPreviewReflectsBothConfirmations() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, aliceGateway) = gatewayFor(store)
        val (_, bobGateway) = gatewayFor(store)

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "flower"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "book"))

        val invite = aliceGateway.createInvitation(alice)
        bobGateway.joinInvitation(invite.code, bob)

        val bobPreview = bobGateway.preview(invite.code)
        bobGateway.confirm(bobPreview)
        assertTrue(bobGateway.loadArchive(bob).isEmpty())

        val alicePreview = aliceGateway.preview(invite.code)
        assertTrue(alicePreview.otherConfirmed)
        assertFalse(alicePreview.ownConfirmed)
        aliceGateway.confirm(alicePreview)

        val finalAlicePreview = aliceGateway.preview(invite.code)
        assertTrue(finalAlicePreview.ownConfirmed)
        assertTrue(finalAlicePreview.otherConfirmed)
        assertEquals(1, store.events.size)
        assertEquals(1, aliceGateway.loadArchive(alice).size)
        assertEquals(1, bobGateway.loadArchive(bob).size)
    }

    @Test
    fun selfClipAndThirdPartyHijackAndUnauthorizedReadsAreBlocked() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, aliceGateway) = gatewayFor(store)
        val (_, bobGateway) = gatewayFor(store)
        val (_, charlieGateway) = gatewayFor(store)

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "cat"))
        val charlie = charlieGateway.signIn(Profile(name = "Charlie", signature = "star"))

        val invite = aliceGateway.createInvitation(alice)

        try {
            aliceGateway.joinInvitation(invite.code, alice)
            fail("Expected SelfClipNotAllowed")
        } catch (_: SocialException.SelfClipNotAllowed) {
            // expected
        }

        bobGateway.joinInvitation(invite.code, bob)

        try {
            charlieGateway.joinInvitation(invite.code, charlie)
            fail("Expected InvitationAlreadyClaimed")
        } catch (_: SocialException.InvitationAlreadyClaimed) {
            // expected
        }

        try {
            charlieGateway.preview(invite.code)
            fail("Expected PermissionDenied")
        } catch (_: SocialException.PermissionDenied) {
            // expected
        }

        aliceGateway.confirm(aliceGateway.preview(invite.code))
        bobGateway.confirm(bobGateway.preview(invite.code))
        assertTrue(charlieGateway.loadArchive(charlie).isEmpty())
    }

    @Test
    fun expiredAndCancelledInvitationsAreRejected() = runTest {
        val store = InMemoryFirebaseStore()
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store), inviteTtlSeconds = 60, clock = store::nowMillis)
        val bobGateway = FirebaseSocialGateway(InMemorySocialBackend(store), inviteTtlSeconds = 60, clock = store::nowMillis)

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "cat"))

        val expiredInvite = aliceGateway.createInvitation(alice)
        store.nowMillis += 61_000L
        try {
            bobGateway.joinInvitation(expiredInvite.code, bob)
            fail("Expected InvitationExpired")
        } catch (_: SocialException.InvitationExpired) {
            // expected
        }

        val cancelledInvite = aliceGateway.createInvitation(alice)
        val cancelledState = aliceGateway.cancelInvitation(cancelledInvite.code, alice)
        assertEquals(InvitationStatus.CANCELLED, cancelledState.status)

        try {
            bobGateway.joinInvitation(cancelledInvite.code, bob)
            fail("Expected InvitationCancelled")
        } catch (_: SocialException.InvitationCancelled) {
            // expected
        }
    }

    @Test
    fun unconfiguredAndOfflineErrorsFailExplicitlyWithoutFakeFallback() = runTest {
        val unconfigured = FirebaseSocialGateway(UnconfiguredSocialBackend("Missing google-services.json"))
        try {
            unconfigured.signIn(Profile(name = "Alice"))
            fail("Expected NotConfigured")
        } catch (_: SocialException.NotConfigured) {
            // expected
        }

        val store = InMemoryFirebaseStore()
        val (_, aliceGateway) = gatewayFor(store)
        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))

        try {
            aliceGateway.simulateClip(alice)
            fail("Expected UnsupportedOperationException")
        } catch (_: UnsupportedOperationException) {
            // expected
        }

        store.offline = true
        try {
            aliceGateway.createInvitation(alice)
            fail("Expected NetworkUnavailable")
        } catch (_: SocialException.NetworkUnavailable) {
            // expected
        }

        try {
            aliceGateway.loadArchive(alice)
            fail("Expected NetworkUnavailable")
        } catch (_: SocialException.NetworkUnavailable) {
            // expected
        }
    }

    @Test
    fun profileValidationRejectsMismatchedIdentityAndInvalidStickers() = runTest {
        val store = InMemoryFirebaseStore()
        val (_, aliceGateway) = gatewayFor(store)
        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))

        try {
            aliceGateway.saveProfile(alice.copy(id = "different-uid"))
            fail("Expected IdentityMismatch")
        } catch (_: SocialException.IdentityMismatch) {
            // expected
        }

        try {
            aliceGateway.saveProfile(alice.copy(signature = "https://evil.example/sticker.png"))
            fail("Expected InvalidProfile")
        } catch (_: SocialException.InvalidProfile) {
            // expected
        }
    }

    @Test
    fun deletingAccountRemovesCloudProfileWithoutCorruptingPartnersArchive() = runTest {
        val store = InMemoryFirebaseStore()
        val (aliceBackend, aliceGateway) = gatewayFor(store)
        val (_, bobGateway) = gatewayFor(store)

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "cat"))

        val invite = aliceGateway.createInvitation(alice)
        bobGateway.joinInvitation(invite.code, bob)
        aliceGateway.confirm(aliceGateway.preview(invite.code))
        bobGateway.confirm(bobGateway.preview(invite.code))

        aliceGateway.deleteAccount(alice)
        assertNull(store.users[alice.id])
        assertNull(aliceBackend.currentUid())

        val bobArchive = bobGateway.loadArchive(bob)
        assertEquals(1, bobArchive.size)
        assertEquals("Alice", bobArchive[0].other.name)
    }
}
