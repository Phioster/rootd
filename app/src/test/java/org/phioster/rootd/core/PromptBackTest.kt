package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Owner's findings on 483ac1d / 8b6986f: Back (second gesture) leaves the prompt; the dock steps aside while rows
// show; the list fits under the tiles and whatever stands above the rows.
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

    // ---- owner's decision 2026-12-15: two gestures. The first Back only hides the keyboard (the system's);
    // the field keeps its text and focus, so the second Back finds it here and clears it.

    @Test fun afterTheKeyboardWentTheNextBackClears() {
        assertEquals(PromptBack.CLEAR, promptBack(st(focused = true, text = ":", rows = true)))
        assertEquals(PromptBack.CLEAR, promptBack(st(focused = true, text = "ma", rows = false))) // nothing matches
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

    @Test fun whatStandsAboveTheRowsComesOffTheRoom() {
        // Field top 1500, tiles end at 300, a paused-widgets line and the home card take 200 above the rows.
        assertEquals(1000f, listRoom(fieldTopPx = 1500f, ceilingPx = 300f, statusBarPx = 50f, aboveRowsPx = 200f, gapsPx = 0f))
        assertEquals(4, commandRowsThatFit(listRoom(1500f, 300f, 50f, 600f, 0f), 140f, 6))
        assertEquals(1150f, listRoom(1500f, 0f, 50f, 300f, 0f)) // no tiles measured: the status bar is the limit
        assertTrue(listRoom(Float.NaN, 300f, 50f, 0f, 0f).isNaN()) // field not measured yet
    }
}
