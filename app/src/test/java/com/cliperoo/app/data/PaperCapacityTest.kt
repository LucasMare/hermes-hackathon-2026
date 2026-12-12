package com.cliperoo.app.data

import com.cliperoo.app.core.*
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import kotlin.random.Random
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PaperCapacityTest {
    private fun ordinaryImage(seed: Int): StickerImage {
        val pixels = Random(seed).nextBytes(64 * 64 * 3)
        val compressed = ByteArrayOutputStream().apply {
            DeflaterOutputStream(this).use { zip ->
                repeat(64) { row ->
                    zip.write(0)
                    zip.write(pixels, row * 64 * 3, 64 * 3)
                }
            }
        }.toByteArray()
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { stream ->
            stream.writeLong(0x89504e470d0a1a0aUL.toLong())
            fun chunk(name: String, bytes: ByteArray) {
                val type = name.toByteArray(Charsets.US_ASCII)
                stream.writeInt(bytes.size)
                stream.write(type)
                stream.write(bytes)
                stream.writeInt(CRC32().apply { update(type); update(bytes) }.value.toInt())
            }
            chunk("IHDR", java.nio.ByteBuffer.allocate(13).putInt(64).putInt(64).put(8).put(2).array())
            chunk("IDAT", compressed)
            chunk("IEND", byteArrayOf())
        }
        return StickerImage.fromBytes(out.toByteArray())
    }

    @Test fun savesTwentyDistinctAssetsAndDeduplicatesRepeatedPlacements() {
        val photos = List(20) { index -> PhotoSticker(ordinaryImage(index), x = .1f + index * .04f, rotation = index * 2f) }
        val paper = Paper("grid", photos = photos + photos.take(12), baseColor = "#FFC791")
        assertTrue(PaperCapacity.fits(paper))
        val packed = PackedPaper.pack(paper)
        assertEquals(20, packed.assets.size)
        assertEquals(32, packed.photoRefs.size)
        assertEquals(packed.photoRefs[0], packed.photoRefs[20])
        assertEquals(paper.canonicalForCloud(), parsePaper(paperToMap(paper)))
        val local = LocalState(Profile(paper = paper))
        assertEquals(local.profile.paper.canonicalForCloud(), LocalStateJson.decode(LocalStateJson.encode(local)).profile.paper)
    }

    @Test fun largerStickerScalesSurviveLocalAndCloudFormats() {
        val symbol = Sticker("star", .28f, .52f, 35f, 2.5f)
        val photo = PhotoSticker(ordinaryImage(1), scale = 2.5f, rotation = -40f)
        val smallPaper = Paper(stickers = listOf(symbol), photos = listOf(photo))
        val packedPaper = smallPaper.copy(photos = listOf(photo, photo.copy(x = .23f)))
        assertFalse(PaperCapacity.packed(smallPaper))
        assertTrue(PaperCapacity.packed(packedPaper))
        for (paper in listOf(smallPaper, packedPaper)) {
            val profile = Profile(paper = paper)
            assertEquals(paper, profile.toValidatedCloudProfile(profile.id).paper)
            assertEquals(paper, parsePaper(paperToMap(paper)))
            val local = LocalState(profile)
            assertEquals(paper, LocalStateJson.decode(LocalStateJson.encode(local)).profile.paper)
        }
    }

    @Test fun twoLargePapersKeepGiftConsentAndHistory() = runBlocking {
        val db = InMemoryFirebaseStore()
        fun client(uid: String) = FirebaseSocialGateway(InMemorySocialBackend(db, uid))
        val host = client("host")
        val guest = client("guest")
        val paper = Paper(photos = List(21) { PhotoSticker(ordinaryImage(it)) })
        val a = host.signIn(Profile(name = "A", paper = paper))
        val b = guest.signIn(Profile(name = "B", paper = paper.copy(style = "grid")))
        val invite = host.createInvitation(a, PaperFinish.CREASED, ClipStickerOffer())
        guest.joinInvitation(invite.code, b, PaperFinish.RUMPLED, ClipStickerOffer())
        val index = 20
        host.updateOffer(host.preview(invite.code), StickerGift(StickerGift.Kind.PHOTO, index))
        host.confirm(host.preview(invite.code))
        guest.confirm(guest.preview(invite.code))
        host.saveProfile(a.copy(paper = Paper()))
        val archive = guest.loadArchive(b)
        assertEquals(a.paper, archive.single().other.paper)
        assertEquals(b.paper, archive.single().own.paper)
        assertEquals(PaperFinish.CREASED, archive.single().other.finish)
        assertEquals(listOf(a.paper.photos[index].image), archive.receivedBy(b.id).photos)
    }

    @Test fun rejectsOversizeBeforeTheProfileOrInvitationWrite() = runBlocking {
        val store = InMemoryFirebaseStore()
        val gateway = FirebaseSocialGateway(InMemorySocialBackend(store, "valid"))
        val user = gateway.signIn(Profile())
        val template = ordinaryImage(5).bytes()
        val oversized = Paper(photos = List(15) { index ->
            val bytes = ByteArray(32768)
            template.copyInto(bytes, endIndex = template.size - 12)
            template.copyInto(bytes, bytes.size - 12, template.size - 12)
            bytes[bytes.size - 16] = index.toByte()
            PhotoSticker(StickerImage.fromBytes(bytes))
        })
        assertFalse(PaperCapacity.fits(oversized))
        try {
            gateway.saveProfile(user.copy(paper = oversized))
            fail("Reject oversized Paper before profile write")
        } catch (_: SocialException.InvalidProfile) {}
        try {
            gateway.createInvitation(user.copy(paper = oversized))
            fail("Reject oversized Paper before invite write")
        } catch (_: SocialException.InvalidProfile) {}
        assertEquals(user.paper, store.users.getValue(user.id).profile.paper)
        assertTrue(store.invitations.isEmpty())
    }
}
