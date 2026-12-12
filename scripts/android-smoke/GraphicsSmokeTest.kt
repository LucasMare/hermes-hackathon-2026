package com.cliperoo.app

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.cliperoo.app.core.*
import com.cliperoo.app.data.*
import com.cliperoo.app.wellbeing.AndroidClipperNotifier
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GraphicsSmokeTest {
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    @Test fun permissionDenialAndNotificationChannel() {
        val sender = AndroidClipperNotifier(app)
        shadowOf(app).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertFalse(sender.test())
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertTrue(sender.test())
        val manager = app.getSystemService(NotificationManager::class.java)
        assertEquals(1, manager.activeNotifications.size)
        val posted = manager.activeNotifications.single().notification
        assertEquals(AndroidClipperNotifier.CHANNEL_ID, posted.channelId)
        assertNotNull(posted.smallIcon)
        assertNotNull(posted.contentIntent)
    }

    @Test fun questionsUseOverlayResponsesAndNeverPostNativeIntentionCards() {
        val sender = AndroidClipperNotifier(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        assertFalse(sender.testDialogue(com.cliperoo.app.wellbeing.Dialogue.INTENTION))
        assertTrue(manager.activeNotifications.isEmpty())
        val responses = com.cliperoo.app.wellbeing.NotificationResponses
        val choices = com.cliperoo.app.wellbeing.ClipperChoice.entries.take(3)
        choices.forEach { choice ->
            assertNotNull(responses.answerOverlay(app, "com.example.test", choice, live = false))
            assertEquals("${choice.label} (test)", responses.last(app))
            assertFalse(responses.snoozed(app))
            assertTrue(manager.activeNotifications.isEmpty())
        }
        assertTrue(sender.testDialogue(com.cliperoo.app.wellbeing.Dialogue.RESTLESS))
        val card = manager.activeNotifications.single().notification
        assertEquals(listOf("Taking a break", "Not now"), card.actions.map { it.title.toString() })
        card.actions.first().actionIntent.send()
        shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(manager.activeNotifications.single().notification.actions.isNullOrEmpty())
    }

    @Test fun realClipperAssetsCoverBothMaterialsAndTheOverlayReadsTheSelection() {
        val appearance = com.cliperoo.app.ui.components.ClipperAppearance
        val wooden = com.cliperoo.app.ui.components.ClipperMaterial.WOODEN
        val ids = com.cliperoo.app.ui.components.ClipperMaterial.entries.flatMap { material ->
            ClipperMood.entries.map { mood ->
                com.cliperoo.app.ui.components.clipperDrawableFor(mood, material)
            }
        }
        assertEquals(8, ids.toSet().size)
        ids.forEach { id ->
            val image = BitmapFactory.decodeResource(app.resources, id)
            assertEquals(288, image.width)
            assertEquals(384, image.height)
            assertTrue(image.hasAlpha())
        }
        appearance.save(app, wooden)
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        shadowOf(app.getSystemService(android.os.PowerManager::class.java)).setIsInteractive(true)
        val window = com.cliperoo.app.wellbeing.LivingClipperWindow(app)
        val message = com.cliperoo.app.wellbeing.ClipperNotificationMessage(
            ClipperMood.FRUSTRATED, "Clipper", "A brief note"
        )
        assertTrue(window.lastError, window.show(message, "com.example.selected", test = true))
        try {
            val manager = app.getSystemService(android.view.WindowManager::class.java)
            val shadow = org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(manager)
            val panel = shadow.views.filterIsInstance<android.widget.FrameLayout>().single()
            val sprite = (0 until panel.childCount).map(panel::getChildAt)
                .filterIsInstance<android.widget.ImageView>().single()
            assertEquals("Wooden Clipper", sprite.contentDescription)
            assertNotNull(sprite.drawable)
        } finally {
            window.remove()
        }
    }

    @Test fun questionWindowRefusesMissingPermissionAndCleansUpAfterReplyOrTimeout() {
        val window = com.cliperoo.app.wellbeing.LivingClipperWindow(app)
        val message = com.cliperoo.app.wellbeing.ClipperNotificationMessage(
            ClipperMood.HAPPY, "A question", "What did we come here for?",
            com.cliperoo.app.wellbeing.AlertCategory.INTENTION
        )
        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(false)
        assertFalse(window.show(message, "com.example.selected", test = true))
        assertEquals("Hidden", window.windowState)

        org.robolectric.shadows.ShadowSettings.setCanDrawOverlays(true)
        shadowOf(app.getSystemService(android.os.PowerManager::class.java)).setIsInteractive(true)
        assertTrue(window.lastError, window.show(message, "com.example.selected", test = true))
        assertFalse(window.show(message, "com.example.selected", test = true))
        val manager = app.getSystemService(android.view.WindowManager::class.java)
        val shadow = org.robolectric.shadow.api.Shadow.extract<org.robolectric.shadows.ShadowWindowManagerImpl>(manager)
        val strip = shadow.views.filterIsInstance<android.widget.LinearLayout>().single()
        val specific = strip.getChildAt(0)
        val another = strip.getChildAt(1)
        assertTrue(specific.performClick())
        another.performClick()
        assertEquals("Showing reply", window.windowState)
        assertEquals("Something specific (test)", com.cliperoo.app.wellbeing.NotificationResponses.last(app))
        val looper = shadowOf(android.os.Looper.getMainLooper())
        looper.idleFor(java.time.Duration.ofSeconds(4))
        assertEquals("Hidden", window.windowState)
        assertTrue(shadow.views.isEmpty())

        assertTrue(window.show(message, "com.example.selected", test = true))
        looper.idleFor(java.time.Duration.ofSeconds(16))
        assertEquals("Hidden", window.windowState)
        assertEquals("Something specific (test)", com.cliperoo.app.wellbeing.NotificationResponses.last(app))
        assertTrue(shadow.views.isEmpty())
    }

    @Test fun cropCompressionLibraryAndPeerRendering() {
        val source = Bitmap.createBitmap(640, 480, Bitmap.Config.ARGB_8888)
        val random = java.util.Random(1)
        source.setPixels(IntArray(640 * 480) { random.nextInt() or Color.BLACK }, 0, 640, 0, 0, 640, 480)
        for (shape in Cut.entries) {
            val result = compressCut(source, Crop(cut = shape, zoom = 1.2f, x = .1f))
            val library = StickerLibrary(app, "alice")
            library.save(listOf(result))
            assertTrue(StickerLibrary(app, "bob").load().isEmpty())
            val stored = StickerLibrary(app, "alice").load().single()
            val wire = paperToMap(Paper(photos = listOf(PhotoSticker(stored))))
            val bytes = parsePaper(wire).photos.single().image.bytes()
            assertTrue(bytes.size <= 32768)
            val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            assertTrue(bitmap.width <= 256 && bitmap.height == bitmap.width)
            if (shape != Cut.Square) assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            assertEquals(255, Color.alpha(bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)))
            File("build/${shape.name}.png").writeBytes(bytes)
        }
    }
}
