package org.phioster.rootd.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 0.4.1: the feeds refresh once when the safe-start pause is lifted while the news page is shown. */
class NewsPauseLiftTest {
    @Test fun liftWhileVisibleAsksOnce() {
        val l = NewsPauseLift()
        assertFalse(l.update(visible = true, paused = true))
        assertTrue(l.update(visible = true, paused = false))
        assertFalse(l.update(visible = true, paused = false))
        assertFalse(l.update(visible = true, paused = false))
    }

    @Test fun neverPausedAsksNothing() {
        val l = NewsPauseLift()
        assertFalse(l.update(visible = true, paused = false))
        assertFalse(l.update(visible = false, paused = false))
        assertFalse(l.update(visible = true, paused = false))
    }

    @Test fun liftWhileHiddenAsksNothing() {
        // The next page show (pageShown) does the refresh then; nothing extra.
        val l = NewsPauseLift()
        assertFalse(l.update(visible = true, paused = true))
        assertFalse(l.update(visible = false, paused = true))
        assertFalse(l.update(visible = false, paused = false))
        assertFalse(l.update(visible = true, paused = false))
    }

    @Test fun liftAtTheShowItselfAsksNothingExtra() {
        // The show lifted the pause itself (newsPausedNow) and its pageShown already asks: no second ask.
        val l = NewsPauseLift()
        assertFalse(l.update(visible = false, paused = true))
        assertFalse(l.update(visible = true, paused = false))
    }

    @Test fun pausedAgainAndLiftedAgainAsksAgain() {
        val l = NewsPauseLift()
        assertFalse(l.update(visible = true, paused = true))
        assertTrue(l.update(visible = true, paused = false))
        assertFalse(l.update(visible = true, paused = true))
        assertTrue(l.update(visible = true, paused = false))
    }

    @Test fun repeatedPausedUpdatesNeverAsk() {
        val l = NewsPauseLift()
        repeat(5) { assertFalse(l.update(visible = true, paused = true)) }
    }
}
