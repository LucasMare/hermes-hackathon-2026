package com.cliperoo.app.ui

import com.cliperoo.app.core.WellbeingState
import com.cliperoo.app.core.stickerCatalog
import com.cliperoo.app.ui.components.clipperDialogue
import com.cliperoo.app.ui.components.moodConditionLabel
import com.cliperoo.app.ui.theme.paperStyleLabel
import com.cliperoo.app.ui.theme.stickerLabel
import com.cliperoo.app.ui.theme.stickerShortName
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UiHelpersTest {
    @Test fun archiveSearchMatchesOnlyDisplayedName() {
        assertEquals(true, com.cliperoo.app.ui.screens.archiveFolderMatches("Ana María", "  MARÍ "))
        assertEquals(true, com.cliperoo.app.ui.screens.archiveFolderMatches("", "friend"))
        assertEquals(false, com.cliperoo.app.ui.screens.archiveFolderMatches("Ana", "firebase-user-id"))
        assertEquals(true, com.cliperoo.app.ui.screens.archiveFolderMatches("Ana", ""))
    }

    @Test
    fun unavailableWellbeingDoesNotShowStrainLabelOrShame() {
        val unavailable = WellbeingState(strain = 85, available = false)
        assertEquals("Habit view paused", moodConditionLabel(unavailable))
        val msg = clipperDialogue(unavailable, userName = "Elena", selectedAppsCount = 2, isRecovering = false)
        assertTrue(msg.contains("usage access", ignoreCase = true))
    }

    @Test
    fun recoveryDialogueDiffersFromStrainDialogue() {
        val strained = WellbeingState(strain = 60, available = true)
        val idleMsg = clipperDialogue(strained, userName = "Elena", selectedAppsCount = 1, isRecovering = false)
        val recoveringMsg = clipperDialogue(strained, userName = "Elena", selectedAppsCount = 1, isRecovering = true)
        assertFalse(idleMsg == recoveringMsg)
        assertTrue(recoveringMsg.contains("easing", ignoreCase = true))
    }

    @Test
    fun allCatalogStickersHaveLabelsAndShortNames() {
        stickerCatalog.keys.forEach { id ->
            assertTrue(stickerLabel(id).isNotBlank())
            assertTrue(stickerShortName(id).isNotBlank())
        }
        assertEquals("Classic", paperStyleLabel("cream"))
        assertEquals("Pressed Sage", paperStyleLabel("sage"))
        assertEquals("Dusty Rose", paperStyleLabel("rose"))
    }
}
