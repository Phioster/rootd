package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 0.4.1 `[+ folder]`: the answer of `rootd-claude folders` and what the settings offer from it. */
class ClaudeFoldersTest {
    private val home = "/data/data/com.termux/files/home"
    private fun ok(stdout: String?, exit: Int? = 0) = TermuxOutcome(exit, null, null, stdout, false)

    @Test fun goodAnswer() {
        assertEquals(listOf("alpha", "Beta"), decodeClaudeFolders("""{"ok":true,"folders":["alpha","Beta"]}"""))
    }

    @Test fun emptyAnswer() {
        assertEquals(emptyList<String>(), decodeClaudeFolders("""{"ok":true,"folders":[]}"""))
    }

    @Test fun malformedAnswers() {
        for (t in listOf(null, "", "  ", "x", "[]", "{}", """{"ok":false,"error":"usage"}""", """{"ok":true}""",
            """{"ok":true,"folders":"a"}""", """{"ok":"true","folders":[]}""", """{"ok":true,"folders":[""")) {
            assertNull(t, decodeClaudeFolders(t))
        }
    }

    @Test fun badNamesDropped() {
        val text = """{"ok":true,"folders":["ok",1,null,"",".hidden","a/b","..",".","x|y","tab\tname","nl\nname",
            "${"l".repeat(201)}","${"m".repeat(200)}",{"a":1},"  "]}"""
        assertEquals(listOf("ok", "m".repeat(200)), decodeClaudeFolders(text))
    }

    @Test fun hostileSizeBounded() {
        val names = (1..2_000).joinToString(",") { "\"f$it\"" }
        assertEquals(500, decodeClaudeFolders("""{"ok":true,"folders":[$names]}""")!!.size)
        assertEquals(listOf("a"), decodeClaudeFolders("{\"ok\":true,\"folders\":[\"a\",\"" + "x".repeat(300_000) + "\"]}"))
        assertNull(decodeClaudeFolders("{\"ok\":true,\"folders\":[\"" + "x".repeat(CLAUDE_FOLDERS_MAX_TEXT) + "\"]}"))
    }

    @Test fun offerSortedCaseInsensitivelyWithoutAddedOnes() {
        val offer = claudeFolderOffer(
            listOf("zeta", "Alpha", "beta", "sanctumd", "beta", "Gamma"),
            home,
            listOf("$home/sanctumd", "$home/Gamma/", "/elsewhere/zeta"),
        )
        assertEquals(listOf("Alpha", "beta", "zeta"), offer.map { it.name })
        assertEquals(listOf("$home/Alpha", "$home/beta", "$home/zeta"), offer.map { it.dir })
    }

    @Test fun addingAnOfferedFolderUsesTheExistingRule() {
        val offer = claudeFolderOffer(listOf("neu"), home, emptyList()).single()
        val s = RootdSettings(claudeFolders = emptyList()).addClaudeFolder(offer.dir)
        assertEquals(listOf("$home/neu"), s.claudeFolders)
        assertEquals(s, s.addClaudeFolder(offer.dir))
    }

    @Test fun answerStates() {
        assertEquals(ClaudeFolderAnswer.Names(listOf("a")), claudeFolderAnswer(true, true, ok("""{"ok":true,"folders":["a"]}""")))
        assertEquals(ClaudeFolderAnswer.Failed(ClaudeProblem.TERMUX_MISSING), claudeFolderAnswer(false, true, null))
        assertEquals(ClaudeFolderAnswer.Failed(ClaudeProblem.PERMISSION), claudeFolderAnswer(true, false, null))
        // An installed script older than the app answers `usage`: the hint to run install.sh, not an empty list.
        assertEquals(
            ClaudeFolderAnswer.Failed(ClaudeProblem.SCRIPT_MISSING),
            claudeFolderAnswer(true, true, ok("""{"ok":false,"error":"usage"}""", exit = 1)),
        )
        assertEquals(ClaudeFolderAnswer.Failed(ClaudeProblem.SCRIPT_MISSING), claudeFolderAnswer(true, true, ok("", exit = 127)))
        assertEquals(
            ClaudeFolderAnswer.Failed(ClaudeProblem.TOOL_MISSING),
            claudeFolderAnswer(true, true, ok("""{"ok":false,"error":"jq missing"}""", exit = 1)),
        )
        assertEquals(
            ClaudeFolderAnswer.Failed(ClaudeProblem.NO_ANSWER),
            claudeFolderAnswer(true, true, TermuxOutcome(null, null, null, null, true)),
        )
        assertEquals(
            ClaudeFolderAnswer.Failed(ClaudeProblem.TERMUX_ASLEEP),
            claudeFolderAnswer(true, true, TermuxOutcome(null, 1, "app is in background", null, false)),
        )
        assertEquals(ClaudeFolderAnswer.Failed(ClaudeProblem.FAILED), claudeFolderAnswer(true, true, ok("garbage")))
        assertEquals(ClaudeFolderAnswer.Failed(ClaudeProblem.FAILED), claudeFolderAnswer(true, true, ok("""{"ok":true,"folders":[]}""", exit = 1)))
    }

    @Test fun lines() {
        assertEquals("loading…", claudeFolderLine(null))
        assertEquals("no more folders", claudeFolderLine(ClaudeFolderAnswer.Names(emptyList())))
        assertNull(claudeFolderLine(ClaudeFolderAnswer.Names(listOf("a"))))
        assertEquals(ClaudeProblem.SCRIPT_MISSING.line, claudeFolderLine(ClaudeFolderAnswer.Failed(ClaudeProblem.SCRIPT_MISSING)))
    }
}
