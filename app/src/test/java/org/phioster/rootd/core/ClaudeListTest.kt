package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.json.JSONObject

class ClaudeListTest {
    private fun e(key: String, title: String = key, last: Long = 0, running: Boolean = false, kind: ClaudeKind = ClaudeKind.PROJECT, dir: String = "/h/$key") =
        ClaudeEntry(key, kind, key, title, dir, last, running)

    // decode
    @Test fun decodesTheScriptDocument() {
        val doc = decodeClaudeList(
            """{"v":1,"agents":true,"items":[
              {"key":"s:a1","kind":"session","id":"a1","title":"fix it","dir":"/h/x","last":1700,"running":true},
              {"key":"p:/h/y","kind":"project","id":"","title":"y","dir":"/h/y","last":5,"running":false}]}""",
        )!!
        assertTrue(doc.agentsKnown)
        assertEquals(
            listOf(
                ClaudeEntry("s:a1", ClaudeKind.SESSION, "a1", "fix it", "/h/x", 1700, true),
                ClaudeEntry("p:/h/y", ClaudeKind.PROJECT, "", "y", "/h/y", 5, false),
            ),
            doc.entries,
        )
    }

    @Test fun agentsFalseAndMissing() {
        assertFalse(decodeClaudeList("""{"v":1,"agents":false,"items":[]}""")!!.agentsKnown)
        assertTrue(decodeClaudeList("""{"v":1,"items":[]}""")!!.agentsKnown)
    }

    @Test fun titlesRoundTrip() {
        val title = "say \"hi\" \\ a|b 😀 ü"
        val json = JSONObject().put("v", 1).put(
            "items",
            org.json.JSONArray().put(JSONObject().put("key", "s:1").put("kind", "session").put("title", title).put("last", 1)),
        ).toString()
        assertEquals(title, decodeClaudeList(json)!!.entries.single().title)
    }

    @Test fun brokenItemsAreDropped() {
        val doc = decodeClaudeList(
            """{"items":[{"kind":"session","title":"nokey"},{"key":"a","kind":"weird"},7,
              {"key":"b","kind":"session","title":"ok"},{"key":"b","kind":"project","title":"dup"}]}""",
        )!!
        assertEquals(listOf("b"), doc.entries.map { it.key })
        assertEquals("ok", doc.entries.single().title)
        assertEquals(0L, doc.entries.single().lastUsed)
    }

    @Test fun nonDocumentsGiveNull() {
        for (t in listOf(null, "", "  ", "[1]", "{\"items\":", "nope", "{\"v\":1}", "{\"items\":3}")) assertNull(t, decodeClaudeList(t))
        assertEquals(emptyList<ClaudeEntry>(), decodeClaudeList("""{"v":1,"items":[]}""")!!.entries)
    }

    @Test fun cachedNeverRuns() {
        assertEquals(listOf(false, false), listOf(e("a", running = true), e("b")).asCached().map { it.running })
    }

    // order
    @Test fun runningThenPinnedThenRecent() {
        val all = listOf(e("old", last = 1), e("new", last = 9), e("pin2", last = 2), e("pin1", last = 3), e("run", last = 5, running = true))
        assertEquals(listOf("run", "pin1", "pin2", "new", "old"), orderClaude(all, listOf("pin1", "pin2")).map { it.key })
    }

    @Test fun pinsKeepPinOrderAndRunningPinnedAppearsOnce() {
        val all = listOf(e("a", last = 1), e("b", last = 2, running = true), e("c", last = 3))
        val out = orderClaude(all, listOf("c", "b", "a", "zzz"))
        assertEquals(listOf("b", "c", "a"), out.map { it.key })
    }

    @Test fun runningMostRecentFirstAndTiesByTitle() {
        val all = listOf(e("1", "bb", 5), e("2", "aa", 5), e("3", "r1", 1, true), e("4", "r2", 8, true))
        assertEquals(listOf("4", "3", "2", "1"), orderClaude(all, emptyList()).map { it.key })
    }

    // filter, tag, time
    @Test fun filterMatchesTitleOrFolderIgnoringCase() {
        val all = listOf(e("a", "Fix Login", dir = "/h/sanctumd"), e("b", "other", dir = "/h/glyph/"))
        assertEquals(listOf("a"), claudeFilter(all, "LOGIN").map { it.key })
        assertEquals(listOf("a"), claudeFilter(all, "sanct").map { it.key })
        assertEquals(listOf("b"), claudeFilter(all, "glyph").map { it.key })
        assertEquals(all, claudeFilter(all, " "))
        assertTrue(claudeFilter(all, "/h").isEmpty())
    }

    @Test fun relativeTimeBuckets() {
        val t = 1_000_000_000L
        fun r(back: Long) = relativeTime(t, t - back)
        assertEquals("now", r(30)); assertEquals("5m", r(5 * 60)); assertEquals("59m", r(59 * 60 + 59))
        assertEquals("1h", r(3600)); assertEquals("23h", r(23 * 3600)); assertEquals("yesterday", r(24 * 3600))
        assertEquals("yesterday", r(47 * 3600)); assertEquals("2d", r(48 * 3600)); assertEquals("13d", r(13 * 86400))
        assertEquals("2w", r(14 * 86400)); assertEquals("57w", r(400L * 86400))
        assertEquals("", relativeTime(t, 0)); assertEquals("now", relativeTime(t, t + 500))
    }

    @Test fun tagPrecedence() {
        val now = 10_000L
        val run = e("a", last = 9_000, running = true)
        assertEquals("running", claudeTag(run, listOf("a"), now))
        assertEquals("pinned", claudeTag(run.copy(running = false), listOf("a"), now))
        assertEquals("16m", claudeTag(run.copy(running = false), emptyList(), now))
        val fresh = e("s:x", kind = ClaudeKind.SESSION, last = 0)
        assertEquals("new", claudeTag(fresh, emptyList(), now))
        assertEquals("pinned", claudeTag(fresh, listOf("s:x"), now))
        assertEquals("", claudeTag(e("p"), emptyList(), now))
    }

    @Test fun backgroundStartNeedsASavedSession() {
        assertFalse(e("s", kind = ClaudeKind.SESSION, last = 0).canStartInBackground())
        assertTrue(e("s", kind = ClaudeKind.SESSION, last = 1).canStartInBackground())
        assertTrue(e("p", kind = ClaudeKind.PROJECT, last = 0).canStartInBackground())
    }

    @Test fun tileText() {
        assertEquals("idle", claudeTileText(0, null)); assertEquals("1 run", claudeTileText(1, null))
        assertEquals("12 run", claudeTileText(12, null))
        for (p in ClaudeProblem.values()) assertEquals("setup", claudeTileText(3, p))
        assertEquals("?", claudeTileText(0, null, agentsKnown = false))
        assertEquals("?", claudeTileText(3, null, agentsKnown = false))
        assertEquals("setup", claudeTileText(0, ClaudeProblem.FAILED, agentsKnown = false))
    }

    // diagnosis
    private val good = """{"v":1,"items":[]}"""
    private fun o(exit: Int? = 0, errmsg: String? = null, out: String? = good, timedOut: Boolean = false, err: Int? = null) =
        TermuxOutcome(exit, err, errmsg, out, timedOut)

    @Test fun problemDiagnosis() {
        assertEquals(ClaudeProblem.TERMUX_MISSING, claudeProblem(false, true, o()))
        assertEquals(ClaudeProblem.PERMISSION, claudeProblem(true, false, o()))
        assertEquals(ClaudeProblem.EXTERNAL_APPS, claudeProblem(true, true, o(null, "RUN_COMMAND requires allow-external-apps = true")))
        // a missing script prints nothing (Task 6: 126/127 with output is the script's own failure)
        assertEquals(ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, o(127, out = null)))
        assertEquals(ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, o(126, out = "")))
        assertEquals(
            ClaudeProblem.SCRIPT_MISSING,
            claudeProblem(true, true, o(null, "/home/.local/bin/rootd-claude: No such file or directory")),
        )
        assertEquals(ClaudeProblem.NO_ANSWER, claudeProblem(true, true, o(null, null, null, true)))
        assertNull(claudeProblem(true, true, null))
        assertEquals(ClaudeProblem.FAILED, claudeProblem(true, true, o(0, out = "garbage")))
        assertEquals(ClaudeProblem.FAILED, claudeProblem(true, true, o(0, out = null)))
        assertEquals(ClaudeProblem.FAILED, claudeProblem(true, true, o(1)))
        assertNull(claudeProblem(true, true, o()))
        for (m in listOf("rootd-claude: not a regular file", "rootd-claude: not found", "rootd-claude does not exist")) {
            assertEquals(m, ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, o(null, m)))
        }
        // order: external-apps, then script missing, then timeout
        assertEquals(ClaudeProblem.EXTERNAL_APPS, claudeProblem(true, true, o(127, "allow-external-apps", timedOut = true)))
        assertEquals(ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, o(127, out = null, timedOut = true)))
        assertEquals(ClaudeProblem.SCRIPT_MISSING, claudeProblem(true, true, o(null, "rootd-claude: not found", timedOut = true)))
        assertEquals(ClaudeProblem.NO_ANSWER, claudeProblem(true, true, o(0, timedOut = true)))
        // a Termux-side error without a matching message
        assertEquals(ClaudeProblem.FAILED, claudeProblem(true, true, o(null, null, null, false, err = 1)))
        assertEquals(ClaudeProblem.FAILED, claudeProblem(true, true, o(null, "boom", null, false, err = 2)))
    }

    // acks
    @Test fun ackDecoding() {
        assertEquals(ClaudeAck(true, "started", null, null), decodeClaudeAck("""{"ok":true,"state":"started"}"""))
        assertEquals(ClaudeAck(false, null, null, "exists"), decodeClaudeAck("""{"ok":false,"error":"exists"}"""))
        assertEquals(ClaudeAck(true, null, "s:1", null), decodeClaudeAck("""{"ok":true,"key":"s:1","dir":"/x"}"""))
        for (t in listOf(null, "", "garbage", "[1]", """{"ok":"yes"}""", """{"x":1}""")) assertFalse(t, decodeClaudeAck(t).ok)
    }

    @Test fun startMessages() {
        fun m(err: String?) = claudeStartMessage(ClaudeAck(false, null, null, err))
        assertNull(claudeStartMessage(ClaudeAck(true, "started", null, null)))
        assertEquals("never used: long press, terminal", m("unsaved"))
        assertEquals("claude made a copy, stopped it", m("copy"))
        assertEquals("claude not answering", m("agents"))
        assertEquals("folder is gone", m("dir"))
        assertEquals("session not found", m("unknown"))
        for (x in listOf("lock", "start", "usage", null)) assertEquals("claude not started", m(x))
    }

    @Test fun newMessages() {
        fun m(err: String?) = claudeNewMessage(ClaudeAck(false, null, null, err))
        assertNull(claudeNewMessage(ClaudeAck(true, null, "s:1", null)))
        assertEquals("a folder with that name exists", m("exists"))
        assertEquals("name needs letters or digits", m("name"))
        assertEquals("started, but not listed yet", m("noid"))
        for (x in listOf("mkdir", "dir", "start", "usage", null)) assertEquals("project not created", m(x))
    }

    @Test fun pinKeyIsTheEntryKey() = assertEquals("p:/x", pinKey(e("p:/x")))
}
