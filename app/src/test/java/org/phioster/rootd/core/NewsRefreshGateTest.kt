package org.phioster.rootd.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The refresh gate of the news repository: one run at a time, a request during a run queued once. */
class NewsRefreshGateTest {
    @Test fun oneRunAtATime() {
        val g = NewsRefreshGate()
        assertTrue(g.tryStart())
        assertTrue(g.running)
        assertFalse(g.tryStart())
        assertFalse(g.finish())
        assertFalse(g.running)
        assertTrue(g.tryStart())
    }

    @Test fun aRequestDuringARunStartsOnceAfterIt() {
        val g = NewsRefreshGate()
        g.tryStart()
        g.queue()
        assertTrue(g.finish())
        assertFalse(g.finish()) // asked once only
    }

    @Test fun startingTakesTheQueuedRequestAlong() {
        val g = NewsRefreshGate()
        g.queue()
        assertTrue(g.tryStart())
        assertFalse(g.finish())
    }

    @Test fun droppingTheQueueForgetsTheRequest() {
        val g = NewsRefreshGate()
        g.tryStart()
        g.queue()
        g.dropQueued()
        assertFalse(g.finish())
    }

    @Test fun aRunCancelledBeforeItStartedStillOpensTheGate() {
        // The repository calls finish() from the job's completion, which also runs for a job that never ran.
        val g = NewsRefreshGate()
        assertTrue(g.tryStart())
        g.finish()
        assertTrue(g.tryStart())
    }
}
