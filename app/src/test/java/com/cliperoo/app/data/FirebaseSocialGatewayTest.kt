package com.cliperoo.app.data

import com.cliperoo.app.core.Mode
import com.cliperoo.app.core.Paper
import com.cliperoo.app.core.Profile
import com.cliperoo.app.core.Sticker
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class FirebaseSocialGatewayTest {

    @Test
    fun anonymousSignInReusesExistingUidAndSeparatesFromDemoUuid() = runTest {
        val store = InMemoryFirebaseStore()
        val backend = InMemorySocialBackend(store)
        val gateway = FirebaseSocialGateway(backend)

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

        // Subsequent signIn reuses exact same UID and preserves cloud edits
        val updated = signedIn.copy(name = "Alice Cloud", signature = "star")
        gateway.saveProfile(updated)

        val secondSignIn = gateway.signIn(localDemo.copy(name = "Different Local Name"))
        assertEquals(signedIn.id, secondSignIn.id)
        assertEquals("Alice Cloud", secondSignIn.name)
        assertEquals("star", secondSignIn.signature)
    }

    @Test
    fun twoDeviceClipRequiresBothConsentsAndPreservesImmutableSnapshots() = runTest {
        val store = InMemoryFirebaseStore()
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store))
        val bobGateway = FirebaseSocialGateway(InMemorySocialBackend(store))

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

        // Alice creates invite + QR payload
        val invite = aliceGateway.createInvitation(alice)
        val parsedFromQr = ClipQrCodec.parseCode(aliceGateway.qrPayloadFor(invite))
        val parsedFromManual = ClipQrCodec.parseCode(aliceGateway.manualCodeFor(invite))
        assertEquals(invite.code, parsedFromQr)
        assertEquals(invite.code, parsedFromManual)

        // Bob joins
        bobGateway.joinInvitation(parsedFromQr, bob)

        // Both see exact frozen snapshots before consenting
        val previewForAlice = aliceGateway.observeInvitation(invite.code).first()!!
        val previewForBob = bobGateway.observeInvitation(invite.code).first()!!
        assertEquals(InvitationStatus.JOINED, previewForAlice.status)
        assertEquals("Bob", previewForAlice.otherSnapshot(alice.id)?.name)
        assertEquals("Alice", previewForBob.otherSnapshot(bob.id)?.name)

        // One-party confirmation is NOT enough
        aliceGateway.confirmInvitation(invite.code, alice)
        assertTrue(aliceGateway.loadArchive(alice).isEmpty())
        assertTrue(bobGateway.loadArchive(bob).isEmpty())

        // Second-party confirmation completes atomically
        store.nowMillis += 1_000L
        bobGateway.confirmInvitation(invite.code, bob)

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
        assertEquals(setOf("cat"), aliceGateway.loadReceivedStickers(alice))
        assertEquals(setOf("moon"), bobGateway.loadReceivedStickers(bob))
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
    fun joinerCanConfirmFirstAndRepeatedConfirmIsIdempotent() = runTest {
        val store = InMemoryFirebaseStore()
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store))
        val bobGateway = FirebaseSocialGateway(InMemorySocialBackend(store))

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "flower"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "book"))

        val invite = aliceGateway.createInvitation(alice)
        bobGateway.joinInvitation(invite.code, bob)
        bobGateway.confirmInvitation(invite.code, bob)
        bobGateway.confirmInvitation(invite.code, bob) // idempotent while waiting
        assertTrue(bobGateway.loadArchive(bob).isEmpty())

        aliceGateway.confirmInvitation(invite.code, alice)
        aliceGateway.confirmInvitation(invite.code, alice) // idempotent replay after completion

        assertEquals(1, store.events.size)
        assertEquals(1, aliceGateway.loadArchive(alice).size)
        assertEquals(1, bobGateway.loadArchive(bob).size)
    }

    @Test
    fun selfClipAndThirdPartyHijackAndUnauthorizedReadsAreBlocked() = runTest {
        val store = InMemoryFirebaseStore()
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store))
        val bobGateway = FirebaseSocialGateway(InMemorySocialBackend(store))
        val charlieGateway = FirebaseSocialGateway(InMemorySocialBackend(store))

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "cat"))
        val charlie = charlieGateway.signIn(Profile(name = "Charlie", signature = "star"))

        val invite = aliceGateway.createInvitation(alice)

        // Self-CLIP blocked
        try {
            aliceGateway.joinInvitation(invite.code, alice)
            fail("Expected SelfClipNotAllowed")
        } catch (_: SocialException.SelfClipNotAllowed) {
            // expected
        }

        bobGateway.joinInvitation(invite.code, bob)

        // Third participant cannot join or read joined invitation
        try {
            charlieGateway.joinInvitation(invite.code, charlie)
            fail("Expected InvitationAlreadyClaimed")
        } catch (_: SocialException.InvitationAlreadyClaimed) {
            // expected
        }

        try {
            charlieGateway.getInvitationState(invite.code)
            fail("Expected PermissionDenied")
        } catch (_: SocialException.PermissionDenied) {
            // expected
        }

        // Complete exchange and confirm Charlie's archive stays empty
        aliceGateway.confirmInvitation(invite.code, alice)
        bobGateway.confirmInvitation(invite.code, bob)
        assertTrue(charlieGateway.loadArchive(charlie).isEmpty())
    }

    @Test
    fun expiredAndCancelledInvitationsAreRejected() = runTest {
        val store = InMemoryFirebaseStore()
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store), inviteTtlSeconds = 60)
        val bobGateway = FirebaseSocialGateway(InMemorySocialBackend(store), inviteTtlSeconds = 60)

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
    fun paperEditAfterJoinPreventsSilentMismatchOnConfirm() = runTest {
        val store = InMemoryFirebaseStore()
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store))
        val bobGateway = FirebaseSocialGateway(InMemorySocialBackend(store))

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "cat"))

        val invite = aliceGateway.createInvitation(alice)
        bobGateway.joinInvitation(invite.code, bob)

        val editedAlice = alice.copy(signature = "heart")
        try {
            aliceGateway.confirmInvitation(invite.code, editedAlice)
            fail("Expected SnapshotMismatch")
        } catch (_: SocialException.SnapshotMismatch) {
            // expected
        }
    }

    @Test
    fun offlineErrorsFailExplicitlyWithoutFakeFallbackAndSimulateClipIsForbidden() = runTest {
        val store = InMemoryFirebaseStore()
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store))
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
        val aliceGateway = FirebaseSocialGateway(InMemorySocialBackend(store))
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
        val aliceBackend = InMemorySocialBackend(store)
        val aliceGateway = FirebaseSocialGateway(aliceBackend)
        val bobGateway = FirebaseSocialGateway(InMemorySocialBackend(store))

        val alice = aliceGateway.signIn(Profile(name = "Alice", signature = "moon"))
        val bob = bobGateway.signIn(Profile(name = "Bob", signature = "cat"))

        val invite = aliceGateway.createInvitation(alice)
        bobGateway.joinInvitation(invite.code, bob)
        aliceGateway.confirmInvitation(invite.code, alice)
        bobGateway.confirmInvitation(invite.code, bob)

        aliceGateway.deleteAccount(alice)
        assertNull(store.users[alice.id])
        assertNull(aliceBackend.currentUid())

        // Partner's archived memory remains intact
        val bobArchive = bobGateway.loadArchive(bob)
        assertEquals(1, bobArchive.size)
        assertEquals("Alice", bobArchive[0].other.name)
    }
}
