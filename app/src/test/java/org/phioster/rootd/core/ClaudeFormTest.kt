package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 5: ALL and NEW modes of the claude panel, and the settings section `claude`. */
class ClaudeFormTest {
    private fun e(key: String, title: String = key, dir: String = "/h/$key", last: Long = 100, running: Boolean = false) =
        ClaudeEntry(key, ClaudeKind.PROJECT, key, title, dir, last, running)

    private fun ack(ok: Boolean, error: String? = null) = ClaudeAck(ok, null, if (ok) "s:1" else null, error)

    // name check: the script's slug rule (termux/rootd-claude, cmd_new)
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
        assertFalse(claudeNameValid(""))
        assertFalse(claudeNameValid("///"))
        assertFalse(claudeNameValid(".."))
        assertFalse(claudeNameValid("   "))
        assertFalse(claudeNameValid("é"))
        assertTrue(claudeNameValid("Test \"x\" | y"))
        assertTrue(claudeNameValid("7"))
        assertTrue(claudeNameValid("ß"))
    }

    // [create]
    @Test fun createRunsOnlyForAValidNameAndOnlyOnce() {
        assertEquals(ClaudeCreatePress.BAD_NAME, claudeCreatePress("", creating = false))
        assertEquals(ClaudeCreatePress.BAD_NAME, claudeCreatePress("///", creating = false))
        assertEquals(ClaudeCreatePress.RUN, claudeCreatePress("Test \"x\" | y", creating = false))
        assertEquals(ClaudeCreatePress.IGNORE, claudeCreatePress("Test", creating = true))
        assertEquals(ClaudeCreatePress.IGNORE, claudeCreatePress("", creating = true))
    }

    @Test fun whatTheFormDoesWithEachAnswer() {
        assertEquals(ClaudeNewStep.OPEN_AND_CLOSE, claudeNewStep(ack(true), timedOut = false))
        assertEquals(ClaudeNewStep.EXISTS, claudeNewStep(ack(false, "exists"), timedOut = false))
        assertEquals(ClaudeNewStep.BAD_NAME, claudeNewStep(ack(false, "name"), timedOut = false))
        assertEquals(ClaudeNewStep.BACK_TO_LIST, claudeNewStep(ack(false), timedOut = true))
        assertEquals(ClaudeNewStep.STAY, claudeNewStep(ack(false, "noid"), timedOut = false))
        assertEquals(ClaudeNewStep.STAY, claudeNewStep(ack(false, "start"), timedOut = false))
        assertEquals(ClaudeNewStep.STAY, claudeNewStep(ack(false), timedOut = false))
    }

    @Test fun onlyAnswersTheFormDoesNotShowGoToThePromptPanel() {
        assertNull(claudeNewPromptMessage(ack(true), timedOut = false))
        assertNull(claudeNewPromptMessage(ack(false, "exists"), timedOut = false))
        assertNull(claudeNewPromptMessage(ack(false, "name"), timedOut = false))
        assertEquals("still creating, check the list", claudeNewPromptMessage(ack(false), timedOut = true))
        assertEquals("started, but not listed yet", claudeNewPromptMessage(ack(false, "noid"), timedOut = false))
        assertEquals("project not created", claudeNewPromptMessage(ack(false, "mkdir"), timedOut = false))
    }

    @Test fun theFormsOwnLinesUseTheRepositoryTexts() {
        assertEquals("a folder with that name exists", claudeNewMessage(ack(false, "exists")))
        assertEquals("name needs letters or digits", claudeNewMessage(ack(false, "name")))
    }

    // Back and the header
    @Test fun backGoesToTheListFirstThenCloses() {
        assertNull(claudeBackTarget(ClaudePanelMode.LIST))
        assertEquals(ClaudePanelMode.LIST, claudeBackTarget(ClaudePanelMode.ALL))
        assertEquals(ClaudePanelMode.LIST, claudeBackTarget(ClaudePanelMode.NEW))
    }

    @Test fun headerSaysBackOutsideTheList() {
        assertEquals("close", claudeHeaderAction(ClaudePanelMode.LIST))
        assertEquals("back", claudeHeaderAction(ClaudePanelMode.ALL))
        assertEquals("back", claudeHeaderAction(ClaudePanelMode.NEW))
    }

    // ALL mode
    @Test fun allListIsTheWholeOrderedListFiltered() {
        val entries = (1..9).map { e("p:$it", title = "proj$it", last = it.toLong()) } +
            e("p:r", title = "runner", last = 1, running = true) + e("p:x", title = "", dir = "/h/glyphsmith", last = 0)
        val all = claudeAllList(entries, pins = listOf("p:2"), query = "")
        assertEquals(entries.size, all.size)
        assertEquals(listOf("p:r", "p:2", "p:9"), all.take(3).map { it.key })
        assertEquals(listOf("p:2", "p:9", "p:8"), claudeAllList(entries, listOf("p:2"), "PROJ").take(3).map { it.key })
        assertEquals(listOf("p:x"), claudeAllList(entries, emptyList(), "glyph").map { it.key })
        assertEquals(emptyList<ClaudeEntry>(), claudeAllList(entries, emptyList(), "zzz"))
    }

    // settings section
    @Test fun pinRowsNameEachPinInPinOrder() {
        val entries = listOf(
            e("p:/h/sanctumd", title = "Sanctum", dir = "/h/sanctumd"),
            e("s:abc", title = "", dir = "/h/idea"),
        )
        val rows = claudePinRows(listOf("s:abc", "p:/h/sanctumd", "p:/h/glyphsmith/", "s:gone-id"), entries)
        assertEquals(listOf("s:abc", "p:/h/sanctumd", "p:/h/glyphsmith/", "s:gone-id"), rows.map { it.key })
        assertEquals(listOf("idea", "Sanctum", "glyphsmith", "gone-id"), rows.map { it.label })
        assertEquals(emptyList<ClaudePinRow>(), claudePinRows(emptyList(), entries))
    }

    @Test fun termuxLine() {
        assertEquals("ready", claudeTermuxLine(problem = null, loading = false))
        assertEquals("checking…", claudeTermuxLine(problem = null, loading = true))
        assertEquals("checking…", claudeTermuxLine(problem = ClaudeProblem.NO_ANSWER, loading = true))
        assertEquals("termux permission missing", claudeTermuxLine(ClaudeProblem.PERMISSION, loading = false))
    }
}
