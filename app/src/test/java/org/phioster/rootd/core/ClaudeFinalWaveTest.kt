package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.3.0 final fix wave: I1 folders, I2 start timeout, I3 Termux asleep, I4 flock/terminal, small fixes. */
class ClaudeFinalWaveTest {
    private val home = "/data/data/com.termux/files/home"
    private val defaults = listOf("$home/sanctumd", "$home/glyphsmith", "$home/flaresmith")

    private fun out(exit: Int?, stdout: String?, errmsg: String? = null, err: Int? = null) =
        TermuxOutcome(exitCode = exit, err = err, errmsg = errmsg, stdout = stdout, timedOut = false)

    // --- I1: folders are their own setting; pins only order ---
    @Test fun foldersDefaultToTheThree() {
        assertEquals(defaults, RootdSettings().claudeFolders)
        assertEquals(defaults, decodeSettings(null).claudeFolders)
        assertEquals(defaults, decodeSettings("{}").claudeFolders)
    }

    @Test fun migrationAddsEveryPinnedFolder() {
        val s = decodeSettings("""{"claudePins":["p:/x/y","s:1","p:$home/sanctumd","p:/x/y/"]}""")
        assertEquals(defaults + listOf("/x/y", "/x/y/"), s.claudeFolders)
        // the pins themselves are untouched
        assertEquals(listOf("p:/x/y", "s:1", "p:$home/sanctumd", "p:/x/y/"), s.claudePins)
    }

    @Test fun storedFoldersAreDecodedTolerantly() {
        assertEquals(listOf("/a", "/b"), decodeSettings("""{"claudeFolders":["/a",3,"/a","relative","","/b"]}""").claudeFolders)
        assertEquals(emptyList<String>(), decodeSettings("""{"claudeFolders":[],"claudePins":["p:/x"]}""").claudeFolders)
        // not an array: as if missing (defaults plus the pinned folders)
        assertEquals(defaults + "/x", decodeSettings("""{"claudeFolders":"oops","claudePins":["p:/x"]}""").claudeFolders)
    }

    @Test fun foldersRoundTrip() {
        val s = RootdSettings(claudeFolders = listOf("/a", "/b c"), claudePins = listOf("p:/a"))
        assertEquals(s, decodeSettings(encodeSettings(s)))
        val none = RootdSettings(claudeFolders = emptyList())
        assertEquals(emptyList<String>(), decodeSettings(encodeSettings(none)).claudeFolders)
    }

    @Test fun unpinningKeepsTheFolder() {
        val s = RootdSettings(claudeFolders = listOf("/a"), claudePins = listOf("p:/a"))
        val unpinned = s.toggleClaudePin("p:/a")
        assertEquals(emptyList<String>(), unpinned.claudePins)
        assertEquals(listOf("/a"), unpinned.claudeFolders)
        assertEquals(listOf("/a"), unpinned.claudeListArgs())
        // and it can be pinned again
        assertEquals(listOf("p:/a"), unpinned.toggleClaudePin("p:/a").claudePins)
    }

    @Test fun listArgumentsAreTheFoldersNotThePins() {
        val s = RootdSettings(claudeFolders = listOf("/a", "/b"), claudePins = listOf("p:/c", "s:1"))
        assertEquals(listOf("/a", "/b"), s.claudeListArgs())
    }

    @Test fun removingAFolderDropsItAndItsPin() {
        val s = RootdSettings(claudeFolders = listOf("/a", "/b"), claudePins = listOf("s:1", "p:/a", "p:/b"))
        val r = s.removeClaudeFolder("/a")
        assertEquals(listOf("/b"), r.claudeFolders)
        assertEquals(listOf("s:1", "p:/b"), r.claudePins)
        assertEquals(r, r.removeClaudeFolder("/zzz"))
    }

    @Test fun aNewProjectsFolderIsAddedOnce() {
        val s = RootdSettings(claudeFolders = listOf("/a"))
        assertEquals(listOf("/a", "/n"), s.addClaudeFolder("/n").claudeFolders)
        assertEquals(listOf("/a"), s.addClaudeFolder("/a").claudeFolders)
        assertEquals(listOf("/a"), s.addClaudeFolder("").claudeFolders)
        assertEquals(listOf("/a"), s.addClaudeFolder("relative").claudeFolders)
    }

    @Test fun folderLabelShortensTheTermuxHome() {
        assertEquals("~/sanctumd", claudeFolderLabel("$home/sanctumd"))
        assertEquals("~", claudeFolderLabel(home))
        assertEquals("/sdcard/x", claudeFolderLabel("/sdcard/x"))
    }

    @Test fun newProjectAnswerCarriesItsFolder() {
        assertEquals("/h/p", claudeNewDir("""{"ok":true,"key":"s:1","dir":"/h/p"}"""))
        assertNull(claudeNewDir("""{"ok":true,"state":"started"}"""))
        assertNull(claudeNewDir("""{"ok":false,"error":"exists","dir":"/h/p"}"""))
        assertNull(claudeNewDir("nonsense"))
    }

    // --- I2: a start that takes longer ---
    @Test fun timedOutStartSaysStillStarting() {
        val none = ClaudeAck(false, null, null, null)
        assertEquals("still starting, check the list", claudeStartMessage(none, timedOut = true))
        assertEquals("claude not started", claudeStartMessage(none, timedOut = false))
        assertEquals("claude not started", claudeStartMessage(none))
        assertNull(claudeStartMessage(ClaudeAck(true, "starting", null, null), timedOut = false))
    }

    // --- I3: Termux not running ---
    @Test fun backgroundStartRefusalIsTermuxAsleep() {
        val msg = "IllegalStateException: Not allowed to start service Intent { act=com.termux.RUN_COMMAND }: app is in background uid UidRecord{}"
        assertEquals(ClaudeProblem.TERMUX_ASLEEP, claudeProblem(true, true, out(null, null, msg, err = -2)))
        assertEquals(
            ClaudeProblem.TERMUX_ASLEEP,
            claudeProblem(true, true, out(null, null, "BackgroundServiceStartNotAllowedException: x", err = -2)),
        )
        assertEquals(
            ClaudeProblem.TERMUX_ASLEEP,
            claudeProblem(true, true, out(null, null, "ForegroundServiceStartNotAllowedException", err = -2)),
        )
        assertTrue(isTermuxAsleep(msg))
        assertFalse(isTermuxAsleep("termux run command service not found"))
        assertFalse(isTermuxAsleep(null))
    }

    @Test fun termuxAsleepHasItsLineNoButtonAndSetupTile() {
        assertEquals("open termux once", ClaudeProblem.TERMUX_ASLEEP.line)
        assertNull(claudeFix(ClaudeProblem.TERMUX_ASLEEP))
        assertEquals("setup", claudeTileText(0, ClaudeProblem.TERMUX_ASLEEP))
        // the next good answer clears it
        assertNull(claudeProblem(true, true, out(0, """{"v":1,"items":[]}""")))
    }

    // --- I4: flock missing, terminal while starting ---
    @Test fun flockMissingIsAMissingTool() {
        val ack = """{"ok":false,"error":"flock missing"}"""
        assertEquals(ClaudeProblem.TOOL_MISSING, claudeProblem(true, true, out(1, ack)))
        assertEquals(ClaudeProblem.TOOL_MISSING.line, claudeStartMessage(decodeClaudeAck(ack)))
        assertEquals("claude, jq or flock missing in termux", ClaudeProblem.TOOL_MISSING.line)
    }

    @Test fun terminalIsRefusedWhileStarting() {
        assertEquals("still starting", claudeTerminalRefusal("s:1", setOf("s:1")))
        assertNull(claudeTerminalRefusal("s:1", setOf("s:2")))
        assertNull(claudeTerminalRefusal("s:1", emptySet()))
    }

    // --- small fixes ---
    @Test fun identicalConsecutiveNotesAreKeptOnce() {
        val one = listOf(ClaudeNote(1, "claude not started"))
        assertEquals(one, one.plusNote(ClaudeNote(2, "claude not started")))
        assertEquals(listOf("claude not started", "folder is gone"), one.plusNote(ClaudeNote(2, "folder is gone")).map { it.text })
        // not consecutive: kept
        val two = one.plusNote(ClaudeNote(2, "folder is gone"))
        assertEquals(3, two.plusNote(ClaudeNote(3, "claude not started")).size)
    }

    @Test fun openingThePanelRightAfterAListAsksNoSecond() {
        assertFalse(claudePanelOpenForces(nowMs = 10_000, inFlight = true, lastAnswerMs = null))
        assertFalse(claudePanelOpenForces(nowMs = 10_000, inFlight = false, lastAnswerMs = 7_001))
        assertTrue(claudePanelOpenForces(nowMs = 10_000, inFlight = false, lastAnswerMs = 7_000))
        assertTrue(claudePanelOpenForces(nowMs = 10_000, inFlight = false, lastAnswerMs = null))
    }
}
