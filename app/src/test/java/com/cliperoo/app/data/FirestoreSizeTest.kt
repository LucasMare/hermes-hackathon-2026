package com.cliperoo.app.data

import com.cliperoo.app.core.*
import com.google.firestore.v1.ArrayValue
import com.google.firestore.v1.Document
import com.google.firestore.v1.MapValue
import com.google.firestore.v1.Value
import com.google.protobuf.ByteString
import org.junit.Assert.assertTrue
import org.junit.Test

/** Encode a full binary payload with the Firestore SDK's wire types, not JSON estimates. */
class FirestoreSizeTest {
    private fun value(raw: Any): Value = Value.newBuilder().apply {
        when (raw) {
            is String -> setStringValue(raw)
            is com.google.firebase.firestore.Blob -> setBytesValue(ByteString.copyFrom(raw.toBytes()))
            is ByteArray -> setBytesValue(ByteString.copyFrom(raw))
            is Double -> setDoubleValue(raw)
            is List<*> -> setArrayValue(ArrayValue.newBuilder().addAllValues(raw.map { value(it!!) }))
            is Map<*, *> -> setMapValue(MapValue.newBuilder().putAllFields(
                raw.entries.associate { it.key as String to value(it.value!!) }))
            else -> error("Invalid field")
        }
    }.build()

    @Test fun maximumPackedPaperAndPairHaveDocumentHeadroom() {
        val sizes = List(13) { 32768 } + 24576
        val assets = sizes.mapIndexed { index, length ->
            val data = java.nio.ByteBuffer.allocate(length)
            data.putLong(0x89504e470d0a1a0aUL.toLong()).putInt(13).putInt(0x49484452)
                .putInt(64).putInt(64).putInt(index)
            data.putInt(length - 8, 0x49454e44)
            StickerImage.fromBytes(data.array())
        }
        val paper = Paper("grid", List(24) { Sticker("coffee", .5f, .5f) },
            List(40) { PhotoSticker(assets[it % assets.size]) }, "#FEDCAF")
        val wire = paperToMap(paper)
        val single = value(wire).serializedSize
        assertTrue(single in PaperCapacity.MAX_IMAGE_BYTES..PaperCapacity.MAX_WIRE_BYTES)
        fun snapshot(id: String) = mapOf("userId" to id, "name" to "🌿".repeat(40),
            "paper" to wire, "signature" to NO_LEGACY_SEAL, "finish" to "RUMPLED")
        val users = listOf("a".repeat(128), "b".repeat(128))
        val code = "X".repeat(16)
        val fields = mapOf("id" to code, "invitationId" to code, "participantUids" to users,
            "creatorSnapshot" to snapshot(users[0]), "joinerSnapshot" to snapshot(users[1]),
            "signatureIds" to listOf(NO_LEGACY_SEAL, NO_LEGACY_SEAL), "createdAt" to "t".repeat(32))
        val event = Document.newBuilder().setName("projects/test/databases/(default)/documents/clipEvents/$code")
            .putAllFields(fields.mapValues { value(it.value) }).build()
        println("Packed payload bytes: Paper=$single, CLIP=${event.serializedSize}")
        assertTrue(event.serializedSize <= 912 * 1024)
    }

    @Test fun fullPhotoExchangeStaysWithinBudget() {
        val coords = mapOf("x" to .5, "y" to .5, "rotation" to -180.0)
        val paper = mapOf("style" to "cream",
            "stickers" to List(4) { coords + ("id" to "coffee") },
            "photos" to List(4) { coords + mapOf("scale" to 2.0, "image" to ByteArray(32768)) })
        val uids = listOf("a".repeat(128), "b".repeat(128))
        fun snapshot(id: String) = mapOf("userId" to id, "name" to "🌿".repeat(40),
            "paper" to paper, "signature" to "photo")
        val code = "X".repeat(16)
        val fields = mapOf("id" to code, "invitationId" to code, "participantUids" to uids,
            "creatorSnapshot" to snapshot(uids.first()), "joinerSnapshot" to snapshot(uids.last()),
            "signatureIds" to listOf("photo", "photo"), "createdAt" to "t".repeat(32))
        val document = Document.newBuilder().setName("projects/test/databases/(default)/documents/clipEvents/$code")
            .putAllFields(fields.mapValues { value(it.value) }).build()
        println("Photo payload bytes: Paper=${value(paper).serializedSize}, CLIP=${document.serializedSize}")
        assertTrue(value(paper).serializedSize <= 144 * 1024)
        assertTrue(document.serializedSize <= 304 * 1024)
    }
}
