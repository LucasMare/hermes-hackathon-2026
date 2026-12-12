package com.cliperoo.app.data

import com.cliperoo.app.core.*
import java.util.Base64
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class PhotoStickerTest {
    // 12x12 RGBA test square.
    private fun png() = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAwAAAAMCAYAAABWdVznAAAAFklEQVR4nGPoWHXmPymYYVTDqAbsGADhF65gng6+xgAAAABJRU5ErkJggg==")

    @Test fun invalidInputAndBounds() {
        assertThrows(IllegalArgumentException::class.java) { StickerImage.fromBytes(png().also { it[18] = 1 }) }
        assertThrows(IllegalArgumentException::class.java) { StickerImage.fromBytes(png().copyOf(32769)) }
        assertThrows(IllegalArgumentException::class.java) { StickerImage.fromBytes(ByteArray(100)) }
        val photo = PhotoSticker(StickerImage.fromBytes(png()))
        assertThrows(IllegalArgumentException::class.java) { photo.copy(scale = Float.NaN) }
        assertThrows(IllegalArgumentException::class.java) { Paper(photos = List(5) { photo }) }
    }

    @Test fun jsonAndFirestoreRoundTripAndLegacyCompatibility() {
        val image = StickerImage.fromBytes(png())
        val paper = Paper("dotted", photos = listOf(PhotoSticker(image, .4f, .8f, 1.4f, 32f)), baseColor = "#B8D3A4")
        val mine = Profile("mine", "Ana", "photo", paper)
        val state = LocalState(mine, archive = listOf(ClipEvent("one", 1, mine.snapshot(), Profile().snapshot())))
        assertEquals(state, LocalStateJson.decode(LocalStateJson.encode(state)))
        assertEquals(paper, parsePaper(paperToMap(paper)))
        assertFalse(paperToMap(Paper()).containsKey("photos"))
        assertEquals(Paper(), parsePaper(mapOf("style" to "cream", "stickers" to emptyList<Any>())))
        val old = LocalState()
        val legacy = LocalStateJson.encode(old).replace("\"photos\":[],", "").replace(",\"photos\":[]", "")
        assertEquals(old, LocalStateJson.decode(legacy))
    }

    @Test fun frozenPhotoSealSurvivesEditsDeletionAndPeerRestart() = runBlocking {
        val db = InMemoryFirebaseStore()
        fun client(uid: String) = FirebaseSocialGateway(InMemorySocialBackend(db, uid))
        val host = client("a")
        val guest = client("b")
        val photo = PhotoSticker(StickerImage.fromBytes(png()), rotation = 30f)
        val a = host.signIn(Profile()).copy(signature = "photo", paper = Paper(photos = listOf(photo)))
        val b = guest.signIn(Profile())
        host.saveProfile(a)
        val code = host.createInvitation(a).code
        guest.joinInvitation(code, b)
        val shown = guest.preview(code)
        assertEquals(photo, shown.other!!.paper.photos.single())
        host.confirm(host.preview(code))
        guest.confirm(shown)
        host.saveProfile(a.copy(signature = "moon", paper = Paper()))
        val archive = client("b").loadArchive(b)
        assertEquals(setOf(photo.image.id), receivedStickersFromArchive(archive))
        val frozen = archive.single().other
        assertEquals(a.snapshot(), frozen)
        val bytes = frozen.paper.photoSeal(frozen.signature)!!.bytes()
        assertArrayEquals(png(), bytes)
    }
}
