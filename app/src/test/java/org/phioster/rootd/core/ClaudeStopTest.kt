package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 7: `[stop]` for a session running in the background. */
class ClaudeStopTest {
    private fun e(
        key: String = "s:1",
        running: Boolean = true,
        waiting: Boolean = false,
        background: Boolean = true,
    ) = ClaudeEntry(key, ClaudeKind.SESSION, "1", "t", "/d", 100, running, waiting, background = background)

    private fun item(extra: String) =
        """{"v":1,"items":[{"key":"s:1","kind":"session","id":"1","title":"t","dir":"/d","last":1,"running":true$extra}]}"""

    // --- decoding ---
    @Test fun bgIsDecoded() {
        assertTrue(decodeClaudeList(item(""","bg":true"""))!!.entries.single().background)
        assertFalse(decodeClaudeList(item(""","bg":false"""))!!.entries.single().background)
    }

    @Test fun bgMissingOrNotABooleanIsFalse() {
        // an older script does not send it: no [stop]
        assertFalse(decodeClaudeList(item(""))!!.entries.single().background)
        assertFalse(decodeClaudeList(item(""","bg":"yes""""))!!.entries.single().background)
        assertFalse(decodeClaudeList(item(""","bg":1"""))!!.entries.single().background)
    }

    @Test fun cachedRowsAreNeverBackground() {
        assertFalse(listOf(e()).asCached().single().background)
    }

    // --- canStopClaude ---
    @Test fun aFreshRunningBackgroundEntryCanStop() = assertTrue(canStopClaude(e(), fresh = true, starting = emptySet()))

    @Test fun aWaitingBackgroundEntryCanStop() =
        assertTrue(canStopClaude(e(running = false, waiting = true), fresh = true, starting = emptySet()))

    @Test fun notFromACachedList() = assertFalse(canStopClaude(e(), fresh = false, starting = emptySet()))

    @Test fun notAnInteractiveOne() = assertFalse(canStopClaude(e(background = false), fresh = true, starting = emptySet()))

    @Test fun notOneThatIsNotActive() =
        assertFalse(canStopClaude(e(running = false, waiting = false), fresh = true, starting = emptySet()))

    @Test fun notWhileItIsStarting() = assertFalse(canStopClaude(e(), fresh = true, starting = setOf("s:1")))

    @Test fun notWhileItIsBeingStopped() =
        assertFalse(canStopClaude(e(), fresh = true, starting = emptySet(), stopping = setOf("s:1")))

    @Test fun otherKeysDoNotBlock() =
        assertTrue(canStopClaude(e(), fresh = true, starting = setOf("s:2"), stopping = setOf("s:3")))

    // --- message ---
    private fun ack(error: String?) = ClaudeAck(false, null, null, error)

    @Test fun successSaysNothing() {
        assertNull(claudeStopMessage(ClaudeAck(true, "stopped", null, null)))
    }

    @Test fun stopMessages() {
        assertEquals("runs in a termux window", claudeStopMessage(ack("interactive")))
        assertEquals("several sessions here, use terminal", claudeStopMessage(ack("several")))
        assertEquals("still starting", claudeStopMessage(ack("starting")))
        assertEquals("not stopped", claudeStopMessage(ack("stop")))
        assertEquals("not stopped", claudeStopMessage(ack("agents")))
        assertEquals("not stopped", claudeStopMessage(ack("unknown")))
        assertEquals("not stopped", claudeStopMessage(ack(null)))
        // an older script does not know `stop`
        assertEquals("not stopped", claudeStopMessage(decodeClaudeAck("""{"ok":false,"error":"usage"}""")))
        assertEquals("not stopped", claudeStopMessage(decodeClaudeAck("garbage")))
    }

    @Test fun timeoutSaysStillStopping() {
        assertEquals("still stopping, check the list", claudeStopMessage(ack(null), timedOut = true))
        assertEquals("still stopping, check the list", claudeStopMessage(decodeClaudeAck(null), timedOut = true))
    }

    // --- the row ---
    @Test fun aStoppingRowIsTaggedStopping() {
        assertEquals("stopping", claudeRowTag(e(), emptyList(), emptySet(), 1000, stopping = setOf("s:1")))
        assertEquals("running", claudeRowTag(e(), emptyList(), emptySet(), 1000, stopping = setOf("s:2")))
    }

    @Test fun aTapOnAStoppingRowDoesNothing() {
        assertEquals(ClaudeTap.IGNORE, claudeRowTap(e(), emptySet(), null, stopping = setOf("s:1")))
        assertEquals(ClaudeTap.OPEN_ONLY, claudeRowTap(e(), emptySet(), null, stopping = setOf("s:2")))
        // a row's actions shown elsewhere: the tap only puts them back, as for any row
        assertEquals(ClaudeTap.CLOSE_ACTIONS, claudeRowTap(e(), emptySet(), "s:9", stopping = setOf("s:1")))
    }

    // --- the gate: a start of a key that is being stopped is refused ---
    @Test fun noStartWhileStopping() {
        val idle = e(running = false)
        assertFalse(mayStartClaude("s:1", emptySet(), idle, stopping = setOf("s:1")))
        assertTrue(mayStartClaude("s:1", emptySet(), idle, stopping = setOf("s:2")))
        assertTrue(mayStartClaude("s:1", emptySet(), idle))
    }
}
