package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ClaudePanelLogicTest {
    private fun e(key: String, last: Long = 100, running: Boolean = false, kind: ClaudeKind = ClaudeKind.PROJECT) =
        ClaudeEntry(key, kind, key, key, "/h/$key", last, running)

    // tap on a row
    @Test fun tapOnAStartableRowStartsAndOpensTheApp() {
        assertEquals(ClaudeTap.START_AND_OPEN, claudeRowTap(e("p:a"), starting = emptySet(), actionsKey = null))
        assertEquals(ClaudeTap.START_AND_OPEN, claudeRowTap(e("s:1", kind = ClaudeKind.SESSION), emptySet(), null))
    }

    @Test fun tapOnARunningRowOnlyOpensTheApp() {
        assertEquals(ClaudeTap.OPEN_ONLY, claudeRowTap(e("p:a", running = true), emptySet(), null))
    }

    @Test fun tapOnANeverSavedSessionStaysOpenWithItsMessage() {
        assertEquals(ClaudeTap.STAY_WITH_MESSAGE, claudeRowTap(e("s:1", last = 0, kind = ClaudeKind.SESSION), emptySet(), null))
    }

    @Test fun tapOnAStartingRowIsIgnored() {
        assertEquals(ClaudeTap.IGNORE, claudeRowTap(e("p:a"), setOf("p:a"), null))
        assertEquals(ClaudeTap.IGNORE, claudeRowTap(e("p:a", running = true), setOf("p:a"), null))
    }

    @Test fun anyTapWhileARowShowsItsActionsOnlyPutsTheTagBack() {
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(e("p:a"), emptySet(), actionsKey = "p:a"))
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(e("p:a"), emptySet(), actionsKey = "p:b"))
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(e("p:a", running = true), setOf("p:a"), actionsKey = "p:b"))
    }

    // tag
    @Test fun startingWinsOverEveryOtherTag() {
        assertEquals("starting", claudeRowTag(e("p:a", running = true), listOf("p:a"), setOf("p:a"), 200))
        assertEquals("running", claudeRowTag(e("p:a", running = true), listOf("p:a"), emptySet(), 200))
        assertEquals("pinned", claudeRowTag(e("p:a"), listOf("p:a"), setOf("p:b"), 200))
        assertEquals("now", claudeRowTag(e("p:a"), emptyList(), emptySet(), 130))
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
        assertEquals("2 run", claudeTileValue(entries, fresh = true, problem = null, agentsKnown = true))
        assertEquals("idle", claudeTileValue(entries, fresh = false, problem = null, agentsKnown = true))
        assertEquals("setup", claudeTileValue(entries, fresh = true, problem = ClaudeProblem.PERMISSION, agentsKnown = true))
        assertEquals("?", claudeTileValue(entries, fresh = true, problem = null, agentsKnown = false))
    }

    // repository fixes
    @Test fun aTimedOutNewSaysItIsStillBeingCreated() {
        val failed = ClaudeAck(false, null, null, null)
        assertEquals("still creating, check the list", claudeNewMessage(failed, timedOut = true))
        assertEquals("project not created", claudeNewMessage(failed, timedOut = false))
        assertEquals("project not created", claudeNewMessage(failed))
    }

    @Test fun onlyAGoodListRunCountsTowardTheThrottle() {
        assertEquals(500L, claudeThrottleMark(runStartMs = 500, before = 100, good = true))
        assertEquals(100L, claudeThrottleMark(runStartMs = 500, before = 100, good = false))
        assertNull(claudeThrottleMark(runStartMs = 500, before = null, good = false))
    }
}
