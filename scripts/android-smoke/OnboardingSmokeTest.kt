package com.cliperoo.app

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.work.Configuration
import com.cliperoo.app.data.LocalJsonStore
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode

class OnboardingTestApp : Application(), Configuration.Provider {
    override val workManagerConfiguration get() = Configuration.Builder().build()
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = OnboardingTestApp::class, sdk = [34], qualifiers = "w412dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class OnboardingSmokeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Before fun waitForActivityStartup() {
        val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
        ui.waitUntil(7500) {
            main.idleFor(java.time.Duration.ofMillis(120))
            ui.onAllNodesWithText("Meet Clipper").fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun click(label: String) {
        val node = ui.onAllNodes(hasText(label) and hasClickAction()).onFirst()
        runCatching { node.performScrollTo() }
        node.performClick()
        ui.waitForIdle()
    }

    @Test fun usageSettingsReturnChecksAppOpsAndNeverRelaunchesOnDenial() {
        if (BuildConfig.USAGE_MODE != "LIVE") return
        val shadow = org.robolectric.Shadows.shadowOf(ui.activity)
        ui.runOnUiThread { setUsageAccess(android.app.AppOpsManager.MODE_IGNORED) }
        click("Continue")
        click("Continue")
        val denied = shadow.nextStartedActivityForResult
        check(denied.intent.action == android.provider.Settings.ACTION_USAGE_ACCESS_SETTINGS) { "Unexpected settings intent: ${denied.intent}" }
        ui.runOnUiThread { shadow.receiveResult(denied.intent, android.app.Activity.RESULT_CANCELED, null) }
        ui.onNodeWithText("Retry").assertIsDisplayed()
        check(shadow.nextStartedActivityForResult == null)
        click("Retry")
        val granted = shadow.nextStartedActivityForResult
        ui.runOnUiThread {
            setUsageAccess(android.app.AppOpsManager.MODE_ALLOWED)
            shadow.receiveResult(granted.intent, android.app.Activity.RESULT_CANCELED, null)
        }
        ui.onNodeWithText("Display over other apps").assertIsDisplayed()
        click("Continue")
        check(shadow.nextStartedActivityForResult.intent.action == android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION)
    }

    private fun setUsageAccess(mode: Int) {
        val activity = ui.activity
        org.robolectric.Shadows.shadowOf(activity.getSystemService(android.app.AppOpsManager::class.java)).setMode(
            android.app.AppOpsManager.OPSTR_GET_USAGE_STATS, android.os.Process.myUid(), activity.packageName, mode)
    }

    @Test fun searchesAndPersistsChosenAppBeforeFirstDeskTap() {
        ui.runOnUiThread { setUsageAccess(android.app.AppOpsManager.MODE_IGNORED) }
        val app = ui.activity.application
        val launcher = android.content.Intent(android.content.Intent.ACTION_MAIN)
            .addCategory(android.content.Intent.CATEGORY_LAUNCHER)
        val pkg = "test.launchable.notes"
        val target = android.content.pm.ResolveInfo().apply {
            nonLocalizedLabel = "Test Notes"
            activityInfo = android.content.pm.ActivityInfo().apply {
                packageName = pkg
                name = "$pkg.Main"
                applicationInfo = android.content.pm.ApplicationInfo().apply { packageName = pkg }
            }
        }
        org.robolectric.Shadows.shadowOf(app.packageManager).addResolveInfoForIntent(launcher, target)
        click("Continue")
        for (permission in listOf("Usage Access", "Display over other apps", "Notifications")) {
            if (ui.onAllNodesWithText(permission).fetchSemanticsNodes().isNotEmpty()) click("Skip")
        }
        ui.onNodeWithText("Search apps").performTextInput("unlisted")
        ui.waitUntil(5000) { ui.onAllNodesWithText("No matching apps.").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Search apps").performTextReplacement("notes")
        ui.onNodeWithText("Test Notes").performClick()
        ui.onNodeWithText("1 selected").assertIsDisplayed()
        check(LocalJsonStore(app).load().selectedApps.isEmpty())
        click("Continue")
        ui.onNodeWithText("1 apps selected.", substring = true).assertIsDisplayed()
        check(!com.cliperoo.app.wellbeing.HabitMonitorService.running)
        click("Meet your Clipper")
        ui.runOnIdle {
            check(LocalJsonStore(app).load().selectedApps == setOf(pkg))
            check(!com.cliperoo.app.wellbeing.HabitMonitorService.running)
        }
        if (BuildConfig.SOCIAL_MODE == "DEMO") {
            ui.onNodeWithContentDescription("Settings").performClick()
            ui.onNodeWithText("Permissions & privacy").assertIsDisplayed()
            click("Done")
            ui.onNode(hasContentDescription(" paper", substring = true) and hasClickAction())
                .performTouchInput { click(center) }
            ui.onNodeWithText("Add photo").assertIsDisplayed()
        }
        ui.activityRule.scenario.recreate()
        ui.onNodeWithText("Meet Clipper").assertDoesNotExist()
        check(LocalJsonStore(app).load().selectedApps == setOf(pkg))
    }

}
