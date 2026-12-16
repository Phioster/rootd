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

    @Test fun cwdMustBeTheHomeOrBelow() {
        assertEquals("$H/a", glennCwd("$H/a/", H))
        assertEquals(H, glennCwd(H, H))
        assertNull(glennCwd("$H/a/../b", H))
        assertNull(glennCwd("$H/./a", H))
        assertNull(glennCwd("rel", H))
        assertNull(glennCwd("/sdcard/x", H))
        assertNull(glennCwd("${H}x", H))
        assertNull(glennCwd("$H/a\u0007", H))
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
    }

    @Test fun aNewProjectIsCheckedAndCreatedByGlenn() {
        assertEquals(GlennHandOver.New("$H/mein-projekt", "Mein Projekt", true), glennNewProject("Mein Projekt", H))
        assertEquals("$H/ueber-groesse", (glennNewProject("Über Größe", H) as GlennHandOver.New).cwd)
        assertEquals(GlennHandOver.Refused("name needs letters or digits"), glennNewProject("!!!", H))
        assertEquals(GlennHandOver.Refused("name is too long"), glennNewProject("a".repeat(101), H))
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

    @Test fun launchLines() {
        assertNull(glennLaunchLine(GlennLaunch.SENT))
        assertEquals("glenn code not found", glennLaunchLine(GlennLaunch.NOT_INSTALLED))
        assertEquals("glenn code too old", glennLaunchLine(GlennLaunch.TOO_OLD))
        assertEquals("glenn code did not open", glennLaunchLine(GlennLaunch.FAILED))
    }

    @Test fun theTileCountsOnlyWaitingSessions() {
        assertEquals("run", claudeTileText(2, null, true, 0))
        assertEquals("1 wait", claudeTileText(2, null, true, 1))
        assertEquals("idle", claudeTileText(0, null, true, 0))
        assertEquals("setup", claudeTileText(2, ClaudeProblem.FAILED, true, 1))
        assertEquals("?", claudeTileText(2, null, false, 1))

        val working = row(id = "a", running = true)
        val idle = row(id = "b", running = true, idle = true)
        val waiting = row(id = "c", running = true, waiting = true)
        assertEquals("1 wait", claudeTileValue(listOf(working, idle, waiting), fresh = true, problem = null, agentsKnown = true))
        assertEquals("run", claudeTileValue(listOf(working, idle), fresh = true, problem = null, agentsKnown = true))
        assertEquals("idle", claudeTileValue(listOf(working, idle), fresh = false, problem = null, agentsKnown = true))
    }
}
