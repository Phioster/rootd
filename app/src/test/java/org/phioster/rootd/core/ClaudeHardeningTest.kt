package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Task 6, hardening: alias, missing tools, the held messages. */
class ClaudeHardeningTest {
    private fun e(key: String, title: String, dir: String = "/h/x", alias: String = "") =
        ClaudeEntry(key, ClaudeKind.SESSION, key, title, dir, 100, running = false, waiting = false, alias = alias)

    private fun out(exit: Int?, stdout: String?, errmsg: String? = null) =
        TermuxOutcome(exitCode = exit, err = null, errmsg = errmsg, stdout = stdout, timedOut = false)

    // 3. alias: decoded tolerantly, kept in the cache, found by the filter
    @Test fun aliasIsDecodedTolerantly() {
        val doc = decodeClaudeList(
            """{"v":1,"agents":true,"items":[
              {"key":"s:1","kind":"session","id":"1","title":"Live","dir":"/h/a","last":1,"running":true,"wait":false,"alias":"Dead Drop"},
              {"key":"s:2","kind":"session","id":"2","title":"Two","dir":"/h/b","last":1,"running":false,"wait":false},
              {"key":"s:3","kind":"session","id":"3","title":"Three","dir":"/h/c","last":1,"running":false,"wait":false,"alias":7}]}""",
        )!!
        assertEquals(listOf("Dead Drop", "", ""), doc.entries.map { it.alias })
    }

    @Test fun cachedEntriesKeepTheirAlias() {
        assertEquals("Dead Drop", listOf(e("s:1", "Live", alias = "Dead Drop")).asCached().single().alias)
    }

    @Test fun filterFindsTheMapNameUnderALiveName() {
        val list = listOf(e("s:1", "flipper zero handy funktionen", alias = "Dead Drop App"), e("s:2", "other"))
        assertEquals(listOf("s:1"), claudeFilter(list, "dead drop").map { it.key })
        assertEquals(listOf("s:1"), claudeFilter(list, "flipper").map { it.key })
        assertEquals(listOf("s:2"), claudeFilter(list, "other").map { it.key })
        // folder name still counts; a blank alias matches nothing by itself
        assertEquals(listOf("s:1", "s:2"), claudeFilter(list, "x").map { it.key })
        assertEquals(emptyList<String>(), claudeFilter(list, "zzz").map { it.key })
    }

    // 9. a missing claude or jq is the script's own answer, not "run install.sh"
    @Test fun missingToolAnswersAreToolMissing() {
        assertEquals("claude, jq or flock missing in termux", ClaudeProblem.TOOL_MISSING.line)
        assertEquals(ClaudeProblem.TOOL_MISSING, claudeProblem(true, true, out(1, """{"ok":false,"error":"claude missing"}""")))
        assertEquals(ClaudeProblem.TOOL_MISSING, claudeProblem(true, true, out(1, """{"ok":false,"error":"jq missing"}""" + "\n")))
        assertEquals(ClaudeProblem.TOOL_MISSING, claudeProblem(true, true, out(127, """{"ok":false,"error":"claude missing"}""")))
        assertNull(claudeFix(ClaudeProblem.TOOL_MISSING))
        assertEquals("setup", claudeTileText(0, ClaudeProblem.TOOL_MISSING))
    }

    @Test fun exit127WithOutputIsNotAMissingScript() {
        // the script ran (it printed something) and a command inside it was not found
        assertEquals(ClaudeProblem.FAILED, claudeProblem(true, true, out(127, "rootd-claude: something\n{")))
        // nothing printed: the script itself is not there
        assertEquals(ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, out(127, "")))
        assertEquals(ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, out(127, null)))
        assertEquals(ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, out(126, null)))
        assertEquals(
            ClaudeProblem.SCRIPT_MISSING,
            claudeProblem(true, true, out(null, null, "rootd-claude: No such file or directory")),
        )
        // the check order stays: external apps before anything the script says
        assertEquals(
            ClaudeProblem.EXTERNAL_APPS,
            claudeProblem(true, true, out(1, """{"ok":false,"error":"claude missing"}""", "allow-external-apps")),
        )
    }

    @Test fun startAndNewSayWhatIsMissing() {
        val claude = ClaudeAck(false, null, null, "claude missing")
        val jq = ClaudeAck(false, null, null, "jq missing")
        assertEquals("claude, jq or flock missing in termux", claudeStartMessage(claude))
        assertEquals("claude, jq or flock missing in termux", claudeStartMessage(jq))
        assertEquals("claude, jq or flock missing in termux", claudeNewMessage(claude))
        assertEquals(ClaudeNewStep.STAY, claudeNewStep(jq, timedOut = false))
        assertEquals("claude, jq or flock missing in termux", claudeNewPromptMessage(jq, timedOut = false))
    }

    // 7. up to three undelivered messages, each consumed once
    @Test fun notesKeepTheNewestThree() {
        var notes = emptyList<ClaudeNote>()
        for (i in 1L..4L) notes = notes.plusNote(ClaudeNote(i, "m$i"))
        assertEquals(listOf("m2", "m3", "m4"), notes.map { it.text })
    }

    @Test fun aNoteIsConsumedOnceByItsId() {
        val notes = listOf(ClaudeNote(1, "same"), ClaudeNote(2, "same"))
        val once = notes.minusNote(1)
        assertEquals(listOf(2L), once.map { it.id })
        // a second consume of the same note (a recreated screen) takes nothing else
        assertEquals(once, once.minusNote(1))
    }
}
