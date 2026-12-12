package com.cliperoo.app.ui

import org.junit.Assert.*
import org.junit.Test

class SettingsTapShortcutTest {
    @Test fun opensOnFifthRapidTapAndResets() {
        val shortcut = SettingsTapShortcut()
        repeat(4) { assertFalse(shortcut.tap(it * 170L)) }
        assertTrue(shortcut.tap(680L))
        assertFalse(shortcut.tap(850L))
    }

    @Test fun pausesAndClockReversalDiscardAnIncompleteSequence() {
        val shortcut = SettingsTapShortcut()
        repeat(4) { assertFalse(shortcut.tap(it * 170L)) }
        assertFalse(shortcut.tap(1411L))
        assertFalse(shortcut.tap(1400L))
        repeat(3) { assertFalse(shortcut.tap(1500L + it * 100L)) }
        assertTrue(shortcut.tap(1800L))
    }
}
