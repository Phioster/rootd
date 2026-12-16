package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Owner decision 2026-12-16: a session open in a Termux terminal (interactive) is not attached by RootD;
// a tap on it brings Termux to the front instead of failing.
class ClaudeTermuxTest {
    private fun doc(vararg items: String) = decodeClaudeList("""{"v":1,"agents":true,"items":[${items.joinToString(",")}]}""")!!
    private fun item(key: String, running: Boolean, wait: Boolean, bg: Boolean, term: Boolean?) =
        """{"key":"$key","kind":"session","id":"1","title":"t","dir":"/d","last":1700000000,"running":$running,""" +
            """"wait":$wait,"bg":$bg,"idle":false""" + (if (term == null) "" else ""","term":$term""") + "}"

    @Test fun termIsDecodedAndMissingOrBadMeansNot() {
        val d = doc(item("s:a", true, false, false, true), item("s:b", true, false, false, null),
            """{"key":"s:c","kind":"session","term":"yes"}""", item("s:d", true, false, true, false))
        assertEquals(listOf(true, false, false, false), d.entries.map { it.terminal })
    }

    @Test fun anOpenInteractiveSessionOpensTermux() {
        val running = doc(item("s:a", true, false, false, true)).entries.single()
        assertTrue(claudeOpensTermux(running))
        assertEquals(ClaudeTap.OPEN_TERMUX, claudeRowTap(running, emptySet(), null))
        // Waiting for the owner in its terminal (a permission prompt, a dialog): Termux as well.
        val waiting = doc(item("s:a", true, true, false, true)).entries.single()
        assertTrue(claudeOpensTermux(waiting))
        assertEquals(ClaudeTap.OPEN_TERMUX, claudeRowTap(waiting, emptySet(), null))
    }

    @Test fun backgroundAndOldScriptRowsStayAsBefore() {
        val bg = doc(item("s:a", true, true, true, false)).entries.single()
        assertFalse(claudeOpensTermux(bg))
        assertEquals(ClaudeTap.OPEN_ONLY, claudeRowTap(bg, emptySet(), null))
        // An old script without `term`: the Claude app, as before.
        val old = doc(item("s:a", true, false, false, null)).entries.single()
        assertEquals(ClaudeTap.OPEN_ONLY, claudeRowTap(old, emptySet(), null))
        // Not active: started in the background, never Termux (a `term` that is not active means nothing).
        val stale = doc(item("s:a", false, false, false, true)).entries.single()
        assertFalse(claudeOpensTermux(stale))
        assertEquals(ClaudeTap.START_AND_OPEN, claudeRowTap(stale, emptySet(), null))
    }

    @Test fun actionsAndRunningStartsStillWin() {
        val e = doc(item("s:a", true, false, false, true)).entries.single()
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(e, emptySet(), "s:a"))
        assertEquals(ClaudeTap.IGNORE, claudeRowTap(e, setOf("s:a"), null))
        assertEquals(ClaudeTap.IGNORE, claudeRowTap(e, emptySet(), null, stopping = setOf("s:a")))
    }

    @Test fun anInteractiveSessionIsNeverStoppedNorStarted() {
        val e = doc(item("s:a", true, false, false, true)).entries.single()
        assertFalse(canStopClaude(e, fresh = true, starting = emptySet()))
        assertFalse(mayStartClaude(e.key, emptySet(), e))
    }

    @Test fun cachedListsNeverClaimTerm() {
        val e = doc(item("s:a", true, false, false, true)).entries.asCached().single()
        assertFalse(e.terminal)
        assertFalse(claudeOpensTermux(e))
    }

    @Test fun theLine() {
        assertEquals("open in termux", claudeOpenTermuxLine(opened = true))
        assertEquals("termux not reachable", claudeOpenTermuxLine(opened = false))
    }
}
