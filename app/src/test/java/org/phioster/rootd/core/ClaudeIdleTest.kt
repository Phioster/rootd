package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// Owner decision 2026-12-15: a background session that finished its turn is `idle`, not `waiting`.
class ClaudeIdleTest {
    private fun doc(vararg items: String) = decodeClaudeList("""{"v":1,"agents":true,"items":[${items.joinToString(",")}]}""")!!
    private fun item(key: String, running: Boolean, wait: Boolean, idle: Boolean?) =
        """{"key":"$key","kind":"session","id":"1","title":"t","dir":"/d","last":1700000000,"running":$running,"wait":$wait,"bg":true""" +
            (if (idle == null) "" else ""","idle":$idle""") + "}"

    @Test fun idleIsDecodedAndMissingMeansNotIdle() {
        val d = doc(item("s:a", true, false, true), item("s:b", true, false, null), """{"key":"s:c","kind":"session","idle":"yes"}""")
        assertEquals(listOf(true, false, false), d.entries.map { it.idle })
    }

    @Test fun anIdleSessionShowsIdleNotRunning() {
        val e = doc(item("s:a", true, false, true)).entries.single()
        assertEquals("idle", claudeTag(e, emptyList(), 1700000100))
        // An old script (no `idle`): as before.
        assertEquals("running", claudeTag(doc(item("s:a", true, false, null)).entries.single(), emptyList(), 1700000100))
        // Waiting wins (the script never says both, but a hand-written list might).
        assertEquals("waiting", claudeTag(doc(item("s:a", true, true, true)).entries.single(), emptyList(), 1700000100))
    }

    @Test fun theTileCountsOnlyRealWaitsAndNoIdleAsRun() {
        val d = doc(item("s:a", true, false, true), item("s:b", true, false, false), item("s:c", true, true, false))
        assertEquals("1 waiting", claudeTileValue(d.entries, fresh = true, problem = null, agentsKnown = true))
        val noWait = doc(item("s:a", true, false, true), item("s:b", true, false, false))
        assertEquals("running", claudeTileValue(noWait.entries, true, null, true))
        val allIdle = doc(item("s:a", true, false, true))
        assertEquals(claudeTileText(0, null, true), claudeTileValue(allIdle.entries, true, null, true))
        // Old script: idle unknown, counted as before.
        assertEquals("running", claudeTileValue(doc(item("s:a", true, false, null), item("s:b", true, false, null)).entries, true, null, true))
    }

    @Test fun cachedListsNeverClaimIdle() {
        assertFalse(doc(item("s:a", true, false, true)).entries.asCached().single().idle)
        assertTrue(doc(item("s:a", true, false, true)).entries.single().running)
    }
}
