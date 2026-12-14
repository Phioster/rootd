package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Task 5, fix round 1: form gone, settings line, noid, grant, long names, live titles and `wait`. */
class ClaudeFixRound1Test {
    private fun ack(ok: Boolean, error: String? = null) = ClaudeAck(ok, null, if (ok) "s:1" else null, error)
    private fun e(key: String, last: Long = 100, running: Boolean = false, waiting: Boolean = false) =
        ClaudeEntry(key, ClaudeKind.PROJECT, key, key, "/h/$key", last, running, waiting)

    // 1. the form is gone when the answer comes: every outcome goes to the prompt panel
    @Test fun withoutAFormEveryAnswerIsReported() {
        assertEquals("project created", claudeNewFormlessMessage(ack(true), timedOut = false))
        assertEquals("a folder with that name exists", claudeNewFormlessMessage(ack(false, "exists"), timedOut = false))
        assertEquals("name needs letters or digits", claudeNewFormlessMessage(ack(false, "name"), timedOut = false))
        assertEquals("started, but not listed yet", claudeNewFormlessMessage(ack(false, "noid"), timedOut = false))
        assertEquals("still creating, check the list", claudeNewFormlessMessage(ack(false), timedOut = true))
        assertEquals("project not created", claudeNewFormlessMessage(ack(false, "start"), timedOut = false))
        assertEquals("project not created", claudeNewFormlessMessage(ack(false), timedOut = false))
    }

    // 2. settings line
    @Test fun termuxLineIsReadyOnlyAfterAFreshList() {
        assertEquals("ready", claudeTermuxLine(problem = null, loading = false, fresh = true))
        assertEquals("not checked", claudeTermuxLine(problem = null, loading = false, fresh = false))
        assertEquals("termux permission missing", claudeTermuxLine(ClaudeProblem.PERMISSION, loading = false, fresh = false))
        assertEquals("termux did not answer", claudeTermuxLine(ClaudeProblem.NO_ANSWER, loading = false, fresh = true))
        assertEquals("checking…", claudeTermuxLine(problem = null, loading = true, fresh = false))
    }

    // 3. noid: back to the list with its message
    @Test fun noidGoesBackToTheListWithItsMessage() {
        assertEquals(ClaudeNewStep.BACK_TO_LIST, claudeNewStep(ack(false, "noid"), timedOut = false))
        assertEquals("started, but not listed yet", claudeNewPromptMessage(ack(false, "noid"), timedOut = false))
    }

    // 4. [grant]
    @Test fun grantAsksUnlessAndroidWillNotShowTheDialog() {
        assertEquals(ClaudeGrant.ASK, claudeGrantStart(deniedBefore = false, rationale = false))
        assertEquals(ClaudeGrant.ASK, claudeGrantStart(deniedBefore = true, rationale = true))
        assertEquals(ClaudeGrant.OPEN_SETTINGS, claudeGrantStart(deniedBefore = true, rationale = false))
    }

    // 6. long names
    @Test fun aNameWhoseFolderNameIsLongerThan100BytesIsTooLong() {
        assertNull(claudeNameProblem("a".repeat(100)))
        assertEquals("name is too long", claudeNameProblem("a".repeat(101)))
        assertNull(claudeNameProblem("ä".repeat(50))) // ae × 50 = 100
        assertEquals("name is too long", claudeNameProblem("ä".repeat(51)))
        assertNull(claudeNameProblem("x" + "!".repeat(500))) // symbols collapse
        assertEquals("name needs letters or digits", claudeNameProblem("///"))
        assertEquals("name needs letters or digits", claudeNameProblem(""))
        assertFalse(claudeNameValid("a".repeat(101)))
        assertEquals(ClaudeCreatePress.BAD_NAME, claudeCreatePress("a".repeat(101), creating = false))
    }

    // 8. waiting
    @Test fun decodesWaitAndMissingWaitIsFalse() {
        val doc = decodeClaudeList(
            """{"v":1,"agents":true,"items":[
              {"key":"s:a","kind":"session","id":"a","title":"t","dir":"/h","last":1,"running":true,"wait":true},
              {"key":"s:b","kind":"session","id":"b","title":"t","dir":"/h","last":1,"running":true},
              {"key":"s:c","kind":"session","id":"c","title":"t","dir":"/h","last":1,"running":true,"wait":"yes"}]}""",
        )!!
        assertEquals(listOf(true, false, false), doc.entries.map { it.waiting })
    }

    @Test fun cachedListsNeverClaimWaiting() {
        assertEquals(listOf(false), listOf(e("a", running = true, waiting = true)).asCached().map { it.waiting })
    }

    @Test fun waitingTag() {
        assertEquals("waiting", claudeTag(e("a", running = true, waiting = true), listOf("a"), 200))
        assertEquals("running", claudeTag(e("a", running = true), emptyList(), 200))
        assertEquals("starting", claudeRowTag(e("a", running = true, waiting = true), emptyList(), setOf("a"), 200))
    }

    @Test fun waitingFirstThenRunningThenPinnedThenTheRest() {
        val all = listOf(
            e("old", last = 1), e("pin", last = 2), e("run", last = 50, running = true),
            e("wait", last = 3, running = true, waiting = true), e("new", last = 40),
        )
        assertEquals(listOf("wait", "run", "pin", "new", "old"), orderClaude(all, listOf("pin")).map { it.key })
    }

    @Test fun tileSaysWhatWaitsFirst() {
        assertEquals("1 wait", claudeTileText(3, null, waitingCount = 1))
        assertEquals("2 wait", claudeTileText(2, null, waitingCount = 2))
        assertEquals("3 run", claudeTileText(3, null, waitingCount = 0))
        assertEquals("setup", claudeTileText(3, ClaudeProblem.FAILED, waitingCount = 1))
        assertEquals("?", claudeTileText(0, null, agentsKnown = false, waitingCount = 1))
        val entries = listOf(e("a", running = true, waiting = true), e("b", running = true), e("c", running = true))
        assertEquals("1 wait", claudeTileValue(entries, fresh = true, problem = null, agentsKnown = true))
        assertEquals("idle", claudeTileValue(entries, fresh = false, problem = null, agentsKnown = true))
    }

    @Test fun aTapOnAWaitingRowOnlyOpensTheApp() {
        assertEquals(ClaudeTap.OPEN_ONLY, claudeRowTap(e("a", running = true, waiting = true), emptySet(), null))
        assertEquals(ClaudeTap.OPEN_ONLY, claudeRowTap(e("a", waiting = true), emptySet(), null))
    }

    // 9. allow-external-apps
    @Test fun externalAppsLineSaysToReloadInTermux() {
        assertEquals("termux: open termux, run termux-reload-settings", ClaudeProblem.EXTERNAL_APPS.line)
    }
}
