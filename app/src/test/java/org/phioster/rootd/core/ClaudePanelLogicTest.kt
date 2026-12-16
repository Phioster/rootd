package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClaudePanelLogicTest {
    private fun e(key: String, last: Long = 100, running: Boolean = false, kind: ClaudeKind = ClaudeKind.PROJECT) =
        ClaudeEntry(key, kind, key, key, "/h/$key", last, running)

    // tap on a row (7.19): every row is handed over, whatever its state; only shown actions are put back first
    private fun row(running: Boolean = false, waiting: Boolean = false, idle: Boolean = false, terminal: Boolean = false, last: Long = 100) =
        ClaudeEntry("s:1", ClaudeKind.SESSION, "1", "t", "/h/t", last, running, waiting, idle = idle, terminal = terminal)

    @Test fun everyRowHandsOver() {
        assertEquals(ClaudeTap.HAND_OVER, claudeRowTap(row(running = true), actionsKey = null))
        assertEquals(ClaudeTap.HAND_OVER, claudeRowTap(row(running = true, waiting = true), actionsKey = null))
        assertEquals(ClaudeTap.HAND_OVER, claudeRowTap(row(running = true, idle = true), actionsKey = null))
        assertEquals(ClaudeTap.HAND_OVER, claudeRowTap(row(running = true, terminal = true), actionsKey = null))
        assertEquals(ClaudeTap.HAND_OVER, claudeRowTap(row(last = 0), actionsKey = null))
        assertEquals(ClaudeTap.HAND_OVER, claudeRowTap(listOf(row(running = true, waiting = true)).asCached().single(), actionsKey = null))
        assertEquals(ClaudeTap.HAND_OVER, claudeRowTap(e("p:a"), actionsKey = null))
    }

    @Test fun anyTapWhileARowShowsItsActionsOnlyPutsTheTagBack() {
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(row(), actionsKey = "s:1"))
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(row(running = true), actionsKey = "s:9"))
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(e("p:a"), actionsKey = "p:b"))
    }

    // LIST mode rows
    @Test fun shortListIsTheFirstRowsOfTheOrderedList() {
        val entries = (1..9).map { e("p:$it", last = it.toLong()) } + e("p:r", last = 1, running = true)
        val rows = claudeShortList(entries, pins = listOf("p:2"))
        assertEquals(CLAUDE_SHORT_ROWS, rows.size)
        assertEquals(listOf("p:r", "p:2", "p:9", "p:8", "p:7", "p:6"), rows.map { it.key })
    }

    @Test fun shortListOfFewEntriesKeepsThemAll() {
        assertEquals(listOf("p:b", "p:a"), claudeShortList(listOf(e("p:a", 1), e("p:b", 2)), emptyList()).map { it.key })
        assertEquals(emptyList<ClaudeEntry>(), claudeShortList(emptyList(), emptyList()))
    }

    // note under the header
    @Test fun noteOnlyWithoutRows() {
        assertEquals(ClaudeListNote.NONE, claudeListNote(hasRows = true, loading = true, problem = null))
        assertEquals(ClaudeListNote.NONE, claudeListNote(hasRows = true, loading = false, problem = ClaudeProblem.FAILED))
        assertEquals(ClaudeListNote.LOADING, claudeListNote(hasRows = false, loading = true, problem = null))
        assertEquals(ClaudeListNote.LOADING, claudeListNote(hasRows = false, loading = true, problem = ClaudeProblem.NO_ANSWER))
        assertEquals(ClaudeListNote.EMPTY, claudeListNote(hasRows = false, loading = false, problem = null))
        assertEquals(ClaudeListNote.NONE, claudeListNote(hasRows = false, loading = false, problem = ClaudeProblem.PERMISSION))
    }

    // problem line action
    @Test fun problemActions() {
        assertEquals(ClaudeFix.GRANT, claudeFix(ClaudeProblem.PERMISSION))
        assertEquals(ClaudeFix.RETRY, claudeFix(ClaudeProblem.NO_ANSWER))
        assertEquals(ClaudeFix.RETRY, claudeFix(ClaudeProblem.FAILED))
        assertNull(claudeFix(ClaudeProblem.SCRIPT_MISSING))
        assertNull(claudeFix(ClaudeProblem.EXTERNAL_APPS))
        assertNull(claudeFix(ClaudeProblem.TERMUX_MISSING))
        assertEquals("grant", ClaudeFix.GRANT.label)
        assertEquals("retry", ClaudeFix.RETRY.label)
    }

    // tile
    @Test fun tileCountsRunningOnlyFromAFreshList() {
        val entries = listOf(e("p:a", running = true), e("p:b", running = true), e("p:c"))
        assertEquals("running", claudeTileValue(entries, fresh = true, problem = null, agentsKnown = true))
        assertEquals("idle", claudeTileValue(entries, fresh = false, problem = null, agentsKnown = true))
        assertEquals("setup", claudeTileValue(entries, fresh = true, problem = ClaudeProblem.PERMISSION, agentsKnown = true))
        assertEquals("?", claudeTileValue(entries, fresh = true, problem = null, agentsKnown = false))
    }

    // repository
    @Test fun onlyAGoodListRunCountsTowardTheThrottle() {
        assertEquals(500L, claudeThrottleMark(runStartMs = 500, before = 100, good = true))
        assertEquals(100L, claudeThrottleMark(runStartMs = 500, before = 100, good = false))
        assertNull(claudeThrottleMark(runStartMs = 500, before = null, good = false))
    }

    // Back and the header (moved from ClaudeFormTest)
    @Test fun backGoesToTheListFirstThenCloses() {
        assertNull(claudeBackTarget(ClaudePanelMode.LIST))
        assertEquals(ClaudePanelMode.LIST, claudeBackTarget(ClaudePanelMode.ALL))
        assertEquals(ClaudePanelMode.LIST, claudeBackTarget(ClaudePanelMode.NEW))
    }

    @Test fun headerSaysBackOutsideTheList() {
        assertEquals("close", claudeHeaderAction(ClaudePanelMode.LIST))
        assertEquals("back", claudeHeaderAction(ClaudePanelMode.ALL))
        assertEquals("back", claudeHeaderAction(ClaudePanelMode.NEW))
    }

    // ALL mode (moved from ClaudeFormTest)
    private fun f(key: String, title: String = key, dir: String = "/h/$key", last: Long = 100, running: Boolean = false) =
        ClaudeEntry(key, ClaudeKind.PROJECT, key, title, dir, last, running)

    @Test fun allListIsTheWholeOrderedListFiltered() {
        val entries = (1..9).map { f("p:$it", title = "proj$it", last = it.toLong()) } +
            f("p:r", title = "runner", last = 1, running = true) + f("p:x", title = "", dir = "/h/glyphsmith", last = 0)
        val all = claudeAllList(entries, pins = listOf("p:2"), query = "")
        assertEquals(entries.size, all.size)
        assertEquals(listOf("p:r", "p:2", "p:9"), all.take(3).map { it.key })
        assertEquals(listOf("p:2", "p:9", "p:8"), claudeAllList(entries, listOf("p:2"), "PROJ").take(3).map { it.key })
        assertEquals(listOf("p:x"), claudeAllList(entries, emptyList(), "glyph").map { it.key })
        assertEquals(emptyList<ClaudeEntry>(), claudeAllList(entries, emptyList(), "zzz"))
    }

    // settings section (moved from ClaudeFormTest)
    @Test fun pinRowsNameEachPinInPinOrder() {
        val entries = listOf(
            f("p:/h/sanctumd", title = "Sanctum", dir = "/h/sanctumd"),
            f("s:abc", title = "", dir = "/h/idea"),
        )
        val rows = claudePinRows(listOf("s:abc", "p:/h/sanctumd", "p:/h/glyphsmith/", "s:gone-id"), entries)
        assertEquals(listOf("s:abc", "p:/h/sanctumd", "p:/h/glyphsmith/", "s:gone-id"), rows.map { it.key })
        assertEquals(listOf("idea", "Sanctum", "glyphsmith", "gone-id"), rows.map { it.label })
        assertEquals(emptyList<ClaudePinRow>(), claudePinRows(emptyList(), entries))
    }

    @Test fun termuxLine() {
        assertEquals("checking…", claudeTermuxLine(problem = ClaudeProblem.NO_ANSWER, loading = true, fresh = true))
    }
}
