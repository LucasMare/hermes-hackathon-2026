package com.cliperoo.app

import androidx.activity.compose.setContent
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import com.cliperoo.app.data.*
import androidx.compose.ui.test.*
import androidx.work.Configuration
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.Before
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.LooperMode

// Robolectric does not run AndroidX Startup's WorkManager provider.
class TestApp : Application(), Configuration.Provider {
    override val workManagerConfiguration get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        // The JVM sandbox reuses AndroidX classes while replacing the Application between tests.
        org.robolectric.util.ReflectionHelpers.setStaticField(
            androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory::class.java, "_instance", null,
        )
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(application = TestApp::class, sdk = [34], qualifiers = "w412dp-h900dp")
@LooperMode(LooperMode.Mode.PAUSED)
class SmokeTest {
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

    private fun finishWelcome() {
        click("Continue")
        for (permission in listOf("Usage Access", "Display over other apps", "Notifications")) {
            if (ui.onAllNodesWithText(permission).fetchSemanticsNodes().isNotEmpty()) click("Skip")
        }
        click("Continue")
        click("Meet your Clipper")
    }

    @Test fun fiveSettingsTitleTapsOpenDeveloperTools() {
        finishWelcome()
        ui.onNodeWithContentDescription("Settings").performClick()
        val title = ui.onNode(hasText("Settings") and hasClickAction())
        repeat(4) { title.performClick() }
        ui.onNodeWithText("Developer Tools").assertDoesNotExist()
        title.performClick()
        ui.onNodeWithText("Developer Tools").assertIsDisplayed()
        if (!BuildConfig.DEBUG) {
            ui.onNodeWithText("Proximity Diagnostics").assertIsDisplayed()
            ui.onNodeWithText("Application Reset").assertDoesNotExist()
        }
        click("Back to Settings")
        ui.onNodeWithText("Permissions & privacy").assertIsDisplayed()
    }

    @Test fun startupKeepsTheSuppliedLogoUntilInitializationFinishes() {
        val scope = androidx.compose.runtime.mutableStateOf<com.cliperoo.app.ui.AppStartup>(
            com.cliperoo.app.ui.AppStartup.Loading)
        val start = com.cliperoo.app.ui.BrandedLaunch(1)
        val app = ui.activity.applicationContext
        val controller = com.cliperoo.app.core.AppController(LocalJsonStore(app),
            com.cliperoo.app.wellbeing.DemoWellbeing(), DemoSocial())
        ui.runOnUiThread {
            ui.activity.setContent {
                com.cliperoo.app.ui.BrandedStartup(scope.value, start, {}) {
                    androidx.compose.material3.Text("Desk prepared")
                }
            }
        }
        ui.onNodeWithContentDescription("Cliperoo startup logo").assertIsDisplayed()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(1200))
        ui.onNodeWithContentDescription("Cliperoo startup logo").assertIsDisplayed()
        ui.runOnUiThread { scope.value = com.cliperoo.app.ui.AppStartup.Ready(controller) }
        ui.waitUntil(5000) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
                .idleFor(java.time.Duration.ofMillis(120))
            ui.mainClock.advanceTimeBy(120)
            ui.onAllNodesWithContentDescription("Cliperoo startup logo").fetchSemanticsNodes().isEmpty()
        }
        ui.onNodeWithText("Desk prepared").assertIsDisplayed()
        ui.onNodeWithContentDescription("Cliperoo startup logo").assertDoesNotExist()
        check(start.finished)
    }

    @Test fun firstLiveDeskTapEditsWhileArchiveIsStillLoading() {
        val profileGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val archiveGate = kotlinx.coroutines.CompletableDeferred<Unit>()
        val app = ui.activity.applicationContext
        val backend = InMemorySocialBackend(InMemoryFirebaseStore())
        val live = FirebaseSocialGateway(backend)
        val delayed = object : ObservableConsentGateway by live {
            override suspend fun signIn(local: com.cliperoo.app.core.Profile): com.cliperoo.app.core.Profile {
                profileGate.await()
                return live.signIn(local.copy(name = "Desk owner"))
            }

            override suspend fun loadArchive(profile: com.cliperoo.app.core.Profile): List<com.cliperoo.app.core.ClipEvent> {
                archiveGate.await()
                return live.loadArchive(profile)
            }
        }
        val controller = com.cliperoo.app.core.AppController(
            LocalJsonStore(app), com.cliperoo.app.wellbeing.DemoWellbeing(), delayed)
        val launch = com.cliperoo.app.ui.BrandedLaunch(1)
        try {
            ui.runOnUiThread {
                ui.activity.setContent {
                    com.cliperoo.app.ui.BrandedStartup(com.cliperoo.app.ui.AppStartup.Ready(controller), launch, {}) {
                        com.cliperoo.app.ui.CliperooApp(it)
                    }
                }
            }
            val main = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            ui.waitUntil(7500) {
                main.idleFor(java.time.Duration.ofMillis(120))
                ui.mainClock.advanceTimeBy(120)
                ui.onAllNodesWithContentDescription("Cliperoo startup logo").fetchSemanticsNodes().isEmpty()
            }
            finishWelcome()
            ui.onNodeWithText("Opening your Paper…").assertIsDisplayed()
            ui.onNode(hasContentDescription(" paper", substring = true) and hasClickAction()).assertDoesNotExist()
            profileGate.complete(Unit)
            ui.waitUntil(5000) { controller.session.state.value.archiveLoading }
            val sheet = ui.onNode(hasContentDescription("paper belonging to Desk owner", substring = true))
            sheet.performTouchInput { click(center) }
            ui.onNodeWithText("Add photo").assertIsDisplayed()
            check(controller.paperDraft.value?.id == controller.state.value.profile.id)
            click("Paper design")
            click("Dotted")
            click("Done")
            click("Save Paper")
            ui.waitUntil(5000) { controller.state.value.profile.paper.style == "dotted" }
            check(controller.session.state.value.archiveLoading)
        } finally {
            profileGate.complete(Unit)
            archiveGate.complete(Unit)
        }
    }

    @Test fun clipperMaterialTogglesOnMyPaperAndSurvivesRecreation() {
        finishWelcome()
        if (BuildConfig.SOCIAL_MODE == "LIVE") {
            ui.waitUntil(5000) { ui.onAllNodesWithText("requires Firebase configuration", substring = true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithContentDescription("Plastic Clipper", substring = true).assertDoesNotExist()
            return
        }
        val app = ui.activity.applicationContext
        val before = LocalJsonStore(app).load()
        ui.onNode(hasContentDescription("Plastic Clipper", substring = true) and hasClickAction()).performClick()
        click("Wooden Clipper")
        ui.onNodeWithContentDescription("Wooden Clipper", substring = true).assertExists()
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        ui.onNodeWithContentDescription("Cliperoo startup logo").assertDoesNotExist()
        ui.onNodeWithContentDescription("Wooden Clipper", substring = true).assertExists()
        ui.onNode(hasContentDescription("Wooden Clipper", substring = true) and hasClickAction()).performClick()
        click("Plastic Clipper")
        ui.onNodeWithContentDescription("Plastic Clipper", substring = true).assertExists()
        val after = LocalJsonStore(app).load()
        org.junit.Assert.assertEquals(before.profile.paper, after.profile.paper)
        org.junit.Assert.assertEquals(before.wellbeing.strain, after.wellbeing.strain)
    }

    @Test fun integratedNavigationAndRestart() {
        screenshot("onboarding")
        finishWelcome()
        val app = ui.activity.applicationContext
        if (BuildConfig.SOCIAL_MODE == "LIVE") {
            click("Clip-it")
            ui.waitUntil(5000) { ui.onAllNodesWithText("requires Firebase configuration", substring = true).fetchSemanticsNodes().isNotEmpty() }
            ui.onNodeWithText("Preview demo CLIP").assertDoesNotExist()
            return
        }
        ui.onNodeWithContentDescription("Settings").performClick()
        screenshot("settings")
        click("Developer tools")
        click("Wellbeing")
        click("Notifications")
        ui.onNodeWithText("Developer • Test notification").assertExists()
        click("Back to Settings")
        click("Done")
        val uid = LocalJsonStore(app).load().profile.id
        val source = sample()
        val path = File(app.cacheDir, "cliperoo-test-photo.png")
        path.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val privateLibrary = StickerLibrary(app, uid)
        val legacy = compressCut(source, Crop(cut = Cut.Circle))
        privateLibrary.save(listOf(legacy))
        fun importPhoto(shape: String) {
            click("Add photo")
            val activity = org.robolectric.Shadows.shadowOf(ui.activity)
            val requested = checkNotNull(activity.nextStartedActivityForResult)
            ui.runOnUiThread {
                activity.receiveResult(requested.intent, android.app.Activity.RESULT_OK,
                    android.content.Intent().setData(android.net.Uri.fromFile(path)))
            }
            ui.waitUntil(5000) { ui.onAllNodesWithText("Sticker Studio").fetchSemanticsNodes().isNotEmpty() }
            click(shape)
            click("Place on Paper")
            ui.waitUntil(5000) { ui.onAllNodesWithText("Sticker Studio").fetchSemanticsNodes().isEmpty() }
        }
        val sheet = ui.onNode(hasContentDescription(" paper", substring = true) and hasClickAction())
        val originalBounds = sheet.fetchSemanticsNode().boundsInRoot
        fun enterEditing() {
            sheet.performTouchInput { click(center) }
            ui.waitForIdle()
            check(sheet.fetchSemanticsNode().boundsInRoot == originalBounds)
        }
        enterEditing()
        click("Collapse")
        check(sheet.fetchSemanticsNode().boundsInRoot == originalBounds)
        click("Tools")
        ui.onNodeWithText("Saved and collected stickers").assertDoesNotExist()
        ui.onNodeWithText("Across").assertDoesNotExist()
        importPhoto("Heart")
        val photo = ui.onNode(hasContentDescription("Photo sticker") and hasClickAction())
        ui.onNodeWithText("Tools").assertExists()
        check(sheet.fetchSemanticsNode().boundsInRoot == originalBounds)
        photo.performTouchInput {
            val origin = center
            down(0, origin - androidx.compose.ui.geometry.Offset(12f, 0f))
            down(1, origin + androidx.compose.ui.geometry.Offset(12f, 0f))
            updatePointerTo(0, origin - androidx.compose.ui.geometry.Offset(24f, 24f))
            updatePointerTo(1, origin + androidx.compose.ui.geometry.Offset(24f, 24f))
            move()
            up(1)
            up(0)
        }
        click("Tools")
        click("Paper design")
        click("Grid")
        click("Done")
        click("Custom color")
        click("Apply")
        check(LocalJsonStore(app).load().profile.paper.baseColor == null)
        click("Archive")
        val leaveDialog = hasAnyAncestor(isDialog())
        ui.onNode(hasText("Cancel") and hasClickAction() and leaveDialog).performClick()
        ui.onNodeWithText("Save Paper changes?").assertDoesNotExist()
        ui.onNodeWithText("Save Paper").assertExists()
        click("Archive")
        click("Don’t save")
        click("My Paper")
        check(LocalJsonStore(app).load().profile.paper.photos.isEmpty())
        check(LocalJsonStore(app).load().profile.paper.style == "cream")
        check(privateLibrary.load() == listOf(legacy))
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        enterEditing()
        importPhoto("Heart")
        val placed = ui.onNode(hasContentDescription("Photo sticker") and hasClickAction())
        placed.performTouchInput {
            val origin = center
            down(0, origin - androidx.compose.ui.geometry.Offset(12f, 0f))
            down(1, origin + androidx.compose.ui.geometry.Offset(12f, 0f))
            updatePointerTo(0, origin - androidx.compose.ui.geometry.Offset(24f, 24f))
            updatePointerTo(1, origin + androidx.compose.ui.geometry.Offset(24f, 24f))
            move()
            up(1)
            up(0)
        }
        click("Tools")
        importPhoto("Star")
        click("Tools")
        click("Paper design")
        click("Dotted")
        click("Done")
        click("Custom color")
        click("Apply")
        click("Save Paper")
        val edited = LocalJsonStore(app).load().profile.paper
        check(edited.style == "dotted" && edited.baseColor != null && edited.photos.size == 2)
        check(edited.photos.first().scale > 1f && kotlin.math.abs(edited.photos.first().rotation) > 20f)
        enterEditing()
        click("Remove all stickers")
        ui.onNodeWithText("Remove all stickers from your Paper?").assertExists()
        click("Cancel")
        check(LocalJsonStore(app).load().profile.paper == edited)
        click("Remove all stickers")
        click("Remove all")
        ui.onNodeWithContentDescription("Photo sticker").assertDoesNotExist()
        ui.onNodeWithText("Remove all stickers").assertDoesNotExist()
        click("Discard")
        click("Don’t save")
        check(LocalJsonStore(app).load().profile.paper == edited)
        screenshot("my-paper")
        val ownPaper = hasContentDescription("dotted paper", substring = true, ignoreCase = true)
        val deskBounds = ui.onNode(ownPaper, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val ratio = deskBounds.width / deskBounds.height
        fun assertSourceProportions(node: SemanticsNodeInteraction) {
            val bounds = node.fetchSemanticsNode().boundsInRoot
            check(kotlin.math.abs(bounds.width / bounds.height - ratio) < .02f) {
                "Expected Paper ratio $ratio, got ${bounds.width / bounds.height}"
            }
        }
        click("Clip-it")
        ui.onNodeWithText("Sticker to share", substring = true).assertDoesNotExist()
        click("Preview demo CLIP")
        ui.onNodeWithText("You are offering").assertDoesNotExist()
        screenshot("peer-preview")
        assertSourceProportions(ui.onNode(ownPaper, useUnmergedTree = true))
        click("Expand my Paper")
        ui.onNodeWithText("Close Paper").assertExists()
        assertSourceProportions(ui.onNode(ownPaper and hasAnyAncestor(isDialog()), useUnmergedTree = true))
        click("Close Paper")
        click("Expand friend’s Paper")
        ui.onNodeWithText("Close Paper").assertExists()
        click("Close Paper")
        check(LocalJsonStore(app).load().archive.isEmpty())
        click("Confirm exchange")
        click("Open Archive")
        screenshot("folders")
        ui.onNode(hasSetTextAction()).performTextReplacement("no match")
        ui.onNodeWithText("No folders match your search.").assertExists()
        ui.onNode(hasSetTextAction()).performTextReplacement("FRIEND")
        click("1 memory")
        screenshot("open-folder")
        val archivePaper = hasContentDescription("paper belonging to Demo friend", substring = true)
        ui.onNode(archivePaper and hasClickAction()).performClick()
        click("View my Paper")
        assertSourceProportions(ui.onNode(ownPaper and hasAnyAncestor(isDialog()), useUnmergedTree = true))
        click("Close Paper")
        ui.activityRule.scenario.recreate()
        ui.waitForIdle()
        ui.onNodeWithText("All folders").assertExists()
        click("My Paper")
        ui.activityRule.scenario.close()
        androidx.test.core.app.ActivityScenario.launch(MainActivity::class.java).use {
            ui.waitForIdle()
            ui.onNodeWithText("Clip-it").assertExists()
            val frozen = LocalJsonStore(app).load().archive.single().own
            check(frozen.paper == edited && frozen.signature == com.cliperoo.app.core.NO_LEGACY_SEAL)
            check(frozen.gift == null)
        }
    }

    private fun sample() = android.graphics.BitmapFactory.decodeResource(ui.activity.resources, R.drawable.clipper_plastic_happy)

    @Test fun visualFixtures() {
        if (BuildConfig.SOCIAL_MODE == "LIVE") return
        val app = ui.activity.applicationContext
        val pm = org.robolectric.Shadows.shadowOf(app.packageManager)
        pm.setSystemFeature(android.content.pm.PackageManager.FEATURE_NFC, true)
        pm.setSystemFeature(android.content.pm.PackageManager.FEATURE_NFC_HOST_CARD_EMULATION, true)
        org.robolectric.shadows.ShadowNfcAdapter.setNfcHardwareExists(true)
        val radio = org.robolectric.Shadows.shadowOf(android.nfc.NfcAdapter.getDefaultAdapter(app))
        radio.setEnabled(true)
        org.robolectric.Shadows.shadowOf(app as Application).grantPermissions(
            android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
        val bluetooth = app.getSystemService(android.bluetooth.BluetoothManager::class.java).adapter
        org.robolectric.Shadows.shadowOf(bluetooth).setState(android.bluetooth.BluetoothAdapter.STATE_ON)
        val scanner = org.robolectric.Shadows.shadowOf(bluetooth.bluetoothLeScanner)
        val cloud = InMemoryFirebaseStore()
        val store = LocalJsonStore(app)
        val seeded = store.load()
        store.save(seeded.copy(wellbeing = com.cliperoo.app.core.WellbeingState(88)))
        val host = com.cliperoo.app.core.AppController(store, com.cliperoo.app.wellbeing.DemoWellbeing(),
            FirebaseSocialGateway(InMemorySocialBackend(cloud)))
        ui.runOnUiThread { ui.activity.setContent { com.cliperoo.app.ui.CliperooApp(host) } }
        finishWelcome()
        screenshot("degraded-paper")
        fun waitForCard(expected: String? = null): com.cliperoo.app.core.ClipInvitation {
            val looper = org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            var card: com.cliperoo.app.core.ClipInvitation? = null
            try {
                ui.waitUntil(9000) {
                    looper.idleFor(java.time.Duration.ofMillis(110))
                    ui.waitForIdle()
                    card = com.cliperoo.app.nfc.ClipHostService.foregroundInvite
                    card != null && (expected == null || card?.code == expected)
                }
            } catch (failure: androidx.compose.ui.test.ComposeTimeoutException) {
                error("Automatic card slot did not activate. " + com.cliperoo.app.nfc.ProximityDiagnostics.report(app))
            }
            return checkNotNull(card)
        }
        radio.setEnabled(false)
        click("Clip-it")
        ui.onNodeWithText("Host invitation").assertDoesNotExist()
        ui.onNodeWithText("Nearby Clippers").assertDoesNotExist()
        ui.onNodeWithText("NFC is off", substring = true).assertExists()
        ui.onNodeWithText("Bring your phones together.").assertExists()
        check(scanner.scanCallbacks.isEmpty())
        click("Use Bluetooth")
        ui.onNodeWithText("Nearby Clippers").assertExists()
        ui.waitUntil(3500) { scanner.scanCallbacks.isNotEmpty() }
        check(!radio.isInReaderMode && com.cliperoo.app.nfc.ClipHostService.foregroundInvite == null)
        radio.setEnabled(true)
        click("Use NFC")
        val abandoned = waitForCard()
        check(!radio.isInReaderMode)
        check(scanner.scanCallbacks.isEmpty())
        click("Use Bluetooth")
        ui.waitUntil(5000) { cloud.invitations[abandoned.code]?.status == InvitationStatus.CANCELLED }
        ui.waitUntil(3500) { scanner.scanCallbacks.isNotEmpty() }
        check(com.cliperoo.app.nfc.ClipHostService.foregroundInvite == null && !radio.isInReaderMode)
        click("Cancel")
        ui.waitUntil(5000) { host.session.state.value.code == null }
        check(scanner.scanCallbacks.isEmpty())
        check(!radio.isInReaderMode)
        check(com.cliperoo.app.nfc.ClipHostService.foregroundInvite == null)
        click("Archive")
        click("Let’s CLIP together")
        ui.onNodeWithText("Use Bluetooth").assertExists()
        val token = waitForCard()
        check(token.code == host.session.state.value.code)
        check(!radio.isInReaderMode)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.STARTED)
        check(com.cliperoo.app.nfc.ClipHostService.foregroundInvite == null && !radio.isInReaderMode)
        ui.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        waitForCard(token.code)
        screenshot("nfc-invitation")
        val service = org.robolectric.Robolectric.buildService(com.cliperoo.app.nfc.ClipHostService::class.java).create()
        val command = com.cliperoo.app.nfc.ClipApdu.select
        val code = checkNotNull(com.cliperoo.app.nfc.ClipApdu.decode(service.get().processCommandApdu(command, null)))
        val guest = FirebaseSocialGateway(InMemorySocialBackend(cloud))
        kotlinx.coroutines.runBlocking {
            val peer = guest.signIn(com.cliperoo.app.core.Profile(name = "Iris", paper = com.cliperoo.app.core.Paper(
                stickers = listOf(com.cliperoo.app.core.Sticker("star", .4f, .4f)))))
            guest.joinInvitation(code, peer, com.cliperoo.app.core.PaperFinish.CREASED, com.cliperoo.app.core.ClipStickerOffer())
            guest.updateOffer(guest.preview(code),
                com.cliperoo.app.core.StickerGift(com.cliperoo.app.core.StickerGift.Kind.STICKER, 0))
        }
        ui.waitUntil(5000) { host.session.state.value.preview?.other?.gift != null }
        ui.onNodeWithText("Iris").assertExists()
        check(com.cliperoo.app.nfc.ClipApdu.decode(service.get().processCommandApdu(command, null)) == null)
        val frozenPair = host.session.state.value.preview
        click("Expand my Paper")
        click("Close Paper")
        click("Expand friend’s Paper")
        ui.onNode(hasContentDescription("paper belonging to Iris", substring = true) and hasAnyAncestor(isDialog()))
            .performTouchInput {
                val origin = center
                down(0, origin - androidx.compose.ui.geometry.Offset(24f, 0f))
                down(1, origin + androidx.compose.ui.geometry.Offset(24f, 0f))
                updatePointerTo(0, origin - androidx.compose.ui.geometry.Offset(56f, 5f))
                updatePointerTo(1, origin + androidx.compose.ui.geometry.Offset(62f, 5f))
                move()
                up(1)
                up(0)
            }
        click("Close Paper")
        check(host.session.state.value.preview == frozenPair)
        click("Confirm exchange")
        ui.waitUntil(5000) { host.session.state.value.preview?.ownConfirmed == true }
        val confirmedPair = host.session.state.value.preview
        click("Expand friend’s Paper")
        ui.runOnUiThread {
            @Suppress("DEPRECATION")
            org.robolectric.shadows.ShadowDialog.getLatestDialog().onBackPressed()
        }
        ui.onNodeWithText("Close Paper").assertDoesNotExist()
        check(host.session.state.value.preview == confirmedPair)
        kotlinx.coroutines.runBlocking {
            guest.confirm(guest.preview(code))
        }
        ui.waitUntil(5000) { ui.onAllNodesWithText("Filed with Iris").fetchSemanticsNodes().isNotEmpty() }
        check(host.state.value.archive.single().other.finish == com.cliperoo.app.core.PaperFinish.CREASED)
        click("My Paper")
        val sheet = ui.onNode(hasContentDescription(" paper", substring = true) and hasClickAction())
        sheet.performTouchInput { click(center) }
        click("Received stickers")
        click("Place ⭐ Lucky Star")
        check(host.paperDraft.value?.paper?.stickers?.single()?.id == "star")
        ui.onNodeWithText("Tools").assertExists()
        click("Tools")
        click("Remove selected sticker")
        check(host.paperDraft.value?.paper?.stickers?.isEmpty() == true)
        click("Received stickers")
        ui.onNodeWithText("Place ⭐ Lucky Star").assertExists()
        click("Close")
        service.destroy()
        val source = sample()
        ui.runOnUiThread { ui.activity.setContent {
            com.cliperoo.app.ui.theme.CliperooTheme {
                com.cliperoo.app.ui.screens.CropDialog(source, false, "", {}, {})
            }
        } }
        click("Heart")
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        screenshot("sticker-studio", dialog.window!!.decorView)
    }

    private fun screenshot(name: String, view: android.view.View = ui.activity.window.decorView) {
        ui.waitForIdle()
        ui.runOnIdle {
            val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(bitmap))
            File("build/$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
