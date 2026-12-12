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

    @Test fun nativeIntentionActionsReplySilentlyAndRemainOutsideProductionBudget() {
        val sender = AndroidClipperNotifier(app)
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val manager = app.getSystemService(NotificationManager::class.java)
        val labels = listOf("Something specific", "Taking a break", "No idea")
        labels.forEachIndexed { index, label ->
            assertTrue(sender.testDialogue(com.cliperoo.app.wellbeing.Dialogue.INTENTION))
            val posted = manager.activeNotifications.single().notification
            assertEquals(labels, posted.actions.map { it.title.toString() })
            posted.actions[index].actionIntent.send()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals("$label (test)", com.cliperoo.app.wellbeing.NotificationResponses.last(app))
            assertFalse(com.cliperoo.app.wellbeing.NotificationResponses.snoozed(app))
            val reply = manager.activeNotifications.single().notification
            assertTrue(reply.actions.isNullOrEmpty())
            assertTrue(reply.flags and android.app.Notification.FLAG_ONLY_ALERT_ONCE != 0)
            val another = (index + 1) % labels.size
            posted.actions[another].actionIntent.send()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals("$label (test)", com.cliperoo.app.wellbeing.NotificationResponses.last(app))
        }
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
