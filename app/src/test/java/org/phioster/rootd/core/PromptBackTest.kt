package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Owner's findings on 483ac1d: Back leaves the prompt; the dock steps aside while rows show; the list fits.
class PromptBackTest {
    private fun st(
        focused: Boolean = true, text: String = ":", rows: Boolean = true, naming: Boolean = false,
        held: Boolean = false, active: Boolean = true,
    ) = PromptState(focused, text, rows, naming, held, active)

    // ---- what Back does ----

    @Test fun backWithTextOrRowsClearsThePrompt() {
        assertEquals(PromptBack.CLEAR, promptBack(st()))
        assertEquals(PromptBack.CLEAR, promptBack(st(focused = false)))           // keyboard already gone, text kept
        assertEquals(PromptBack.CLEAR, promptBack(st(text = "", rows = false)))   // focused, empty: drops the focus
        assertEquals(PromptBack.CLEAR, promptBack(st(focused = false, text = "ma", rows = true)))
    }

    @Test fun backOnAnEmptyUnfocusedPromptIsTheLaunchersAsBefore() {
        assertEquals(PromptBack.PASS, promptBack(st(focused = false, text = "", rows = false)))
    }

    @Test fun nameModeAndHoldPanelAreCancelledFirst() {
        assertEquals(PromptBack.CLOSE_HELD, promptBack(st(naming = true, held = true)))
        assertEquals(PromptBack.CLOSE_HELD, promptBack(st(held = true, focused = false)))
    }

    @Test fun anInactivePromptLeavesBackToWhatCoversIt() {
        // Drawer, settings, claude panel …: their own Back handling, the prompt keeps its text.
        assertEquals(PromptBack.PASS, promptBack(st(active = false)))
        assertEquals(PromptBack.PASS, promptBack(st(active = false, naming = true, held = true)))
    }

    // ---- the keyboard hidden by the user (the IME took the Back) leaves the prompt too ----

    private fun hide(s: PromptState = st(), was: Boolean = true, now: Boolean = false, resumed: Boolean = true, windowFocused: Boolean = true) =
        keyboardHideLeaves(s, was, now, resumed, windowFocused)

    @Test fun aKeyboardHiddenWhileTypingLeavesThePrompt() {
        assertTrue(hide())
        assertTrue(hide(st(text = "ma")))
        assertTrue(hide(st(text = "", rows = false)))
    }

    @Test fun otherReasonsForTheKeyboardToGoKeepTheText() {
        assertFalse(hide(was = false))                                 // it was never up
        assertFalse(hide(now = true))                                  // still up
        assertFalse(hide(resumed = false))                             // permission question, pin window, background
        assertFalse(hide(windowFocused = false))                       // a dialog or the shade took the window's focus
        assertFalse(hide(st(naming = true, held = true)))              // name mode: Back closes it on its own
        assertFalse(hide(st(held = true)))                             // hold panel: the next Back closes it
        assertFalse(hide(st(focused = false)))                         // RootD hid it itself (drawer, finish)
        assertFalse(hide(st(active = false)))                          // something covers the prompt
    }

    // ---- rows showing: one notion for the dock ----

    @Test fun rowsShowForHitsCommandsAndALine() {
        val cmds = commandPanel(":", emptyList(), true)
        val none = commandPanel(":zzz", emptyList(), true)
        assertTrue(promptRowsShowing(hitRows = 4, panel = null, lineShown = false))
        assertTrue(promptRowsShowing(0, cmds, false))
        assertFalse(promptRowsShowing(0, none, false))
        assertTrue(promptRowsShowing(0, none, true))
        assertTrue(promptRowsShowing(0, CommandPanel.AllowContacts, false))
        assertTrue(promptRowsShowing(0, commandPanel(":call ma", emptyList(), true, contactsReady = false), false))
        assertFalse(promptRowsShowing(0, commandPanel(":call zz", emptyList(), true), false))
        assertFalse(promptRowsShowing(0, null, false))
    }

    // ---- the command list fits between the status tiles and the prompt ----

    @Test fun listCapsToTheRowsThatFit() {
        assertEquals(6, commandRowsThatFit(availablePx = 1000f, rowPx = 100f, max = 6))
        assertEquals(4, commandRowsThatFit(450f, 100f, 6))
        assertEquals(1, commandRowsThatFit(50f, 100f, 6))     // never less than one row
        assertEquals(1, commandRowsThatFit(-20f, 100f, 6))
        assertEquals(6, commandRowsThatFit(Float.POSITIVE_INFINITY, 100f, 6)) // not measured yet
        assertEquals(6, commandRowsThatFit(300f, 0f, 6))      // row height unknown
    }
}
