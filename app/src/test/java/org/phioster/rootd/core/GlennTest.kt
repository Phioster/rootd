package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GlennTest {
    private val H = "/data/data/com.termux/files/home"
    private val ID = "00000001-aaaa-0000-0000-000000000001"

    private fun row(
        id: String = ID, dir: String = "$H/alpha", title: String = "Alpha", kind: ClaudeKind = ClaudeKind.SESSION,
        last: Long = 1700000000, running: Boolean = false, waiting: Boolean = false, idle: Boolean = false,
        terminal: Boolean = false,
    ) = ClaudeEntry(
        key = if (kind == ClaudeKind.SESSION) "s:$id" else "p:$dir", kind = kind, id = id, title = title, dir = dir,
        lastUsed = last, running = running, waiting = waiting, idle = idle, terminal = terminal,
    )

    @Test fun sessionIdsAreUuidsInAnyCase() {
        assertTrue(isGlennSessionId(ID))
        assertTrue(isGlennSessionId(ID.uppercase()))
        assertFalse(isGlennSessionId("0000000"))
        assertFalse(isGlennSessionId("00000001aaaa00000000000000000001"))
        assertFalse(isGlennSessionId("g0000001-aaaa-0000-0000-000000000001"))
        assertFalse(isGlennSessionId("-0000001-aaaa-0000-0000-000000000001"))
        assertFalse(isGlennSessionId(""))
    }

    @Test fun titlesAreOneCleanLineOfAtMost200CodePoints() {
        assertEquals("a b c", glennTitle("  a\tb\nc  "))
        assertNull(glennTitle("\u0000"))
        assertNull(glennTitle("   "))
        assertEquals(200, glennTitle("x".repeat(5000))!!.length)
        val fox = "🦊"
        val cut = glennTitle("x".repeat(199) + fox + fox)!!
        assertEquals(200, cut.codePointCount(0, cut.length))
        assertEquals("x".repeat(199) + fox, cut)
        assertEquals("Say \"hi\" | $fox", glennTitle("Say \"hi\" | $fox"))
    }

    @Test fun titlesLoseSeparatorsFormatCharactersAndLoneSurrogates() {
        assertEquals("a b c", glennTitle("a\u2028b\u2029c"))
        assertEquals("evil txt", glennTitle("evil\u202Etxt"))
        assertEquals("ab", glennTitle("a\u200Bb\u2066"))
        assertEquals("a b", glennTitle("a\uD83Db"))
        assertEquals("a", glennTitle("a\uDC00"))
        assertEquals("a", glennTitle("a\uDB40\uDC01"))
        assertNull(glennTitle("\u202E\u2028"))
        assertEquals("a 🦊", glennTitle("a 🦊"))
    }

    @Test fun titlesKeepJoinersTurnOnlyBidiControlsIntoSpacesAndDropOtherFormatCharacters() {
        val family = "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67"
        assertEquals(family, glennTitle(family))
        assertEquals("our $family trip", glennTitle("our $family trip"))
        assertEquals("a\u200Cb", glennTitle("a\u200Cb"))
        assertEquals("a b", glennTitle("a\u202Eb"))
        for (bidi in listOf('\u202A', '\u202D', '\u2066', '\u2069', '\u200E', '\u200F', '\u061C')) {
            assertEquals("a b", glennTitle("a${bidi}b"))
        }
        assertEquals("Silbentrennung", glennTitle("Silben\u00ADtrennung"))
        assertEquals("ab", glennTitle("a\uFEFF\u2060b"))
    }

    @Test fun cwdMustBeTheHomeOrBelow() {
        assertEquals("$H/a", glennCwd("$H/a/", H))
        assertEquals(H, glennCwd(H, H))
        assertNull(glennCwd("$H/a/../b", H))
        assertNull(glennCwd("$H/./a", H))
        assertNull(glennCwd("rel", H))
        assertNull(glennCwd("/sdcard/x", H))
        assertNull(glennCwd("${H}x", H))
        assertNull(glennCwd("$H/a\u0007", H))
        assertNull(glennCwd("$H//a", H))
        assertNull(glennCwd("$H/a//b", H))
        assertNull(glennCwd("", H))
        assertNull(glennCwd("~/x", H))
        assertEquals("$H/a", glennCwd("$H/a", "$H/"))
        assertEquals(H, glennCwd("$H/", "$H/"))
    }

    @Test fun everyRowWithAnIdOpensItsSession() {
        val open = GlennHandOver.Open(ID, "$H/alpha", "Alpha")
        assertEquals(open, glennRowHandOver(row(), H))
        assertEquals(open, glennRowHandOver(row(running = true), H))
        assertEquals(open, glennRowHandOver(row(running = true, waiting = true), H))
        assertEquals(open, glennRowHandOver(row(running = true, idle = true), H))
        assertEquals(open, glennRowHandOver(row(running = true, terminal = true), H))
        assertEquals(open, glennRowHandOver(row(last = 0), H))
        assertEquals(GlennHandOver.Open(ID, null, "Alpha"), glennRowHandOver(row(dir = "/sdcard/x"), H))
        assertEquals(GlennHandOver.Refused("session not found"), glennRowHandOver(row(id = "0000000b"), H))
        assertEquals(open, glennRowHandOver(row(kind = ClaudeKind.PROJECT), H))
        assertEquals(GlennHandOver.Refused("session not found"), glennRowHandOver(row(id = ""), H))
        assertEquals(GlennHandOver.Refused("session not found"), glennRowHandOver(row(id = "  "), H))
        assertEquals(
            GlennHandOver.Refused("session not found"),
            glennRowHandOver(row(id = "0000000b", kind = ClaudeKind.PROJECT), H),
        )
        assertEquals(GlennHandOver.Open(ID, "$H/alpha", null), glennRowHandOver(row(title = " \t "), H))
        assertEquals(open, glennRowHandOver(row(), "$H/"))
    }

    @Test fun aProjectWithoutASessionStartsANewOneBelowTheHome() {
        assertEquals(
            GlennHandOver.New("$H/empty", "empty", false),
            glennRowHandOver(row(id = "", dir = "$H/empty/", title = "", kind = ClaudeKind.PROJECT), H),
        )
        assertEquals(
            GlennHandOver.Refused("folder not in termux home"),
            glennRowHandOver(row(id = "", dir = H, title = "", kind = ClaudeKind.PROJECT), H),
        )
        assertEquals(
            GlennHandOver.Refused("folder not in termux home"),
            glennRowHandOver(row(id = "", dir = "/sdcard/x", title = "", kind = ClaudeKind.PROJECT), H),
        )
        // a home given with a trailing slash
        assertEquals(
            GlennHandOver.New("$H/empty", "empty", false),
            glennRowHandOver(row(id = "", dir = "$H/empty", title = "", kind = ClaudeKind.PROJECT), "$H/"),
        )
        assertEquals(
            GlennHandOver.Refused("folder not in termux home"),
            glennRowHandOver(row(id = "", dir = "$H/", title = "", kind = ClaudeKind.PROJECT), "$H/"),
        )
        assertEquals(GlennHandOver.New("$H/foo", "Foo", true), glennNewProject("Foo", "$H/"))
    }

    @Test fun aNewProjectIsCheckedAndCreatedByGlenn() {
        assertEquals(GlennHandOver.New("$H/mein-projekt", "Mein Projekt", true), glennNewProject("Mein Projekt", H))
        assertEquals("$H/ueber-groesse", (glennNewProject("Über Größe", H) as GlennHandOver.New).cwd)
        assertEquals(GlennHandOver.Refused("name needs letters or digits"), glennNewProject("!!!", H))
        assertEquals(GlennHandOver.Refused("name is too long"), glennNewProject("a".repeat(101), H))
    }

    @Test fun onlyASentNewProjectKeepsItsFolder() {
        val created = glennNewProject("Foo", H)
        assertEquals("$H/foo", glennFolderToKeep(created, null))
        for (line in listOf("glenn code not found", "glenn code too old", "glenn code did not open")) {
            assertNull(line, glennFolderToKeep(created, line))
        }
        val refused = glennNewProject("!!!", H)
        assertNull(glennFolderToKeep(refused, (refused as GlennHandOver.Refused).line))
        assertNull(glennFolderToKeep(refused, null))
        assertNull(glennFolderToKeep(GlennHandOver.New("$H/empty", "empty", false), null))
        assertNull(glennFolderToKeep(GlennHandOver.Open(ID, "$H/alpha", "Alpha"), null))
        // stored once: addClaudeFolder keeps no duplicate
        val once = RootdSettings(claudeFolders = emptyList()).addClaudeFolder("$H/foo")
        assertEquals(listOf("$H/foo"), once.addClaudeFolder(glennFolderToKeep(created, null)!!).claudeFolders)
    }

    @Test fun launchAsksOnlyWhatItMust() {
        var resolved = 0
        var started = 0
        fun reset() { resolved = 0; started = 0 }

        assertEquals(GlennLaunch.NOT_INSTALLED, glennLaunchResult(false, { resolved++; true }, { started++; true }))
        assertEquals(0, resolved); assertEquals(0, started)

        reset()
        assertEquals(GlennLaunch.TOO_OLD, glennLaunchResult(true, { resolved++; false }, { started++; true }))
        assertEquals(0, started)

        reset()
        assertEquals(GlennLaunch.FAILED, glennLaunchResult(true, { resolved++; true }, { started++; false }))
        assertEquals(1, started)

        reset()
        assertEquals(GlennLaunch.SENT, glennLaunchResult(true, { resolved++; true }, { started++; true }))
        assertEquals(1, started)
    }

    @Test fun aLookupThatFailsOtherwiseDidNotOpen() {
        var resolved = 0
        var started = 0
        assertEquals(GlennLaunch.FAILED, glennLaunchResult(GlennLookup.FAILED, { resolved++; true }, { started++; true }))
        assertEquals(0, resolved); assertEquals(0, started)
        assertEquals("glenn code did not open", glennLaunchLine(glennLaunchResult(GlennLookup.FAILED, { true }, { true })))
        assertEquals(GlennLaunch.NOT_INSTALLED, glennLaunchResult(GlennLookup.MISSING, { resolved++; true }, { started++; true }))
        assertEquals(0, resolved); assertEquals(0, started)
        assertEquals(GlennLaunch.TOO_OLD, glennLaunchResult(GlennLookup.FOUND, { false }, { started++; true }))
        assertEquals(0, started)
        assertEquals(GlennLaunch.SENT, glennLaunchResult(GlennLookup.FOUND, { true }, { started++; true }))
        assertEquals(1, started)
    }

    @Test fun launchLines() {
        assertNull(glennLaunchLine(GlennLaunch.SENT))
        assertEquals("glenn code not found", glennLaunchLine(GlennLaunch.NOT_INSTALLED))
        assertEquals("glenn code too old", glennLaunchLine(GlennLaunch.TOO_OLD))
        assertEquals("glenn code did not open", glennLaunchLine(GlennLaunch.FAILED))
    }

    @Test fun theTileCountsOnlyWaitingSessions() {
        assertEquals("running", claudeTileText(2, null, true, 0))
        assertEquals("1 waiting", claudeTileText(2, null, true, 1))
        assertEquals("idle", claudeTileText(0, null, true, 0))
        assertEquals("setup", claudeTileText(2, ClaudeProblem.FAILED, true, 1))
        assertEquals("?", claudeTileText(2, null, false, 1))

        val working = row(id = "a", running = true)
        val idle = row(id = "b", running = true, idle = true)
        val waiting = row(id = "c", running = true, waiting = true)
        assertEquals("1 waiting", claudeTileValue(listOf(working, idle, waiting), fresh = true, problem = null, agentsKnown = true))
        assertEquals("running", claudeTileValue(listOf(working, idle), fresh = true, problem = null, agentsKnown = true))
        assertEquals("idle", claudeTileValue(listOf(working, idle), fresh = false, problem = null, agentsKnown = true))
    }

    // Review Focus 4: RootD 0.7.0 with the 0.6.0 script (no status file read) hands over every row of its list.
    private val oldScriptList = """
{"v":1,"agents":true,"items":[{"key":"s:00000001-aaaa-0000-0000-000000000001","kind":"session","id":"00000001-aaaa-0000-0000-000000000001","title":"Alpha fallback","dir":"@H/alpha","last":1700000000,"running":false,"wait":false,"bg":false,"idle":false,"term":false,"alias":"Title From App"},{"key":"s:00000002-aaaa-0000-0000-000000000002","kind":"session","id":"00000002-aaaa-0000-0000-000000000002","title":"Say \"hi\" \\ back $(touch pwned) `id` 🦊 xxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxxx","dir":"@H","last":0,"running":false,"wait":false,"bg":false,"idle":false,"term":false},{"key":"s:0000000b-aaaa-0000-0000-00000000000b","kind":"session","id":"0000000b-aaaa-0000-0000-00000000000b","title":"a|b","dir":"@H/alpha","last":1700000600,"running":true,"wait":true,"bg":false,"idle":false,"term":true},{"key":"s:00000008-aaaa-0000-0000-000000000008","kind":"session","id":"00000008-aaaa-0000-0000-000000000008","title":"Beta","dir":"@H/beta","last":1700000500,"running":false,"wait":false,"bg":false,"idle":false,"term":false},{"key":"s:1000000c-bbbb-0000-0000-00000000001c","kind":"session","id":"1000000c-bbbb-0000-0000-00000000001c","title":"Own Title C","dir":"@H/alpha","last":1700000600,"running":false,"wait":false,"bg":false,"idle":false,"term":false},{"key":"s:1000000d-bbbb-0000-0000-00000000001d","kind":"session","id":"1000000d-bbbb-0000-0000-00000000001d","title":"Live D","dir":"@H/alpha","last":1700000600,"running":true,"wait":false,"bg":true,"idle":false,"term":false,"alias":"Own Title D"},{"key":"s:00000003-aaaa-0000-0000-000000000003","kind":"session","id":"00000003-aaaa-0000-0000-000000000003","title":"Comma, name","dir":"@H/named","last":1700000300,"running":true,"wait":true,"bg":true,"idle":false,"term":false,"alias":"Live Name"},{"key":"p:@H/proj","kind":"project","id":"00000004-aaaa-0000-0000-000000000004","title":"proj","dir":"@H/proj","last":1700000200,"running":true,"wait":false,"bg":false,"idle":true,"term":true},{"key":"p:@H/empty","kind":"project","id":"","title":"empty","dir":"@H/empty","last":0,"running":false,"wait":false,"bg":false,"idle":false,"term":false}]}
""".trim()

    @Test fun oldScriptListHandsOver() {
        val doc = decodeClaudeList(oldScriptList.replace("@H", H))!!
        assertEquals(9, doc.entries.size)
        for (entry in doc.entries.filter { it.id.isNotEmpty() }) {
            val handOver = glennRowHandOver(entry, H)
            assertTrue(entry.key, handOver is GlennHandOver.Open)
            assertEquals(entry.key, entry.id, (handOver as GlennHandOver.Open).sessionId)
        }
        // the never-saved session and the one open in a Termux terminal open like any other
        val unsaved = doc.entries.single { it.id == "00000002-aaaa-0000-0000-000000000002" }
        assertEquals(0L, unsaved.lastUsed)
        assertTrue(glennRowHandOver(unsaved, H) is GlennHandOver.Open)
        val terminal = doc.entries.single { it.id == "0000000b-aaaa-0000-0000-00000000000b" }
        assertTrue(terminal.terminal)
        assertTrue(glennRowHandOver(terminal, H) is GlennHandOver.Open)
        val empty = doc.entries.single { it.key == "p:$H/empty" }
        assertEquals(GlennHandOver.New("$H/empty", "empty", false), glennRowHandOver(empty, H))
        assertTrue(doc.entries.none { glennRowHandOver(it, H) is GlennHandOver.Refused })
    }

    // The name check of `[+ new project]` (moved from ClaudeFormTest with the create path): the script's slug rule.
    @Test fun slugFollowsTheScript() {
        assertEquals("test-x-y", claudeSlug("Test \"x\" | y"))
        assertEquals("my-project", claudeSlug("  My  Project! "))
        assertEquals("aerger-ueber-oel-strasse", claudeSlug("Ärger über Öl Straße"))
        assertEquals("a-b", claudeSlug("a,b"))
        assertEquals("caf", claudeSlug("café"))
        assertEquals("", claudeSlug(""))
        assertEquals("", claudeSlug("///"))
        assertEquals("", claudeSlug(".."))
        assertEquals("", claudeSlug("|,| \t"))
        assertEquals("", claudeSlug("é😀"))
    }

    @Test fun aNameIsValidOnlyWithLettersOrDigitsTheScriptKeeps() {
        assertEquals("name needs letters or digits", claudeNameProblem(""))
        assertEquals("name needs letters or digits", claudeNameProblem("///"))
        assertEquals("name needs letters or digits", claudeNameProblem(".."))
        assertEquals("name needs letters or digits", claudeNameProblem("   "))
        assertEquals("name needs letters or digits", claudeNameProblem("é"))
        assertEquals("name needs letters or digits", claudeNameProblem("!!!"))
        assertNull(claudeNameProblem("Test \"x\" | y"))
        assertNull(claudeNameProblem("7"))
        assertNull(claudeNameProblem("ß"))
        assertFalse(claudeNameValid(""))
        assertTrue(claudeNameValid("7"))
    }
}
