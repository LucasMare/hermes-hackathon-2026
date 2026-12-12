package com.cliperoo.app.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import com.cliperoo.app.core.Sticker
import com.cliperoo.app.ui.components.StickerGeometry
import org.junit.Assert.*
import org.junit.Test

class StickerGeometryTest {
    private val sheet = StickerGeometry(Size(260f, 340f), 48f)
    private val sticker = Sticker("sample", .5f, .5f)

    @Test fun pinchAtCenterKeepsAnchorWhileRotating() {
        val center = sheet.center(sticker)
        val changed = sheet.transform(sticker, center, Offset.Zero, 1.5f, 37f)
        assertEquals(center, sheet.center(changed))
        assertEquals(1.5f, changed.scale, .001f)
        assertEquals(37f, changed.rotation, .001f)
    }

    @Test fun combinedGestureAnchorsOffCenterInPaperCoordinates() {
        val center = sheet.center(sticker)
        val pivot = center - Offset(16f, 0f)
        val next = sheet.transform(sticker, pivot, Offset(8f, 5f), 2f, 90f)
        val expected = pivot + Offset(8f, 37f)
        assertEquals(expected.x, sheet.center(next).x, .001f)
        assertEquals(expected.y, sheet.center(next).y, .001f)
    }

    @Test fun scaleAndPositionStayReachable() {
        val center = sheet.center(sticker)
        val edge = sheet.transform(sticker, center, Offset(-400f, 900f), 50f, 250f)
        assertEquals(0f, edge.x, .001f)
        assertEquals(1f, edge.y, .001f)
        assertEquals(2.5f, edge.scale, .001f)
        assertEquals(-110f, edge.rotation, .001f)
        assertTrue(sheet.contains(edge, sheet.center(edge)))
        assertFalse(sheet.contains(edge, center))
        assertEquals(.5f, sheet.transform(sticker, center, Offset.Zero, .01f, 0f).scale, .001f)
    }

    @Test fun hitTestFollowsRenderedRotation() {
        val center = sheet.center(sticker)
        val point = center + Offset(30f, 0f)
        assertFalse(sheet.contains(sticker, point))
        assertTrue(sheet.contains(sticker.copy(rotation = 45f), point))
    }
}
