package org.phioster.rootd.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ClaudeGateTest {
    // refresh throttle
    @Test fun firstRefreshRuns() =
        assertEquals(RefreshDecision.RUN, claudeRefreshDecision(nowMs = 1_000, lastRunMs = null, force = false, inFlight = false))

    @Test fun refreshWithin15sIsSkipped() =
        assertEquals(RefreshDecision.SKIP, claudeRefreshDecision(nowMs = 14_999, lastRunMs = 0, force = false, inFlight = false))

    @Test fun refreshAfter15sRuns() =
        assertEquals(RefreshDecision.RUN, claudeRefreshDecision(nowMs = 15_000, lastRunMs = 0, force = false, inFlight = false))

    @Test fun forcedRefreshRunsWithin15s() =
        assertEquals(RefreshDecision.RUN, claudeRefreshDecision(nowMs = 1, lastRunMs = 0, force = true, inFlight = false))

    @Test fun refreshWhileOneRunsIsSkipped() =
        assertEquals(RefreshDecision.SKIP, claudeRefreshDecision(nowMs = 60_000, lastRunMs = 0, force = false, inFlight = true))

    @Test fun forcedRefreshWhileOneRunsIsQueued() =
        assertEquals(RefreshDecision.QUEUE, claudeRefreshDecision(nowMs = 1, lastRunMs = 0, force = true, inFlight = true))

    // a hand-over to Glenn Code makes the next unforced refresh due at once (I2)
    @Test fun afterAHandOverTheNextUnforcedRefreshRunsWithin15s() =
        assertEquals(
            RefreshDecision.RUN,
            claudeRefreshDecision(nowMs = 1_000, lastRunMs = 0, force = false, inFlight = false, handedOver = true),
        )

    @Test fun withoutAHandOverThe15sRuleIsUnchanged() {
        assertEquals(
            RefreshDecision.SKIP,
            claudeRefreshDecision(nowMs = 14_999, lastRunMs = 0, force = false, inFlight = false, handedOver = false),
        )
        assertEquals(
            RefreshDecision.RUN,
            claudeRefreshDecision(nowMs = 15_000, lastRunMs = 0, force = false, inFlight = false, handedOver = false),
        )
    }

    @Test fun aHandOverDuringARunStillSkipsUnforcedRefreshesUntilItEnds() =
        assertEquals(
            RefreshDecision.SKIP,
            claudeRefreshDecision(nowMs = 1_000, lastRunMs = 0, force = false, inFlight = true, handedOver = true),
        )

    // result table
    @Test fun completeDeliversOnceToTheRegisteredCallback() {
        val t = ResultTable<String>()
        val got = mutableListOf<String>()
        val id = t.add { got += it }
        assertTrue(t.complete(id, "x"))
        assertFalse(t.complete(id, "y"))
        assertEquals(listOf("x"), got)
    }

    @Test fun unknownIdIsIgnored() {
        val t = ResultTable<String>()
        assertFalse(t.complete(42, "x"))
    }

    @Test fun removedIdIsIgnored() {
        val t = ResultTable<String>()
        val got = mutableListOf<String>()
        val id = t.add { got += it }
        t.remove(id)
        assertFalse(t.complete(id, "late"))
        assertTrue(got.isEmpty())
    }

    @Test fun idsAreDistinct() {
        val t = ResultTable<String>()
        val a = t.add { }
        val b = t.add { }
        assertNotEquals(a, b)
    }

    // result uri
    @Test fun resultUriRoundTrips() =
        assertEquals(7, termuxResultId(termuxResultUri("abc", 7), "abc"))

    @Test fun resultUriOfAnotherProcessIsIgnored() =
        assertNull(termuxResultId(termuxResultUri("old", 7), "abc"))

    @Test fun brokenResultUrisAreIgnored() {
        assertNull(termuxResultId(null, "abc"))
        assertNull(termuxResultId("", "abc"))
        assertNull(termuxResultId("rootd://termux-result/abc/x", "abc"))
        assertNull(termuxResultId("rootd://other/abc/7", "abc"))
        assertNull(termuxResultId("rootd://termux-result/abc/7/8", "abc"))
    }
}
