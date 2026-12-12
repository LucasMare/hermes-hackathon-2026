package com.cliperoo.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import com.cliperoo.app.data.*
import androidx.compose.ui.test.*
import androidx.work.Configuration
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

// Robolectric does not run AndroidX Startup's WorkManager provider.
class TestApp : Application(), Configuration.Provider {
    override val workManagerConfiguration get() = Configuration.Builder().build()
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w412dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class SmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun integratedNavigationAndRestart() {
        fun click(label: String) {
            if (label.startsWith("Preview") || label.startsWith("Confirm")) ui.onNodeWithText(label).performScrollTo().assertIsDisplayed()
            ui.onNodeWithText(label).performClick()
            ui.waitForIdle()
        }
        if (BuildConfig.SOCIAL_MODE == "LIVE") {
            ui.waitUntil(5000) {
                ui.onAllNodesWithText("requires Firebase configuration", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            click("Skip to desk")
            click("CLIP")
            ui.onNodeWithText("Preview demo CLIP with a friend").assertDoesNotExist()
            ui.onNodeWithText("Live sign-in required").assertExists()
            return
        }
        click("Skip to desk")
        ui.onNodeWithText("HYBRID", substring = true).assertExists()
        click("Apps")
        ui.onNodeWithText("No timers. No daily limits. No lockouts.").assertExists()
        ui.onNodeWithText("Developer • Test notification").performScrollTo().assertIsDisplayed()
        screenshot("alerts")
        val app = ui.activity.applicationContext
        val uid = LocalJsonStore(app).load().profile.id
        val source = Bitmap.createBitmap(320, 320, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.rgb(208, 103, 91))
        val heart = compressCut(source, Crop(cut = Cut.Heart))
        StickerLibrary(app, uid).save(listOf(heart))
        check(LocalJsonStore(app).load().profile.id == uid)
        click("Paper")
        ui.onNodeWithText("Craft your paper").assertExists()
        ui.onNode(hasSetTextAction()).performTextReplacement("Alex")
        ui.onNodeWithText("+ Create sticker").performScrollTo().assertIsDisplayed()
        ui.waitUntil(5000) {
            ui.onAllNodesWithContentDescription("Photo sticker").fetchSemanticsNodes().isNotEmpty()
        }
        ui.onNodeWithContentDescription("Photo sticker").performScrollTo().performClick()
        ui.onNodeWithText("Place on Paper").performScrollTo().performClick()
        ui.onNodeWithText("Use as signature").performScrollTo().performClick()
        ui.waitForIdle()
        check(LocalJsonStore(app).load().profile.signature == "photo")
        ui.onNodeWithText("Craft your paper").performScrollTo()
        ui.waitForIdle()
        screenshot("editor")
        click("CLIP")
        click("Preview demo CLIP with a friend")
        click("Confirm & CLIP")
        click("Archive")
        ui.onNodeWithText("1 saved").assertExists()
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        ui.onNodeWithText("1 saved").assertExists()
        click("Home")
        ui.onNodeWithText("Hey, Alex.").assertExists()
        ui.activityRule.scenario.close()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use {
            ui.waitForIdle()
            ui.onNodeWithText("Hey, Alex.").assertExists()
            click("Archive")
            ui.onNodeWithText("1 saved").assertExists()
            val frozen = LocalJsonStore(app).load().archive.single().own
            check(frozen.paper.photos.single().image == heart && frozen.signature == "photo")
        }
    }

    private fun screenshot(name: String) {
        ui.runOnIdle {
            val root = ui.activity.window.decorView
            val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
            root.draw(Canvas(bitmap))
            File("build/$name.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }
}
